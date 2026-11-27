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

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** 复活、有效伤害及奖池分配可离线重复验证。 */
public final class CultivationWorldTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        for (int r = 0; r < 9; r++) {
            check(CultivationWorld.catalog().getJSONArray("regions").getJSONObject(r).getInt("id") == r);
            for (boolean elite : List.of(false, true)) {
                var row = new JSONObject().put("generation", 7).put("hp", 0).put("respawnAt", 2000);
                var dead = CultivationWorld.monster(row, r, elite, 1999);
                check(dead.getInt("generation") == 7 && dead.getInt("hp") == 0 && dead.getLong("respawnAt") == 2000);
                var alive = CultivationWorld.monster(row, r, elite, 2000);
                check(alive.getInt("generation") == 8 && alive.getInt("hp") == CultivationWorld.maxHp(r, elite));
                check(row.getInt("generation") == 7);
            }
        }

        var hits = new JSONObject();
        CultivationWorld.contribute(hits, "21", 10, 40);
        CultivationWorld.contribute(hits, "21", 20, 0);
        CultivationWorld.contribute(hits, "8", 69, 0);
        CultivationWorld.contribute(hits, "9", 1, 10);
        check(hits.getJSONObject("21").getInt("damage") == 30 && hits.getJSONObject("21").getInt("luckWeight") == 400);
        var members = List.of(new CultivationWorld.Contributor("8", 69, 0),new CultivationWorld.Contributor("21", 30, 400),
                new CultivationWorld.Contributor("9", 1, 10));
        check(Arrays.equals(CultivationWorld.split(members, 100), new int[]{69, 30, 1}));
        check(Arrays.equals(CultivationWorld.split(members, 5), new int[]{3, 2, 0}));
        var fullLuck = new JSONObject();
        hits.keySet().forEach(id -> CultivationWorld.contribute(fullLuck, id, hits.getJSONObject(id).getInt("damage"), 100));
        for (int seed = 0; seed < 512; seed++) {
            var ordinary = CultivationWorld.distribute(fullLuck, 0, false, new Random(seed));
            check(ordinary.stream().mapToInt(CultivationWorld.Share::main).sum() == 5);
            check(ordinary.stream().mapToInt(CultivationWorld.Share::stones).sum() == 60);
            check(ordinary.stream().mapToInt(s -> s.catalysts()[0]).sum() == 5);
            var baseline = CultivationWorld.distribute(hits, 8, true, new Random(seed));
            var boosted = CultivationWorld.distribute(fullLuck, 8, true, new Random(seed));
            check(boosted.stream().mapToInt(CultivationWorld.Share::stones).sum() == 1800);
            check(boosted.stream().mapToInt(CultivationWorld.Share::main).sum() == 16);
            check(boosted.stream().mapToInt(s -> s.catalysts()[0]).sum() == 8);
            check(boosted.stream().mapToInt(s -> Arrays.stream(s.catalysts(), 1, 4).sum()).sum() <= 1);
            for (int i = 0; i < baseline.size(); i++) {
                check(Arrays.equals(baseline.get(i).catalysts(), boosted.get(i).catalysts()));
            }
        }
        System.out.println("PASS: nine regions, generation expiry, proportional shares, weighted treasure and independent elite pool");
    }
}
