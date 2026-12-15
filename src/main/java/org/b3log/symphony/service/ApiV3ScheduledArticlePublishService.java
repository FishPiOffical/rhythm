/*
 * Rhythm - A modern community (forum/BBS/SNS/blog) platform written in Java.
 * Modified version from Symphony, Thanks Symphony :)
 * Copyright (C) 2012-present, b3log.org
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.b3log.symphony.service;

import org.apache.commons.lang.StringUtils;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.Latkes;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.ServiceException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.ArticleDraft;
import org.b3log.symphony.repository.ArticleDraftRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3DraftScheduleInputs;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ArticleSubmissionPolicy;
import org.b3log.symphony.util.ArticleValidation;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Claim due scheduled drafts and publish through the normal v3 create path.
 */
@Service
public class ApiV3ScheduledArticlePublishService {
    private static final Logger LOGGER = LogManager.getLogger(ApiV3ScheduledArticlePublishService.class);
    private static final int BATCH = 20;
    private static final long RETRY_DELAY = TimeUnit.MINUTES.toMillis(5);

    @Inject private ArticleDraftRepository drafts;
    @Inject private UserRepository users;
    @Inject private ApiV3ArticleMgmtService articles;
    @Inject private NotificationMgmtService notifications;

    public void publishDue() {
        final long now = System.currentTimeMillis();
        final List<JSONObject> due;
        try {
            due = drafts.listDueScheduled(now, BATCH);
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "List due scheduled drafts failed", e);
            return;
        }
        if (due.isEmpty()) return;
        LOGGER.log(Level.INFO, "Found {} due scheduled draft(s)", due.size());
        for (final JSONObject row : due) {
            final String draftId = row.optString(Keys.OBJECT_ID);
            try {
                publishOne(draftId, now);
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Publish scheduled draft failed draftId={}", draftId, e);
            }
        }
    }

    private void publishOne(final String draftId, final long now) throws Exception {
        final JSONObject draft = drafts.get(draftId);
        if (draft == null) return;
        final long scheduledAt = draft.optLong(ArticleDraft.SCHEDULED_AT);
        if (scheduledAt <= 0 || scheduledAt > now || draft.optLong(ArticleDraft.SCHEDULE_RETRY_AT) > now) return;
        final String userId = draft.getString(ArticleDraft.USER_ID);
        final String title = draft.optString(ArticleDraft.TITLE);
        final String key = "scheduled:" + draftId + ":" + scheduledAt + ":" + draft.optLong(ArticleDraft.UPDATED_TIME);
        final JSONObject receipt;
        try {
            final JSONObject viewer = users.get(userId);
            if (viewer == null) throw new ApiV3Exception(404, "not_found", "账号不存在");
            receipt = articles.createScheduled(viewer, draft, key);
        } catch (final Exception e) {
            if (e instanceof ApiV3Exception api && "schedule_changed".equals(api.code)) return;
            final boolean terminal = e instanceof ApiV3Exception api && api.status >= 400 && api.status < 500
                    && api.status != 429 && api.status != 409;
            LOGGER.log(Level.WARN, "定时发帖失败 draftId={} retry={}", draftId, !terminal, e);
            if (recordFailure(draft, terminal) && terminal) notifyFailure(userId, title, failureReason(e));
            return;
        }
        if (receipt == null) return;
        final String articleId = receipt.getString("id");
        try {
            notifications.addSysAnnounceCustomNotification("你的定时帖《" + markdownArticleLink(title, articleId) + "》已发布。", userId);
        } catch (final Exception e) {
            LOGGER.log(Level.WARN, "定时帖已发布，通知发送失败 draftId={} articleId={}", draftId, articleId, e);
        }
    }

    private boolean recordFailure(final JSONObject expected, final boolean terminal) throws RepositoryException {
        final String draftId = expected.getString(Keys.OBJECT_ID);
        final Transaction tx = ApiV3Transactions.strict(drafts.beginTransaction());
        try {
            if (!ApiV3DraftScheduleInputs.sameSchedule(expected, drafts.getDraftForUpdate(draftId))) return false;
            if (terminal) drafts.update(draftId, new JSONObject().put(ArticleDraft.SCHEDULED_AT, 0L), ArticleDraft.SCHEDULED_AT);
            else drafts.update(draftId, new JSONObject().put(ArticleDraft.SCHEDULE_RETRY_AT,
                    System.currentTimeMillis() + RETRY_DELAY), ArticleDraft.SCHEDULE_RETRY_AT);
            tx.commit();
            return true;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    private void notifyFailure(final String userId, final String title, final String reason) {
        try {
            notifications.addSysAnnounceCustomNotification(
                    "你的定时帖《" + escape(title) + "》发送失败：" + escape(reason) + "。草稿已保留，可回发帖页修改后重新定时。",
                    userId);
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Notify scheduled publish failure failed userId={}", userId, e);
        }
    }

    /** User-visible reason only; never forward raw JDBC/Java exception text. */
    private static String failureReason(final Exception e) {
        for (Throwable cause = e; null != cause; cause = cause.getCause()) {
            if (cause instanceof ApiV3Exception api) {
                final String message = tidyUserMessage(api.getMessage());
                if (userFacing(message)) return message;
            } else if (cause instanceof ArticleValidation.Rejected rejected) {
                final String message = tidyUserMessage(rejected.getMessage());
                if (userFacing(message)) return message;
            } else if (cause instanceof ArticleSubmissionPolicy.Rejected rejected) {
                final String message = tidyUserMessage(rejected.getMessage());
                if (userFacing(message)) return message;
            } else if (cause instanceof ServiceException) {
                final String message = tidyUserMessage(cause.getMessage());
                if (userFacing(message)) return message;
            }
        }
        return "发布失败，请稍后重试";
    }

    private static String tidyUserMessage(final String raw) {
        return StringUtils.trimToEmpty(raw)
                .replace("<br>", " ")
                .replace("<br/>", " ")
                .replace("<br />", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static boolean userFacing(final String message) {
        if (message.isEmpty() || message.length() > 180) return false;
        final String lower = message.toLowerCase();
        return !(lower.contains("exception")
                || lower.contains("sql")
                || lower.contains("jdbc")
                || lower.contains("java.")
                || lower.contains("javax.")
                || lower.contains("org.b3log")
                || lower.contains("field '")
                || lower.contains("nullpointer")
                || lower.contains("repository")
                || message.contains("\tat "));
    }

    private static String escape(final String value) {
        return StringUtils.defaultString(value).replace("<", "＜").replace(">", "＞");
    }

    /** Custom-sys sanitizer only accepts `[label](http(s)://...)`. */
    private static String markdownArticleLink(final String title, final String articleId) {
        final String label = escape(title).replace("[", "［").replace("]", "］");
        return "[" + label + "](" + Latkes.getServePath() + "/article/" + articleId + ")";
    }

}
