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

import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONObject;

import java.util.Arrays;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static org.b3log.symphony.service.CultivationWorld.*;

/** 复活、有效伤害及奖池分配可离线重复验证。 */
public final class CultivationWorldTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void guildExitConfirmation() {
        var leave = new JSONObject().put("guildId", "12").put("confirmDissolve", false);
        var dissolve = new JSONObject().put("guildId", "12").put("confirmDissolve", true);
        check(!CultivationWorldService.dissolveOnExit(leave, "12", 2));
        check(!CultivationWorldService.dissolveOnExit(new JSONObject(), "12", 2));
        check(CultivationWorldService.dissolveOnExit(dissolve, "12", 1));
        rejectedGuildExit(leave, "12", 1);
        rejectedGuildExit(new JSONObject(), "12", 1);
        rejectedGuildExit(dissolve, "13", 1);
        rejectedGuildExit(dissolve, "12", 2);
    }

    private static void rejectedGuildExit(JSONObject input, String guild, int members) {
        try {
            CultivationWorldService.dissolveOnExit(input, guild, members);
            throw new AssertionError();
        } catch (ApiV3Exception e) {
            check(e.status == 409 && e.code.equals("guild_membership_changed"));
        }
    }

    private static void guildCreationRealm() throws Exception {
        var world = new CultivationWorldService();
        check(catalog().getInt("guildCreateRealm") == 2);
        for (int realm : List.of(0, 1)) {
            var player = new JSONObject().put("realm", realm);
            try {
                world.command("1", player, "guild-create", new JSONObject().put("name", "云水").put("theme", 0), 0, null);
                throw new AssertionError();
            } catch (ApiV3Exception e) {
                check(e.status == 409 && e.code.equals("cultivation_world_conflict"));
            }
            check(!player.has("guildId"));
        }
    }

    private static void bossHistory() {
        var player = CultivationRules.initial(1);
        var hit = new JSONObject().put("remainingHp", 0).put("maxHp", 1000)
                .put("monsterRemainingHp", 192).put("monsterMaxHp", 480).put("exhausted", true);
        CultivationWorldService.rememberBoss(player, 0, 6, 100, "exhausted", false, hit);
        var first = player.getJSONArray("bossReports").getJSONObject(0);
        check(first.getInt("remainingHp") == 0 && first.getInt("maxHp") == 1000
                && first.getInt("monsterRemainingHp") == 192 && first.getInt("monsterMaxHp") == 480
                && !first.has("petReport") && !first.has("markDamage") && !first.has("markBlocked"));
        var reward = new JSONObject().put("battleReport", CultivationWorldService.bossReport(hit, true));
        player.put("hp", 1000);
        CultivationWorldService.rememberBoss(player, 0, 6, 150, "exhausted", true, reward);
        var history = player.getJSONArray("bossReports");
        check(history.length() == 1 && history.getJSONObject(0).getBoolean("rewarded")
                && history.getJSONObject(0).getInt("remainingHp") == 0 && history.getJSONObject(0).getInt("monsterRemainingHp") == 192);
        var helper = new JSONObject().put("remainingHp", 640).put("maxHp", 1000)
                .put("monsterRemainingHp", 24).put("monsterMaxHp", 480);
        var result = new JSONObject().put("battleReport", CultivationWorldService.bossReport(helper, true));
        CultivationWorldService.rememberBoss(player, 0, 7, 200, "victory", false, result);
        var win = player.getJSONArray("bossReports").getJSONObject(1);
        check(win.getString("outcome").equals("victory") && !win.getBoolean("rewarded")
                && win.getInt("remainingHp") == 640 && win.getInt("monsterRemainingHp") == 0);
        CultivationWorldService.rememberBoss(player, 0, 8, 300, "exhausted", false, new JSONObject());
        check(!player.getJSONArray("bossReports").getJSONObject(2).has("remainingHp"));
    }

    public static void main(String[] args) throws Exception {
        bossHistory();
        guildCreationRealm();
        guildExitConfirmation();
        String midnight = "2026-11-27T16:00:00Z";
        long instant = Instant.parse(midnight).toEpochMilli();
        check(rewardDate(instant - 1).equals("2026-11-27") && rewardDate(instant).equals("2026-11-28"));
        var directory = catalog();
        check(directory.getJSONObject("limits").getInt("normal") == 6 && directory.getJSONObject("limits").getInt("elite") == 2
                && directory.getJSONObject("limits").getInt("explore") == 3);
        check(directory.getInt("normalFoodChance") == 20 && directory.getInt("treasureBeast") == 3);
        check(directory.getJSONArray("eliteCatalystOdds").toString().equals("[55,33,10,2]"));
        int[] rates = {100, 200, 400, 700, 1200, 2000, 3200, 4800, 7200};
        for (int r = 0; r < rates.length; r++) {
            var region = directory.getJSONArray("regions").getJSONObject(r);
            check(region.getInt("id") == r && region.getJSONObject("eliteLoot").getInt("stones") == 3 * rates[r]);
            check(region.getJSONObject("ordinaryLoot").getInt("stones") == rates[r]);
            for (boolean elite : List.of(false, true)) {
                var row = new JSONObject().put("generation", 7).put("hp", 0).put("respawnAt", 2000);
                var dead = monster(row, r, elite, 1999);
                check(dead.getInt("generation") == 7 && dead.getInt("hp") == 0 && dead.getLong("respawnAt") == 2000);
                var alive = monster(row, r, elite, 2000);
                check(alive.getInt("generation") == 8 && alive.getInt("hp") == maxHp(r, elite));
                check(row.getInt("generation") == 7);
            }
        }

        for (int region = 0; region < 9; region++) {
            var locations = new HashSet<Integer>();
            for (int gen = 1; gen <= 240; gen++) {
                var previous = new JSONObject().put("generation", gen - 1).put("hp", 0).put("respawnAt", 2000);
                var preview = monster(previous, region, true, 2000);
                var current = new JSONObject().put("generation", gen).put("hp", 30).put("respawnAt", 0);
                var active = monster(current, region, true, 30_000);
                check(active.getInt("x") == preview.getInt("x") && active.getInt("y") == preview.getInt("y"));
                check(active.getInt("x") >= 0 && active.getInt("x") < SIZE && active.getInt("y") >= 0 && active.getInt("y") < SIZE);
                locations.add(active.getInt("y") * SIZE + active.getInt("x"));
            }
            check(locations.size() == SIZE * SIZE);
        }

        var active = new JSONObject().put("a", new JSONObject().put("auto", true).put("lastHitAt", 1000))
                .put("b", new JSONObject().put("auto", true).put("lastHitAt", 1200))
                .put("manual", new JSONObject().put("lastHitAt", 700))
                .put("legacy", new JSONObject().put("auto", true));
        check(bossTurnCutoff(active, "a", 60_000) == 4200); // a 可以出 4000 的一击，不能越过 b 在 4200 的一击
        active.getJSONObject("b").put("auto", false);
        check(bossTurnCutoff(active, "a", 60_000) == 60_000); // 撤离、旧档或选择手动出招不会阻塞其余人

        int[] draws = new int[3];
        for (int roll = 0; roll < 100; roll++) draws[Exploration.forRoll(roll).ordinal()]++;
        check(Arrays.equals(draws, new int[]{45, 35, 20}));
        check(Exploration.ORE.stoneUnits == 2 && Exploration.HEALER.food == 1 && Exploration.HERBS.herb == 8);

        var hits = new JSONObject();
        var first = contribute(hits, "21", 10, 40, "assist");
        check(!countered(first) && mode(first).equals("assist"));
        first.put("countered", true).put("fed", true);
        var resumed = contribute(hits, "21", 20, 0, null);
        check(countered(resumed) && resumed.getBoolean("fed") && mode(resumed).equals("assist"));
        try {
            contribute(hits, "21", 1, 40, "reward");
            throw new AssertionError("离场后仍不可改领奖模式");
        } catch (org.b3log.symphony.util.ApiV3Exception expected) { check(expected.status == 409); }
        hits.put("8", new JSONObject().put("damage", 68).put("luckWeight", 0));
        check(countered(contribute(hits, "8", 1, 0, null)) && mode(hits.getJSONObject("8")).equals("reward"));
        contribute(hits, "9", 1, 10, "reward");
        check(resumed.getInt("damage") == 30 && resumed.getInt("luckWeight") == 400);
        var fighter = CultivationRules.initial(0).put("food", 2).put("autoThreshold", 96);
        fighter.getJSONObject("stacks").put("0/heal/0", 1);
        CultivationRules.beginBattle(fighter, "0:elite:11", 999);
        var encounter = contribute(new JSONObject(), "21", 1, 0, null);
        var defense = counterattack(fighter, encounter, 43, true, true);
        check(defense.getInt("blocked") == 10 && defense.getInt("damage") == 33 && defense.getInt("healed") == 0);
        check(fighter.getInt("food") == 1 && encounter.getBoolean("fed") && countered(encounter));
        CultivationRules.endBattle(fighter);
        CultivationRules.beginBattle(fighter, "0:elite:11", 999);
        defense = counterattack(fighter, encounter, 43, true, true);
        check(!defense.getBoolean("foodUsed") && defense.getInt("blocked") == 0 && defense.getInt("healed") == 76);
        check(fighter.getInt("food") == 1);
        encounter = contribute(new JSONObject(), "21", 1, 0, null);
        check(!counterattack(fighter, encounter, 40, false, true).getBoolean("foodUsed"));
        check(!counterattack(fighter, encounter, 40, true, true).getBoolean("foodUsed") && fighter.getInt("food") == 1);

        var members = List.of(new Contributor("8", 69, 0), new Contributor("21", 30, 400), new Contributor("9", 1, 10));
        check(Arrays.equals(split(members, 100, "draw"), new int[]{69, 30, 1}));
        check(Arrays.equals(split(members, 5, "draw"), new int[]{3, 2, 0}));
        var tied = List.of(new Contributor("41", 50, 0), new Contributor("42", 50, 0));
        var tieOutcomes = new HashSet<String>();
        for (int generation = 1; generation < 40; generation++) {
            String key = "2:elite:" + generation + ":common";
            int[] shares = split(tied, 3, key);
            check(shares[0] + shares[1] == 3 && Arrays.equals(shares, split(tied, 3, key)));
            tieOutcomes.add(Arrays.toString(shares));
        }
        check(tieOutcomes.size() == 2);

        var half = new JSONObject();
        contribute(half, "1", 50, 40, "reward");
        contribute(half, "2", 50, 0, "assist");
        Random ordinaryRandom = new Random(908511), eliteRandom = new Random(14791), eliteReference = new Random(14791);
        var noLuck = new JSONObject(half.toString());
        noLuck.getJSONObject("1").put("luckWeight", 0);
        int extraDraws = 0, foodDrops = 0;
        int[] rare = new int[4];
        for (int i = 0; i < 3000; i++) {
            var ordinary = distribute(half, 0, false, "0:normal:" + i, ordinaryRandom);
            var firstLoot = ordinary.get(0).loot();
            var secondLoot = ordinary.get(1).loot();
            check(firstLoot.herb() == 0 && secondLoot.herb() == 0 && secondLoot.beast() == 2);
            check(firstLoot.beast() == 2 || firstLoot.beast() == 5);
            check(firstLoot.stones() == 50 && secondLoot.stones() == 50 && firstLoot.catalysts()[0] + secondLoot.catalysts()[0] == 1);
            int food = firstLoot.food() + secondLoot.food();
            check(food <= 1);
            foodDrops += food;
            if (firstLoot.beast() == 5) extraDraws++;

            String fight = "8:elite:" + i;
            var elite = distribute(half, 8, true, fight, eliteRandom);
            var previous = distribute(noLuck, 8, true, fight, eliteReference);
            var left = elite.get(0).loot();
            var right = elite.get(1).loot();
            check(left.food() + right.food() == 1 && left.herb() + right.herb() == 4 && left.beast() + right.beast() == 12);
            check(left.stones() + right.stones() == 21600 && left.catalysts()[0] + right.catalysts()[0] == 3);
            int extras = Arrays.stream(left.catalysts(), 1, 4).sum() + Arrays.stream(right.catalysts(), 1, 4).sum();
            check(extras <= 1);
            if (extras == 0) rare[0]++;
            for (int grade = 1; grade < 4; grade++) rare[grade] += left.catalysts()[grade] + right.catalysts()[grade];
            check(Arrays.equals(left.catalysts(), previous.get(0).loot().catalysts()) && Arrays.equals(right.catalysts(), previous.get(1).loot().catalysts()));
        }
        check(extraDraws > 510 && extraDraws < 690 && foodDrops > 510 && foodDrops < 690);
        check(rare[0] > 1500 && rare[0] < 1800 && rare[1] > 850 && rare[1] < 1150
                && rare[2] > 230 && rare[2] < 370 && rare[3] > 30 && rare[3] < 90);
        System.out.println("PASS: nine regions, Beijing midnight, locked choices, exploration, seeded ties and team loot");
    }
}
