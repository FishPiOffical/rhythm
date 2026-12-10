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
import org.b3log.symphony.util.ArticleSubmissionPolicy;
import org.b3log.symphony.util.ArticleValidation;
import org.json.JSONObject;

import java.util.List;

/**
 * Claim due scheduled drafts and publish through the normal v3 create path.
 */
@Service
public class ApiV3ScheduledArticlePublishService {
    private static final Logger LOGGER = LogManager.getLogger(ApiV3ScheduledArticlePublishService.class);
    private static final int BATCH = 20;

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
            tick("list-failed now=" + now + " err=" + e.getMessage());
            return;
        }
        tick("ok now=" + now + " due=" + due.size());
        if (due.isEmpty()) return;
        LOGGER.log(Level.INFO, "Found {} due scheduled draft(s)", due.size());
        for (final JSONObject row : due) {
            final String draftId = row.optString(Keys.OBJECT_ID);
            try {
                publishOne(draftId, now);
            } catch (final Exception e) {
                tick("publish-crashed draftId=" + draftId + " err=" + e.getMessage());
                LOGGER.log(Level.ERROR, "Publish scheduled draft failed draftId={}", draftId, e);
            }
        }
    }

    private void publishOne(final String draftId, final long now) throws Exception {
        final Claim claim = claim(draftId, now);
        if (null == claim) {
            tick("claim-skip draftId=" + draftId);
            return;
        }
        final JSONObject viewer = users.get(claim.userId);
        if (null == viewer) {
            notifyFailure(claim.userId, claim.title, "账号不存在");
            return;
        }
        final String key = "scheduled:" + draftId + ":" + claim.scheduledAt;
        try {
            final JSONObject body = ApiV3DraftScheduleInputs.publishBodyFromDraft(claim.draft);
            final JSONObject receipt = articles.create(viewer, body, key, "", "scheduled-publish");
            final String articleId = receipt.optString("id");
            // Custom sys notices only keep markdown links (HTML is escaped); title is the visible anchor text.
            notifications.addSysAnnounceCustomNotification(
                    "你的定时帖《" + markdownArticleLink(claim.title, articleId) + "》已发布。",
                    claim.userId);
            tick("published draftId=" + draftId + " articleId=" + articleId);
            LOGGER.log(Level.INFO, "Scheduled draft published draftId={} articleId={}", draftId, articleId);
        } catch (final Exception e) {
            final String reason = failureReason(e);
            notifyFailure(claim.userId, claim.title, reason);
            tick("publish-failed draftId=" + draftId + " type=" + e.getClass().getName()
                    + " userReason=" + reason + " detail=" + StringUtils.abbreviate(StringUtils.trimToEmpty(e.getMessage()), 200));
            LOGGER.log(Level.WARN, "Scheduled publish failed draftId={} userReason={}", draftId, reason, e);
        }
    }

    private Claim claim(final String draftId, final long now) throws RepositoryException {
        final Transaction tx = drafts.beginTransaction();
        try {
            final JSONObject draft = drafts.getDraftForUpdate(draftId);
            if (null == draft) {
                tx.commit();
                return null;
            }
            final long scheduledAt = epoch(draft, ArticleDraft.SCHEDULED_AT);
            if (scheduledAt <= 0 || scheduledAt > now) {
                tick("claim-not-due draftId=" + draftId + " scheduledAt=" + scheduledAt + " raw=" + draft.opt(ArticleDraft.SCHEDULED_AT) + " now=" + now);
                tx.commit();
                return null;
            }
            // Latke + MySQL Connector/J reject JSONObject.NULL in setObject(); use 0 = not scheduled.
            drafts.update(draftId, new JSONObject()
                    .put(ArticleDraft.SCHEDULED_AT, 0L)
                    .put(ArticleDraft.UPDATED_TIME, now), ArticleDraft.SCHEDULED_AT, ArticleDraft.UPDATED_TIME);
            tx.commit();
            return new Claim(draft.optString(ArticleDraft.USER_ID), draft.optString(ArticleDraft.TITLE), scheduledAt, draft);
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    private static long epoch(final JSONObject row, final String key) {
        final Object raw = row.opt(key);
        if (null == raw || JSONObject.NULL.equals(raw)) return 0L;
        if (raw instanceof Number number) return number.longValue();
        try {
            return new java.math.BigDecimal(raw.toString().trim()).longValueExact();
        } catch (final Exception ignored) {
            return 0L;
        }
    }

    private static void tick(final String line) {
        try {
            final var path = java.nio.file.Path.of(System.getProperty("user.dir"), "scheduled-publish-tick.txt");
            java.nio.file.Files.writeString(path, System.currentTimeMillis() + " " + line + System.lineSeparator(),
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (final Exception ignored) {
        }
        System.out.println("[scheduled-publish] " + line);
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

    private record Claim(String userId, String title, long scheduledAt, JSONObject draft) {
    }
}
