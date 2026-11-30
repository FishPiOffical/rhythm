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

import org.json.JSONArray;
import org.json.JSONObject;

/** 主修和道途在本人行锁内决定。试剑仅复制功法，不结算玩家存档。 */
final class CultivationPath {
    static final int DISCIPLINE_REALM = 1, OATH_REALM = 4;
    private static final int[] REALMS = {DISCIPLINE_REALM, 2, OATH_REALM, 6};
    private static final int[] PERCENT = {12, 14, 16, 18};
    private static final int HERBS = 12, BEASTS = 8;
    private CultivationPath() {}

    static JSONObject catalog() {
        var levels = new JSONArray();
        for (int i = 1; i <= REALMS.length; i++) {
            int realm = REALMS[i - 1];
            levels.put(new JSONObject().put("level", i).put("realm", realm).put("percent", percent(i))
                    .put("herb", i == 1 ? 0 : HERBS).put("beast", i == 1 ? 0 : BEASTS)
                    .put("stones", i == 1 ? 0 : fee(realm)));
        }
        return new JSONObject().put("disciplineRealm", DISCIPLINE_REALM).put("oathRealm", OATH_REALM).put("levels", levels);
    }

    static int percent(int level) { return level == 0 ? 0 : PERCENT[level - 1]; }
    private static long fee(int realm) { return 4L * CultivationRules.stoneRate(realm); }

    static JSONObject view(JSONObject player) {
        if (!player.has("path")) return new JSONObject().put("discipline", "").put("oath", "").put("level", 0);
        var path = player.getJSONObject("path");
        return new JSONObject().put("discipline", path.getString("discipline"))
                .put("oath", path.getString("oath")).put("level", path.getInt("level"));
    }

    static boolean valid(String field, String value) {
        return "discipline".equals(field) ? "body".equals(value) || "qi".equals(value)
                : "oath".equals(field) && ("immortal".equals(value) || "demon".equals(value));
    }

    static JSONObject command(JSONObject player, String action, JSONObject input) {
        var path = view(player);
        int realm = player.getInt("realm"), level = path.getInt("level");
        var receipt = new JSONObject();
        switch (action) {
            case "path-discipline" -> {
                String discipline = input.optString("discipline");
                require(valid("discipline", discipline), "请选择炼体或炼气");
                require(realm >= DISCIPLINE_REALM, "筑基后可正式定主修");
                require(path.getString("discipline").isEmpty(), "主修已经确定");
                path.put("discipline", discipline).put("level", 1);
                receipt.put("message", "已定主修：" + (discipline.equals("body") ? "炼体" : "炼气") + "，习得功法第一重");
            }
            case "path-oath" -> {
                String oath = input.optString("oath");
                require(valid("oath", oath), "请选择修仙或修魔");
                require(realm >= OATH_REALM && level > 0, "化神且定主修后可立道");
                require(path.getString("oath").isEmpty(), "仙魔道途已经确定");
                path.put("oath", oath);
                receipt.put("message", "已立" + (oath.equals("immortal") ? "仙道" : "魔道"));
            }
            case "path-refine" -> {
                int next = input.getInt("level");
                require(level > 0 && next == level + 1 && next <= REALMS.length, "功法重数已变化，请重新查看");
                int tier = REALMS[next - 1];
                require(realm >= tier, "当前境界尚不能精修到这一重");
                receipt.put("cost", CultivationRules.spend(player, tier, HERBS, BEASTS, fee(tier)));
                path.put("level", next);
                receipt.put("message", "功法已精修至第" + next + "重，招式威力 " + percent(next) + "%");
            }
            default -> throw new IllegalArgumentException("未知功法操作");
        }
        player.put("path", path);
        return receipt.put("discipline", path.getString("discipline")).put("oath", path.getString("oath")).put("level", path.getInt("level"));
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
}
