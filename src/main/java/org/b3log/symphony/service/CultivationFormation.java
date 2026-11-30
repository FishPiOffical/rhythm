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

import java.time.Instant;
import java.time.ZoneId;

/** 洞府阵盘的升级与北京时间阵时。库存、巡猎与打坐沿用角色事务和同一个 lastAt。 */
final class CultivationFormation {
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final long DAILY_MS = 2 * CultivationRules.HOUR;
    private static final int[] PERCENT = {0, 3, 5, 7, 9, 11, 13, 15, 17, 20};
    private static final int[] COST = {0, 1200, 4800, 19200, 50400, 144000, 384000, 921600, 2073600, 4320000};

    private CultivationFormation() { }

    private static JSONObject tier(int level) {
        return new JSONObject().put("level", level).put("realm", level - 1)
                .put("cost", COST[level]).put("percent", PERCENT[level]);
    }

    static JSONObject catalog() {
        JSONArray levels = new JSONArray();
        for (int level = 1; level < COST.length; level++) levels.put(tier(level));
        return new JSONObject().put("dailyMs", DAILY_MS).put("levels", levels);
    }

    static JSONObject view(JSONObject p, long now, long daily) {
        int level = p.optInt("formationLevel"), next = level + 1;
        String mode = p.getBoolean("hunting") ? "hunt" : p.optBoolean("meditating") ? "meditate" : "idle";
        Window window = window(p, Math.max(now, p.getLong("lastAt")));
        JSONObject view = new JSONObject().put("level", level).put("percent", PERCENT[level]).put("mode", mode)
                .put("remainingMs", level == 0 ? 0 : DAILY_MS - window.used).put("next", JSONObject.NULL);
        if (next < COST.length) {
            boolean ascended = p.getBoolean("ascended");
            long gain = ascended ? 0 : daily * PERCENT[next] / 1200 - daily * PERCENT[level] / 1200;
            view.put("next", tier(next).put("dailyGain", gain).put("ascended", ascended)
                    .put("unlocked", p.getInt("realm") >= next - 1));
        }
        return view;
    }

    static JSONObject upgrade(JSONObject p, int target, int price) {
        int realm = p.getInt("realm");
        if (target != p.optInt("formationLevel") + 1 || price != COST[target])
            throw new IllegalArgumentException("阵法等级或价格已变化，请重新确认");
        if (realm < target - 1) throw new IllegalArgumentException("当前境界尚未解锁这重聚灵阵");
        JSONObject cost = CultivationRules.spend(p, realm, 0, 0, price);
        p.put("formationLevel", target);
        return new JSONObject().put("level", target).put("percent", PERCENT[target]).put("cost", cost)
                .put("message", "聚灵阵已升至第" + target + "重，消耗 " + price + " 灵石");
    }

    static void setHunting(JSONObject p, boolean active) {
        p.put("hunting", active);
        if (active) p.remove("meditating");
    }

    static JSONObject meditate(JSONObject p, boolean active) {
        if (active && p.has("worldFight")) throw new IllegalArgumentException("请先结束首领战，再回洞府打坐");
        if (active) {
            p.put("hunting", false).put("meditating", true);
        } else {
            p.remove("meditating");
        }
        return new JSONObject().put("active", active).put("message", active ? "已在洞府开始打坐" : "已结束打坐");
    }

    /** 单次离线至多 24 小时，起点所在日和次日分别扣时；查询任意前缀时不改存档。 */
    record Window(long day, long untilMidnight, long used, int percent) {
        private static final Window NONE = new Window(0, 0, 0, 0);

        long boostedMs(long elapsed) {
            if (percent == 0) return 0;
            long first = Math.min(Math.min(elapsed, untilMidnight), DAILY_MS - used);
            return first + Math.min(Math.max(0, elapsed - untilMidnight), DAILY_MS);
        }

        long numerator(long carry, long daily, long elapsed) {
            return daily * percent * boostedMs(elapsed) + carry;
        }

        void consume(JSONObject p, long elapsed) {
            if (percent == 0 || elapsed == 0) return;
            if (elapsed >= untilMidnight) {
                p.put("formationDay", day + 1).put("formationUsedMs", Math.min(DAILY_MS, elapsed - untilMidnight));
            } else {
                p.put("formationDay", day).put("formationUsedMs", Math.min(DAILY_MS, used + elapsed));
            }
        }
    }

    static Window window(JSONObject p, long start) {
        int level = p.optInt("formationLevel");
        if (level == 0) return Window.NONE;
        var date = Instant.ofEpochMilli(start).atZone(BEIJING).toLocalDate();
        long day = date.toEpochDay();
        long used = p.optLong("formationDay", Long.MIN_VALUE) == day ? p.optLong("formationUsedMs") : 0;
        long midnight = date.plusDays(1).atStartOfDay(BEIJING).toInstant().toEpochMilli();
        return new Window(day, midnight - start, used, PERCENT[level]);
    }
}
