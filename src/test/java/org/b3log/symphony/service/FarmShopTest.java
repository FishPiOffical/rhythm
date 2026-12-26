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
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.FarmChallengeTest.*;
import static org.testng.Assert.*;

public class FarmShopTest {
    private static final List<String> CROPS = List.of("scallion", "lettuce", "radish", "tomato", "wheat", "rice");
    private static final int[] UNITS = {1, 2, 3, 5, 8, 12};

    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject order() {
        return new JSONObject().put("kinds", 3).put("pair", new JSONArray(List.of("scallion", "lettuce"))).put("total", 11);
    }

    static JSONObject answer(int... values) { return new JSONObject().put("counts", counts(values)); }

    private static JSONObject shop(TownFixture f) throws Exception { return f.state().getJSONObject("oldShop"); }

    // 独立按六个位置枚举，不借用服务端的配比表或称重算法。
    private static void fill(Map<Integer, List<JSONObject>> ways, int[] board, int start, int left, int kinds,
                             int total, int a, int b, int target) {
        if (left == 0) {
            if (board[a] > 0 && board[b] > 0 && kinds == target)
                ways.computeIfAbsent(total, unused -> new ArrayList<>()).add(counts(board));
            return;
        }
        for (int i = start; i < CROPS.size(); i++) {
            board[i]++;
            fill(ways, board, i, left - 1, kinds + (board[i] == 1 ? 1 : 0), total + UNITS[i], a, b, target);
            board[i]--;
        }
    }

    @Test
    public void everyOrderHasTwoSolutionsAndTheWholeBookIsBounded() {
        var farm = new JSONObject();
        var initial = FarmShop.view(farm);
        assertTrue(farm.isEmpty());
        var menu = initial.getJSONArray("menu");
        assertEquals(menu.length(), 45);
        for (int i = 0; i < CROPS.size(); i++) assertEquals(initial.getJSONObject("weights").getInt(CROPS.get(i)), UNITS[i]);
        var groups = new HashSet<String>();
        int orders = 0;
        for (Object value : menu) {
            var group = (JSONObject) value;
            int kinds = group.getInt("kinds");
            var pair = group.getJSONArray("pair");
            int a = CROPS.indexOf(pair.getString(0)), b = CROPS.indexOf(pair.getString(1));
            assertTrue(a >= 0 && a < b && kinds >= 3 && kinds <= 5 && groups.add(kinds + ":" + a + ":" + b));
            var ways = new HashMap<Integer, List<JSONObject>>();
            fill(ways, new int[6], 0, 6, 0, 0, a, b, kinds);
            var options = ways.keySet().stream().filter(n -> ways.get(n).size() >= 2).sorted().toList();
            assertEquals(group.getJSONArray("totals").toList(), options);
            assertTrue(group.getJSONArray("done").isEmpty());
            for (int n : options) {
                var topic = order().put("revision", 1).put("kinds", kinds).put("pair", pair).put("total", n);
                var layouts = ways.get(n);
                for (int i = 0; i < layouts.size(); i++) {
                    FarmShop.apply("shop-start", topic, farm, TownFixture.DAY);
                    FarmShop.apply("shop-first", answer().put("revision", 1).put("counts", layouts.get(i)), farm, TownFixture.DAY);
                    FarmShop.apply("shop-finish", answer().put("revision", 1)
                            .put("counts", layouts.get((i + 1) % layouts.size())), farm, TownFixture.DAY);
                }
                orders++;
            }
        }
        assertEquals(orders, 487);
        assertEquals(farm.keySet(), Set.of("oldShop"));
        assertTrue(farm.toString().length() < 5000);
        var saved = new JSONObject(farm.toString());
        var result = FarmShop.view(saved);
        assertTrue(result.isNull("active"));
        assertEquals(result.getJSONArray("pages").length(), 6);
        var summary = FarmShop.summary(saved);
        assertEquals(summary.getInt("completed"), orders);
        assertEquals(summary.getInt("total"), orders);
        for (Object item : result.getJSONArray("menu")) {
            var group = (JSONObject) item;
            assertTrue(group.getJSONArray("totals").similar(group.getJSONArray("done")));
        }
    }

    @Test
    public void requiresTwoDifferentSixSlotRecipesUnderTheSameOrder() throws Exception {
        try (var f = new TownFixture()) {
            assertTrue(shop(f).isNull("active"));
            assertTrue(f.selectSQL("SELECT * FROM farm").isEmpty());
            error(409, () -> f.act("shop-start", order()));
            f.act("open", new JSONObject());
            f.act("mix", mix());
            f.act("seed-join", FarmSeedFairTest.village(1));
            var before = f.state();
            assertFalse(f.stored().has("oldShop"));
            for (String action : List.of("shop-first", "shop-finish", "shop-leave"))
                error(409, () -> f.act(action, new JSONObject()));
            for (var body : List.of(order().put("kinds", "3"), order().put("kinds", 2), order().put("total", 10),
                    order().put("total", 11.1), order().put("total", JSONObject.NULL), order().put("ownerId", "2"),
                    order().put("pair", "lettuce"), order().put("pair", new JSONArray(List.of("lettuce", "lettuce"))),
                    order().put("pair", new JSONArray(List.of("berry", "lettuce"))),
                    order().put("pair", new JSONArray(List.of("scallion", "lettuce", "rice")))))
                error(422, () -> f.act("shop-start", body));
            f.act("shop-start", order().put("pair", new JSONArray(List.of("lettuce", "scallion"))));
            var active = shop(f).getJSONObject("active");
            assertTrue(active.isNull("first"));
            assertTrue(active.getJSONArray("pair").similar(order().getJSONArray("pair")));
            error(409, () -> f.act("shop-start", order()));
            error(409, () -> f.act("shop-finish", answer(4, 1, 0, 1)));
            for (var bad : List.of(answer(3, 2, 1), answer(5, 0, 0, 1), answer(1, 2, 2), answer(0, 5, 1),
                    answer(4, 1, 0, 1).put("total", 11), answer(4, 1, 0, 1).put("counts", true),
                    answer().put("counts", counts(4, 1, 0, 1).put("apple", 1)),
                    answer().put("counts", counts(4, 1, 0, 1).put("radish", 0))))
                error(422, () -> f.act("shop-first", bad));
            f.act("shop-first", answer(4, 1, 0, 1));
            assertTrue(shop(f).getJSONObject("active").getJSONObject("first").similar(counts(4, 1, 0, 1)));
            error(409, () -> f.act("shop-first", answer(3, 1, 2)));
            error(422, () -> f.act("shop-finish", answer(4, 1, 0, 1)));
            error(422, () -> f.act("shop-finish", answer(2, 2, 2)));
            error(422, () -> f.act("shop-leave", answer(3, 1, 2)));
            var choice = answer(3, 1, 2).put("revision", f.state().getInt("revision"));
            var saved = f.stored();
            f.failReceipt = true;
            try {
                f.farm.command(identity(), "shop-finish", "finish", choice);
                fail("回执失败不能收单");
            } catch (RepositoryException expected) {
                assertTrue(saved.similar(f.stored()));
            }
            f.failReceipt = false;
            f.farm.command(identity(), "shop-finish", "finish", choice);
            var finished = shop(f);
            assertTrue(finished.isNull("active"));
            var page = finished.getJSONArray("pages").getJSONObject(0);
            assertTrue(page.getJSONObject("first").similar(counts(4, 1, 0, 1)));
            assertTrue(page.getJSONObject("second").similar(counts(3, 1, 2)));
            f.act("shop-start", order());
            f.act("shop-first", answer(2, 3, 1));
            f.act("shop-leave", new JSONObject());
            assertTrue(shop(f).similar(finished));
            var after = f.state();
            for (String key : List.of("oldShop", "revision")) {
                before.remove(key);
                after.remove(key);
            }
            assertTrue(before.similar(after));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            var other = f.farm.state(f.second()).getJSONObject("oldShop");
            assertTrue(other.isNull("active") && other.getJSONArray("pages").isEmpty());
            assertTrue(other.similar(FarmShop.view(new JSONObject())));
        }
    }
}
