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

import java.util.HashSet;
import java.util.List;
import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONArray;
import org.json.JSONObject;

import static org.b3log.symphony.service.CultivationExpeditionTest.*;
import static org.b3log.symphony.service.CultivationWorld.Quota;
import static org.b3log.symphony.service.CultivationWorld.rewardDate;

public final class CultivationAlchemyTest {
    private static final List<String> REAGENTS = List.of("dew", "grit", "marrow");

    private static JSONObject mat(JSONObject p, int region) {
        return p.getJSONArray("materials").getJSONObject(region);
    }

    private static JSONObject buffs(JSONObject p) {
        return CultivationRules.view(p, START).getJSONObject("buffs");
    }

    private static void equal(long actual, long expected, String label) {
        check(actual == expected, label + ": expected " + expected + ", got " + actual);
    }

    private static void rejected(JSONObject p, String action, JSONObject body) {
        JSONObject before = new JSONObject(p.toString());
        try {
            CultivationRules.command(p, action, body, START);
        } catch (IllegalArgumentException expected) {
            check(before.similar(new JSONObject(p.toString())), "被拒的指令不能改动存档 " + body);
            return;
        }
        throw new AssertionError("不应成功 " + body);
    }

    private static JSONObject dose(JSONObject p, String pill, int grade) {
        return CultivationRules.command(p, "use", new JSONObject().put("pill", pill).put("grade", grade), START);
    }

    private static void stock(JSONObject p, String pill, int grade) {
        p.getJSONObject("stacks").put(p.getInt("realm") + "/" + pill + "/" + grade, 2);
    }

    private static JSONObject funded(int region, JSONObject cost) {
        JSONObject p = CultivationRules.initial(START).put("realm", region)
                .put("stones", (long) cost.getInt("feeUnits") * CultivationRules.stoneRate(region));
        var m = mat(p, region).put("herb", cost.getInt("herb")).put("beast", cost.getInt("beast"))
                .put("legacyMain", 0).put("catalysts", new JSONArray(new int[]{0, 0, 0, 1}));
        JSONObject reagents = cost.getJSONObject("reagents");
        for (String k : REAGENTS) m.getJSONObject("reagents").put(k, reagents.optInt(k));
        return p;
    }

    private static void cook(int region, String pill, JSONObject formula, boolean regional) {
        JSONObject input = new JSONObject().put("pill", pill).put("grade", 3);
        if (regional) input.put("recipe", "regional");
        JSONObject p = funded(region, formula);
        for (String field : List.of("herb", "beast", "stones", "catalyst")) {
            JSONObject shortOne = new JSONObject(p.toString());
            var material = mat(shortOne, region);
            switch (field) {
                case "stones" -> shortOne.put("stones", shortOne.getLong("stones") - 1);
                case "catalyst" -> material.getJSONArray("catalysts").put(3, 0);
                default -> {
                    if (material.getInt(field) == 0) continue;
                    material.put(field, material.getInt(field) - 1);
                }
            }
            rejected(shortOne, "refine", input);
        }
        for (String key : REAGENTS) {
            JSONObject ingredients = mat(p, region).getJSONObject("reagents");
            if (ingredients.getInt(key) == 0) continue;
            JSONObject shortOne = new JSONObject(p.toString());
            mat(shortOne, region).put("legacyMain", 1000).getJSONObject("reagents").put(key, ingredients.getInt(key) - 1);
            if (region > 0) mat(shortOne, region - 1).getJSONObject("reagents").put(key, 99);
            rejected(shortOne, "refine", input);
        }
        rejected(p, "refine", new JSONObject(input.toString()).put("recipe", "missing-formula"));
        JSONObject result = CultivationRules.command(p, "refine", input, START);
        check(regional ? "regional".equals(result.optString("recipe")) : !result.has("recipe"), "回执记录实际丹方");
        JSONObject spent = result.getJSONObject("cost");
        for (String key : REAGENTS) {
            JSONObject used = spent.optJSONObject("reagents");
            equal(used == null ? 0 : used.optLong(key), formula.getJSONObject("reagents").optLong(key), "实际副材 " + key);
            equal(mat(p, region).getJSONObject("reagents").getLong(key), 0, "本图库存 " + key);
        }
        equal(spent.getInt("herb"), formula.getInt("herb"), "灵植");
        equal(spent.getInt("beast"), formula.getInt("beast"), "兽材");
        equal(spent.getLong("stones"), (long) CultivationRules.stoneRate(region) * formula.getInt("feeUnits"), "炉费");
        equal(p.getLong("stones"), 0, "每炉扣款");
        equal(mat(p, region).getJSONArray("catalysts").getInt(3), 0, "每炉一份药引");
        equal(p.getJSONObject("stacks").getInt(region + "/" + pill + "/3"), 1, "同丹同栈保底极品");
        rejected(p, "refine", input);
    }

    private static void formulas() {
        JSONObject catalog = CultivationRules.catalog();
        equal(catalog.getJSONObject("hunt").getInt("dewHours"), 2, "灵露产出间隔");
        equal(catalog.getJSONObject("hunt").getInt("gritHours"), 4, "灵砂产出间隔");
        HashSet<String> names = new HashSet<>();
        for (int region = 0; region < 9; region++) {
            JSONObject labels = catalog.getJSONArray("realms").getJSONObject(region).getJSONObject("reagents");
            for (String key : REAGENTS) check(names.add(labels.getString(key)) && !labels.getString(key).isBlank(), "各图副材有独立名称");
            for (Object row : catalog.getJSONArray("pills")) {
                JSONObject pill = (JSONObject)row;
                String id = pill.getString("id");
                cook(region, id, pill, false);
                JSONArray variants = pill.getJSONArray("variants");
                boolean hasVariant = List.of("spirit", "heal", "treasure").contains(id);
                equal(variants.length(), hasVariant ? 1 : 0, "地方方数量 " + id);
                if (hasVariant) {
                    JSONObject recipe = variants.getJSONObject(0);
                    check("regional".equals(recipe.getString("id")), "地方方标识");
                    cook(region, id, recipe, true);
                } else {
                    rejected(funded(region, pill), "refine", new JSONObject().put("pill", id).put("grade", 3).put("recipe", "regional"));
                }
            }
        }
    }

    private static void migrationAndGathering() {
        JSONObject p = player(2, false);
        for (Object obj : p.getJSONArray("materials")) {
            var row = (JSONObject)obj;
            row.remove("reagents");
            row.remove("reagentProgressMs");
        }
        p.put("lootMs", HOUR - 1);
        mat(p, 2).put("main", 11);
        CultivationRules.migrateEconomy(p);
        equal(mat(p, 2).getLong("legacyMain"), 11, "旧主材迁移");
        CultivationRules.settle(p, START + HOUR);
        p.getJSONObject("expedition").put("region", 1);
        CultivationRules.settle(p, START + 2 * HOUR);
        equal(mat(p, 2).getLong("reagentProgressMs"), HOUR, "原图进度");
        equal(mat(p, 1).getLong("reagentProgressMs"), HOUR, "当前图独立累计");
        p.put("hunting", false);
        CultivationRules.settle(p, START + 6 * HOUR);
        p.put("hunting", true);
        p.getJSONObject("expedition").put("region", 2);
        JSONObject rewards = CultivationRules.settle(p, START + 9 * HOUR).getJSONObject("rewards");
        equal(rewards.getInt("reagentRealm"), 2, "巡猎回执记录实际地图");
        equal(rewards.getJSONObject("reagents").getInt("dew"), 2, "跨两次产露");
        equal(rewards.getJSONObject("reagents").getInt("grit"), 1, "完整周期产砂");
        equal(mat(p, 2).getJSONObject("reagents").getInt("dew"), 2, "到账");
        equal(mat(p, 2).getLong("reagentProgressMs"), 0, "完整周期归零");
        for (int i = 0; i < 9; i++) if (i != 2)
            for (String key : REAGENTS) equal(mat(p, i).getJSONObject("reagents").getLong(key), 0, "各地图互相独立");
        JSONObject before = new JSONObject(p.toString());
        CultivationRules.migrateEconomy(p);
        CultivationRules.settle(p, START + 9 * HOUR);
        check(before.similar(new JSONObject(p.toString())), "同一时刻重读与重复迁移不再发奖");
        CultivationRules.settle(p, START + 9 * HOUR + 3 * DAY);
        equal(mat(p, 2).getJSONObject("reagents").getInt("dew"), 14, "离线最多二十四个有效小时");
        equal(mat(p, 2).getJSONObject("reagents").getInt("grit"), 7, "离线砂数量");
    }

    private static JSONObject counter(JSONObject p, int region, boolean elite) {
        JSONObject hit = new JSONObject().put("loadout", CultivationCombat.bare());
        return CultivationCombat.turn(p, hit, region, elite, false, false, 10000, null).getJSONObject("counterattack");
    }

    private static void doses(int region, int grade) {
        JSONObject p = player(region, false).put("realm", region).put("hp", 1);
        stock(p, "mend", grade);
        int hp = (grade == 4 ? 65 : 15 + 10 * grade) * 10;
        equal(dose(p, "mend", grade).getInt("actual"), hp, "养元丹各品级");
        equal(p.getInt("hp"), 1 + hp, "实际气血");
        p.put("hp", 999);
        equal(dose(p, "mend", grade).getInt("actual"), 1, "回复上限");
        stock(p, "mend", grade);
        var mend = new JSONObject().put("pill", "mend").put("grade", grade);
        rejected(p, "use", mend);
        p.put("hp", 0);
        rejected(p, "use", mend);
        p.put("hp", 900);
        CultivationRules.beginBattle(p, "boss:1", START + HOUR);
        rejected(p, "use", mend);
        CultivationRules.endBattle(p);
        stock(p, "ward", grade);
        dose(p, "ward", grade);
        int reduction = grade == 4 ? 60 : 10 + 10 * grade;
        var ward = new JSONObject().put("pill", "ward").put("grade", grade);
        rejected(p, "use", ward);
        CultivationRules.beginBattle(p, "boss:1", START + HOUR);
        counter(p, region, false);
        if (region > 0) counter(p, region - 1, true);
        CultivationCombat.turn(p, new JSONObject().put("loadout", CultivationCombat.bare()), region, true, false, false, 1, null);
        equal(buffs(p).getInt("wardPercent"), reduction, "普通怪、旧图首领及首领被秒杀均留药");
        JSONObject response = counter(p, region, true);
        int blocked = 90 * reduction / 100;
        equal(response.getInt("wardBlocked"), blocked, "金甲实际减伤");
        equal(response.getInt("damage"), 90 - blocked, "实际受击");
        equal(counter(p, region, true).optInt("wardBlocked"), 0, "再次反击不会重复减伤");
        equal(buffs(p).getInt("wardPercent"), 0, "消耗一次");
        CultivationWorldService.rememberBoss(p, region, 1, START, "victory", true, new JSONObject().put("wardBlocked", blocked));
        JSONObject report = p.getJSONArray("bossReports").getJSONObject(0);
        equal(report.getInt("wardBlocked"), blocked, "独行的金甲减伤也进入首领历史");
        check(!report.has("petReport"), "独行战报保留无灵宠状态");
        equal(p.getLong("bonusUsed"), 0, "辅助丹独立于修为额度");
    }

    private static void forage(int region, int grade) throws Exception {
        JSONObject p = player(region, false).put("realm", region);
        var ledger = new Ledger(p);
        var plain = new JSONObject(p.toString());
        var control = new Ledger(plain);
        stock(p, "forage", grade);
        dose(p, "forage", grade);
        rejected(p, "use", new JSONObject().put("pill", "forage").put("grade", grade));
        int extra = grade == 4 ? 12 : 2 + 2 * grade;
        advance(p, ledger, START + 3 * HOUR);
        advance(plain, control, START + 3 * HOUR);
        equal(ledger.receipts.length(), control.receipts.length(), "领奖次数一致");
        int triggers = 0, marrow = 0;
        for (int i = 0; i < ledger.receipts.length(); i++) {
            var reward = ledger.receipts.getJSONObject(i);
            int herbs = reward.getInt("herb") - control.receipts.getJSONObject(i).getInt("herb");
            equal(reward.optInt("forageHerb"), herbs, "战报与实际增加的灵植一致");
            if (herbs > 0) {
                equal(herbs, extra, "各品级采芝的实际增量");
                check(Quota.explore.name().equals(reward.getString("kind")), "只在有奖奇遇发动");
                triggers++;
            }
            boolean battle = Quota.normal.name().equals(reward.getString("kind"));
            var reagents = reward.optJSONObject("reagents");
            int drop = reagents == null ? 0 : reagents.optInt("marrow");
            equal(drop, battle ? 1 : 0, "有奖普怪才掉一份兽髓");
            marrow += drop;
        }
        equal(triggers, 1, "只触发一次");
        equal(buffs(p).getInt("forageHerb"), 0, "采芝药效已消耗");
        equal(mat(p, region).getJSONObject("reagents").getInt("marrow"), marrow, "战报与库存一致");
        JSONObject before = new JSONObject(p.toString());
        advance(p, ledger, START + 3 * HOUR);
        check(before.similar(new JSONObject(p.toString())), "同一次历练重读不再入账");
    }

    private static void retainedAndCleared() throws Exception {
        var p = player(0, false).put("realm", 1);
        stock(p, "forage", 2);
        stock(p, "ward", 2);
        dose(p, "forage", 2);
        dose(p, "ward", 2);
        var ledger = new Ledger(p);
        advance(p, ledger, START + 2 * HOUR);
        equal(buffs(p).getInt("forageHerb"), 6, "在低阶图领取奇遇保留本境药效");
        p.getJSONObject("expedition").put("region", 1);
        ledger.quotas.put(rewardDate(START) + Quota.explore, Quota.explore.limit);
        advance(p, ledger, START + 3 * HOUR);
        equal(buffs(p).getInt("forageHerb"), 6, "无奖励的奇遇保留待触发药效");
        p.put("xp", CultivationRules.view(p, START).getLong("threshold")).put("entryGrade", 0).put("failures", 3);
        CultivationRules.command(p, "breakthrough", new JSONObject(), START + 3 * HOUR);
        equal(buffs(p).getInt("forageHerb"), 0, "突破清理采芝");
        equal(buffs(p).getInt("wardPercent"), 0, "突破清理金甲");
    }

    private static void recycling() {
        final var p = CultivationRules.initial(START).put("realm", 1);
        mat(p, 0).put("herb", 50).getJSONObject("reagents").put("grit", 5);
        p.getJSONObject("stacks").put("0/qi/0", 3).put("0/qi/4", 1).put("1/qi/0", 3);
        final var order = new JSONObject("""
                {"stones":90,"items":[{"realm":0,"item":"qi","grade":0,"quantity":2},
                {"realm":0,"item":"herb","grade":0,"quantity":25}]}
                """);
        rejected(p, "recycle", new JSONObject(order.toString()).put("stones", 91));
        final var items = order.getJSONArray("items");
        final var overdraw = new JSONObject(order.toString());
        overdraw.getJSONArray("items").getJSONObject(1).put("quantity", 51);
        rejected(p, "recycle", overdraw);
        rejected(p, "recycle", new JSONObject(order.toString()).put("items", new JSONArray()
                .put(new JSONObject(items.getJSONObject(0).toString()).put("realm", 1))));
        rejected(p, "recycle", new JSONObject(order.toString()).put("items", new JSONArray()
                .put(new JSONObject(items.getJSONObject(1).toString()).put("item", "grit"))));
        final var divine = new JSONObject(order.toString());
        divine.getJSONArray("items").getJSONObject(0).put("grade", 4);
        final String before = p.toString();
        try {
            CultivationRules.command(p, "recycle", divine, START);
            throw new AssertionError("神品丹不能回收");
        } catch (ApiV3Exception rejected) {
            check(rejected.status == 422 && before.equals(p.toString()), "神品丹回收应在扣料前拒绝");
        }
        final var priced = CultivationRules.catalog().getJSONObject("recycle").getJSONArray("realms").getJSONObject(0).getJSONObject("prices");
        equal(priced.getJSONArray("spirit").getInt(3), 100, "聚灵丹按地方方与原方的最低炉费回收");
        final var receipt = CultivationRules.command(p, "recycle", order, START);
        equal(receipt.getLong("stones"), 90, "两组总实收");
        equal(p.getLong("stones"), 690, "灵石入账");
        equal(mat(p, 0).getLong("herb"), 25, "仅扣所选青节竹髓");
        equal(p.getJSONObject("stacks").getLong("0/qi/0"), 1, "仅扣所选炼气下品聚气丹");
    }

    public static void main(String[] args) throws Exception {
        formulas();
        migrationAndGathering();
        retainedAndCleared();
        recycling();
        for (int region = 0; region < 9; region++) {
            for (int grade = 0; grade < 5; grade++) {
                doses(region, grade);
                forage(region, grade);
            }
        }
        System.out.println("CultivationAlchemyTest passed");
    }
}
