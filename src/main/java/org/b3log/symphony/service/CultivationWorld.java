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
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

/** 地图、魔兽世代和共享奖池规则；调用方负责当前战斗的行锁和发奖事务。 */
final class CultivationWorld {
    static final int SIZE = 5;
    static final long BOSS_TURN_MS = 3_000L;
    static final long BOSS_RESPAWN_MS = 15 * 60_000L;
    static final int GUILD_LIMIT = 20;
    static final int GUILD_CREATE_REALM = 2;
    static final long MINUTE = 60_000L;
    static final String[] NORMAL = {"竹影狼","云纹鹿","赤羽鸮","沼泽鳞鳄","逐光豹","虚空蝠","星沙鳐","霜翎鹤","守阙石兽"};
    static final String[] ELITE = {"碧鬃狼王","云顶金猿","焰冠鸾鸟","碧水蛟","流光麟","太虚蜃龙","星渊鲸","九霄雷鹏","天门雷麒"};
    static final String[] THEMES = {"百草堂","听涛阁","观星台"};
    static final String[] RECIPES = {"青叶留香丹","沧浪凝珠丹","星纹夜明丹"};
    static final int THEME_HERB = 48, THEME_BEAST = 24, THEME_FEE = 24;
    static final int NORMAL_FOOD_CHANCE = 20, TREASURE_BEAST = CultivationRules.TREASURE_BEAST;
    static final int[] ELITE_ODDS = {55, 33, 10, 2};
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");

    enum Quota {
        normal(6), elite(2), explore(3);
        final int limit;
        Quota(int limit) { this.limit = limit; }
    }

    static String rewardDate(long now) {
        return Instant.ofEpochMilli(now).atZone(BEIJING).toLocalDate().toString();
    }

    enum Exploration {
        HERBS("遇见灵草药脉", 45, 8, 0, 1, 0, 0),
        ORE("发现灵石矿脉", 35, 2, 0, 0, 2, 0),
        HEALER("帮助山间药师", 20, 4, 2, 1, 1, 1);

        final String event;
        final int chance, herb, beast, common, stoneUnits, food;

        Exploration(String event, int chance, int herb, int beast, int common, int stoneUnits, int food) {
            this.event = event;
            this.chance = chance;
            this.herb = herb;
            this.beast = beast;
            this.common = common;
            this.stoneUnits = stoneUnits;
            this.food = food;
        }

        static Exploration forRoll(int roll) {
            for (var encounter : values()) {
                if (roll < encounter.chance) return encounter;
                roll -= encounter.chance;
            }
            throw new IllegalArgumentException("探索抽签超出范围");
        }

        JSONObject catalog() {
            return new JSONObject().put("event", event).put("chance", chance).put("herb", herb).put("beast", beast)
                    .put("common", common).put("stoneUnits", stoneUnits).put("food", food);
        }
    }

    private CultivationWorld() { }

    static String regionName(int region) {
        return CultivationRules.mapName(region);
    }

    static JSONObject catalog() {
        final JSONArray regions = new JSONArray(), themes = new JSONArray();
        for (int id = 0; id < NORMAL.length; id++) {
            regions.put(new JSONObject().put("id", id).put("name", regionName(id))
                    .put("width", SIZE).put("height", SIZE).put("ordinaryName", NORMAL[id]).put("eliteName", ELITE[id])
                    .put("encounter", CultivationEncounters.catalog(id))
                    .put("ordinaryLoot", basePool(id, false).json()).put("eliteLoot", basePool(id, true).json())
                    .put("source", "普通魔兽掉本图兽材，区域精英另产灵植、兽粮并有机会掉落高品药引。"));
        }
        for (int id = 0; id < THEMES.length; id++) {
            themes.put(new JSONObject().put("id", id).put("name", THEMES[id]).put("recipe", RECIPES[id])
                    .put("costHerb", THEME_HERB).put("costBeast", THEME_BEAST).put("feeUnits", THEME_FEE));
        }
        final var exploration = new JSONArray();
        for (var event : Exploration.values()) exploration.put(event.catalog());
        final var limits = new JSONObject();
        for (var quota : Quota.values()) limits.put(quota.name(), quota.limit);
        return new JSONObject().put("regions", regions).put("themes", themes).put("guildCreateRealm", GUILD_CREATE_REALM)
                .put("guildStudy", CultivationGuild.catalog()).put("limits", limits)
                .put("normalFoodChance", NORMAL_FOOD_CHANCE).put("eliteCatalystOdds", new JSONArray(ELITE_ODDS))
                .put("treasureBeast", TREASURE_BEAST).put("exploration", exploration);
    }

    static int maxHp(final int region, final boolean elite) {
        return (region + 1) * (elite ? 480 : 100);
    }

    /** 复活投影与写入在同一规则下取下一代编号；只读刷新不会制造下一代掉落。 */
    static JSONObject monster(final JSONObject row, final int realm, final boolean elite, final long now) {
        final int full = maxHp(realm, elite);
        final boolean respawn = row.getInt("hp") == 0 && row.getLong("respawnAt") <= now;
        int generation = row.getInt("generation") + (respawn ? 1 : 0);
        // 相同地图与世代的投影在多节点、重连和首次出招前均须一致。
        int tile = elite ? Math.floorMod(UUID.nameUUIDFromBytes(("cultivation:boss:" + realm + ":" + generation)
                .getBytes(StandardCharsets.UTF_8)).hashCode(), SIZE * SIZE) : SIZE + 1;
        return new JSONObject().put("target", elite ? "elite" : "normal").put("name", elite ? ELITE[realm] : NORMAL[realm])
                .put("x", tile % SIZE).put("y", tile / SIZE).put("generation", generation)
                .put("hp", respawn ? full : row.getInt("hp")).put("maxHp", full).put("respawnAt", respawn ? 0 : row.getLong("respawnAt"));
    }

    /** 离线补算按到期顺序轮替；只参加手动战、已撤出、或旧版未记录时刻的贡献不阻挡其他人。 */
    static long bossTurnCutoff(JSONObject contributions, String actor, long now) {
        long cutoff = now;
        for (String other : contributions.keySet()) {
            if (other.equals(actor)) continue;
            var hit = contributions.getJSONObject(other);
            long last = hit.optLong("lastHitAt");
            if (hit.optBoolean("auto") && last > 0) cutoff = Math.min(cutoff, last + BOSS_TURN_MS);
        }
        return cutoff;
    }

    /** 旧战斗已出手者按领奖模式保留；存量未结束的攻击均已遭过反击。 */
    static String mode(JSONObject hit) { return hit.optString("mode", "reward"); }
    static boolean countered(JSONObject hit) { return hit.optBoolean("countered", hit.optInt("damage") > 0); }

    static JSONObject participant(JSONObject contributions, String actor, String requestedMode) {
        JSONObject hit = contributions.optJSONObject(actor);
        if (hit == null) {
            hit = new JSONObject().put("mode", requestedMode == null ? "reward" : requestedMode).put("countered", false);
            contributions.put(actor, hit);
        } else if (requestedMode != null && !requestedMode.equals(mode(hit))) {
            throw denied("首次出手后，本场的领奖或助战选择已锁定");
        }
        return hit;
    }

    static JSONObject contribute(JSONObject contributions, String actor, int damage, int luck, String requestedMode) {
        JSONObject hit = participant(contributions, actor, requestedMode);
        credit(hit, damage, luck);
        return hit;
    }

    static void credit(JSONObject hit, int damage, int luck) {
        hit.put("damage", hit.optInt("damage") + damage).put("luckWeight", hit.optInt("luckWeight") + damage * luck);
    }

    /** 本代首次反击时结算兽粮；回春丹随后按已经减伤的气血判定。 */
    static JSONObject counterattack(JSONObject player, JSONObject hit, int backlash, boolean pet, boolean feed) {
        return counterattack(player, hit, backlash, pet, feed, false);
    }

    static JSONObject counterattack(JSONObject player, JSONObject hit, int backlash, boolean pet, boolean feed, boolean elite) {
        return counterattack(player, hit, backlash, pet, feed, elite, player.getInt("realm"));
    }

    static JSONObject counterattack(JSONObject player, JSONObject hit, int backlash, boolean pet, boolean feed, boolean elite, int map) {
        boolean useSupplies = hit.optBoolean("useSupplies", true);
        boolean usedFood = useSupplies && !countered(hit) && pet && feed && player.getLong("food") > 0;
        int blocked = 0;
        if (usedFood) {
            player.put("food", player.getLong("food") - 1);
            hit.put("fed", true);
            blocked = backlash / 4;
        }
        hit.put("countered", true);
        int damage = CultivationPetTalent.protect(player, hit, elite, backlash - blocked);
        int wardBlocked = 0;
        if (elite && map == player.getInt("realm") && player.optInt("wardPercent") > 0) {
            int afterWard = damage - damage * player.getInt("wardPercent") / 100;
            int hp = player.getInt("hp");
            wardBlocked = Math.min(hp, damage) - Math.min(hp, afterWard);
            damage = afterWard;
            hit.put("wardBlocked", hit.optInt("wardBlocked") + wardBlocked);
            player.remove("wardPercent");
        }
        int markBlocked = 0;
        var loadout = hit.optJSONObject("loadout");
        if (loadout != null && "guard".equals(loadout.optString("robeMark")) && hit.optInt("counters") % 2 == 0
                && hit.optInt("counters") > 0 && damage > 0) {
            // 守元在灵宠、兽粮与金甲之后结算，战报只记这道器纹确实保住的气血。
            int reduced = damage - Math.max(1, damage * 8 / 100);
            int hp = player.getInt("hp");
            markBlocked = Math.min(hp, damage) - Math.min(hp, reduced);
            damage = reduced;
        }
        // 新部位共享这次剩余反击的基数；不会重复归因给先结算的灵宠或器纹。
        int reduced = Math.max(0, damage - CultivationCombat.accessoryBonus(loadout, map, hit.optInt("counters"), damage, false));
        int hp = player.getInt("hp");
        int accessoryBlocked = Math.min(hp, damage) - Math.min(hp, reduced);
        int raw = Math.max(1, player.getInt("maxHp") * (elite ? 9 : 4) / 100);
        var roll = CultivationCombat.guardRoll(hit, map, hit.optInt("counters"), raw);
        int afterPower = Math.max(0, reduced - roll.power());
        int afterRoll = Math.max(0, reduced - roll.total());
        int powerBlocked = Math.min(hp, reduced) - Math.min(hp, afterPower);
        int affixBlocked = Math.min(hp, afterPower) - Math.min(hp, afterRoll);
        int afterPath = CultivationPathCombat.protect(hit, raw, afterRoll, hp);
        return CultivationRules.takeDamage(player, afterPath, useSupplies).put("powerBlocked", powerBlocked)
                .put("affixBlocked", affixBlocked).put("markBlocked", markBlocked).put("accessoryBlocked", accessoryBlocked)
                .put("foodUsed", usedFood).put("blocked", blocked).put("wardBlocked", wardBlocked);
    }

    record Contributor(String actor, int damage, int luckWeight) { }
    record Loot(int herb, int beast, int[] catalysts, int stones, int food, int marrow, int forageHerb) {
        Loot(int herb, int beast, int[] catalysts, int stones, int food) {
            this(herb, beast, catalysts, stones, food, 0, 0);
        }

        JSONObject json() {
            return new JSONObject().put("herb", herb).put("beast", beast).put("catalysts", new JSONArray(catalysts))
                    .put("stones", stones).put("food", food).put("forageHerb", forageHerb)
                    .put("reagents", marrow == 0 ? new JSONObject() : new JSONObject().put("marrow", marrow));
        }
    }
    record Share(String actor, Loot loot) { }

    static Loot basePool(int realm, boolean elite) {
        return new Loot(elite ? 4 : 0, elite ? 12 : 4, new int[]{elite ? 3 : 1, 0, 0, 0},
                (elite ? 3 : 1) * CultivationRules.stoneRate(realm), elite ? 1 : 0, elite ? 0 : 1, 0);
    }

    /** 先按伤害取整，再分尾数。同余数按战斗、物品和账号共同生成的稳定顺序分配。 */
    static int[] split(List<Contributor> members, int pool, String draw) {
        final int total = members.stream().mapToInt(Contributor::damage).sum();
        final int[] counts = new int[members.size()], remainder = new int[members.size()];
        final UUID[] tie = new UUID[members.size()];
        final List<Integer> order = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            Contributor member = members.get(i);
            int scaled = Math.multiplyExact(member.damage, pool);
            counts[i] = scaled / total;
            remainder[i] = scaled % total;
            tie[i] = UUID.nameUUIDFromBytes((draw + ":" + member.actor).getBytes(StandardCharsets.UTF_8));
            order.add(i);
        }
        order.sort(Comparator.<Integer>comparingInt(i -> remainder[i]).reversed().thenComparing(i -> tie[i])
                .thenComparing(i -> members.get(i).actor));
        int leftover = pool - Arrays.stream(counts).sum();
        for (int i = 0; i < leftover; i++) counts[order.get(i)]++;
        return counts;
    }

    /** 普通寻珍的抽签区间含无奖部分，所有人合计最多一包。精英药引和兽粮各抽一人。 */
    private static int recipient(List<Contributor> members, int total, boolean treasure, RandomGenerator random) {
        int ticket = random.nextInt(treasure ? total * 100 : total);
        for (int i = 0; i < members.size(); i++) {
            Contributor member = members.get(i);
            ticket -= treasure ? member.luckWeight : member.damage;
            if (ticket < 0) return i;
        }
        return -1;
    }

    private static int eliteGrade(int roll) {
        for (int grade = 0; grade < ELITE_ODDS.length; grade++) {
            if (roll < ELITE_ODDS[grade]) return grade;
            roll -= ELITE_ODDS[grade];
        }
        throw new IllegalArgumentException("精英药引抽签超出范围");
    }

    static List<Share> distribute(JSONObject contributions, int realm, boolean elite, String fightId, RandomGenerator random) {
        List<Contributor> members = contributions.keySet().stream().sorted().map(actor -> {
            var row = contributions.getJSONObject(actor);
            return new Contributor(actor, row.getInt("damage"), row.getInt("luckWeight"));
        }).toList();
        if (members.isEmpty()) throw new IllegalStateException("无有效伤害");
        final var pool = basePool(realm, elite);
        final int total = members.stream().mapToInt(Contributor::damage).sum();
        int[] herb = split(members, pool.herb, fightId + ":herb"), beast = split(members, pool.beast, fightId + ":beast");
        int[] common = split(members, pool.catalysts[0], fightId + ":common"), stones = split(members, pool.stones, fightId + ":stones");
        int[] marrow = split(members, pool.marrow, fightId + ":marrow");
        int grade = elite ? eliteGrade(random.nextInt(100)) : 0;
        int rareOwner = grade > 0 ? recipient(members, total, false, random) : -1;
        int foodOwner = elite || random.nextInt(100) < NORMAL_FOOD_CHANCE ? recipient(members, total, false, random) : -1;
        int treasureOwner = elite ? -1 : recipient(members, total, true, random);
        final List<Share> shares = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            int[] catalysts = {common[i], 0, 0, 0};
            if (i == rareOwner) catalysts[grade]++;
            shares.add(new Share(members.get(i).actor, new Loot(herb[i], beast[i] + (i == treasureOwner ? TREASURE_BEAST : 0),
                    catalysts, stones[i], i == foodOwner ? 1 : 0, marrow[i], 0)));
        }
        return shares;
    }

    static ApiV3Exception denied(String message) {
        return new ApiV3Exception(409, "cultivation_world_conflict", message);
    }
}
