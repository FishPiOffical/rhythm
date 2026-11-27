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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.random.RandomGenerator;

/** 地图、魔兽世代和共享奖池规则；调用方负责当前战斗的行锁和发奖事务。 */
final class CultivationWorld {
    static final int SIZE = 5;
    static final int GUILD_LIMIT = 20;
    static final long MINUTE = 60_000L;
    static final String[] NORMAL = {"竹影狼","云纹鹿","赤羽鸮","沼泽鳞鳄","逐光豹","虚空蝠","星沙鳐","霜翎鹤","守阙石兽"};
    static final String[] ELITE = {"碧鬃狼王","云顶金猿","焰冠鸾鸟","碧水蛟","流光麟","太虚蜃龙","星渊鲸","九霄雷鹏","天门雷麒"};
    static final String[] THEMES = {"百草堂","听涛阁","观星台"};
    static final String[] RECIPES = {"青叶留香丹","沧浪凝珠丹","星纹夜明丹"};
    static final int THEME_STONES = 120, THEME_MAIN = 6;

    private CultivationWorld() { }

    static String regionName(int region) {
        return CultivationRules.mapName(region);
    }

    static JSONObject catalog() {
        final JSONArray regions = new JSONArray(), themes = new JSONArray();
        for (int id = 0; id < NORMAL.length; id++) {
            regions.put(new JSONObject().put("id", id).put("name", regionName(id))
                    .put("width", SIZE).put("height", SIZE).put("ordinaryName", NORMAL[id]).put("eliteName", ELITE[id])
                    .put("source", "普通魔兽和药脉产同阶主材、普通药引，区域精英还有机会掉落精制、珍稀或极品药引"));
        }
        for (int id = 0; id < THEMES.length; id++) {
            themes.put(new JSONObject().put("id", id).put("name", THEMES[id]).put("recipe", RECIPES[id])
                    .put("costStones", THEME_STONES).put("costMain", THEME_MAIN));
        }
        return new JSONObject().put("regions", regions).put("themes", themes);
    }

    static int maxHp(final int region, final boolean elite) {
        return (region + 1) * (elite ? 480 : 100);
    }

    /** 复活投影与写入在同一规则下取下一代编号；只读刷新不会制造下一代掉落。 */
    static JSONObject monster(final JSONObject row, final int realm, final boolean elite, final long now) {
        final int full = maxHp(realm, elite);
        final boolean respawn = row.getInt("hp") == 0 && row.getLong("respawnAt") <= now;
        return new JSONObject().put("target", elite ? "elite" : "normal").put("name", elite ? ELITE[realm] : NORMAL[realm])
                .put("x", elite ? 3 : 1).put("y", elite ? 3 : 1).put("generation", row.getInt("generation") + (respawn ? 1 : 0))
                .put("hp", respawn ? full : row.getInt("hp")).put("maxHp", full).put("respawnAt", respawn ? 0 : row.getLong("respawnAt"));
    }

    static void contribute(JSONObject contributions, String actor, int effectiveDamage, int luck) {
        final JSONObject prior = contributions.optJSONObject(actor);
        int previousDamage = prior == null ? 0 : prior.getInt("damage");
        int previousLuck = prior == null ? 0 : prior.getInt("luckWeight");
        contributions.put(actor, new JSONObject().put("damage", previousDamage + effectiveDamage)
                .put("luckWeight", previousLuck + effectiveDamage * luck));
    }

    record Contributor(String actor, int damage, int luckWeight) { }
    record Share(String actor, int main, int[] catalysts, int stones) {
        JSONObject json() {
            return new JSONObject().put("main", main).put("catalysts", new JSONArray(catalysts)).put("stones", stones);
        }
    }

    /** 最大余数法分光整个公池；同余数时按账号稳定排序。 */
    static int[] split(List<Contributor> members, int pool) {
        int total = members.stream().mapToInt(Contributor::damage).sum();
        int[] counts = new int[members.size()];
        int[] remainder = new int[members.size()];
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            int scaled = members.get(i).damage * pool;
            counts[i] = scaled / total;
            remainder[i] = scaled % total;
            order.add(i);
        }
        order.sort(Comparator.<Integer>comparingInt(i -> remainder[i]).reversed().thenComparing(i -> members.get(i).actor));
        int leftover = pool - Arrays.stream(counts).sum();
        for (int i = 0; i < leftover; i++) counts[order.get(i)]++;
        return counts;
    }

    /** 精英稀有药引从独立公共掉落池按有效伤害抽一次，不接受寻珍加成。 */
    static List<Share> distribute(JSONObject contributions, int realm, boolean elite, RandomGenerator random) {
        List<Contributor> members = contributions.keySet().stream().sorted().map(actor -> {
            var row = contributions.getJSONObject(actor);
            return new Contributor(actor, row.getInt("damage"), row.getInt("luckWeight"));
        }).toList();
        if (members.isEmpty()) throw new IllegalStateException("无有效伤害");
        int[] main = split(members, elite ? 16 : 5);
        int[] ordinary = split(members, elite ? 8 : 2);
        int[] stones = split(members, (elite ? 200 : 60) * (realm + 1));
        int specialGrade = 0;
        if (elite) {
            int roll = random.nextInt(100);
            specialGrade = roll < 2 ? 3 : roll < 12 ? 2 : roll < 45 ? 1 : 0;
        }
        int winningIndex = -1;
        if (specialGrade > 0) {
            int ticket = random.nextInt(members.stream().mapToInt(Contributor::damage).sum());
            for (int i = 0; i < members.size(); i++) {
                ticket -= members.get(i).damage;
                if (ticket < 0) { winningIndex = i; break; }
            }
        }
        final List<Share> shares = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            Contributor member = members.get(i);
            int[] catalysts = {ordinary[i], 0, 0, 0};
            if (!elite && member.luckWeight > 0) {
                // 普通材料结算只有一次个人追抽，按其有效攻击期间的药效加权。
                if (random.nextInt(member.damage * 100) < member.luckWeight) catalysts[0]++;
            }
            if (i == winningIndex) catalysts[specialGrade]++;
            shares.add(new Share(member.actor, main[i], catalysts, stones[i]));
        }
        return shares;
    }

    static ApiV3Exception denied(String message) {
        return new ApiV3Exception(409, "cultivation_world_conflict", message);
    }
}
