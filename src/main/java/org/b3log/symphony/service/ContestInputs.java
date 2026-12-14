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

import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import static org.b3log.symphony.util.ApiV3WriteInputs.invalid;

/** 页面和 V3 接收同一份严格的活动配置。所有标题、正文、审核说明均为纯文本。 */
final class ContestInputs {
    private static final Pattern IMAGE_URL = Pattern.compile("https://file\\.fishpi\\.cn/"
            + "(?:f|[a-z0-9][a-z0-9-]{1,63}/files)/"
            + "([0-9]{4}/[0-9]{2}/[0-9]{2}/[1-9][0-9]{0,17}\\.(?:png|gif|jpe?g|webp))");
    private static final Set<String> CONFIG = Set.of("title", "description", "format", "groupSize",
            "maxChoices", "minReviews", "accountDays", "activeDays", "extensionDays", "award",
            "winners", "submitUntil", "voteFrom", "voteUntil", "options");

    private ContestInputs() { }

    static void fields(final JSONObject body, final String... keys) {
        if (!Set.of(keys).containsAll(body.keySet())) throw invalid();
    }

    static String id(final String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) throw invalid();
        return value;
    }

    static String text(final JSONObject body, final String field, final int limit, final boolean required) {
        final String value = ApiV3WriteInputs.string(body, field, limit, false).strip();
        if (required && value.isEmpty()) throw invalid();
        final boolean multiline = Set.of("description", "content", "reason", "award").contains(field);
        if (value.codePoints().anyMatch(c -> Character.isISOControl(c)
                && !(multiline && (c == '\n' || c == '\r' || c == '\t')))) throw invalid();
        return value;
    }

    static int version(final JSONObject body) {
        if (!body.has("version")) throw invalid();
        return ApiV3WriteInputs.integer(body, "version", 0, 0, Integer.MAX_VALUE - 1);
    }

    static boolean decision(final JSONObject body, final String field) {
        if (!(body.opt(field) instanceof Boolean value)) throw invalid();
        return value;
    }

    private static long time(final JSONObject body, final String name) {
        if (!(body.opt(name) instanceof Number value)) throw invalid();
        try {
            final long timestamp = new BigDecimal(value.toString()).longValueExact();
            if (timestamp < 0 || timestamp > 253402300799999L) throw invalid();
            return timestamp;
        } catch (final ArithmeticException | NumberFormatException e) {
            throw invalid();
        }
    }

    static JSONObject configuration(final JSONObject body, final long now) {
        if (!CONFIG.containsAll(body.keySet()) || !body.has("groupSize") || !body.has("maxChoices")) throw invalid();
        final String format = text(body, "format", 12, true);
        if (!Set.of("IMAGE", "TEXT", "MIXED", "OPTION").contains(format)) throw invalid();
        final int group = ApiV3WriteInputs.integer(body, "groupSize", 0, 2, 12);
        final long submit = time(body, "submitUntil");
        final long from = time(body, "voteFrom");
        final long until = time(body, "voteUntil");
        final boolean poll = "OPTION".equals(format);
        if (from <= now || until <= from || (poll ? submit != 0 : submit <= now || submit >= from)) {
            throw new ApiV3Exception(422, "invalid_schedule", "请检查投稿截止、投票开始和结束时间");
        }
        final int winners = ApiV3WriteInputs.integer(body, "winners", 1, 1, 20);
        final JSONArray options = new JSONArray();
        if (poll) {
            final JSONArray raw = body.optJSONArray("options");
            if (raw == null || raw.length() != group || winners > group) throw invalid();
            final Set<String> seen = new HashSet<>();
            for (final Object item : raw) {
                final String option = text(new JSONObject().put("option", item), "option", 80, true);
                if (!seen.add(option)) throw new ApiV3Exception(422, "duplicate_option", "投票选项不能重复");
                options.put(option);
            }
        } else if (body.has("options")) {
            throw invalid();
        }
        return new JSONObject().put("title", text(body, "title", 80, true))
                .put("description", text(body, "description", 2000, true))
                .put("format", format).put("groupSize", group).put("options", options)
                .put("maxChoices", ApiV3WriteInputs.integer(body, "maxChoices", 0, 1, group - 1))
                .put("minReviews", ApiV3WriteInputs.integer(body, "minReviews", 30, 1, 10000))
                .put("accountDays", ApiV3WriteInputs.integer(body, "accountDays", 30, 0, 3650))
                .put("activeDays", ApiV3WriteInputs.integer(body, "activeDays", 5, 0, 30))
                .put("extensionDays", ApiV3WriteInputs.integer(body, "extensionDays", 3, 0, 14))
                .put("award", text(body, "award", 200, false)).put("winners", winners)
                .put("submitUntil", submit).put("voteFrom", from).put("voteUntil", until);
    }

    static JSONObject submission(final JSONObject body, final String format) {
        fields(body, "title", "content", "imageUrl", "version");
        final String title = text(body, "title", 80, true);
        final String content = text(body, "content", 12000, !"IMAGE".equals(format));
        final String image = text(body, "imageUrl", 512, !"TEXT".equals(format));
        if ("OPTION".equals(format) || ("TEXT".equals(format) && !image.isEmpty())) throw invalid();
        return new JSONObject().put("title", title).put("content", content).put("imageUrl", canonicalImage(image));
    }

    // RhyPic 的个性名路径会显示上传者。只保存同一文件的标准公开路径，不向任意地址发请求。
    private static String canonicalImage(final String image) {
        if (image.isEmpty()) return "";
        final var match = IMAGE_URL.matcher(image);
        if (!match.matches()) throw new ApiV3Exception(422, "invalid_image", "请使用站内图床上传图片");
        return "https://file.fishpi.cn/f/" + match.group(1);
    }
}
