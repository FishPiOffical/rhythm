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
package org.b3log.symphony.util;

import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.ArticleDraft;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/** Schedule-post body: article create fields plus scheduledAt. */
public final class ApiV3DraftScheduleInputs {
    private ApiV3DraftScheduleInputs() {
    }

    public static final Set<String> FIELDS;

    static {
        final Set<String> fields = new HashSet<>(ApiV3ArticleInputs.FIELDS);
        fields.add("scheduledAt");
        FIELDS = Set.copyOf(fields);
    }

    public static JSONObject normalize(final JSONObject body) {
        if (!FIELDS.containsAll(body.keySet()) || !body.has("scheduledAt"))
            throw ApiV3WriteInputs.invalid();
        final long scheduledAt = ApiV3WriteInputs.longInteger(body, "scheduledAt", 0, 1L, Long.MAX_VALUE);
        final JSONObject article = new JSONObject(body.toString());
        article.remove("scheduledAt");
        final JSONObject normalized = ApiV3ArticleInputs.normalize(article);
        normalized.put(ArticleDraft.SCHEDULED_AT, scheduledAt);
        return normalized;
    }

    public static void requireFuture(final long scheduledAt, final long now) {
        if (scheduledAt <= now) throw new ApiV3Exception(422, "invalid_scheduled_at", "定时时间必须晚于当前时间");
    }

    public static boolean sameSchedule(final JSONObject expected, final JSONObject current) {
        return current != null && expected.optLong(ArticleDraft.SCHEDULED_AT) > 0
                && expected.optString(ArticleDraft.USER_ID).equals(current.optString(ArticleDraft.USER_ID))
                && expected.optLong(ArticleDraft.SCHEDULED_AT) == current.optLong(ArticleDraft.SCHEDULED_AT)
                && expected.optLong(ArticleDraft.UPDATED_TIME) == current.optLong(ArticleDraft.UPDATED_TIME)
                && expected.optLong(ArticleDraft.SCHEDULE_RETRY_AT) == current.optLong(ArticleDraft.SCHEDULE_RETRY_AT)
                && publishBodyFromDraft(expected).similar(publishBodyFromDraft(current));
    }

    /** Map a stored draft row into an API create body (field names expected by ApiV3ArticleInputs). */
    public static JSONObject publishBodyFromDraft(final JSONObject draft) {
        return new JSONObject()
                .put("title", draft.optString(ArticleDraft.TITLE))
                .put("content", draft.optString(ArticleDraft.CONTENT))
                .put("tags", draft.optString(ArticleDraft.TAGS))
                .put("type", draft.optInt(ArticleDraft.ARTICLE_TYPE))
                .put("rewardContent", draft.optString(ArticleDraft.REWARD_CONTENT))
                .put("rewardPoint", draft.optInt(ArticleDraft.REWARD_POINT))
                .put("qnaOfferPoint", draft.optInt(ArticleDraft.QNA_OFFER_POINT))
                .put("anonymous", flag(draft, ArticleDraft.ANONYMOUS, false))
                .put("notifyFollowers", flag(draft, ArticleDraft.NOTIFY_FOLLOWERS, false))
                .put("showInList", draft.optInt(ArticleDraft.SHOW_IN_LIST, Article.ARTICLE_SHOW_IN_LIST_C_YES))
                .put("commentable", flag(draft, ArticleDraft.COMMENTABLE, true))
                .put("statement", draft.optInt(ArticleDraft.STATEMENT))
                .put("columnId", draft.optString(ArticleDraft.COLUMN_ID))
                .put("columnTitle", draft.optString(ArticleDraft.COLUMN_TITLE))
                .put("chapterNo", draft.optString(ArticleDraft.CHAPTER_NO))
                .put("columnCoverURL", draft.optString(ArticleDraft.COLUMN_COVER_URL))
                .put("draftId", draft.optString(org.b3log.latke.Keys.OBJECT_ID))
                .put("goodPost", flag(draft, ArticleDraft.GOOD_POST, false));
    }

    /** Latke may expose char(1) flags as Boolean, Number, or "0"/"1" strings. */
    private static boolean flag(final JSONObject row, final String key, final boolean fallback) {
        final Object raw = row.opt(key);
        if (raw == null || JSONObject.NULL.equals(raw)) return fallback;
        if (raw instanceof Boolean value) return value;
        if (raw instanceof Number number) return number.intValue() != 0;
        final String text = raw.toString().trim();
        if ("1".equals(text) || "true".equalsIgnoreCase(text) || "yes".equalsIgnoreCase(text)) return true;
        if ("0".equals(text) || "false".equalsIgnoreCase(text) || "no".equalsIgnoreCase(text)) return false;
        return fallback;
    }
}
