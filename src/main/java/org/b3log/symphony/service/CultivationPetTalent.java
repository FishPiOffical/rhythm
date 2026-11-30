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

/** 一场战斗只认首次出手时的灵宠；只记录实际扣除或保留下来的气血。 */
final class CultivationPetTalent {
    private static final String[] IDENTITY = {"species", "name"};
    private static final String[] AMOUNTS = {"opening", "pursuit", "armorBreak", "wave", "blocked", "convertedBeast", "convertedHerb"};

    private CultivationPetTalent() { }

    static void begin(JSONObject hit, JSONObject companion, boolean storedTide) {
        if (CultivationPetSpecialty.of(companion) == null) return;
        var talent = new JSONObject(companion, IDENTITY);
        var growth = companion.optJSONObject("growth");
        if (growth != null) {
            talent.put("combatBonus", growth.getInt("combatBonus")).put("fieldBonus", growth.getInt("fieldBonus"));
        }
        if (storedTide && "paixiaoyu".equals(talent.getString("species"))) talent.put("usedTide", true);
        hit.put("petTalent", talent);
    }

    /** 额外一击仍属于主人同一次出招；先结算普通伤害和武器，再归因给灵宠。 */
    static int attack(JSONObject hit, int hits, boolean elite, int maxEnemyHp, int enemyHp, int ordinary, int dealt) {
        var talent = hit.optJSONObject("petTalent");
        if (talent == null) return 0;
        String source;
        int percent;
        switch (talent.getString("species")) {
            case "momota" -> {
                if (!elite || hits != 4) return 0;
                source = "armorBreak";
                percent = 15;
            }
            case "yubingmiao" -> {
                boolean pursuit = elite && enemyHp * 4L <= maxEnemyHp && !talent.optBoolean("pursued");
                if (pursuit) talent.put("pursued", true);
                if (hits == 1) { source = "opening"; percent = 25; }
                else if (pursuit) { source = "pursuit"; percent = 15; }
                else return 0;
            }
            case "paixiaoyu" -> {
                if ((hits + (talent.optBoolean("usedTide") ? 1 : 0)) % 4 != 0) return 0;
                source = "wave";
                percent = 20;
            }
            default -> { return 0; }
        }
        int bonus = talent.optInt("combatBonus");
        if ("wave".equals(source) && hits == 3 && talent.optBoolean("usedTide")) bonus += talent.optInt("fieldBonus");
        int available = enemyHp - dealt;
        int baseExtra = Math.min(available, ordinary * percent / 100);
        int extra = Math.min(available, ordinary * (percent + bonus) / 100);
        add(talent, source, extra);
        add(talent, "growthDamage", extra - baseExtra);
        return extra;
    }

    /** 兽粮与装备之后减伤。若过量伤害仍致力竭，战报只计算实际保住的血。 */
    static int protect(JSONObject player, JSONObject hit, boolean elite, int incoming) {
        var talent = hit.optJSONObject("petTalent");
        if (talent == null || !"hexiaotun".equals(talent.getString("species"))) return incoming;
        int count = hit.optInt("counters");
        if (elite ? count <= 0 || count % 3 != 0 || count > 9 : count != 1) return incoming;
        int percent = elite ? 20 : 15;
        int baseReduced = incoming - incoming * percent / 100;
        int reduced = incoming - incoming * (percent + talent.optInt("combatBonus")) / 100;
        int hp = player.getInt("hp");
        int saved = Math.min(hp, incoming) - Math.min(hp, reduced);
        add(talent, "blocked", saved);
        add(talent, "growthBlocked", Math.min(hp, baseReduced) - Math.min(hp, reduced));
        return reduced;
    }

    private static void add(JSONObject talent, String field, int amount) {
        if (amount > 0) talent.put(field, talent.optInt(field) + amount);
    }

    static void converted(JSONObject hit) {
        hit.getJSONObject("petTalent").put("convertedBeast", 1).put("convertedHerb", 2);
    }

    static JSONObject report(JSONObject hit) {
        JSONObject talent = hit == null ? null : hit.optJSONObject("petTalent");
        if (talent == null) return null;
        var report = new JSONObject(talent, IDENTITY).put("usedTide", talent.optBoolean("usedTide"));
        for (String field : AMOUNTS) report.put(field, talent.optInt(field));
        if (talent.has("combatBonus")) {
            report.put("growthDamage", talent.optInt("growthDamage")).put("growthBlocked", talent.optInt("growthBlocked"));
        }
        return report;
    }
}
