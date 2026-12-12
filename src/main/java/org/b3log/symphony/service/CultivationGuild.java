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

import java.util.Map;

import static org.b3log.symphony.service.CultivationWorld.*;

/** 写入时由调用方依次锁定角色和宗门，材料、进度、宗谱与回执一并提交。 */
final class CultivationGuild {
    private static final int GOAL = 6, HERB = 8, BEAST = 4, FEE_UNITS = 2;
    private final String id;
    private final int home;
    private final JSONArray counts;
    private final JSONArray pages;

    static JSONObject catalog() {
        return new JSONObject().put("goal", GOAL).put("herb", HERB).put("beast", BEAST).put("feeUnits", FEE_UNITS);
    }

    CultivationGuild(JSONObject row) {
        id = row.getString("oId");
        home = row.getInt("theme");
        String saved = row.optString("progressJson");
        var progress = saved.isEmpty() ? new JSONObject() : new JSONObject(saved);
        counts = progress.has("counts") ? progress.getJSONArray("counts") : new JSONArray(new int[THEMES.length]);
        pages = progress.has("pages") ? progress.getJSONArray("pages") : new JSONArray();
    }

    String serialize() {
        return new JSONObject().put("counts", counts).put("pages", pages).toString();
    }

    boolean unlocked(int theme) {
        return theme >= 0 && theme < THEMES.length && (theme == home || counts.getInt(theme) >= GOAL);
    }

    private static boolean contributed(JSONObject player, String date) {
        // 换宗只清本门贡献数，账号的最近共建日期保留。时钟回拨也不再开放旧日额度。
        return player.optString("guildContributionDate").compareTo(date) >= 0;
    }

    JSONObject view(JSONObject player, long now, Map<String, String> names) {
        var projects = new JSONArray();
        for (int theme = 0; theme < THEMES.length; theme++) {
            projects.put(new JSONObject().put("theme", theme).put("count", theme == home ? 0 : counts.getInt(theme))
                    .put("unlocked", unlocked(theme)));
        }
        var published = new JSONArray();
        for (int i = 0; i < pages.length(); i++) {
            var page = pages.getJSONObject(i);
            // 只在当前成员的可见名称中查找，内部账号标识不出现在宗谱中。
            published.put(new JSONObject().put("theme", page.getInt("theme")).put("realm", page.getInt("realm"))
                    .put("at", page.getLong("at")).put("author", names.getOrDefault(page.getString("actor"), "")));
        }
        return new JSONObject().put("contributedToday", contributed(player, rewardDate(now)))
                .put("projects", projects).put("pages", published);
    }

    JSONObject act(String actor, JSONObject player, String action, JSONObject input, long now) {
        // 仅旧丹坊命令允许省略宗门号和主题，按当前本门方结算。
        boolean craft = action.equals("guild-craft");
        if (craft && input.has("guildId") != input.has("theme")) throw ApiV3WriteInputs.invalid();
        String expected = craft && !input.has("guildId") ? id : ApiV3WriteInputs.string(input, "guildId", 19, false);
        if (!expected.matches("[1-9][0-9]{0,18}")) throw ApiV3WriteInputs.invalid();
        if (!id.equals(expected) || !id.equals(player.optString("guildId"))) {
            throw new ApiV3Exception(409, "guild_membership_changed", "所属宗门已变化，请重新查看。");
        }
        if (action.equals("guild-publish")) return publish(actor, player, now);
        int maxRealm = CultivationRules.realmCount() - 1;
        int reached = Math.min(maxRealm, player.getInt("realm"));
        int realm = ApiV3WriteInputs.integer(input, "realm", craft ? reached : -1, 0, maxRealm);
        int theme = ApiV3WriteInputs.integer(input, "theme", craft ? home : -1, 0, THEMES.length - 1);
        if (realm < 0 || theme < 0) throw ApiV3WriteInputs.invalid();
        if (realm > reached) throw denied("当前境界尚未解锁这张地图");
        return switch (action) {
            case "guild-contribute" -> contribute(player, theme, realm, input, now);
            case "guild-craft" -> craft(actor, player, theme, realm, now);
            default -> throw ApiV3WriteInputs.invalid();
        };
    }

    private JSONObject contribute(JSONObject player, int theme, int realm, JSONObject input, long now) {
        String date = rewardDate(now);
        if (!date.equals(ApiV3WriteInputs.string(input, "date", 10, false))) throw denied("共建日期已变化，请重新确认");
        if (theme == home) throw denied("本门丹方已开放，无需共建");
        if (unlocked(theme)) throw denied("同门已完成这道丹方的共建");
        if (contributed(player, date)) throw denied("今日已参与宗门共建，明日可再参与");
        var cost = CultivationRules.spend(player, realm, HERB, BEAST, (long) FEE_UNITS * CultivationRules.stoneRate(realm));
        int count = counts.getInt(theme) + 1;
        counts.put(theme, count);
        player.put("guildContributionDate", date).put("guildContributions", player.optInt("guildContributions") + 1);
        String message = unlocked(theme) ? "共建完成，宗门丹坊已开放" + RECIPES[theme]
                : "已为" + RECIPES[theme] + "共建一份，当前 " + count + "/" + GOAL;
        return new JSONObject().put("guildId", id).put("theme", theme).put("realm", realm).put("date", date)
                .put("count", count).put("cost", cost).put("message", message);
    }

    private JSONObject craft(String actor, JSONObject player, int theme, int realm, long now) {
        if (!unlocked(theme)) throw denied("这道丹方尚未完成宗门共建");
        var collection = player.optJSONArray("worldCollection");
        if (collection == null) collection = new JSONArray();
        if (contains(collection, theme, realm)) throw denied("这一境阶的宗门丹方已收藏");
        var cost = CultivationRules.spend(player, realm, THEME_HERB, THEME_BEAST, (long) THEME_FEE * CultivationRules.stoneRate(realm));
        var item = new JSONObject().put("name", RECIPES[theme]).put("theme", theme).put("realm", realm);
        player.put("worldCollection", collection.put(item));
        recordFirst(actor, theme, realm, now);
        return new JSONObject().put("guildId", id).put("item", item).put("cost", cost)
                .put("message", "宗门丹坊已炼成" + RECIPES[theme]);
    }

    private JSONObject publish(String actor, JSONObject player, long now) {
        var collection = player.optJSONArray("worldCollection");
        int added = 0;
        if (collection != null) {
            for (int i = 0; i < collection.length(); i++) {
                var item = collection.getJSONObject(i);
                int theme = item.getInt("theme"), realm = item.getInt("realm");
                if (!unlocked(theme) || realm < 0 || realm >= CultivationRules.realmCount() || realm > player.getInt("realm")) continue;
                if (recordFirst(actor, theme, realm, now)) added++;
            }
        }
        if (added == 0) throw denied("当前没有可补录的宗门藏品");
        return new JSONObject().put("guildId", id).put("added", added).put("message", "已为宗谱补录 " + added + " 页");
    }

    private boolean recordFirst(String actor, int theme, int realm, long now) {
        if (contains(pages, theme, realm)) return false;
        pages.put(new JSONObject().put("theme", theme).put("realm", realm).put("actor", actor).put("at", now));
        return true;
    }

    private static boolean contains(JSONArray items, int theme, int realm) {
        for (int i = 0; i < items.length(); i++) {
            var item = items.getJSONObject(i);
            if (item.getInt("theme") == theme && item.getInt("realm") == realm) return true;
        }
        return false;
    }
}
