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

import org.b3log.latke.repository.RepositoryException;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.SplittableRandom;

import static org.b3log.symphony.service.CultivationWorld.*;

/** 账号存档保存有效行程与下一次遭遇的剩余时间，切换页面或补算时不会重新抽签。 */
final class CultivationExpedition {
    static final String NO_ENCOUNTER_REWARD = "今日奇遇奖励已领满，本次只记见闻，未领取物资。";

    private CultivationExpedition() { }

    static JSONObject companion(JSONObject player) {
        var trip = player.optJSONObject("expedition");
        return trip == null ? null : trip.optJSONObject("companion");
    }

    static JSONObject view(JSONObject p) {
        var trip = p.optJSONObject("expedition");
        if (trip == null) trip = fresh(p.optInt("worldRegion"), null, false, 0);
        return new JSONObject(trip, new String[]{"region", "path", "companion", "feed", "startedAt",
                "elapsedMs", "battles", "encounters", "recent"})
                .put("suppliesOnlyWhenRewarded", trip.optBoolean("suppliesOnlyWhenRewarded", true))
                .put("preferHerbs", trip.optBoolean("preferHerbs")).put("tideReady", tideReady(p, companion(p)));
    }

    static JSONObject fresh(int region, JSONObject pet, boolean feed, long now) {
        return new JSONObject().put("region", region).put("path", pet == null ? "footprints" : "scent")
                .put("companion", pet == null ? JSONObject.NULL : pet).put("feed", feed).put("suppliesOnlyWhenRewarded", true)
                .put("startedAt", now).put("elapsedMs", 0L).put("battles", 0L).put("encounters", 0L)
                .put("recent", new JSONArray());
    }

    private static boolean tideReady(JSONObject p, JSONObject pet) {
        String owner = p.optString("tidePetId");
        return !owner.isEmpty() && CultivationPetSpecialty.of(pet) == CultivationPetSpecialty.paixiaoyu
                && owner.equals(pet.optString("id"));
    }

    /** 储备归同一只派小鱼。只在实际战斗创建战技快照时消费。 */
    static boolean takeTide(JSONObject p, JSONObject pet) {
        if (!tideReady(p, pet)) return false;
        p.remove("tidePetId");
        return true;
    }

    static Loot sortLoot(Loot original, boolean preferHerbs) {
        if (!preferHerbs || original.beast() < 1) return original;
        return new Loot(original.herb() + 2, original.beast() - 1, original.catalysts(), original.stones(), original.food(),
                original.marrow(), original.forageHerb());
    }

    interface Events {
        void settleHunt(long at) throws RepositoryException;
        boolean normalRewardAvailable(long at) throws RepositoryException;
        boolean reserve(Quota quota, long at) throws RepositoryException;
        JSONObject income(int region, Quota quota, Loot loot, String name, long at, long ordinal, JSONObject pet) throws RepositoryException;
        boolean hasGarage() throws RepositoryException;
        boolean hasPartners() throws RepositoryException;
    }

    static void advance(JSONObject p, long from, long until, Events events) throws RepositoryException {
        JSONObject trip = p.getJSONObject("expedition");
        final long elapsed = until - from;
        if (elapsed <= 0) return;
        trip.put("elapsedMs", trip.getLong("elapsedMs") + elapsed);
        int region = trip.getInt("region");
        long ordinal = p.optLong("tripOrdinal");
        long cursor = from;
        while (cursor < until) {
            // 行程序号跨图、暂停和换宠保留。一次补算最长 24 小时，最多 180 次遭遇。
            var random = new SplittableRandom(p.getLong("lootSeed") ^ (~ordinal * 0x9e3779b97f4a7c15L));
            long interval = random.nextLong(8 * MINUTE, 16 * MINUTE + 1);
            long remaining = p.optLong("tripRemainingMs", interval);
            if (until - cursor < remaining) {
                p.put("tripRemainingMs", remaining - (until - cursor));
                break;
            }
            cursor += remaining;
            p.put("tripOrdinal", ++ordinal);
            p.remove("tripRemainingMs");
            events.settleHunt(cursor);
            if (p.getInt("hp") <= 0) {
                if (cursor < p.optLong("worldNextAttack")) continue;
                p.put("hp", p.getInt("maxHp"));
            }
            int x = random.nextInt(SIZE), y = random.nextInt(SIZE);
            if (p.optInt("worldRegion") == region) {
                p.put("worldX", x).put("worldY", y);
            }
            if (random.nextInt(3) == 0 && cursor >= p.optLong("worldNextExplore")) {
                encounter(p, trip, region, cursor, ordinal, random, events);
            } else {
                battle(p, trip, region, cursor, ordinal, random, events);
            }
        }
    }

    private static void encounter(JSONObject p, JSONObject trip, int region, long at, long ordinal,
                                  SplittableRandom random, Events events) throws RepositoryException {
        int roll = random.nextInt(100);
        Loot loot = null;
        JSONObject growth = null;
        var pet = companion(p);
        boolean rewarded = events.reserve(Quota.explore, at);
        var encounter = chooseEncounter(p, region, pet, roll, at, rewarded);
        var draw = encounter.draw();
        var path = pet == null ? CultivationEncounters.Path.footprints : CultivationEncounters.Path.scent;
        String message = CultivationEncounters.visit(p, region, path, pet, draw, at).getString("story");
        if (rewarded) {
            loot = explorationLoot(p, region, draw, events.hasPartners());
            if (loot.forageHerb() > 0) message += " 采芝丹多采了 " + loot.forageHerb() + " 份当地灵植。";
            award(p, region, loot);
            growth = events.income(region, Quota.explore, loot, draw.event, at, ordinal, pet);
        } else {
            message += " " + NO_ENCOUNTER_REWARD;
        }
        message += encounter.help();
        p.put("worldNextExplore", at + (events.hasGarage() ? 15 : 20) * MINUTE);
        trip.put("encounters", trip.getLong("encounters") + 1);
        log(trip, "encounter", message, loot, null, growth, at);
    }

    record Encounter(Exploration draw, String help) { }

    static Encounter chooseEncounter(JSONObject p, int region, JSONObject pet, int roll, long at, boolean rewarded) {
        var directed = CultivationMirror.consume(p, region, at, rewarded);
        if (directed != null) return new Encounter(directed, " 山海留影镜照见了这次奇遇。" + tideHelp(p, pet, true));
        var draw = CultivationPetSpecialty.draw(pet, roll);
        return new Encounter(draw, encounterHelp(p, pet, draw, roll, rewarded));
    }

    static String encounterHelp(JSONObject p, JSONObject pet, Exploration draw, int roll, boolean rewarded) {
        if (pet == null) return "";
        String name = pet.getString("name");
        var specialty = CultivationPetSpecialty.of(pet);
        if (specialty != null && specialty.trainedDraw(roll, draw)) {
            return " 家园训练让" + name + "带你改道，" + draw.event + "。";
        }
        if (draw != Exploration.forRoll(roll)) {
            return switch (draw) {
                case HERBS -> " " + name + "顺着草根的抓痕改道，找到了灵草药脉。";
                case ORE -> " " + name + "翻开溪石带你改道，找到了灵石矿脉。";
                case HEALER -> " " + name + "循着药香改道，找到了歇脚的山间药师。";
            };
        }
        return tideHelp(p, pet, rewarded);
    }

    private static String tideHelp(JSONObject p, JSONObject pet, boolean rewarded) {
        if (rewarded && pet != null && CultivationPetSpecialty.of(pet) == CultivationPetSpecialty.paixiaoyu && !tideReady(p, pet)) {
            p.put("tidePetId", pet.getString("id"));
            return " " + pet.getString("name") + "为下一场战斗存下了1层水势。";
        }
        return "";
    }

    static Loot explorationLoot(int region, Exploration draw, boolean partner) {
        return new Loot(draw.herb + (partner ? 1 : 0), draw.beast, new int[]{draw.common,0,0,0},
                draw.stoneUnits * CultivationRules.stoneRate(region), draw.food);
    }

    static Loot explorationLoot(JSONObject player, int region, Exploration draw, boolean partner) {
        Loot ordinary = explorationLoot(region, draw, partner);
        int bonus = region == player.getInt("realm") ? player.optInt("forageHerb") : 0;
        if (bonus == 0) return ordinary;
        player.remove("forageHerb");
        return new Loot(ordinary.herb() + bonus, ordinary.beast(), ordinary.catalysts(), ordinary.stones(), ordinary.food(), 0, bonus);
    }

    private static void battle(JSONObject p, JSONObject trip, int region, long at, long ordinal,
                               SplittableRandom random, Events events) throws RepositoryException {
        var pet = companion(p);
        String fight = "expedition:" + ordinal;
        CultivationRules.beginBattle(p, fight, at);
        boolean useSupplies = !trip.optBoolean("suppliesOnlyWhenRewarded", true) || events.normalRewardAvailable(at);
        var hit = new JSONObject().put("loadout", CultivationEquipment.loadout(p)).put("useSupplies", useSupplies);
        CultivationPetTalent.begin(hit, pet, useSupplies && takeTide(p, pet));
        int enemyHp = maxHp(region, false);
        boolean healed = false;
        while (enemyHp > 0 && p.getInt("hp") > 0) {
            var turn = CultivationCombat.turn(p, hit, region, false, pet != null, trip.getBoolean("feed"), enemyHp, null);
            enemyHp = turn.getInt("remaining");
            var counter = turn.optJSONObject("counterattack");
            if (counter != null && counter.optInt("healed") > 0) healed = true;
            credit(hit, turn.getInt("damage"), CultivationRules.treasureChance(p));
        }
        CultivationRules.endBattle(p);
        boolean won = enemyHp == 0;
        if (!won) p.put("worldNextAttack", at + 10 * MINUTE);
        Loot loot = null;
        JSONObject growth = null;
        if (won && events.reserve(Quota.normal, at)) {
            Loot earned = distribute(new JSONObject().put("self", hit), region, false, fight, random).getFirst().loot();
            loot = sortLoot(earned, CultivationPetSpecialty.of(pet) == CultivationPetSpecialty.momota && trip.optBoolean("preferHerbs"));
            if (loot != earned) CultivationPetTalent.converted(hit);
            award(p, region, loot);
            growth = events.income(region, Quota.normal, loot, NORMAL[region] + "战利品", at, ordinal, pet);
        }
        String who = pet == null ? "你" : "你和" + pet.getString("name");
        String message = who + "遇见" + NORMAL[region] + "，交手 " + hit.getInt("hits") + " 回合，"
                + (won ? "击退了它。" : "力竭退开，调息十分钟。");
        if (hit.optBoolean("fed")) message += " 首次反击时消耗了一份兽粮。";
        if (healed) message += " 按设置服用了一枚回春丹。";
        trip.put("battles", trip.getLong("battles") + 1);
        log(trip, "battle", message, loot, hit, growth, at);
    }

    static void award(JSONObject p, int region, Loot loot) {
        CultivationRules.award(p, region, loot.herb(), loot.beast(), loot.catalysts(), loot.stones(), loot.food());
        if (loot.marrow() > 0) CultivationRules.awardReagents(p, region, new JSONObject().put("marrow", loot.marrow()));
    }

    private static void log(JSONObject trip, String kind, String message, Loot loot, JSONObject hit, JSONObject growth, long at) {
        var log = trip.getJSONArray("recent");
        if (log.length() >= 16) log.remove(0);
        var entry = new JSONObject().put("region", trip.getInt("region")).put("kind", kind)
                .put("message", message).put("rewarded", loot != null).put("at", at);
        if (loot != null) entry.put("reward", loot.json());
        if (hit != null) CultivationCombat.attachReport(entry, CultivationCombat.battleReport(hit)).put("petReport", CultivationPetTalent.report(hit));
        log.put(entry.put("homeGrowth", growth));
    }
}
