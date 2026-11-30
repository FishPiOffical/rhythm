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

import static org.b3log.symphony.service.CultivationPetSpecialty.*;
import static org.b3log.symphony.service.CultivationWorld.Exploration;

/** 先比较青竹谷的实际攻防，再验证同一公式用于九境以及历史战况。 */
public final class CultivationPetGrowthTest {
    private static JSONObject pet(CultivationPetSpecialty kind, int level, int combat, int field) {
        return new JSONObject().put("id", "2").put("species", kind.name()).put("name", "小竹")
                .put("growth", kind.growth(level, combat, field));
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void equal(int expected, int actual, String reason) {
        check(expected == actual, reason + ": expected " + expected + ", got " + actual);
    }

    private static void combatScenarios(int map) {
        int normal = CultivationWorld.maxHp(map, false), boss = CultivationWorld.maxHp(map, true);
        // 零养成、只升级、只上课、两个首档、两项封顶，全部沿用同一套人物装备。
        int[][] profiles = {{1,0,0},{30,0,2},{1,50,2},{10,10,2},{40,50,4}};
        for (int hp : new int[]{normal, boss, boss / 4}) {
            boolean elite = hp != normal;
            for (var kind : values()) for (var profile : profiles) {
                var companion = pet(kind, profile[0], profile[1], 50);
                var fighter = CultivationRules.initial(0).put("realm", map).put("maxHp", 1000 * (map + 1));
                var spar = CultivationCombat.spar(fighter, CultivationCombat.bare(), map, elite, true, "attack", companion, hp);
                var r = spar.getJSONObject("petReport");
                int attackBonus = r.getInt("growthDamage"), blockBonus = r.getInt("growthBlocked");
                int total = r.getInt("opening") + r.getInt("pursuit") + r.getInt("wave") + r.getInt("armorBreak");
                equal(hp, spar.getInt("totalDamage") + spar.getInt("monsterRemainingHp"), "有效伤害与真实气血");
                equal(profile[2], companion.getJSONObject("growth").getInt("combatBonus"), "养成档位");
                check(attackBonus >= 0 && attackBonus <= total && blockBonus >= 0 && blockBonus <= r.getInt("blocked"), "成长归因计在对应总量内");
                int strength = 24 * (map + 1) * 110 / 100;
                int counter = (elite ? 90 : 40) * (map + 1);
                int bonus = profile[2];
                int otter = elite && kind == momota ? strength * (15 + bonus) / 100 : 0;
                int cat = kind == yubingmiao ? strength * (25 + bonus) / 100 : 0;
                int waves = elite && kind == paixiaoyu ? (hp == boss ? 3 : 1) : 0;
                int fish = waves * (strength * (20 + bonus) / 100);
                int shields = kind == hexiaotun ? (hp == boss ? 3 : 1) : 0;
                int shield = shields * (counter * ((elite ? 20 : 15) + bonus) / 100);
                equal(otter, r.getInt("armorBreak"), "同境首领敲甲");
                equal(cat, r.getInt("opening"), "同境扑击");
                equal(0, r.getInt("pursuit"), "首击同时达到追击门槛");
                equal(fish, r.getInt("wave"), "同境逐浪含溢伤截断");
                equal(shield, r.getInt("blocked"), "同境荷叶");
                int baseAttack = (elite && kind == momota ? strength * 15 / 100 : 0)
                        + (kind == yubingmiao ? strength * 25 / 100 : 0) + waves * (strength * 20 / 100);
                equal(otter + cat + fish - baseAttack, attackBonus, "同境养成额外伤害");
                equal(shield - shields * (counter * (elite ? 20 : 15) / 100), blockBonus, "同境养成多挡");
            }
        }
    }

    private static void encounterOdds() {
        int[][] expected = {{38,42,20},{45,28,27},{52,28,20},{45,35,20}};
        for (var kind : values()) {
            var trained = pet(kind, 1, 0, 50);
            var growth = trained.getJSONObject("growth");
            var base = pet(kind, 1, 0, 0);
            var forecast = growth.getJSONObject("encounterOdds");
            int[] counts = new int[3];
            int shifts = 0;
            for (int roll = 0; roll < 100; roll++) {
                var draw = CultivationPetSpecialty.draw(trained, roll);
                counts[draw.ordinal()]++;
                boolean changed = draw != CultivationPetSpecialty.draw(base, roll);
                if (changed) shifts++;
                check(CultivationExpedition.encounterHelp(new JSONObject(), trained, draw, roll, false)
                        .contains("家园训练") == changed, "只有养成实际改变抽签结果才归功于家园");
            }
            check(java.util.Arrays.equals(counts, expected[kind.ordinal()]), "三项概率总和与转移来源");
            equal(counts[0], forecast.getInt("herbs"), "药脉预告");
            equal(counts[1], forecast.getInt("ore"), "矿脉预告");
            equal(counts[2], forecast.getInt("healer"), "药师预告");
            equal(kind == paixiaoyu ? 0 : 2, shifts, "奇遇额外偏移次数");
            equal(0, kind.growth(9,9,9).getInt("combatBonus"), "低于首档");
            equal(2, kind.growth(29,49,49).getInt("combatBonus"), "低于末档");
            equal(kind == paixiaoyu ? 2 : 1, kind.growth(10,10,10).getInt("fieldBonus"), "奇遇首档");
            equal(4, kind.growth(40,2000,2000).getInt("combatBonus"), "溢出经验封顶");
            check(kind.growth(1,9,0).getString("nextTraining").contains("再得 1 点"), "入门临界显示所需经验");
        }
    }

    private static JSONObject hit(JSONObject pet, boolean tide) {
        var hit = new JSONObject();
        CultivationPetTalent.begin(hit, pet, tide);
        return hit;
    }

    private static void allocation() {
        var trainedFish = pet(paixiaoyu, 30, 50, 50);
        var tide = hit(trainedFish, true);
        equal(7, CultivationPetTalent.attack(tide, 3, true, 480, 480, 26, 26), "预蓄第一浪 28%");
        tide = new JSONObject(tide.toString());
        equal(6, CultivationPetTalent.attack(tide, 7, true, 480, 400, 26, 26), "恢复后第二浪 24%");
        equal(3, CultivationPetTalent.report(tide).getInt("growthDamage"), "两浪养成为 2+1");
        var clipped = hit(trainedFish, true);
        equal(4, CultivationPetTalent.attack(clipped, 3, false, 100, 30, 26, 26), "伤害仅四点余血");
        equal(0, CultivationPetTalent.report(clipped).getInt("growthDamage"), "基础浪已足够收尾");
        var cat = hit(pet(yubingmiao,30,50,0), false);
        equal(7, CultivationPetTalent.attack(cat, 1, true, 480, 130, 26, 26), "满养成猫先手");
        equal(4, CultivationPetTalent.attack(cat, 2, true, 480, 97, 26, 26), "满养成猫追击");
        equal(0, CultivationPetTalent.attack(cat, 3, true, 480, 67, 26, 26), "同一代仅追击一次");
        equal(2, CultivationPetTalent.report(cat).getInt("growthDamage"), "先手与追击各多打 1");
        var lotus = hit(pet(hexiaotun,30,50,0), false).put("counters", 3);
        var fighter = new JSONObject().put("hp", 70);
        equal(69, CultivationPetTalent.protect(fighter, lotus, true, 90), "致命临界经养成保住 1 血");
        equal(1, CultivationPetTalent.report(lotus).getInt("growthBlocked"), "只归因真实保住的 1 血");
        var old = new JSONObject().put("petTalent", new JSONObject().put("species", hexiaotun.name()).put("name","小竹").put("blocked", 54));
        check(!CultivationPetTalent.report(old).has("growthBlocked"), "历史场次保留养成贡献未知");
    }

    private static void ordinaryExpedition() throws Exception {
        var p = CultivationExpeditionTest.player(0, true).put("realm", 0).put("tidePetId", "2")
                .put("worldNextExplore", CultivationExpeditionTest.START + CultivationRules.HOUR).put("tripRemainingMs", 1);
        p.getJSONObject("expedition").put("companion", pet(paixiaoyu, 30, 50, 50));
        var ledger = new CultivationExpeditionTest.Ledger(p);
        CultivationExpeditionTest.advance(p, ledger, CultivationExpeditionTest.START + 1);
        var recent = CultivationExpedition.view(p).getJSONArray("recent");
        var report = recent.getJSONObject(0).getJSONObject("petReport");
        equal(7, report.getInt("wave"), "后台普通狼带预蓄的第三击");
        equal(2, report.getInt("growthDamage"), "普通战报归因");
        equal(1, ledger.receipts.length(), "照常领取一场奖励");
        check(!p.has("tidePetId"), "真实出战消耗一次水势");
        CultivationExpeditionTest.advance(p, ledger, CultivationExpeditionTest.START + 1);
        equal(1, ledger.receipts.length(), "重复结算同一时刻保留原奖励与战报");
    }

    public static void main(String[] args) throws Exception {
        for (int map = 0; map < 9; map++) combatScenarios(map);
        encounterOdds();
        allocation();
        ordinaryExpedition();
        System.out.println("PASS 家园等级和两门课分档，青竹谷与九图540组对照，400种奇遇抽签，预蓄首浪、实际攻防归因与离线入账");
    }
}
