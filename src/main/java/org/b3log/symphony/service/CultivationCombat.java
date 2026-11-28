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

/** 历练、首领战和试剑台共用的一次出招；同一代魔兽为每个参与者保存装备和战技进度。 */
final class CultivationCombat {
    private CultivationCombat() { }

    static JSONObject bare() {
        return new JSONObject().put("weaponRealm", -1).put("robeRealm", -1).put("relicRealm", -1).put("active", "");
    }

    private static int bonus(int map, int tier, int peak, int loss, int minimum) {
        return tier < 0 ? 0 : Math.max(minimum, peak - Math.max(0, map - tier) * loss);
    }

    static int accessoryBonus(JSONObject gear, int map, int turn, int amount, boolean attack) {
        if (gear == null || amount <= 0 || turn <= 0) return 0;
        int total = 0;
        for (var accessory : CultivationEquipment.Accessory.values()) {
            if (!accessory.triggers(turn)) continue;
            String expected = attack ? accessory.attackId : accessory.guardId;
            if (!expected.equals(gear.optString(accessory.slot))) continue;
            int pct = bonus(map, gear.optInt(accessory.slot + "Realm", -1), accessory.percent, 1, 1);
            if (pct > 0) total += Math.max(1, amount * pct / 100);
        }
        return total;
    }

    static JSONObject turn(JSONObject player, JSONObject hit, int map, boolean elite, boolean pet, boolean feed,
                           int enemyHp, String seal) {
        JSONObject gear = hit.getJSONObject("loadout");
        String active = gear.getString("active");
        int hits = hit.optInt("hits") + 1;
        int charge = hit.optInt("charge");
        if (seal != null && (!"tide-seal".equals(active) || charge != 4
                || !("attack".equals(seal) || "guard".equals(seal)))) {
            throw CultivationWorld.denied("归潮印须蓄满四次，方可选择攻或守");
        }

        int base = (24 + 2 * Math.min(8, player.getInt("realm") - map)) * (map + 1);
        int weaponPct = bonus(map, gear.getInt("weaponRealm"), 10, 2, 2);
        int strength = base * (100 + weaponPct) / 100;
        if (pet) strength = strength * 110 / 100;
        int extra = 0;
        if ("tide-sword".equals(active) && hits % 3 == 0) extra = strength * 15 / 100;
        if ("mist-bell".equals(active) && hits % 4 == 0) extra = strength * 16 / 100;
        if ("attack".equals(seal)) extra = strength / 4;
        if ("tide-seal".equals(active)) charge = seal == null ? Math.min(4, charge + 1) : 0;
        hit.put("hits", hits).put("charge", charge);
        int equippedDamage = Math.min(enemyHp, strength + extra);
        int techniqueDamage = Math.max(0, equippedDamage - strength);
        int markDamage = 0;
        if ("edge".equals(gear.optString("weaponMark")) && hits % 3 == 0) {
            markDamage = Math.min(enemyHp - equippedDamage, Math.max(1, strength * 8 / 100));
            equippedDamage += markDamage;
        }
        int accessoryDamage = Math.min(enemyHp - equippedDamage, accessoryBonus(gear, map, hits, strength, true));
        equippedDamage += accessoryDamage;
        int damage = equippedDamage + CultivationPetTalent.attack(hit, hits, elite, CultivationWorld.maxHp(map, elite),
                enemyHp, strength, equippedDamage);
        int remaining = enemyHp - damage;
        JSONObject outcome = new JSONObject().put("damage", damage).put("remaining", remaining)
                .put("accessoryDamage", accessoryDamage).put("extraDamage", techniqueDamage).put("techniqueDamage", techniqueDamage).put("markDamage", markDamage);
        if (remaining > 0) {
            int counters = hit.optInt("counters") + 1;
            hit.put("counters", counters);
            int raw = Math.max(1, player.getInt("maxHp") * (elite ? 9 : 4) / 100);
            int defense = bonus(map, gear.getInt("robeRealm"), 6, 1, 1) + bonus(map, gear.getInt("relicRealm"), 2, 1, 1);
            int reduced = raw - raw * defense / 100;
            int beforeTechnique = reduced;
            if ("rain-robe".equals(active) && counters % 2 == 0) reduced -= reduced / 10;
            if ("guard".equals(seal)) reduced -= reduced / 4;
            int hpBefore = player.getInt("hp");
            outcome.put("techniqueBlocked", Math.min(hpBefore, beforeTechnique) - Math.min(hpBefore, reduced));
            var counter = CultivationWorld.counterattack(player, hit, reduced, pet, feed, elite, map);
            outcome.put("counterattack", counter.put("gearBlocked", raw - reduced)).put("markBlocked", counter.optInt("markBlocked"))
                    .put("accessoryBlocked", counter.getInt("accessoryBlocked"));
        }
        return outcome;
    }

    static JSONObject spar(JSONObject player, JSONObject loadout, int map, boolean elite, boolean pet, String seal) {
        return spar(player, loadout, map, elite, pet, seal, null, CultivationWorld.maxHp(map, elite));
    }

    static JSONObject spar(JSONObject player, JSONObject loadout, int map, boolean elite, boolean pet, String seal,
                           JSONObject companion, int monsterHp) {
        // 两份战报的主人均从满血开始。自动回春可用本人已有库存，各自消耗的都是快照副本。
        JSONObject fighter = new JSONObject(player.toString());
        fighter.put("hp", fighter.getInt("maxHp"));
        CultivationRules.beginBattle(fighter, "spar:0", Long.MAX_VALUE);
        JSONObject hit = new JSONObject().put("countered", false).put("loadout", loadout);
        if (pet) CultivationPetTalent.begin(hit, companion, false);
        int remaining = monsterHp, damageTaken = 0;
        int markDamage = 0, markBlocked = 0, edgeTriggers = 0, guardTriggers = 0;
        int techniqueDamage = 0, techniqueBlocked = 0;
        int accessoryDamage = 0, accessoryBlocked = 0;
        while (remaining > 0 && fighter.getInt("hp") > 0) {
            String release = hit.optInt("charge") == 4 ? seal : null;
            JSONObject strike = turn(fighter, hit, map, elite, pet, false, remaining, release);
            remaining = strike.getInt("remaining");
            markDamage += strike.getInt("markDamage");
            markBlocked += strike.optInt("markBlocked");
            if (strike.getInt("markDamage") > 0) edgeTriggers++;
            if (strike.optInt("markBlocked") > 0) guardTriggers++;
            accessoryDamage += strike.getInt("accessoryDamage");
            accessoryBlocked += strike.optInt("accessoryBlocked");
            techniqueDamage += strike.getInt("techniqueDamage");
            techniqueBlocked += strike.optInt("techniqueBlocked");
            JSONObject counter = strike.optJSONObject("counterattack");
            if (counter != null) damageTaken += counter.getInt("damage");
        }
        return new JSONObject().put("hits", hit.getInt("hits")).put("counters", hit.optInt("counters"))
                .put("remainingHp", fighter.getInt("hp")).put("monsterRemainingHp", remaining).put("won", remaining == 0)
                .put("totalDamage", monsterHp - remaining).put("damageTaken", damageTaken)
                .put("markDamage", markDamage).put("markBlocked", markBlocked).put("markTriggers", edgeTriggers + guardTriggers)
                .put("accessoryDamage", accessoryDamage).put("accessoryBlocked", accessoryBlocked)
                .put("edgeTriggers", edgeTriggers).put("guardTriggers", guardTriggers)
                .put("techniqueDamage", techniqueDamage).put("techniqueBlocked", techniqueBlocked)
                .put("petReport", CultivationPetTalent.report(hit));
    }
}
