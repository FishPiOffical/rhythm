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

import org.apache.logging.log4j.LogManager;
import org.b3log.latke.Keys;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.model.User;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.ServiceException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.censor.TextModeration;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.ArticleDraft;
import org.b3log.symphony.model.LongArticleColumn;
import org.b3log.symphony.model.Permission;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3DraftDto;
import org.b3log.symphony.util.ApiV3DraftScheduleInputs;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3ArticleInputs;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ArticleValidation;
import org.json.JSONObject;

import java.util.Set;

/**
 * Validate like publish, then save as a scheduled draft.
 */
@Service
public class ApiV3DraftScheduleService {
    @Inject private ApiV3IdempotencyMgmtService idempotency;
    @Inject private ArticleDraftMgmtService drafts;
    @Inject private ArticleValidationService validation;
    @Inject private UserRepository users;
    @Inject private RoleQueryService roles;

    public JSONObject schedule(final JSONObject viewer, final JSONObject body, final String key) throws Exception {
        permission(viewer);
        final String actor = viewer.optString(Keys.OBJECT_ID);
        final JSONObject normalized = ApiV3DraftScheduleInputs.normalize(body);
        return idempotency.execute(actor, "drafts.schedule", key, normalized, () -> {
            ApiV3DraftScheduleInputs.requireFuture(normalized.optLong(ArticleDraft.SCHEDULED_AT), System.currentTimeMillis());
            final JSONObject author = users.getForUpdate(actor);
            if (null == author) throw ApiV3Requests.forbidden();
            permission(author);
            try {
                final JSONObject preview = new JSONObject(normalized.toString());
                validation.validate(preview, author, true, ignored -> LogManager.getLogger(ApiV3DraftScheduleService.class)
                        .info("v3 scheduled draft rejected by moderation userId={}", actor));
                ApiV3ArticleInputs.validateGoodPost(preview);
                final String reward = normalized.optString(Article.ARTICLE_REWARD_CONTENT);
                if (!reward.isBlank() && TextModeration.review(TextModeration.Scene.ARTICLE_REWARD, reward).isBlocked())
                    throw new ApiV3Exception(422, "content_rejected", "内容审核未通过，请修改后重试");
            } catch (final ArticleValidation.Rejected e) {
                throw new ApiV3Exception(e.status, e.code, "content_rejected".equals(e.code) ? "内容审核未通过，请修改后重试" : e.getMessage());
            }
            final JSONObject draftRequest = toDraftRequest(normalized);
            try {
                return ApiV3DraftDto.from(drafts.saveScheduledDraftInCurrentTransaction(actor, draftRequest), true);
            } catch (final ServiceException e) {
                if ("草稿不存在".equals(e.getMessage())) throw new ApiV3Exception(404, "not_found", "草稿不存在或不可访问");
                throw new ApiV3Exception(422, "invalid_draft", e.getMessage());
            } catch (final RepositoryException e) {
                throw e;
            }
        });
    }

    private static JSONObject toDraftRequest(final JSONObject normalized) {
        final JSONObject request = new JSONObject();
        request.put(Article.ARTICLE_TITLE, normalized.optString(Article.ARTICLE_TITLE));
        request.put(Article.ARTICLE_CONTENT, normalized.optString(Article.ARTICLE_CONTENT));
        request.put(ArticleDraft.THOUGHT_CONTENT, "");
        request.put(Article.ARTICLE_TAGS, normalized.optString(Article.ARTICLE_TAGS));
        request.put(Article.ARTICLE_TYPE, normalized.optInt(Article.ARTICLE_TYPE));
        request.put(LongArticleColumn.COLUMN_ID, normalized.optString(LongArticleColumn.COLUMN_ID));
        request.put(LongArticleColumn.COLUMN_TITLE, normalized.optString(LongArticleColumn.COLUMN_TITLE));
        request.put(LongArticleColumn.CHAPTER_NO, normalized.optString(LongArticleColumn.CHAPTER_NO));
        request.put(Article.ARTICLE_REWARD_CONTENT, normalized.optString(Article.ARTICLE_REWARD_CONTENT));
        request.put(Article.ARTICLE_REWARD_POINT, normalized.optInt(Article.ARTICLE_REWARD_POINT));
        request.put(Article.ARTICLE_QNA_OFFER_POINT, normalized.optInt(Article.ARTICLE_QNA_OFFER_POINT));
        request.put(Article.ARTICLE_COMMENTABLE, normalized.optBoolean(Article.ARTICLE_COMMENTABLE, true));
        request.put(Article.ARTICLE_ANONYMOUS,
                Article.ARTICLE_ANONYMOUS_C_ANONYMOUS == normalized.optInt(Article.ARTICLE_ANONYMOUS));
        request.put(Article.ARTICLE_T_NOTIFY_FOLLOWERS, normalized.optBoolean(Article.ARTICLE_T_NOTIFY_FOLLOWERS));
        request.put(Article.ARTICLE_SHOW_IN_LIST, normalized.optInt(Article.ARTICLE_SHOW_IN_LIST, Article.ARTICLE_SHOW_IN_LIST_C_YES));
        request.put(Article.ARTICLE_STATEMENT, normalized.optInt(Article.ARTICLE_STATEMENT));
        request.put(ArticleDraft.SCHEDULED_AT, normalized.optLong(ArticleDraft.SCHEDULED_AT));
        request.put(ArticleDraft.GOOD_POST, "yes".equals(normalized.optString(Article.ARTICLE_GOOD_POST)));
        request.put(ArticleDraft.COLUMN_COVER_URL, normalized.optString(LongArticleColumn.COLUMN_COVER_URL));
        final String draftId = normalized.optString(ArticleDraft.ARTICLE_DRAFT_ID);
        if (!draftId.isBlank()) request.put(ArticleDraft.ARTICLE_DRAFT_ID, draftId);
        return request;
    }

    private void permission(final JSONObject actor) throws Exception {
        if (actor.optInt(UserExt.USER_STATUS, -1) != UserExt.USER_STATUS_C_VALID
                || !Permission.hasPermission(Set.of(Permission.PERMISSION_ID_C_COMMON_ADD_ARTICLE),
                roles.getPermissions(actor.optString(User.USER_ROLE)))) {
            throw ApiV3Requests.forbidden();
        }
    }
}
