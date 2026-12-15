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
package org.b3log.symphony.model;

import org.b3log.symphony.util.ShuiTieDetector;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/** 达标与到账分开记录。持久化标记和对外 code 均不依赖枚举顺序。 */
public final class GrowthReward {
    private GrowthReward() { }

    public static final int WEEKLY_AMOUNT = 100;
    public static final int WEEKLY_TARGET = 3;
    public static final int WEEKLY_PAID = 1;
    public static final int REFERRAL_PAID = 32;
    public static final int CODE_PAID = 64;

    public enum Step {
        REGISTRATION(0, "registration", 100, "注册激活"),
        PROFILE(1, "profile", 50, "首次完善资料"),
        COMMENT(2, "comment", 50, "首次有效评论"),
        ARTICLE(4, "article", 100, "首次发布好帖"),
        ACTIVE_3(8, "active3", 100, "累计活跃三天"),
        ACTIVE_7(16, "active7", 100, "累计活跃七天");

        public final int bit;
        public final String code;
        public final int amount;
        public final String label;

        Step(final int bit, final String code, final int amount, final String label) {
            this.bit = bit;
            this.code = code;
            this.amount = amount;
            this.label = label;
        }

        public boolean has(final int flags) {
            return (flags & bit) == bit;
        }
    }

    public static String newcomerKey(final String actor) {
        return "N:" + actor;
    }

    public static String weekKey(final String actor, final LocalDate monday) {
        return "W:" + monday + ":" + actor;
    }

    public static LocalDate date(final long time) {
        return Instant.ofEpochMilli(time).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
    }

    public static LocalDate monday(final LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public static int dayBit(final LocalDate date) {
        return 1 << (date.getDayOfWeek().getValue() - 1);
    }

    public static boolean profileComplete(final JSONObject profile) {
        return !profile.optString(UserExt.USER_NICKNAME).isBlank() && !profile.optString(UserExt.USER_INTRO).isBlank();
    }

    private static boolean publicArticle(final JSONObject article) {
        return article.optInt(Article.ARTICLE_STATUS, -1) == Article.ARTICLE_STATUS_C_VALID
                && article.optInt(Article.ARTICLE_ANONYMOUS, -1) == Article.ARTICLE_ANONYMOUS_C_PUBLIC
                && article.optInt(Article.ARTICLE_SHOW_IN_LIST, -1) == Article.ARTICLE_SHOW_IN_LIST_C_YES
                && switch (article.optInt(Article.ARTICLE_TYPE, -1)) {
                    case Article.ARTICLE_TYPE_C_NORMAL, Article.ARTICLE_TYPE_C_CITY_BROADCAST,
                            Article.ARTICLE_TYPE_C_QNA, Article.ARTICLE_TYPE_C_LONG -> true;
                    default -> false;
                };
    }

    public static boolean goodArticle(final JSONObject article) {
        final String tags = article.optString(Article.ARTICLE_TAGS);
        return publicArticle(article) && "yes".equals(article.optString(Article.ARTICLE_GOOD_POST))
                && !tags.contains("新人报道") && !tags.contains("新人报到");
    }

    public static boolean validComment(final JSONObject comment, final JSONObject article) {
        final String content = comment.optString(Comment.COMMENT_CONTENT);
        return publicArticle(article)
                && comment.optInt(Comment.COMMENT_STATUS, -1) == Comment.COMMENT_STATUS_C_VALID
                && comment.optInt(Comment.COMMENT_ANONYMOUS, -1) == Comment.COMMENT_ANONYMOUS_C_PUBLIC
                && comment.optInt(Comment.COMMENT_VISIBLE, -1) == Comment.COMMENT_VISIBLE_C_ALL
                && !content.isBlank() && !ShuiTieDetector.isShuiTie(content);
    }

    public static boolean contributes(final JSONObject effect) {
        return "APPLIED".equals(effect.optString(ProfessionEventEffect.STATUS))
                && effect.optLong(ProfessionEventEffect.ACTUAL_EXPERIENCE_DELTA) > 0
                && effect.optString(ProfessionEventEffect.REVERSES_EFFECT_ID).isEmpty()
                && effect.optString(ProfessionEventEffect.REVERSED_BY_EFFECT_ID).isEmpty();
    }

    public static int ready(final int recorded, final int activeDays) {
        return recorded | (activeDays >= 3 ? Step.ACTIVE_3.bit : 0) | (activeDays >= 7 ? Step.ACTIVE_7.bit : 0);
    }

    public static JSONObject progress(final JSONObject newcomer, final int activeDays,
                                      final LocalDate monday, final JSONObject week) {
        final JSONArray steps = new JSONArray();
        int earned = 0;
        if (newcomer != null) {
            final int ready = ready(newcomer.getInt("readyMask"), activeDays);
            final int paid = newcomer.getInt("grantedMask");
            for (final Step step : Step.values()) {
                if (step.has(paid)) earned += step.amount;
                steps.put(new JSONObject().put("code", step.code).put("amount", step.amount)
                        .put("completed", step.has(ready)).put("granted", step.has(paid)));
            }
        }
        final JSONObject onboarding = new JSONObject().put("eligible", newcomer != null).put("activeDays", activeDays)
                .put("steps", steps).put("earned", earned).put("total", 500);
        final JSONObject weekly = new JSONObject().put("weekStart", monday.toString())
                .put("weekEnd", monday.plusDays(6).toString()).put("target", WEEKLY_TARGET).put("amount", WEEKLY_AMOUNT)
                .put("days", week == null ? 0 : Integer.bitCount(week.getInt("readyMask")))
                .put("granted", week != null && week.getInt("grantedMask") == WEEKLY_PAID);
        return new JSONObject().put("newcomer", onboarding).put("professionWeek", weekly);
    }
}
