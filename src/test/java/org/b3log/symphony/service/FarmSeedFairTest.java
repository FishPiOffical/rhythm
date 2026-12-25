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
import org.json.JSONObject;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.FarmChallengeTest.*;
import static org.b3log.symphony.service.FarmPuzzleRules.*;
import static org.testng.Assert.*;

public class FarmSeedFairTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject village(int n) {
        return new JSONObject().put("seedSource", "village").put("number", n);
    }

    static JSONObject rotate(int a, String x, int b, String y) {
        return new JSONObject().put("firstPlot", a).put("firstCrop", x).put("secondPlot", b).put("secondCrop", y);
    }

    static JSONObject keep(int top, int bottom) {
        return new JSONObject().put("top", top).put("bottom", bottom);
    }

    static JSONObject gold() { return rotate(3, "scallion", 6, "scallion"); }
    static JSONObject plain() { return rotate(3, "scallion", 1, "wheat"); }

    private static JSONObject fair(TownFixture f) throws Exception {
        return f.state().getJSONObject("seedFair");
    }

    private static void peer(TownFixture f, String action, JSONObject input) throws Exception {
        var revision = f.farm.state(f.second()).getInt("revision");
        f.farm.command(f.second(), action, UUID.randomUUID().toString(), input.put("revision", revision));
    }

    private static JSONObject peerFair(TownFixture f) throws Exception {
        return f.farm.state(f.second()).getJSONObject("seedFair");
    }

    private static JSONObject ticket(TownFixture f) throws Exception {
        var item = f.farm.challenges(f.second(), 1).getJSONArray("items").getJSONObject(0);
        return new JSONObject().put("seedSource", "friend").put("ownerId", item.getString("ownerId"))
                .put("issue", item.getString("issue"));
    }

    // 独立枚举所有六格起点、可用后茬、六种合法留种，避免以被测函数的结果充当答案。
    @Test
    public void allSamplesAndAllSixPlotSourcesAreSolvable() {
        var after = Map.of("scallion", List.of("lettuce", "wheat"), "lettuce", List.of("radish", "tomato"),
                "radish", List.of("scallion", "rice"), "tomato", List.of("wheat"),
                "wheat", List.of("radish"), "rice", List.of("scallion", "tomato"));
        var prices = Map.of("scallion", 1, "lettuce", 2, "radish", 3, "tomato", 5, "wheat", 8, "rice", 12);
        var layouts = new HashSet<Layout>();
        var attainable = new HashSet<String>();
        var samples = practice(Goal.COST).stream().map(Problem::start).toList();
        for (int n = 0; n < 117649; n++) {
            var digits = new int[6];
            int value = n, total = 0;
            for (int i = 0; i < 6; i++) {
                total += digits[i] = value % 7;
                value /= 7;
            }
            if (total != 6) continue;
            var start = layout(counts(digits));
            assertTrue(layouts.add(start));
            var plots = FarmSeedFair.plots(start);
            int floor = Integer.MAX_VALUE;
            var goldCrops = new HashSet<String>();
            for (int a = 0; a < 6; a++) for (int b = 0; b < a; b++) {
                for (String x : after.get(plots.get(a))) for (String y : after.get(plots.get(b))) {
                    var board = new ArrayList<>(plots);
                    board.set(a, x);
                    board.set(b, y);
                    int full = board.stream().mapToInt(prices::get).sum();
                    int best = Integer.MAX_VALUE;
                    for (int top = 0; top < 3; top++) for (int low = 3; low < 6; low++) {
                        if (low == top + 3) continue;
                        int paid = full - prices.get(board.get(top)) - prices.get(board.get(low));
                        assertEquals(FarmSeedFair.cost(board, top + 1, low + 1), paid);
                        best = Math.min(paid, best);
                    }
                    assertEquals(FarmSeedFair.budget(board), best);
                    if (best < floor) goldCrops.clear();
                    if (best <= floor) {
                        goldCrops.add(x);
                        goldCrops.add(y);
                        floor = best;
                    }
                }
            }
            assertEquals(FarmSeedFair.floor(plots), floor);
            if (samples.contains(start)) attainable.addAll(goldCrops);
        }
        assertEquals(layouts.size(), 462);
        assertEquals(attainable, after.keySet(), "无需好友或自家题材也能集齐六种金印");
        assertEquals(samples.size(), 380);
        for (var sample : samples) assertTrue(layouts.remove(sample));
    }

    @Test
    public void completingAllVillageBagsWrapsWithoutTouchingRealRecipes() throws Exception {
        var farm = new JSONObject();
        FarmSeedFair.Published local = (owner, issue) -> { throw new AssertionError("街坊种袋不应读取好友"); };
        var samples = practice(Goal.COST);
        long now = GardenWalletService.start(java.time.LocalDate.of(2026, 12, 25));
        for (int i = 1; i <= samples.size(); i++) {
            FarmSeedFair.apply("seed-join", village(i).put("revision", i), farm, now, local);
            var plots = FarmSeedFair.plots(samples.get(i - 1).start());
            var choices = SEEDS.stream().map(FarmRules.Crop::id).toList();
            var x = choices.stream().filter(c -> FarmTrial.rotationDish(plots.get(0), c) != null).findFirst().orElseThrow();
            var y = choices.stream().filter(c -> FarmTrial.rotationDish(plots.get(5), c) != null).findFirst().orElseThrow();
            FarmSeedFair.apply("seed-rotate", rotate(1, x, 6, y).put("revision", i), farm, now, local);
            var board = new ArrayList<>(plots);
            board.set(0, x);
            board.set(5, y);
            var run = FarmSeedFair.view(farm, local).getJSONObject("active");
            assertEquals(run.getJSONArray("rotated").toList(), board);
            var keep = new JSONObject();
            for (int t = 1; t <= 3; t++) for (int b = 4; b <= 6; b++) {
                if (t + 3 != b && FarmSeedFair.cost(board, t, b) == run.getInt("budget")) keep = keep(t, b);
            }
            FarmSeedFair.apply("seed-finish", keep.put("revision", i), farm, now, local);
        }
        var end = FarmSeedFair.view(farm, local);
        assertEquals(end.getInt("number"), 1);
        assertEquals(end.getJSONArray("pages").length(), 6);
        assertEquals(farm.keySet(), Set.of("seedFair"));
    }

    @Test
    public void validatesPhasesAndRestoresWithoutTouchingAnyActualCrops() throws Exception {
        try (var f = new TownFixture()) {
            assertTrue(fair(f).isNull("active"));
            assertTrue(f.selectSQL("SELECT * FROM farm").isEmpty());
            error(409, () -> f.act("seed-join", village(1)));
            f.act("open", new JSONObject());
            var before = f.state();
            assertFalse(f.stored().has("seedFair"));
            var initial = fair(f);
            assertEquals(initial.getJSONArray("sample").toList(),
                    List.of("scallion", "lettuce", "radish", "scallion", "lettuce", "radish"));
            error(409, () -> f.act("seed-rotate", gold()));
            error(409, () -> f.act("seed-leave", new JSONObject()));
            error(409, () -> f.act("seed-join", village(2)));
            for (var input : List.of(village(1).put("floor", 1), village(0), village(381), village(1).put("number", "1"),
                    new JSONObject().put("seedSource", "own").put("batch", 1), new JSONObject().put("seedSource", "other")))
                error(422, () -> f.act("seed-join", input));
            f.act("seed-join", village(1));
            error(409, () -> f.act("seed-join", village(1)));
            error(409, () -> f.act("seed-finish", keep(1, 5)));
            var run = fair(f).getJSONObject("active");
            assertTrue(run.getJSONArray("plots").similar(initial.getJSONArray("sample")));
            assertEquals(run.getInt("floor"), 5);
            assertTrue(run.isNull("rotated") && run.isNull("budget"));
            for (var move : List.of(gold().put("budget", 5), gold().put("firstPlot", 6), gold().put("secondPlot", 7),
                    gold().put("firstPlot", 0), gold().put("firstCrop", "berry"), gold().put("firstCrop", "radish"),
                    gold().put("secondCrop", "wheat"), gold().put("secondPlot", JSONObject.NULL)))
                error(422, () -> f.act("seed-rotate", move));
            f.act("seed-rotate", plain());
            assertEquals(fair(f).getJSONObject("active").getInt("budget"), 6);
            error(409, () -> f.act("seed-rotate", rotate(1, "wheat", 3, "scallion")));
            f.act("seed-rotate", gold());
            assertEquals(fair(f).getJSONObject("active").getInt("budget"), 5);
            for (var pair : List.of(keep(2, 5), keep(1, 6), keep(3, 1), keep(4, 3), keep(1, 5).put("gold", true)))
                error(422, () -> f.act("seed-finish", pair));
            error(422, () -> f.act("seed-leave", keep(1, 5)));
            var choice = keep(1, 5).put("revision", f.state().getInt("revision"));
            var saved = f.stored();
            f.failReceipt = true;
            try {
                f.farm.command(identity(), "seed-finish", "win", choice);
                fail("回执失败不能盖印");
            } catch (RepositoryException expected) {
                assertTrue(saved.similar(f.stored()));
            }
            f.failReceipt = false;
            var receipt = f.farm.command(identity(), "seed-finish", "win", choice);
            assertTrue(receipt.similar(f.farm.command(identity(), "seed-finish", "win", choice)));
            error(409, () -> f.farm.command(identity(), "seed-finish", "again", choice));
            error(409, () -> f.act("seed-finish", keep(1, 5)));
            var done = fair(f);
            assertTrue(done.isNull("active"));
            assertEquals(done.getInt("number"), 2);
            assertEquals(done.getJSONArray("seals").length(), 1);
            assertTrue(done.getJSONArray("seals").getJSONObject(0).getBoolean("gold"));
            assertEquals(done.getJSONArray("pages").length(), 1);
            var page = done.getJSONArray("pages").getJSONObject(0);
            assertEquals(page.getInt("cost"), 5);
            assertTrue(page.getBoolean("gold"));
            f.act("seed-join", village(2));
            f.act("seed-leave", new JSONObject());
            assertTrue(fair(f).similar(done));
            var after = f.state();
            for (String key : List.of("seedFair", "revision")) {
                before.remove(key);
                after.remove(key);
            }
            assertTrue(before.similar(after));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void ownProofHistoryAndGoldUpgrade() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            f.act("mix", mix());
            var own = new JSONObject().put("seedSource", "own").put("batch", 1);
            error(422, () -> f.act("seed-join", own));
            f.time += TownFixture.DAY;
            f.act("harvest", new JSONObject().put("plot", 0));
            var original = f.state().getJSONObject("puzzles");
            error(422, () -> f.act("seed-join", own.put("batch", 2)));
            own.put("batch", 1);
            for (int i = 0; i < 8; i++) {
                f.act("seed-join", own);
                assertEquals(fair(f).getJSONObject("active").getString("source"), "own");
                f.act("seed-rotate", i == 1 ? gold() : plain());
                f.act("seed-finish", i == 1 ? keep(1, 5) : keep(1, 6));
                var stamps = fair(f).getJSONArray("seals");
                assertEquals(stamps.length(), 2);
                assertEquals(stamps.getJSONObject(0).getString("crop"), "scallion");
                assertEquals(stamps.getJSONObject(0).getBoolean("gold"), i >= 1);
                assertFalse(stamps.getJSONObject(1).getBoolean("gold"));
            }
            var done = fair(f);
            assertEquals(done.getInt("number"), 1);
            assertEquals(done.getJSONArray("pages").length(), 6);
            for (var entry : done.getJSONArray("pages")) assertFalse(((JSONObject) entry).getBoolean("gold"));
            assertTrue(original.similar(f.state().getJSONObject("puzzles")));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void requiresCurrentIssueAndBothFollowsAtEveryStep() throws Exception {
        try (var f = new TownFixture()) {
            author(f);
            peer(f, "open", new JSONObject());
            sql(f.db, "INSERT INTO follow VALUES ('2','1',0),('1','2',0)");
            f.act("puzzle-share", new JSONObject());
            var friend = ticket(f);
            error(422, () -> f.act("seed-join", friend));
            error(422, () -> peer(f, "seed-join", new JSONObject(friend.toString()).put("issue", "")));
            f.act("puzzle-hide", new JSONObject());
            error(409, () -> peer(f, "seed-join", friend));
            f.act("puzzle-share", new JSONObject());
            error(409, () -> peer(f, "seed-join", friend));
            var next = ticket(f);
            var expired = new JSONObject().put("source", "friend").put("expired", true);
            for (String id : List.of("1", "2")) {
                peer(f, "seed-join", next);
                sql(f.db, "DELETE FROM follow WHERE followerId=?", id);
                assertTrue(peerFair(f).getJSONObject("active").similar(expired));
                error(409, () -> peer(f, "seed-rotate", gold()));
                peer(f, "seed-leave", new JSONObject());
                error(409, () -> peer(f, "seed-join", next));
                sql(f.db, "INSERT INTO follow VALUES (?,?,0)", id, "1".equals(id) ? "2" : "1");
            }
            var author = f.stored();
            assertTrue(f.farm.friends(f.second(), 1).getJSONArray("items").isEmpty());
            peer(f, "seed-join", next);
            peer(f, "seed-rotate", gold());
            var active = peerFair(f).getJSONObject("active");
            assertEquals(active.keySet(), Set.of("source", "floor", "budget", "plots", "rotated"));
            assertEquals(active.getInt("budget"), 5);
            var raw = new JSONObject(f.selectSQL("SELECT stateJson FROM farm WHERE oId='2'").getFirst().getString("stateJson"));
            assertEquals(raw.getJSONObject("seedFair").getJSONObject("active").keySet(), Set.of("source", "ownerId", "issue", "moves"));
            sql(f.db, "UPDATE u SET userStatus=1 WHERE oId='1'");
            assertTrue(peerFair(f).getJSONObject("active").similar(expired));
            error(409, () -> peer(f, "seed-finish", keep(1, 5)));
            sql(f.db, "UPDATE u SET userStatus=0 WHERE oId='1'");
            assertTrue(f.stored().similar(author));
            f.act("puzzle-hide", new JSONObject());
            assertTrue(peerFair(f).getJSONObject("active").similar(expired));
            f.act("puzzle-share", new JSONObject());
            assertTrue(peerFair(f).getJSONObject("active").similar(expired));
            error(409, () -> peer(f, "seed-finish", keep(1, 5)));
            assertTrue(peerFair(f).getJSONArray("pages").isEmpty());
            peer(f, "seed-leave", new JSONObject());
            var latest = ticket(f);
            peer(f, "seed-join", latest);
            peer(f, "seed-rotate", gold());
            peer(f, "seed-finish", keep(1, 5));
            var done = peerFair(f);
            assertEquals(done.getJSONArray("pages").getJSONObject(0).keySet(), Set.of("plots","top","bottom","cost","gold","day"));
            assertTrue(done.isNull("active"));
            assertEquals(done.getInt("number"), 1);
            assertFalse(done.toString().contains(latest.getString("issue")));
            assertTrue(f.farm.challenges(f.second(), 1).getJSONArray("items").getJSONObject(0).isNull("answer"));
            assertTrue(fair(f).getJSONArray("pages").isEmpty());
            f.act("puzzle-hide", new JSONObject());
            sql(f.db, "DELETE FROM follow");
            assertTrue(peerFair(f).similar(done));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }
}
