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

import org.json.JSONObject;

/** 同一代魔兽、同一参与者共用的出招、受击与咒印进度。只从第一次出手锁定的装配读取路线。 */
final class CultivationPathCombat {
    private CultivationPathCombat() { }

    private static JSONObject path(JSONObject hit) {
        var gear = hit.optJSONObject("loadout");
        var path = gear == null ? null : gear.optJSONObject("path");
        return path == null || path.optInt("level") < 1 ? null : path;
    }

    /** 返回本击的术击／蓄劲追加百分比，先确定是否发动，最后只按敌人真实余血记账。 */
    static int attackPercent(JSONObject hit, int enemyHp, int maxHp) {
        var path = path(hit);
        if (path == null) return 0;
        String oath = path.optString("oath");
        int percent = CultivationPath.percent(path.getInt("level"));
        int hits = hit.getInt("hits");
        if ("body".equals(path.optString("discipline"))) {
            if ("demon".equals(oath) && hit.optInt("pathForce") >= 3) {
                hit.put("pathForce", 0);
                triggered(hit);
                return percent * 3 / 2;
            }
            return 0;
        }
        if (!"qi".equals(path.optString("discipline"))) return 0;
        if ("demon".equals(oath)) {
            boolean wounded = enemyHp * 2 <= maxHp;
            int seals = hit.optInt("pathSeals") + 1;
            if (hits == 1 && wounded && active(hit, "ember-banner")) seals++;
            boolean burst = seals >= (wounded ? 2 : 3);
            hit.put("pathSeals", burst ? 0 : seals);
            if (burst) triggered(hit);
            return burst ? percent : 0;
        }
        if (hits % 3 != 0) return 0;
        triggered(hit);
        if ("immortal".equals(oath)) hit.put("pathShield", true);
        return percent;
    }

    static boolean spell(JSONObject hit, int percent) {
        return percent > 0 && "qi".equals(path(hit).getString("discipline"));
    }

    private static boolean bodyGuard(JSONObject hit, String oath, int counters) {
        return "immortal".equals(oath) ? counters % 2 == 0 || counters == 1 && active(hit, "mountain-bell")
                : oath.isEmpty() && counters % 3 == 0;
    }

    /** 战甲应和当回合护体或蓄劲拳，法衣应和当回合的术击，不从别人的符印或先前回合借触发。 */
    static boolean robeTriggers(JSONObject hit, String affix) {
        var path = path(hit);
        if (path == null) return false;
        boolean burst = hit.getInt("hits") == hit.optInt("pathLastTurn");
        if ("spellward".equals(affix)) return "qi".equals(path.getString("discipline")) && burst;
        return "body".equals(path.getString("discipline")) && (burst || bodyGuard(hit, path.getString("oath"), hit.getInt("counters")));
    }

    /** 格挡按剩余反击计算，照水镜的额外五个百分点按原始反击计算。 */
    static int protect(JSONObject hit, int raw, int incoming, int hp) {
        var path = path(hit);
        if (path == null) return incoming;
        String oath = path.optString("oath");
        int counters = hit.getInt("counters");
        int percent = CultivationPath.percent(path.getInt("level"));
        int reduction = 0;
        if ("body".equals(path.optString("discipline"))) {
            if (bodyGuard(hit, oath, counters)) {
                triggered(hit);
                reduction = incoming * percent / 100;
            }
        } else if (hit.optBoolean("pathShield")) {
            hit.remove("pathShield");
            reduction = incoming * percent / 200;
            if (!hit.optBoolean("pathUsedShield") && active(hit, "water-mirror")) reduction += raw * 5 / 100;
            hit.put("pathUsedShield", true);
        }
        int after = Math.max(0, incoming - reduction);
        record(hit, "blocked", Math.min(hp, incoming) - Math.min(hp, after));
        return after;
    }

    static void afterCounter(JSONObject hit, int damage) {
        if (damage <= 0) return;
        // 器物的还击词缀与魔体法门均认真实受击，濒死回春后的余血不能用来倒推。
        int count = hit.optInt("realCounters") + 1;
        hit.put("realCounters", count);
        var path = path(hit);
        if (path != null && "body".equals(path.optString("discipline")) && "demon".equals(path.optString("oath"))) {
            int gained = count == 1 && active(hit, "scarlet-fist") ? 2 : 1;
            hit.put("pathForce", Math.min(3, hit.optInt("pathForce") + gained));
        }
        if (count % 3 == 0) hit.put("counterAffixReady", true);
    }

    private static boolean active(JSONObject hit, String item) {
        return item.equals(hit.getJSONObject("loadout").optString("active"));
    }

    private static void triggered(JSONObject hit) {
        int turn = hit.getInt("hits");
        // 仙法同一招的术击和灵盾各自列账。即使尾刀发生溢出，触发照记，伤害仍只计实际余血。
        if (turn == hit.optInt("pathLastTurn")) return;
        var report = hit.optJSONObject("pathReport");
        if (report == null) {
            report = report(hit);
            hit.put("pathReport", report);
        }
        report.put("triggers", report.getInt("triggers") + 1);
        hit.put("pathLastTurn", turn);
    }

    static void record(JSONObject hit, String field, int amount) {
        if (amount <= 0) return;
        var report = hit.getJSONObject("pathReport");
        int turn = hit.getInt("hits");
        report.put(field, report.getInt(field) + amount);
        if ("damage".equals(field)) report.put("lastDamageHit", turn);
        else report.put("lastBlockCounter", hit.getInt("counters"));
    }

    static JSONObject report(JSONObject hit) {
        if (hit == null) return null;
        var report = hit.optJSONObject("pathReport");
        if (report != null) return new JSONObject(report.toString());
        var path = path(hit);
        if (path == null) return null;
        return new JSONObject(path, new String[]{"discipline", "oath", "level"})
                .put("damage", 0).put("blocked", 0).put("triggers", 0);
    }
}
