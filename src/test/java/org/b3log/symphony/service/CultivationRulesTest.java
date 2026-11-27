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

import java.util.Random;
import org.json.JSONArray;
import org.json.JSONObject;

/** Deterministic boundary regression suite, runnable without an application or external database. */
public final class CultivationRulesTest {
    private static final long DAY = CultivationRules.DAY, HOUR = CultivationRules.HOUR;
    private static final long T = 1_800_000_000_000L;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void equal(long actual, long expected) {
        if (actual != expected) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    private static void rejected(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException e) { return; }
        throw new AssertionError("unexpected acceptance");
    }

    private static JSONObject personal(int realm, long xp) {
        return CultivationRules.initial(T).put("realm", realm).put("xp", xp);
    }

    private static JSONObject pill(String id, int grade) {
        return new JSONObject().put("pill", id).put("grade", grade);
    }

    private static void give(JSONObject p, String id, int grade, int count) {
        p.getJSONObject("stacks").put(p.getInt("realm") + "/" + id + "/" + grade, count);
    }

    private static JSONObject use(JSONObject p, String id, int grade, long now) {
        return CultivationRules.command(p, "use", pill(id, grade), now);
    }

    private static Random roll(int roll) {
        return new Random(0) {
            @Override public int nextInt(int bound) {
                check(roll < bound, "roll out of bounds");
                return roll;
            }
        };
    }

    private static JSONObject trial(JSONObject p, JSONObject option, long now, int dice) {
        return CultivationRules.command(p, "breakthrough", option, now, roll(dice));
    }

    private static void catalogsAndFurnace() {
        final JSONObject c = CultivationRules.catalog();
        equal(c.getJSONArray("grades").length(), 4);
        equal(c.getJSONArray("pills").length(), 9);
        final JSONArray realms = c.getJSONArray("realms");
        long xp = 0, days = 0;
        int onceDaily = 0;
        double perfect = 0;
        for (int i = 0; i < realms.length(); i++) {
            JSONObject r = realms.getJSONObject(i);
            long threshold = r.getLong("threshold"), daily = r.getLong("daily");
            xp += threshold;
            days += threshold / daily;
            onceDaily += (int)Math.ceil(threshold / (.8 * daily));
            perfect += (threshold - Math.ceilDiv(threshold, r.getInt("stages")) - threshold * .03) / daily;
        }
        equal(xp, 150_660_900_000L);
        equal(days, 840);
        equal(onceDaily + (realms.length() - 1) * 3, 1077);
        equal((long)Math.ceil(perfect), 745);
        int[][] expected = {{80,18,2,0}, {0,82,16,2}, {0,0,85,15}, {0,0,0,100}};
        for (int catalyst = 0; catalyst < 4; catalyst++) {
            JSONObject p = personal(0, 0);
            CultivationRules.award(p, 0, 1000, new int[]{100,100,100,100}, 1000);
            int[] counts = new int[4];
            for (int die = 0; die < 100; die++) {
                JSONObject result = CultivationRules.command(p, "refine", pill("qi", catalyst), T, roll(die));
                counts[result.getInt("grade")]++;
            }
            for (int grade = 0; grade < 4; grade++) equal(counts[grade], expected[catalyst][grade]);
            equal(p.getLong("stones"), 632);
        }
        JSONObject p = personal(0, 0);
        CultivationRules.award(p, 0, 0, new int[]{60,0,0,0}, 0);
        for (int g = 0, n = 16; g < 3; g++, n /= 4) {
            for (int i = 0; i < n; i++) CultivationRules.command(p, "synthesize", new JSONObject().put("grade", g), T);
        }
        equal(CultivationRules.command(p,"refine",pill("qi",3),T).getInt("grade"),3);
        rejected(() -> CultivationRules.command(p, "refine", pill("qi",3),T));
        equal(p.getLong("stones"),28);
    }

    private static void xpAndStages() {
        for (int g = 0; g < 4; g++) {
            JSONObject p = personal(1, 0);
            give(p,"qi",g,1);
            equal(use(p,"qi",g,T).getLong("actual"), (g + 1) * 4000);
            equal(p.getLong("xp"), (g + 1) * 4000);
        }
        JSONObject p = personal(1, 0);
        give(p,"qi",3,5);
        for (int i = 0; i < 3; i++) use(p,"qi",3,T);
        rejected(() -> use(p,"qi",3,T));
        equal(p.getJSONObject("stacks").getInt("1/qi/3"),2);
        p.put("xp",1_000_000);
        give(p,"barrier",3,2);
        long before = p.getLong("xp");
        long delta = use(p,"barrier",3,T).getLong("actual");
        equal(p.getLong("bonusUsed"),48_000);
        equal(p.getLong("xp"),1_066_667);
        equal(delta,1_066_667 - before);
        rejected(() -> use(p,"barrier",3,T));
        equal(p.getJSONObject("stacks").getInt("1/barrier/3"),1);
        JSONObject end = personal(1, 1_599_999);
        give(end,"barrier",0,1);
        rejected(() -> use(end,"barrier",0,T));
        equal(end.getJSONObject("stacks").getInt("1/barrier/0"),1);
        JSONObject stage = personal(3, 16_000_000);
        give(stage,"barrier",0,1);
        check(CultivationRules.view(stage,T).getString("stageName").equals("元婴初期三重"),"from stage");
        use(stage,"barrier",0,T);
        check(CultivationRules.view(stage,T).getString("stageName").equals("元婴中期一重"),"to stage");
    }

    private static JSONObject preview(JSONObject player, String pill, int grade) {
        for (Object row : CultivationRules.view(player, T).getJSONArray("previews")) {
            final JSONObject item = (JSONObject)row;
            if (pill.equals(item.getString("pill")) && grade == item.getInt("grade")) return item;
        }
        throw new AssertionError("missing preview");
    }

    private static void pillPercentages() {
        final String[] shares = {"0.25%", "0.5%", "0.75%", "1%"};
        for (int grade = 0; grade < shares.length; grade++) {
            final JSONObject player = personal(1, 0);
            give(player, "qi", grade, 1);
            final JSONObject hint = preview(player, "qi", grade);
            final String expected = "立即增加修为（占本境门槛 " + shares[grade] + "）";
            check(expected.equals(hint.getString("detail")), "qi quality " + grade);
            final JSONObject result = use(player, "qi", grade, T);
            check(expected.equals(result.getString("message")), "qi receipt");
            result.put("message", "立即增加 " + result.getLong("actual") + " 修为");
            check(expected.equals(CultivationRules.presentReceipt(result).getString("message")), "old qi receipt");
            equal(result.getLong("actual"), (grade + 1) * 4000L);
        }

        final JSONObject capped = personal(1, 1_600_000 - 3_999);
        give(capped, "qi", 0, 1);
        check(use(capped, "qi", 0, T).getString("message").contains("0.24%"), "no rounding up to nominal grade");
        check(preview(capped, "qi", 0).getString("detail").contains(" 0%"), "no room");

        final JSONObject tiny = personal(8, 1).put("bonusUsed", 3_375_000_000L - 1);
        give(tiny, "qi", 3, 1);
        final JSONObject drop = use(tiny, "qi", 3, T);
        check(drop.getString("message").contains("不足 0.01%"), "positive gain remains visible");
        equal(drop.getLong("actual"), 1);

        final JSONObject gathering = personal(1, 0);
        give(gathering, "spirit", 1, 1);
        final JSONObject spirit = use(gathering, "spirit", 1, T);
        final String projected = "修炼速度 +20%，八个有效巡猎小时预计额外修为占本境门槛 0.83%";
        check(projected.equals(spirit.getString("message")), "speed and projected gain have separate denominators");
        equal(spirit.getLong("xpGranted"), 0);
        equal(spirit.getLong("projectedBonusXp"), 13_333);
        spirit.put("message", "修炼速度 +20%，八个巡猎小时按当前状态可额外增加 13333 修为");
        check(projected.equals(CultivationRules.presentReceipt(spirit).getString("message")), "old spirit receipt");

        final JSONObject crossing = personal(3, 16_000_000);
        give(crossing, "barrier", 2, 1);
        final JSONObject result = use(crossing, "barrier", 2, T);
        final String expected = "升至元婴中期一重，额外修为占本境门槛 0.25%";
        check(expected.equals(result.getString("message")), "barrier jump excluded from bonus");
        equal(result.getLong("bonusXpGranted"), 240_000);
        equal(result.getLong("xpGranted"), 8_240_000);
        result.put("message", "升至元婴中期一重，另加 240000 修为");
        check(expected.equals(CultivationRules.presentReceipt(result).getString("message")), "old barrier destination");
        result.put("action", "refine").put("message", "炼成元婴阶·上品破障丹");
        check("炼成元婴阶·上品破障丹".equals(CultivationRules.presentReceipt(result).getString("message")), "unrelated receipt");
    }

    private static void hunt() {
        JSONObject p = personal(1, 0);
        give(p,"spirit",3,1);
        give(p,"treasure",3,1);
        equal(use(p,"spirit",3,T).getLong("actual"),26_666);
        use(p,"treasure",3,T);
        equal(CultivationRules.treasureChance(p),0);
        CultivationRules.settle(p,T + DAY);
        equal(p.optLong("spiritMs"),8*HOUR);
        equal(p.optLong("treasureMs"),4*HOUR);
        CultivationRules.command(p,"hunt",new JSONObject().put("active",true),T+DAY);
        equal(CultivationRules.treasureChance(p),40);
        p.put("lootSeed",17);
        JSONObject split = new JSONObject(p.toString());
        for (int t = 1; t <= 24 * 12; t++) CultivationRules.settle(split,T + DAY + t * 300_000L);
        JSONObject receipt = CultivationRules.settle(p,T+3*DAY);
        equal(receipt.getLong("elapsedMs"), DAY);
        equal(receipt.getLong("naturalXp"),200_000);
        equal(receipt.getLong("bonusXp"),26_666);
        equal(receipt.getLong("encounters"),24);
        equal(p.getLong("xp"),split.getLong("xp"));
        equal(p.getLong("stones"),split.getLong("stones"));
        equal(p.getJSONArray("materials").getJSONObject(1).getLong("main"),
                split.getJSONArray("materials").getJSONObject(1).getLong("main"));
        equal(p.optLong("treasureMs"),0);
        equal(p.optLong("spiritMs"),0);
        CultivationRules.settle(p,T+2*DAY);
        equal(p.getLong("lastAt"),T+3*DAY);
        equal(CultivationRules.settle(p,T+3*DAY).getLong("elapsedMs"),0);

        // High daily rate advances multiple XP per millisecond. Near a full realm, polling frequency must give the same bonus.
        JSONObject near = personal(8,112_500_000_000L - 713_200).put("hunting",true);
        give(near,"spirit",3,1);
        long projected = use(near,"spirit",3,T).getLong("actual");
        JSONObject single = new JSONObject(near.toString());
        for (int ms = 200; ms <= 300_000; ms += 200) CultivationRules.settle(near,T+ms);
        CultivationRules.settle(single,T+300_000);
        equal(near.getLong("xp"),112_500_000_000L);
        equal(single.getLong("bonusUsed"),near.getLong("bonusUsed"));
        equal(projected,single.getLong("bonusUsed"));
    }

    private static void gates() {
        JSONObject first = personal(0,99_900).put("hunting",true);
        give(first,"treasure",1,1);
        give(first,"spirit",3,1);
        use(first,"treasure",1,T);
        use(first,"spirit",3,T);
        CultivationRules.settle(first,T+HOUR);
        first.put("worldFight",new JSONObject().put("target","normal"));
        CultivationRules.beginBattle(first,"0:normal:1",T+2*HOUR);
        give(first,"entry",0,1);
        use(first,"entry",0,T+HOUR);
        check(trial(first,new JSONObject().put("guard","guard").put("grade",3),T+HOUR,99).getBoolean("success"),"guaranteed");
        equal(first.getInt("realm"),1);
        equal(first.getLong("xp"),0);
        equal(first.getLong("bonusUsed"),0);
        equal(first.getLong("treasureMs"),3*HOUR);
        equal(first.getLong("spiritMs"),7*HOUR);
        check(!first.has("battleId") && !first.has("worldFight"),"promotion leaves battle");
        give(first,"qi",1,1);
        rejected(() -> CultivationRules.command(first,"use",pill("qi",1).put("realm",0),T+HOUR));
        equal(first.getJSONObject("stacks").getInt("1/qi/1"),1);
        JSONObject p = personal(8,112_500_000_000L);
        give(p,"entry",3,2);
        give(p,"violet",3,4);
        give(p,"recovery",3,3);
        use(p,"entry",3,T);
        rejected(() -> use(p,"entry",3,T));
        JSONObject option = new JSONObject().put("guard","violet").put("grade",3);
        JSONObject tr = CultivationRules.view(p,T).getJSONObject("trial");
        equal(tr.getJSONArray("options").getJSONObject(7).getInt("chance"),71);
        long at = T;
        for (int i = 0; i < 3; i++) {
            JSONObject attempt = trial(p,option,at,99);
            equal(attempt.getInt("chance"),71+i*10);
            equal(p.getLong("xp"),112_500_000_000L);
            equal(p.getLong("readyAt"),at+12*HOUR);
            long start = at;
            rejected(() -> trial(p,option,start,0));
            use(p,"recovery",3,at);
            rejected(() -> use(p,"recovery",3,start));
            equal(p.getLong("readyAt"),at+3*HOUR);
            at += 3*HOUR;
        }
        JSONObject fourth = trial(p,option,at,99);
        equal(fourth.getInt("chance"),100);
        check(!fourth.getBoolean("consumedGuard"), "protection on guaranteed attempt");
        equal(p.getJSONObject("stacks").getInt("8/violet/3"),1);
        check(p.getBoolean("ascended"), "ascended");
        long finalAt = at;
        rejected(() -> trial(p,option,finalAt,0));
        JSONObject ceiling = personal(1,1_600_000);
        give(ceiling,"entry",3,1);
        use(ceiling,"entry",3,T);
        equal(CultivationRules.view(ceiling,T).getJSONObject("trial").getJSONArray("options")
                .getJSONObject(7).getInt("chance"),95);
    }

    private static void fight() {
        JSONObject p = personal(1,0);
        give(p,"heal",2,3);
        CultivationRules.command(p,"autoheal",new JSONObject().put("grade",2).put("threshold",50),T);
        CultivationRules.beginBattle(p,"1:normal:3",T+HOUR);
        equal(CultivationRules.takeDamage(p,510).getInt("healed"),400);
        equal(CultivationRules.takeDamage(p,510).getInt("healed"),0);
        rejected(() -> use(p,"heal",2,T));
        CultivationRules.endBattle(p);
        rejected(() -> use(p,"heal",2,T));
        CultivationRules.beginBattle(p,"1:elite:2",T+HOUR);
        use(p,"heal",2,T);
        CultivationRules.beginBattle(p,"1:normal:3",T+HOUR);
        rejected(() -> use(p,"heal",2,T));
        CultivationRules.beginBattle(p,"1:normal:4",T+HOUR);
        rejected(() -> use(p,"heal",2,T+HOUR));
        use(p,"heal",2,T);
        equal(CultivationRules.takeDamage(p,100_000).getInt("hp"),0);
    }

    /** Drive the production commands through all nine gates. No promotion is injected by the fixture. */
    private static int dailyAscension(int uptimePercent, int outcome) {
        final JSONObject p = CultivationRules.initial(T);
        CultivationRules.command(p, "hunt", new JSONObject().put("active", true), T);
        int attempts = 0;
        for (int day = 1; day <= 1500; day++) {
            final long evening = T + day * DAY;
            final long activeEnd = evening - DAY + DAY * uptimePercent / 100;
            // The scenario supplies this many effective hunting hours per day. Gate/cooldown decisions occur only at evening.
            CultivationRules.settle(p, activeEnd);
            CultivationRules.command(p, "hunt", new JSONObject().put("active", false), activeEnd);
            CultivationRules.settle(p, evening);
            CultivationRules.command(p, "hunt", new JSONObject().put("active", true), evening);
            JSONObject v = CultivationRules.view(p, evening);
            if (v.getLong("xp") < v.getLong("threshold")) continue;
            if (!v.getJSONObject("trial").getBoolean("opened")) {
                JSONObject made = CultivationRules.command(p, "refine", pill("entry", 0), evening);
                use(p, "entry", made.getInt("grade"), evening);
            }
            trial(p, new JSONObject(), evening, outcome);
            attempts++;
            if (p.getBoolean("ascended")) {
                equal(attempts, outcome == 99 ? 33 : 9);
                return day;
            }
        }
        throw new AssertionError("did not ascend within scenario");
    }

    private static long perfectAscension() {
        final JSONObject p = CultivationRules.initial(T);
        final JSONArray realms = CultivationRules.catalog().getJSONArray("realms");
        CultivationRules.command(p, "hunt", new JSONObject().put("active", true), T);
        long now = T;
        for (int r = 0; r < realms.length(); r++) {
            // Perfect preparation assumes each realm's pills are already available upon entering it.
            give(p,"barrier",0,1);
            give(p,"qi",3,3);
            give(p,"entry",3,1);
            use(p,"barrier",0,now);
            for (int j = 0; j < 3; j++) use(p,"qi",3,now);
            final JSONObject config = realms.getJSONObject(r);
            final long threshold = config.getLong("threshold"), daily = config.getLong("daily");
            while (p.getLong("xp") < threshold) {
                final long remaining = threshold - p.getLong("xp");
                long step = remaining >= daily ? DAY
                        : Math.ceilDiv(remaining * DAY - p.optLong("naturalRemainder"), daily);
                now += step;
                CultivationRules.settle(p, now);
            }
            use(p,"entry",3,now);
            trial(p,new JSONObject(),now,0);
        }
        check(p.getBoolean("ascended"), "perfect ascension");
        return now - T;
    }

    private static void ascensionSchedules() {
        equal(dailyAscension(80,99),1077);
        equal(dailyAscension(80,0),1053);
        equal(dailyAscension(100,99),864);
        equal(dailyAscension(100,0),840);
        long perfect = perfectAscension();
        equal(Math.ceilDiv(perfect, DAY),745);
        System.out.println("Nine gates, production rules: perfect " + ((double)perfect / DAY)
                + " days; 80% active/daily gate check 1053..1077; 100% active/daily gate check 840..864.");
    }

    public static void main(String[] args) {
        catalogsAndFurnace();
        xpAndStages();
        pillPercentages();
        hunt();
        gates();
        fight();
        ascensionSchedules();
        System.out.println("CultivationRulesTest passed: catalog, 400 furnace rolls, progression, hunt, cooldowns, battle medicine.");
    }
}
