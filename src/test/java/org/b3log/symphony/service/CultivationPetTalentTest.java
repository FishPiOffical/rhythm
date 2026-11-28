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

/** 同一套服务端出招分别验证青竹谷精确战报、九图以及旧世代兼容。 */
public final class CultivationPetTalentTest {
    private static JSONObject player(int region) {
        int hp = 1000 * (region + 1);
        var fighter = CultivationRules.initial(0).put("realm", region).put("maxHp", hp).put("hp", hp);
        CultivationRules.beginBattle(fighter, "example:elite", Long.MAX_VALUE);
        return fighter;
    }

    private static JSONObject pet(String species) {
        return new JSONObject().put("id", "pet-1").put("name", "小满").put("species", species);
    }

    private static JSONObject spar(int region, boolean elite, int hp, String species) {
        return CultivationCombat.spar(player(region), CultivationCombat.bare(), region, elite, true, "attack", pet(species), hp);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void eq(JSONObject row, String field, int expected) {
        check(row.getInt(field) == expected, field + " expected " + expected + " in " + row);
    }

    private static JSONObject hit(String species, boolean tide) {
        var hit = new JSONObject().put("loadout", CultivationCombat.bare()).put("countered", false);
        CultivationPetTalent.begin(hit, pet(species), tide);
        return hit;
    }

    private static void scenarios(int region, boolean elite, int hp) {
        for (var specialty : CultivationPetSpecialty.values()) {
            var result = spar(region, elite, hp, specialty.name());
            var report = result.getJSONObject("petReport");
            check(report.getString("species").equals(specialty.name()) && report.getString("name").equals("小满"), "出游快照身份");
            check(!report.getBoolean("usedTide"), "无预蓄的试剑");
            int dealt = result.getInt("totalDamage");
            check(dealt + result.getInt("monsterRemainingHp") == hp, "实际贡献守恒");
            int normalAttack = (24 * (region + 1)) * 110 / 100;
            int hits = result.getInt("hits");
            int extra = report.getInt("opening") + report.getInt("pursuit") + report.getInt("armorBreak") + report.getInt("wave");
            check((hits - 1) * normalAttack + extra < dealt && dealt <= hits * normalAttack + extra, "宠物不增加出招次数");
            if (region != 0) continue;
            if (!elite) eq(result, "hits", 4);
            else if (hp == 120) eq(result, "hits", 5);
            else eq(result, "hits", 12);
            eq(report, "opening", specialty == CultivationPetSpecialty.yubingmiao ? 6 : 0);
            eq(report, "pursuit", 0);
            eq(report, "armorBreak", elite && specialty == CultivationPetSpecialty.momota ? 3 : 0);
            eq(report, "wave", specialty == CultivationPetSpecialty.paixiaoyu && elite ? (hp == 480 ? 15 : 5) : 0);
            eq(report, "blocked", specialty == CultivationPetSpecialty.hexiaotun ? (elite ? (hp == 480 ? 54 : 18) : 6) : 0);
            eq(report, "convertedBeast", 0);
            eq(report, "convertedHerb", 0);
        }
    }

    public static void main(String[] args) {
        // 先青竹谷：竹影狼 100、满血狼王 480、恰在追击线的狼王 120；再跑其余八图。
        for (int region = 0; region < 9; region++) {
            int max = CultivationWorld.maxHp(region, true);
            scenarios(region, false, CultivationWorld.maxHp(region, false));
            scenarios(region, true, max);
            scenarios(region, true, max / 4);
        }
        var p = player(0);
        var cat = hit("yubingmiao", false);
        var opening = CultivationCombat.turn(p, cat, 0, true, true, false, 130, null);
        eq(opening, "damage", 32);
        // 重新挂载、换地图后复用已序列化的贡献，已发动的猫扑不可再发动。
        var restored = new JSONObject(cat.toString());
        var pursuit = CultivationCombat.turn(p, restored, 0, true, true, false, 98, null);
        eq(pursuit, "damage", 29);
        CultivationCombat.turn(p, restored, 0, true, true, false, 69, null);
        eq(CultivationPetTalent.report(restored), "pursuit", 3);
        eq(CultivationPetTalent.report(restored), "opening", 6);

        var fish = hit("paixiaoyu", true);
        fish.getJSONObject("loadout").put("active", "tide-sword");
        fish.put("hits", 2);
        var end = CultivationCombat.turn(p, fish, 0, true, true, false, 31, null);
        eq(end, "damage", 31);
        eq(end, "extraDamage", 3); // 剑气先扣掉 3 点；水势仅可归功剩下 2 点。
        eq(CultivationPetTalent.report(fish), "wave", 2);
        check(CultivationPetTalent.report(fish).getBoolean("usedTide"), "真实预蓄只移相一次");

        var lotus = hit("hexiaotun", false);
        p = player(0).put("food", 2);
        eq(CultivationCombat.turn(p, lotus, 0, false, true, true, 100, null)
                .getJSONObject("counterattack"), "blocked", 10);
        eq(CultivationPetTalent.report(lotus), "blocked", 4);
        p.put("hp", 1);
        var lethal = hit("hexiaotun", false).put("counters", 2);
        CultivationCombat.turn(p, lethal, 0, true, true, false, 200, null);
        eq(CultivationPetTalent.report(lethal), "blocked", 0);
        check(!spar(0, true, 480, "futurePet").has("petReport"), "未知物种使用原有携宠加成");
        eq(spar(0, true, 480, "futurePet"), "totalDamage", 312);

        var otter = hit("momota", false);
        CultivationPetTalent.converted(otter);
        eq(CultivationPetTalent.report(otter), "convertedBeast", 1);
        eq(CultivationPetTalent.report(otter), "convertedHerb", 2);
        p = player(0);
        for (int generation = 1; generation <= 9; generation++) {
            CultivationWorldService.rememberBoss(p, 0, generation, generation, "exhausted", false, otter);
        }
        var paid = new JSONObject(otter.toString());
        var growth = new JSONObject().put("petId", "49").put("experience", 3).put("skillExperience", 1);
        paid.put("homeGrowth", growth).put("practicePet", new JSONObject().put("id", "49"));
        CultivationWorldService.rememberBoss(p, 0, 9, 20, "exhausted", true, paid);
        CultivationWorldService.rememberBoss(p, 0, 9, 8, "exhausted", false, otter);
        var history = p.getJSONArray("bossReports");
        check(history.length() == 8 && history.getJSONObject(0).getInt("generation") == 2
                && history.getJSONObject(7).getBoolean("rewarded"), "力竭与最终战利品同代去重、迟领保留新报告");
        check(!history.getJSONObject(0).has("homeGrowth") && history.getJSONObject(7).getJSONObject("homeGrowth").similar(growth)
                && !history.getJSONObject(7).has("practicePet"), "旧战报保留缺省，已到账的战报只展示实际成长");
        System.out.println("PASS: 青竹谷普通/480/120气血狼王四宠精确战报、九图、预蓄、溢伤、减伤归因与首领历史");
    }
}
