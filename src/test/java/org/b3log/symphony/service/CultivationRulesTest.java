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
        equal(c.getJSONArray("grades").length(), 5);
        equal(c.getJSONArray("odds").length(), 4);
        equal(c.getJSONArray("catalysts").length(), 4);
        equal(c.getJSONArray("pills").length(), 12);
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
            CultivationRules.award(p, 0, 600, 200, new int[]{100,100,100,100}, 20_000, 0);
            int[] counts = new int[4];
            for (int die = 0; die < 100; die++) {
                JSONObject result = CultivationRules.command(p, "refine", pill("qi", catalyst), T, roll(die));
                counts[result.getInt("grade")]++;
            }
            for (int grade = 0; grade < 4; grade++) equal(counts[grade], expected[catalyst][grade]);
            equal(p.getLong("stones"), 600);
        }
        JSONObject p = personal(0, 0);
        CultivationRules.award(p, 0, 0, 0, new int[]{60,0,0,0}, 0, 0);
        for (int g = 0, n = 16; g < 3; g++, n /= 4) {
            for (int i = 0; i < n; i++) CultivationRules.command(p, "synthesize", new JSONObject().put("grade", g), T);
        }
        equal(CultivationRules.command(p,"refine",pill("qi",3),T).getInt("grade"),3);
        rejected(() -> CultivationRules.command(p, "refine", pill("qi",3),T));
        equal(p.getLong("stones"),400);
    }

    private static JSONObject mat(JSONObject p, int realm) { return p.getJSONArray("materials").getJSONObject(realm); }

    private static void migrationAndRubbings() {
        final JSONObject old = personal(1, 123_456).put("stones", 109);
        old.remove("food");
        old.remove("rubbings");
        for (Object row : old.getJSONArray("materials")) {
            final JSONObject m = (JSONObject)row;
            m.remove("herb");
            m.remove("beast");
            m.remove("legacyMain");
            m.put("main", m.getInt("realm") == 1 ? 9 : 0);
        }
        give(old, "entry", 2, 3);
        mat(old, 1).getJSONArray("catalysts").put(0, 7);
        CultivationRules.migrateEconomy(old);
        equal(mat(old, 0).getInt("herb"), 0);  // No second starter grant on old accounts.
        equal(mat(old, 1).getInt("legacyMain"), 9);
        equal(old.getLong("stones"), 109);
        equal(old.getLong("xp"), 123_456);
        equal(old.getJSONObject("stacks").getInt("1/entry/2"), 3);
        equal(mat(old, 1).getJSONArray("catalysts").getLong(0), 7);
        equal(old.getLong("food"), 0);
        CultivationRules.awardLegacy(old, 1, 1, new int[]{0,1,0,0}, 1);
        CultivationRules.award(old, 1, 5, 0, new int[4], 1000, 1);
        CultivationRules.migrateEconomy(old);
        equal(mat(old, 1).getLong("legacyMain"), 10);
        final JSONObject cost = CultivationRules.command(old,"refine",pill("qi",1),T,roll(0)).getJSONObject("cost");
        equal(cost.getInt("herb"), 5);
        equal(cost.getInt("beast"), 0);
        equal(cost.getInt("legacyMain"), 3);
        equal(cost.getInt("stones"), 400);
        equal(mat(old, 1).getLong("legacyMain"), 7);
        equal(old.getLong("stones"), 710);
        final JSONObject saved = new JSONObject(old.toString());
        rejected(() -> CultivationRules.command(old, "refine", pill("qi", 0), T));
        rejected(() -> CultivationRules.spend(old, 1, 1, 0, 711));
        check(saved.similar(new JSONObject(old.toString())), "short ingredients or stones must not partially debit balances");

        final JSONObject p = personal(1, 1000);
        final JSONObject plain = new JSONObject().put("realm",0).put("ink","plain");
        final JSONObject color = new JSONObject().put("realm",0).put("ink","color");
        CultivationRules.award(p, 0, 144, 72, new int[]{36,0,0,0}, 5400, 0);
        equal(CultivationRules.command(p,"rubbing",plain,T).getInt("realm"), 0);
        equal(CultivationRules.command(p,"rubbing",plain,T).getJSONObject("cost").getLong("stones"),1200);
        final JSONObject expense = CultivationRules.command(p,"rubbing",color,T).getJSONObject("cost");
        equal(expense.getLong("stones"), 3000);
        equal(expense.getInt("herb"), 48);
        equal(expense.getInt("beast"), 24);
        equal(expense.getInt("catalystsUsed"), 12);
        final JSONObject stamps = CultivationRules.view(p,T).getJSONArray("rubbings").getJSONObject(0);
        equal(stamps.getInt("plain"), 2);
        equal(stamps.getInt("color"), 1);
        equal(p.getLong("xp"), 1000);
        equal(p.getLong("stones"), 600);
        final JSONObject after = new JSONObject(p.toString());
        rejected(() -> CultivationRules.command(p, "rubbing", plain, T));
        rejected(() -> CultivationRules.command(p, "rubbing", new JSONObject().put("realm",2).put("ink","plain"), T));
        rejected(() -> CultivationRules.command(p, "rubbing", new JSONObject().put("realm",0).put("ink","invalid"), T));
        check(after.similar(new JSONObject(p.toString())), "rubbing refusal preserves currency, inventory and collections");
    }

    private static void breakAndFeedClock() {
        final JSONObject p = personal(0, 100_000).put("hunting", true).put("entryGrade", 0);
        long at = T + 7 * HOUR + HOUR / 2;
        CultivationRules.settle(p, at);
        equal(p.getLong("food"), 0);
        trial(p, new JSONObject(), at, 0);
        CultivationRules.command(p, "hunt", new JSONObject().put("active", false), at);
        at += 5 * DAY;
        CultivationRules.settle(p, at);
        equal(p.getLong("food"), 0);
        CultivationRules.command(p, "hunt", new JSONObject().put("active", true), at);
        final JSONObject drops = CultivationRules.settle(p, at + HOUR / 2).getJSONObject("rewards");
        equal(drops.getInt("food"), 1);
        equal(drops.getInt("stones"), 200);
        equal(p.getLong("food"), 1);
        equal(p.getInt("foodProgressHours"), 0);
    }

    /** From empty on-tier stock with only guaranteed hourly loot. No rare catalyst or high pill roll is assumed. */
    private static void budget(int realm, String[] recipes, int grade, int expectedHours) {
        final JSONObject p = personal(realm, 0).put("stones", 0);
        final int total = recipes.length;
        final int[] cats = new int[]{expectedHours,0,0,0};
        CultivationRules.award(p, realm, expectedHours * 4, expectedHours * 2, cats,
                (long)expectedHours * CultivationRules.stoneRate(realm), 0);
        final int equivalents = 1 << (2 * grade);
        for (int g = 0, count = total * equivalents / 4; g < grade; g++, count /= 4) {
            for (int i = 0; i < count; i++) CultivationRules.command(p,"synthesize",new JSONObject().put("grade",g),T);
        }
        long fees = 0, herb = 0, beast = 0;
        for (String recipe : recipes) {
            final JSONObject receipt = CultivationRules.command(p,"refine",pill(recipe,grade),T,roll(0));
            equal(receipt.getInt("grade"), grade);
            final JSONObject cost = receipt.getJSONObject("cost");
            fees += cost.getLong("stones");
            herb += cost.getInt("herb");
            beast += cost.getInt("beast");
        }
        equal(expectedHours, Math.max(Math.max(Math.ceilDiv(herb,4), Math.ceilDiv(beast,2)),
                Math.max(total * equivalents, fees / CultivationRules.stoneRate(realm))));
    }

    private static void guaranteedBudgets() {
        final int[] rates = {100,200,400,700,1200,2000,3200,4800,7200};
        final String[] common = {"entry","guard","guard","guard","recovery","recovery","recovery"};
        final String[] violet = {"entry","violet","violet","violet","recovery","recovery","recovery"};
        for (int r = 1; r < 9; r++) {
            equal(CultivationRules.stoneRate(r),rates[r]);
            budget(r,common,0,41);
            budget(r,violet,0,62);
            budget(r,violet,3,448);
        }
        budget(8,new String[]{"entry","violet"},3,128);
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

        final JSONObject legacy = new JSONObject().put("action", "use").put("realm", 1).put("pill", "spirit")
                .put("percent", 20).put("projectedBonusXp", 13_333).put("message", "旧聚灵回执");
        String message = CultivationRules.presentReceipt(legacy).getString("message");
        check(message.contains("+20%") && message.contains("0.83%"), "旧回执保留原速率与预计收益");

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

    private static void spiritGrades() {
        JSONArray realms = CultivationRules.catalog().getJSONArray("realms");
        for (int realm = 2; realm < realms.length(); realm++) {
            long threshold = realms.getJSONObject(realm).getLong("threshold");
            for (int grade = 0; grade < 5; grade++) {
                JSONObject player = personal(realm, 0).put("hunting", true);
                give(player, "qi", grade, 1);
                long instant = use(player, "qi", grade, T).getLong("actual");
                equal(instant, threshold * (grade == 4 ? 200 : (grade + 1) * 25) / 10_000);

                player = personal(realm, 0).put("hunting", true);
                give(player, "spirit", grade, 2);
                long total = threshold * (grade + 1) * 60 / 10_000;
                equal(preview(player, "spirit", grade).getLong("actual"), total);
                JSONObject use = use(player, "spirit", grade, T);
                check(Math.abs(use.getDouble("realmPercent") - 0.6 * (grade + 1)) < 1e-9, "新药按本境百分比");
                equal(use.getLong("projectedBonusXp"), total);
                equal(use.getLong("xpGranted"), 0);
                check(!preview(player, "spirit", grade).getBoolean("usable"), "生效中的聚灵丹不能叠加");
                JSONObject buffs = CultivationRules.view(player, T).getJSONObject("buffs");
                check(buffs.getDouble("spiritRealmPercent") == use.getDouble("realmPercent"), "目录外的生效状态须匹配实际服药记录");
                equal(buffs.getInt("spiritPct"), 0);
                long duration = (grade == 4 ? 6 : 8) * HOUR;
                equal(use.getLong("durationMs"), duration);
                equal(buffs.getLong("spiritDurationMs"), duration);
                JSONObject offline = new JSONObject(player.toString());
                equal(CultivationRules.settle(offline, T + duration).getLong("bonusXp"), total);
                if (grade == 4) equal(total * 2, instant * 3);
                else equal(total * 5, instant * 12);

                long half = T + duration / 2, resume = half + DAY;
                CultivationRules.settle(player, T + 1);
                CultivationRules.settle(player, half);
                equal(player.getLong("bonusUsed"), total / 2);
                CultivationRules.command(player, "hunt", new JSONObject().put("active", false), half);
                CultivationRules.settle(player, resume);
                equal(player.getLong("bonusUsed"), total / 2);
                equal(player.getLong("spiritMs"), duration / 2);
                player = new JSONObject(player.toString());
                CultivationRules.command(player, "hunt", new JSONObject().put("active", true), resume);
                CultivationRules.settle(player, resume + duration / 2 - 1);
                CultivationRules.settle(player, resume + duration / 2);
                equal(player.getLong("xp"), offline.getLong("xp"));
                equal(player.getLong("bonusUsed"), total);
                equal(player.getLong("spiritMs"), 0);
                equal(CultivationRules.settle(player, resume + duration / 2).getLong("bonusXp"), 0);
            }
        }
    }

    private static void sharedSpiritAllowance() {
        JSONObject p = personal(3, 0).put("hunting", true);
        for (String id : new String[]{"qi", "barrier", "spirit"}) give(p, id, 3, 2);
        use(p, "spirit", 3, T);
        CultivationRules.settle(p, T + 2 * HOUR);
        equal(p.getLong("bonusUsed"), 576_000);
        use(p, "qi", 3, T + 2 * HOUR);
        equal(use(p, "barrier", 3, T + 2 * HOUR).getLong("bonusXpGranted"), 480_000);
        equal(CultivationRules.settle(p, T + DAY).getLong("bonusXp"), 864_000);
        equal(p.getLong("bonusUsed"), 2_880_000);
        rejected(() -> use(p, "spirit", 3, T + DAY));
        rejected(() -> use(p, "qi", 3, T + DAY));
        equal(p.getJSONObject("stacks").getInt("3/spirit/3"), 1);
        equal(p.getJSONObject("stacks").getInt("3/qi/3"), 1);

        JSONObject limited = personal(8, 0).put("hunting", true).put("bonusUsed", 3_375_000_000L - 120);
        give(limited, "spirit", 3, 1);
        JSONObject offer = preview(limited, "spirit", 3);
        check(offer.getBoolean("usable") && offer.getString("detail").contains("不足 0.01%"), "剩余额度不足时展示真实收益");
        equal(offer.getLong("actual"), 120);
        equal(use(limited, "spirit", 3, T).getLong("projectedBonusXp"), 120);
        equal(CultivationRules.settle(limited, T + 8 * HOUR).getLong("bonusXp"), 120);
    }

    private static void legacySpiritDose() {
        JSONObject old = personal(1, 0).put("hunting", true).put("spiritPct", 20).put("spiritMs", 4 * HOUR)
                .put("bonusRemainder", 80 * DAY);
        JSONObject buffs = CultivationRules.view(old, T).getJSONObject("buffs");
        equal(buffs.getInt("spiritPct"), 20);
        equal(buffs.getInt("spiritRealmPercent"), 0);
        equal(CultivationRules.settle(old, T + 4 * HOUR).getLong("bonusXp"), 6_667);
        give(old, "spirit", 0, 1);
        use(old, "spirit", 0, T + 4 * HOUR);
        CultivationRules.settle(old, T + 4 * HOUR + 1);
        equal(old.getLong("bonusUsed"), 6_667);
        equal(CultivationRules.settle(old, T + 12 * HOUR).getLong("bonusXp"), 9_600);

        old = personal(0, 100_000).put("hunting", true).put("entryGrade", 0).put("spiritPct", 20).put("spiritMs", 2 * HOUR);
        trial(old, new JSONObject(), T, 0);
        equal(old.getLong("spiritMs"), 2 * HOUR);
        equal(CultivationRules.settle(old, T + 2 * HOUR).getLong("bonusXp"), 3_333);
    }

    private static void hunt() {
        JSONObject p = personal(1, 0);
        give(p,"spirit",3,1);
        give(p,"treasure",3,1);
        equal(use(p,"spirit",3,T).getLong("actual"),38_400);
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
        equal(receipt.getLong("bonusXp"),38_400);
        equal(receipt.getLong("encounters"),24);
        equal(receipt.getInt("herbVeins"),3);
        equal(receipt.getInt("extraDraws"),1);
        equal(p.getLong("xp"),split.getLong("xp"));
        equal(p.getLong("stones"),split.getLong("stones"));
        check(new JSONArray(p.getJSONArray("materials").toString()).similar(new JSONArray(split.getJSONArray("materials").toString())), "split settlement preserves each ingredient");
        final JSONObject rewards = receipt.getJSONObject("rewards");
        equal(rewards.getLong("stones"), 4800);
        equal(rewards.getInt("herb"), 96 + receipt.getInt("herbVeins") * 2L);
        equal(rewards.getInt("beast"), 48 + receipt.getInt("extraDraws") * 3L);
        equal(rewards.getJSONArray("catalysts").getInt(0), 24 + receipt.getInt("herbVeins"));
        equal(p.getLong("food"), 3);
        equal(split.getLong("food"), 3);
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

    private static void entryPillChance() {
        for (int grade = 0; grade < 5; grade++) {
            JSONObject p = personal(0, 100_000);
            give(p, "entry", grade, 2);
            JSONObject before = preview(p, "entry", grade);
            equal(before.getInt("actual"), 0);
            check(before.getBoolean("usable") && before.getString("detail").contains("下品即可"), "any grade opens foundation");
            JSONObject receipt = use(p, "entry", grade, T);
            equal(receipt.getInt("actual"), 0);
            check(receipt.getString("message").equals(before.getString("detail")), "actual effect matches preview");
            equal(p.getJSONObject("stacks").getInt("0/entry/" + grade), 1);
            equal(p.getInt("entryGrade"), grade);
            JSONObject gate = CultivationRules.view(p, T).getJSONObject("trial");
            check(gate.getBoolean("opened"), "foundation requires one entry pill");
            equal(gate.getInt("entryBonus"), 0);
            equal(gate.getInt("chance"), 100);
            equal(trial(p, new JSONObject(), T, 99).getInt("entryBonus"), 0);
            receipt.put("actual", grade * 2).put("message", "消耗筑基丹开启突破，本关 +" + grade * 2 + " 个百分点");
            CultivationRules.presentReceipt(receipt);
            equal(receipt.getInt("actual"), 0);
            check(receipt.getString("message").equals(before.getString("detail")), "legacy foundation receipt");
        }
        // From 80%, a locked six-point medicine contributes six initially, five at the cap, and zero at guarantee.
        JSONObject p = personal(2, 13_200_000);
        give(p, "entry", 3, 1);
        equal(preview(p, "entry", 3).getInt("actual"), 6);
        equal(use(p, "entry", 3, T).getInt("actual"), 6);
        long at = T;
        int[] gains = {6, 5, 0, 0};
        int[] chances = {86, 95, 95, 100};
        for (int i = 0; i < chances.length; i++) {
            JSONObject gate = CultivationRules.view(p, at).getJSONObject("trial");
            equal(gate.getInt("entryBonus"), gains[i]);
            equal(gate.getInt("chance"), chances[i]);
            equal(p.getInt("entryGrade"), 3);
            JSONObject attempt = trial(p, new JSONObject(), at, 99);
            equal(attempt.getInt("chance"), chances[i]);
            equal(attempt.getInt("entryBonus"), gains[i]);
            if (!attempt.getBoolean("success")) {
                String expected = chances[i + 1] == 100 ? "第四次渡劫必成（100%）"
                        : "不用护劫丹的成功率为 " + chances[i + 1] + "%";
                check(attempt.getString("message").contains(expected), "失败后显示下一次实际成功率");
                JSONObject old = new JSONObject(attempt.toString())
                        .put("message", "渡劫未过，修为已保留，下次成功率增加 10 个百分点");
                check(CultivationRules.presentReceipt(old).getString("message").equals(attempt.getString("message")),
                        "旧记录在封顶及保底时显示同一实际成功率");
            }
            attempt.put("entryBonus", 6);
            equal(CultivationRules.presentReceipt(attempt).getInt("entryBonus"), gains[i]);
            at = p.optLong("readyAt");
        }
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
        equal(first.optLong("spiritMs"),0);
        equal(CultivationRules.settle(first,T+HOUR+1).getLong("bonusXp"),0);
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
        equal(guardOption(tr, "violet", 3).getInt("chance"),71);
        long at = T;
        for (int i = 0; i < 3; i++) {
            JSONObject attempt = trial(p,option,at,99);
            equal(attempt.getInt("chance"),71+i*10);
            String expected = i == 2 ? "第四次渡劫必成（100%）" : "不用护劫丹的成功率为 " + (51 + i * 10) + "%";
            check(attempt.getString("message").contains(expected), "下一次的成功率保留引境丹加成，排除已用的护劫丹");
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
        equal(guardOption(CultivationRules.view(ceiling,T).getJSONObject("trial"), "violet", 3).getInt("chance"),95);
    }

    private static void guardAtChanceCap() {
        JSONObject p = personal(1, 1_600_000).put("entryGrade", 0);
        give(p, "guard", 3, 2);
        give(p, "violet", 3, 1);
        JSONObject choice = new JSONObject().put("guard", "guard").put("grade", 3);
        JSONObject gate = CultivationRules.view(p, T).getJSONObject("trial");
        equal(gate.getInt("chance"), 85);
        JSONObject option = guardOption(gate, "guard", 3);
        equal(option.getInt("chance"), 95);
        check(option.getBoolean("consumes"), "尚有十点增益时应扣丹");
        JSONObject failure = trial(p, choice, T, 99);
        equal(failure.getInt("chance"), 95);
        check(failure.getBoolean("consumedGuard"), "部分生效的丹药仍扣一枚");
        equal(p.getJSONObject("stacks").getInt("1/guard/3"), 1);

        long readyAt = p.getLong("readyAt");
        gate = CultivationRules.view(p, readyAt).getJSONObject("trial");
        equal(gate.getInt("chance"), 95);
        check(!gate.getBoolean("guaranteed"), "95% 仍有失败的可能");
        for (Object row : gate.getJSONArray("options")) {
            option = (JSONObject) row;
            equal(option.getInt("chance"), 95);
            check(!option.getBoolean("consumes"), "两种护劫丹的全部品质均应保留");
        }
        for (String guard : new String[]{"guard", "violet"}) {
            JSONObject attempt = trial(p, choice.put("guard", guard), readyAt, guard.equals("guard") ? 99 : 0);
            equal(attempt.getInt("chance"), 95);
            equal(attempt.getInt("guardBonus"), 0);
            check(!attempt.getBoolean("consumedGuard"), "在上限渡劫成功或失败均保留护劫丹");
            equal(p.getJSONObject("stacks").getInt("1/" + guard + "/3"), 1);
            readyAt = p.optLong("readyAt");
        }
        JSONObject old = new JSONObject().put("action", "breakthrough").put("realm", 1).put("chance", 95)
                .put("entryBonus", 0).put("failBonus", 10).put("guardBonus", 20).put("consumedGuard", true);
        check(CultivationRules.presentReceipt(old).getBoolean("consumedGuard"), "旧渡劫回执保留原扣药结果");
    }

    private static JSONObject guardOption(JSONObject trial, String pill, int grade) {
        for (Object row : trial.getJSONArray("options")) {
            JSONObject option = (JSONObject) row;
            if (pill.equals(option.getString("guard")) && option.getInt("grade") == grade) return option;
        }
        throw new AssertionError("缺少护劫丹选项");
    }

    private static void bottleAndDivineDoses() {
        var player = personal(2, 0).put("stones", 1000);
        var stocks = player.getJSONObject("stacks").put("0/qi/2", 1).put("2/spirit/3", 2);
        var oldTier = pill("qi", 2).put("realm", 0);
        var currentTier = pill("spirit", 3).put("realm", 2);
        var original = new JSONObject(player.toString());
        equal(CultivationBottle.view(player, T).getInt("charges"), 0);
        rejected(() -> CultivationRules.command(player, "artifact-convert", oldTier, T));
        check(original.similar(new JSONObject(player.toString())), "尚无丹瓶时保留所有物资");
        CultivationArtifacts.draw(player, CultivationArtifacts.Artifact.bottle, T, () -> 0);
        equal(CultivationBottle.view(player, T).getInt("charges"), 3);
        var receipt = CultivationRules.command(player, "artifact-convert", oldTier, T);
        equal(receipt.getInt("grade"), 4);
        equal(receipt.getInt("realm"), 0);
        equal(receipt.getInt("chargesUsed"), 2);
        equal(receipt.getJSONObject("cost").getLong("stones"), 200);
        equal(player.getLong("stones"), 800);
        check(!stocks.has("0/qi/2") && stocks.getInt("0/qi/4") == 1 && !stocks.has("2/qi/4"), "低境丹仅在原境原栈点化");
        equal(CultivationBottle.view(player, T + HOUR).getInt("charges"), 1);
        equal(CultivationBottle.view(player, T + HOUR).getLong("nextChargeAt"), T + DAY);
        CultivationRules.command(player, "artifact-convert", currentTier, T + HOUR);
        equal(player.getLong("stones"), 0);
        equal(stocks.getInt("2/spirit/4"), 1);
        equal(stocks.getInt("2/spirit/3"), 1);
        var depleted = new JSONObject(player.toString());
        rejected(() -> CultivationRules.command(player, "artifact-convert", currentTier, T + HOUR));
        equal(CultivationBottle.view(player, T + DAY - 1).getInt("charges"), 0);
        equal(CultivationBottle.view(player, T + DAY).getInt("charges"), 1);
        equal(CultivationBottle.view(player, T + DAY).getLong("nextChargeAt"), T + 2 * DAY);
        rejected(() -> CultivationRules.command(player, "artifact-convert", currentTier, T + DAY));
        equal(CultivationBottle.view(player, T + 10 * DAY).getInt("charges"), 3);
        equal(CultivationBottle.view(player, T + 10 * DAY).getLong("nextChargeAt"), 0);
        rejected(() -> CultivationRules.command(player, "refine", pill("qi", 4), T));
        rejected(() -> CultivationRules.command(player, "synthesize", new JSONObject().put("grade", 3), T));
        rejected(() -> CultivationRules.command(player, "artifact-convert", pill("qi", 4).put("realm", 0), T));
        check(depleted.similar(new JSONObject(player.toString())), "瓶息、灵石、可点化品质不足或离线重读不改变资产");
        player.put("hunting", true).put("bonusUsed", 316_800);
        equal(use(player, "spirit", 4, T).getLong("projectedBonusXp"), 79_200);
        equal(CultivationRules.settle(player, T + 6 * HOUR).getLong("bonusXp"), 79_200);
        var ascension = personal(8, 112_500_000_000L);
        give(ascension, "entry", 4, 1);
        give(ascension, "violet", 4, 1);
        use(ascension, "entry", 4, T);
        equal(guardOption(CultivationRules.view(ascension,T).getJSONObject("trial"), "violet", 4).getInt("chance"), 85);
        equal(trial(ascension, new JSONObject().put("guard", "violet").put("grade", 4), T, 84).getInt("chance"), 85);
        give(player, "heal", 4, 1);
        CultivationRules.command(player, "autoheal", new JSONObject().put("threshold", 50).put("grade", 4), T);
        CultivationRules.beginBattle(player, "2:elite:1", T + HOUR);
        equal(CultivationRules.takeDamage(player, 850).getInt("healed"), 750);
        equal(CultivationRules.takeDamage(player, 500).getInt("healed"), 0);
        var sparPlayer = personal(0, 0);
        give(sparPlayer, "heal", 4, 1);
        var without = CultivationCombat.spar(sparPlayer, CultivationCombat.bare(), 0, true, false, null);
        CultivationRules.command(sparPlayer, "autoheal", new JSONObject().put("threshold", 40).put("grade", 4), T);
        var with = CultivationCombat.spar(sparPlayer, CultivationCombat.bare(), 0, true, false, null);
        check(with.getInt("remainingHp") > without.getInt("remainingHp") || with.getInt("totalDamage") > without.getInt("totalDamage"),
                "神品自动回春参加试剑台实际对练");
        equal(sparPlayer.getJSONObject("stacks").getInt("0/heal/4"), 1);
        equal(sparPlayer.getInt("hp"), 1000);
    }

    private static void divineBalance() {
        var p = personal(8, 0).put("hunting", true);
        give(p, "qi", 4, 2);
        long cap = 112_500_000_000L;
        equal(use(p, "qi", 4, T).getLong("actual"), cap * 2 / 100);
        equal(use(p, "qi", 4, T).getLong("actual"), cap / 100);
        give(p, "barrier", 4, 1);
        equal(use(p, "barrier", 4, T).getLong("bonusXpGranted"), 0);
        p = personal(8, 0);
        give(p, "barrier", 4, 1);
        equal(use(p, "barrier", 4, T).getLong("bonusXpGranted"), cap / 100);

        p = personal(8, cap).put("entryGrade", 4);
        equal(CultivationRules.view(p, T).getJSONObject("trial").getInt("entryBonus"), 8);
        var trial = CultivationRules.view(p, T).getJSONObject("trial");
        equal(guardOption(trial, "guard", 4).getInt("chance"), 35 + 8 + 30);
        p.put("failures", 2);
        equal(guardOption(CultivationRules.view(p,T).getJSONObject("trial"), "violet", 4).getInt("chance"), 95);
        p.put("failures", 3);
        give(p, "violet", 4, 1);
        check(!trial(p, new JSONObject().put("guard", "violet").put("grade", 4), T, 99)
                .getBoolean("consumedGuard"), "第四次保留神品护劫丹");

        p = personal(8, cap).put("readyAt", T + 12 * HOUR);
        give(p, "recovery", 4, 1);
        equal(use(p, "recovery", 4, T).getLong("actual"), 12 * HOUR * 85 / 100);
        equal(p.getLong("readyAt"), T + 108 * HOUR / 60);

        p = personal(8, 0).put("hunting", true);
        give(p, "treasure", 4, 1);
        var treasure = use(p, "treasure", 4, T);
        equal(treasure.getLong("durationMs"), 4 * HOUR);
        equal(CultivationRules.treasureChance(p), 60);

        // 旧神品聚灵已释放到半途，按当时八小时的分母续算，原回执也保留八小时。
        p.put("spiritMs", 4 * HOUR).put("spiritRealmBps", 300);
        equal(CultivationRules.view(p, T).getJSONObject("buffs").getLong("spiritDurationMs"), 8 * HOUR);
        equal(CultivationRules.settle(p, T + 2 * HOUR).getLong("bonusXp"), cap * 3 / 400);
        var original = new JSONObject().put("action", "use").put("realm", 8).put("pill", "spirit")
                .put("grade", 4).put("projectedBonusXp", cap * 3 / 100).put("realmPercent", 3);
        check(CultivationRules.presentReceipt(original.put("durationMs", 8 * HOUR)).getString("message").contains("八个"), "旧回执");
        check(CultivationRules.presentReceipt(original.put("durationMs", 6 * HOUR)).getString("message").contains("六个"), "新回执");
        original.remove("durationMs");
        check(CultivationRules.presentReceipt(original).getString("message").contains("八个"), "缺时长的旧回执");
    }

    private static void realmHistory() {
        final JSONObject first = CultivationRules.initial(T);
        equal(CultivationRules.view(first, T).getJSONArray("realmHistory").getJSONObject(0).getLong("reachedAt"), T);

        final JSONObject old = personal(8, 112_500_000_000L);
        old.remove("realmReachedAt");
        final JSONObject known = new JSONObject().put("action", "breakthrough").put("at", T - DAY)
                .put("result", new JSONObject().put("success", true).put("realm", 3));
        final JSONObject failed = new JSONObject().put("action", "breakthrough").put("at", T - HOUR)
                .put("result", new JSONObject().put("success", false).put("realm", 4));
        old.put("recent", new JSONArray().put(failed).put(known));
        CultivationRules.restoreRealmDates(old);
        old.put("recent", new JSONArray());
        CultivationRules.restoreRealmDates(old);
        final JSONArray before = CultivationRules.view(old, T).getJSONArray("realmHistory");
        equal(before.length(), 9);
        for (int i = 0; i < before.length(); i++) {
            final JSONObject milestone = before.getJSONObject(i);
            equal(milestone.getInt("realm"), i);
            if (i == 4) equal(milestone.getLong("reachedAt"), T - DAY);
            else check(milestone.has("reachedAt") && milestone.isNull("reachedAt"), "old date must stay unknown");
        }
        give(old, "entry", 0, 1);
        use(old, "entry", 0, T);
        check(!trial(old, new JSONObject(), T, 99).getBoolean("success"), "failed trial");
        check(before.toString().equals(CultivationRules.view(old, T).getJSONArray("realmHistory").toString()), "failed trial changed history");
        final long attainedAt = T + 12 * HOUR;
        check(trial(old, new JSONObject(), attainedAt, 0).getBoolean("success"), "ascension");
        final JSONArray after = CultivationRules.view(old, attainedAt + DAY).getJSONArray("realmHistory");
        equal(after.length(), 10);
        equal(after.getJSONObject(9).getLong("reachedAt"), attainedAt);
        equal(after.getJSONObject(4).getLong("reachedAt"), T - DAY);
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
    private static int dailyAscension(int uptimePercent, int outcome, boolean withFormation) {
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
            if (withFormation) {
                long reserved = v.getJSONObject("trial").getBoolean("opened") ? 0 : 8L * CultivationRules.stoneRate(p.getInt("realm"));
                buyAvailableLevels(p, evening, reserved);
            }
            if (v.getLong("xp") < v.getLong("threshold")) continue;
            if (!v.getJSONObject("trial").getBoolean("opened")) {
                JSONObject made = CultivationRules.command(p, "refine", pill("entry", 0), evening);
                use(p, "entry", made.getInt("grade"), evening);
            }
            trial(p, new JSONObject(), evening, outcome);
            attempts++;
            if (p.getBoolean("ascended")) {
                if (withFormation) equal(CultivationRules.view(p, evening).getJSONObject("formation").getInt("level"), 9);
                equal(attempts, outcome == 99 ? 33 : 9);
                return day;
            }
        }
        throw new AssertionError("did not ascend within scenario");
    }

    private static long settleTo(JSONObject p, long now, long at) {
        while (now < at) {
            now = Math.min(at, now + DAY);
            CultivationRules.settle(p, now);
        }
        return now;
    }

    private static long reachXp(JSONObject p, long now, long target, long daily) {
        while (p.getLong("xp") < target) {
            final long needed = target - p.getLong("xp");
            final long step = needed >= daily ? DAY : Math.ceilDiv(needed * DAY - p.optLong("naturalRemainder"), daily);
            now = settleTo(p, now, now + step);
        }
        return now;
    }

    private static JSONObject nextLevel(JSONObject p, long now) {
        return CultivationRules.view(p, now).getJSONObject("formation").optJSONObject("next");
    }

    private static void buyAvailableLevels(JSONObject p, long now, long reserved) {
        JSONObject next = nextLevel(p, now);
        while (next != null && next.getBoolean("unlocked") && p.getLong("stones") >= next.getLong("cost") + reserved) {
            CultivationRules.command(p, "formation-upgrade", new JSONObject().put("level", next.getInt("level"))
                    .put("cost", next.getLong("cost")), now);
            next = nextLevel(p, now);
        }
    }

    // 加速时先定位首次达到目标修为的毫秒，及时破障与突破；每一段收入都由真实巡猎结算。
    private static long reachWithFormation(JSONObject p, long now, long target, long latest) {
        while (now < latest && p.getLong("xp") < target) {
            long end = Math.min(now + DAY, latest);
            JSONObject estimate = new JSONObject(p.toString());
            CultivationRules.settle(estimate, end);
            if (estimate.getLong("xp") >= target) {
                long lo = now + 1, hi = end;
                while (lo < hi) {
                    long mid = lo + (hi - lo) / 2;
                    estimate = new JSONObject(p.toString());
                    CultivationRules.settle(estimate, mid);
                    if (estimate.getLong("xp") >= target) hi = mid;
                    else lo = mid + 1;
                }
                end = lo;
            }
            CultivationRules.settle(p, end);
            now = end;
        }
        return now;
    }

    private static long trainAndBuild(JSONObject p, long now, long target) {
        int rate = CultivationRules.stoneRate(p.getInt("realm"));
        while (p.getLong("xp") < target) {
            buyAvailableLevels(p, now, 0);
            JSONObject next = nextLevel(p, now);
            long end = now + DAY;
            if (next != null && next.getBoolean("unlocked")) {
                long shortfall = next.getLong("cost") - p.getLong("stones");
                end = Math.min(end, now + Math.ceilDiv(shortfall, rate) * HOUR - p.optLong("lootMs"));
            }
            now = reachWithFormation(p, now, target, end);
        }
        return now;
    }

    private enum TrainingDose { QI, SPIRIT, DIVINE_SPIRIT }
    private static long perfectAscension(TrainingDose dose, boolean withFormation) {
        final JSONObject p = CultivationRules.initial(T).put("lootSeed",17);
        final JSONArray realms = CultivationRules.catalog().getJSONArray("realms");
        CultivationRules.command(p, "hunt", new JSONObject().put("active", true), T);
        final boolean divine = dose == TrainingDose.DIVINE_SPIRIT;
        if (divine) CultivationArtifacts.draw(p, CultivationArtifacts.Artifact.bottle, T, () -> 0);
        long now = T;
        for (int r = 0; r < realms.length(); r++) {
            final JSONObject config = realms.getJSONObject(r);
            final long threshold = config.getLong("threshold"), daily = config.getLong("daily");
            final int stages = config.getInt("stages");
            final long entered = now;
            // 炼气仅约 41 小时，先服一枚聚灵，余下用聚气补足；后八境有充分的巡猎时间服五枚聚灵。
            int spirits = switch (dose) {
                case QI -> 0;
                case SPIRIT -> r == 0 ? 1 : 5;
                case DIVINE_SPIRIT -> 1;
            };
            int instant = dose == TrainingDose.QI ? 12 : dose == TrainingDose.SPIRIT && r == 0 ? 10 : 0;
            long fee = (20L + 5L * spirits + 2L * instant + (divine ? CultivationBottle.FEE_UNITS : 0)) * CultivationRules.stoneRate(r);
            long herb = 40L + 12L * spirits + 6L * instant;
            long beast = 20L + 4L * spirits + 2L * instant;
            long hours = Math.max(Math.ceilDiv(fee - p.getLong("stones"), CultivationRules.stoneRate(r)),
                    Math.max(Math.ceilDiv(herb - mat(p,r).getLong("herb"), 4), Math.ceilDiv(beast - mat(p,r).getLong("beast"), 2)));
            // 破障、引境各用一份普通药引，神品聚灵的原丹由十六份普通药引合成珍稀药引保底炼成。
            if (divine) hours = Math.max(hours, 18 - mat(p,r).getJSONArray("catalysts").getLong(0));
            now = settleTo(p,now,now + 12 * HOUR);
            CultivationRules.command(p,"refine",pill("barrier",0),now,roll(0));
            final long nextLayer = Math.ceilDiv((p.getLong("xp") * stages / threshold + 1) * threshold, stages);
            now = withFormation ? reachWithFormation(p, now, nextLayer, now + Math.ceilDiv(threshold, daily) * DAY) : reachXp(p,now,nextLayer,daily);
            use(p,"barrier",0,now);
            if (spirits > 0) {
                now = settleTo(p, now, entered + (r == 0 && !divine ? 24 : hours) * HOUR);
                for (int i = 0; i < spirits; i++) {
                    if (divine) {
                        for (int j = 0; j < 4; j++) CultivationRules.command(p, "synthesize", new JSONObject().put("grade", 0), now);
                        CultivationRules.command(p, "synthesize", new JSONObject().put("grade", 1), now);
                        CultivationRules.command(p, "refine", pill("spirit", 2), now, roll(0));
                        CultivationRules.command(p, "artifact-convert", pill("spirit", 2).put("realm", r), now);
                    } else CultivationRules.command(p, "refine", pill("spirit", 0), now, roll(0));
                    var doseUsed = use(p, "spirit", divine ? 4 : 0, now);
                    now = settleTo(p, now, now + doseUsed.getLong("durationMs"));
                }
            }
            now = settleTo(p,now,entered + hours * HOUR);
            for (int i = 0; i < instant; i++) {
                CultivationRules.command(p,"refine",pill("qi",0),now,roll(0));
                use(p,"qi",0,now);
            }
            equal(p.getLong("bonusUsed"), threshold * 3 / 100);
            CultivationRules.command(p,"refine",pill("entry",0),now,roll(0));
            now = withFormation ? trainAndBuild(p, now, threshold) : reachXp(p,now,threshold,daily);
            use(p,"entry",0,now);
            trial(p,new JSONObject(),now,0);
        }
        check(p.getBoolean("ascended"), "perfect ascension from actual starter stock");
        if (withFormation) equal(CultivationRules.view(p, now).getJSONObject("formation").getInt("level"), 9);
        return now - T;
    }

    private static void ascensionSchedules() {
        equal(dailyAscension(80,99,false),1077);
        equal(dailyAscension(80,0,false),1053);
        equal(dailyAscension(100,99,false),864);
        equal(dailyAscension(100,0,false),840);
        long instant = perfectAscension(TrainingDose.QI, false), spirit = perfectAscension(TrainingDose.SPIRIT, false);
        long array = perfectAscension(TrainingDose.QI, true), arraySpirit = perfectAscension(TrainingDose.SPIRIT, true);
        long divine = perfectAscension(TrainingDose.DIVINE_SPIRIT, false);
        long divineArray = perfectAscension(TrainingDose.DIVINE_SPIRIT, true);
        equal(Math.ceilDiv(divine, DAY), 745);
        equal(Math.ceilDiv(divineArray, DAY), 736);
        System.out.println("首抽已得丹瓶，每境炼一枚上品并点化神品聚灵：无阵 " + (double) divine / DAY + " 天，有阵 " + (double) divineArray / DAY + " 天");
        int firstPass = dailyAscension(80,0,true), guarantee = dailyAscension(80,99,true);
        System.out.println("九重阵法实付路线：满勤 " + (double)array / DAY + " 天（聚气），" + (double)arraySpirit / DAY + " 天（聚灵）；每日19.2小时首过 " + firstPass + " 天，全部保底 " + guarantee + " 天");
        equal(Math.ceilDiv(array, DAY), 736);
        equal(Math.ceilDiv(arraySpirit, DAY), 736);
        equal(firstPass, 1037);
        equal(guarantee, 1061);
        equal(Math.ceilDiv(instant, DAY), 745);
        equal(Math.ceilDiv(spirit, DAY), 745);
        System.out.println("Nine gates, production rules: qi " + (double)instant / DAY + ", spirit " + (double)spirit / DAY
                + " days; 80% active/daily gate check 1053..1077; 100% active/daily gate check 840..864.");
    }

    public static void main(String[] args) {
        catalogsAndFurnace();
        bottleAndDivineDoses();
        divineBalance();
        migrationAndRubbings();
        breakAndFeedClock();
        guaranteedBudgets();
        xpAndStages();
        pillPercentages();
        spiritGrades();
        sharedSpiritAllowance();
        legacySpiritDose();
        hunt();
        entryPillChance();
        gates();
        guardAtChanceCap();
        realmHistory();
        fight();
        ascensionSchedules();
        System.out.println("CultivationRulesTest passed: 400 furnace rolls, starter-to-ascension, 41/62/128/448-hour budgets, migration, rubbings, hunt, medicine.");
    }
}
