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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.testng.Assert.*;

public class TownShiftTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    // 只用交给玩家的题面解题，逐一排除六种摆法，不读取存档中的正确排列。
    static String solve(JSONObject board) {
        var options = new HashSet<>(ShiftBoard.ORDERS);
        for (var item : board.getJSONArray("clues")) {
            var clue = (JSONObject) item;
            int a = clue.getInt("a"), b = clue.getInt("b");
            options.removeIf(layout -> {
                var slots = layout.chars().map(n -> n - '0').boxed().toList();
                return switch (clue.getString("kind")) {
                    case "with" -> slots.get(a) != b;
                    case "without" -> slots.get(a) == b;
                    case "left" -> slots.indexOf(a) >= slots.indexOf(b);
                    case "near" -> Math.abs(slots.indexOf(a) - slots.indexOf(b)) != 1;
                    default -> throw new AssertionError(clue);
                };
            });
        }
        assertEquals(options.size(), 1, board.toString());
        assertFalse(options.contains(board.getString("layout")));
        return options.iterator().next();
    }

    @Test
    public void everySetOfCluesNeedsARealMoveAndHasOneSolution() {
        for (String order : ShiftBoard.ORDERS) {
            for (int i = 0; i < 6; i++) {
                for (boolean passed : List.of(false, true)) {
                    var board = ShiftBoard.draw(order, i, passed);
                    assertEquals(solve(board.view()), order);
                    assertEquals(board.clues().size(), passed ? 3 : 2);
                    for (int n = 0; n < board.clues().size(); n++) {
                        var fewer = new java.util.ArrayList<>(board.clues());
                        fewer.remove(n);
                        assertTrue(ShiftBoard.ORDERS.stream().filter(new ShiftBoard(board.layout(), fewer)::solved).count() > 1);
                    }
                    for (String value : ShiftBoard.ORDERS) assertEquals(board.solved(value), order.equals(value));
                    for (String invalid : List.of("0123", "00", "00x", "222", "")) assertFalse(board.solved(invalid));
                }
            }
        }
    }

    static JSONObject shift(TownStoryFixture f) throws Exception { return f.home().getJSONObject("shift"); }
    static JSONObject active(TownStoryFixture f) throws Exception { return shift(f).getJSONObject("active"); }
    static JSONObject start(TownStoryFixture f, String lead, String pick, String ticket) throws Exception {
        return f.input(false).put("lead", lead).put("pick", pick).put("ticket", ticket);
    }
    static JSONObject answer(TownStoryFixture f) throws Exception {
        return f.input(false).put("slots", solve(active(f).getJSONObject("board")));
    }
    private static void finish(TownStoryFixture f) throws Exception {
        f.send("shift-pass", answer(f));
        f.send("shift-serve", answer(f));
    }

    @Test
    public void soloCollectsAllNineWithEitherOpeningAndNoOtherGame() throws Exception {
        for (boolean listen : List.of(true, false)) {
            try (var f = new TownStoryFixture()) {
                assertTrue(shift(f).isNull("active"));
                assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
                for (int i = 0; i < 12; i++) {
                    String pick = (listen ? TownShift.GUESTS : TownShift.MAINS).get((i / 3) % 3);
                    f.send("shift-start", start(f, listen ? "listen" : "cook", pick, ""));
                    var first = active(f);
                    assertTrue(first.isNull("first"));
                    assertTrue(first.isNull("source"));
                    assertEquals(first.keySet(), Set.of("first", "board", "lead", "pick", "source"));
                    String slots = solve(first.getJSONObject("board"));
                    f.send("shift-pass", answer(f));
                    f.time += TownFixture.DAY;
                    assertEquals(active(f).getString("first"), slots);
                    f.send("shift-serve", answer(f));
                    var pages = shift(f).getJSONArray("pages");
                    assertEquals(pages.length(), Math.min(9, i + 1));
                    var page = pages.getJSONObject(pages.length() - 1);
                    assertEquals(page.getString(listen ? "guest" : "dish"), pick);
                    assertEquals(page.getString("day"), f.home().getString("day"));
                }
                assertTrue(shift(f).getJSONArray("seals").isEmpty());
                for (String table : List.of("wallet", "ledger", "player", "member", "stall", "farm", "pet", "drive"))
                    assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty());
            }
        }
    }

    @Test
    public void onlyServedOrdersOfThisActorCanStartAPartnerShift() throws Exception {
        try (var f = new TownStoryFixture()) {
            var stall = f.partnerOrder();
            var order = stall.getJSONObject("active");
            String ticket = order.getString("id");
            assertTrue(shift(f).getJSONArray("offers").isEmpty());
            error(409, () -> f.send("shift-start", start(f, "listen", "post", ticket)));
            var pending = new JSONObject(order.toString());
            PartnerStallService.respond(pending, "2", "stall-accept", new JSONObject(), f.time);
            sql(f.db, "UPDATE stall SET stateJson=? WHERE oId='1'", new JSONObject(stall.toString()).put("active", pending).toString());
            error(409, () -> f.send("shift-start", start(f, "listen", "post", ticket)));
            f.finishStall(stall);
            var offer = shift(f).getJSONArray("offers").getJSONObject(0);
            assertEquals(offer.keySet(), Set.of("ticket", "role", "dish", "stars"));
            assertEquals(offer.getString("role"), "runner");
            assertEquals(offer.getInt("stars"), 3);
            assertEquals(offer.getString("ticket"), ticket);
            error(422, () -> f.send("shift-start", start(f, "cook", "kelp-pot", ticket)));
            var begin = start(f, "cook", "clear-cup", ticket);
            error(409, () -> f.town.command(f.second(), "shift-start", "stranger", begin));
            // 双方有各自的同一张结单。开摊后其中一方取消，不会撤销另一方的进度或旧客单。
            sql(f.db, "INSERT INTO stall VALUES ('2',?)", stall.toString());
            assertEquals(f.town.state(f.second()).getJSONObject("shift").getJSONArray("offers")
                    .getJSONObject(0).getString("role"), "cook");
            f.town.command(f.second(), "shift-start", "theirStart", begin);
            f.send("shift-start", start(f, "listen", "post", ticket));
            f.town.command(f.second(), "shift-cancel", "theirStop", new JSONObject().put("revision", 1));
            assertEquals(active(f).getJSONObject("source").keySet(), Set.of("role", "dish", "stars"));
            assertEquals(f.selectSQL("SELECT stateJson FROM stall WHERE oId='1'").getFirst().getString("stateJson"), stall.toString());
            sql(f.db, "DELETE FROM stall WHERE oId='1'");
            finish(f);
            var page = shift(f).getJSONArray("pages").getJSONObject(0);
            assertEquals(page.getString("guest"), "post");
            assertEquals(page.getString("dish"), "clear-cup");
            assertEquals(shift(f).getJSONArray("seals").getJSONObject(0).getString("role"), "runner");
            var other = f.town.state(f.second()).getJSONObject("shift");
            assertTrue(other.isNull("active") && other.getJSONArray("pages").isEmpty() && other.getJSONArray("seals").isEmpty());
        }
    }

    private static JSONObject serve(boolean runner, String dish, long now) {
        String customer = PartnerStallService.MENU.entrySet().stream()
                .filter(e -> e.getValue().contains(dish)).findFirst().orElseThrow().getKey();
        String cook = runner ? "2" : "1";
        var order = PartnerStallService.invite(runner ? "1" : "2", cook, "甲", "乙", "2/link",
                new JSONObject().put("customer", customer).put("cards", new JSONArray().put("cup").put("kelp")), now);
        PartnerStallService.respond(order, cook, "stall-accept", new JSONObject(), now);
        PartnerStallService.respond(order, cook, "stall-serve", new JSONObject().put("dish", dish), now);
        return order;
    }

    @Test
    public void firstSignatureSurvivesRepeatsAndOnlyTheMostRecentServingIsClaimable() throws Exception {
        try (var f = new TownStoryFixture()) {
            var stall = f.partnerOrder();
            f.finishStall(stall);
            var initial = stall.getJSONObject("last");
            String original = initial.getString("id");
            // 模拟升级前的首制菜谱和后来完成的同菜换位客单。
            stall.remove("shiftOrders");
            var next = serve(false, "clear-cup", f.time);
            stall.put("last", next);
            sql(f.db, "UPDATE stall SET stateJson=?", stall.toString());
            assertEquals(shift(f).getJSONArray("offers").getJSONObject(0).getString("role"), "cook");
            error(409, () -> f.send("shift-start", start(f, "listen", "herb", original)));
            PartnerStallService.finish(stall, new JSONObject().put("status", "declined"));
            sql(f.db, "UPDATE stall SET stateJson=?", stall.toString());
            assertEquals(shift(f).getJSONArray("offers").getJSONObject(0).getString("ticket"), next.getString("id"));
            for (boolean runner : List.of(false, true, false)) {
                for (String dish : TownShift.MAINS) {
                    var order = serve(runner, dish, f.time);
                    PartnerStallService.finish(stall, order);
                    sql(f.db, "UPDATE stall SET stateJson=?", stall.toString());
                    f.send("shift-start", start(f, "cook", dish, order.getString("id")));
                    finish(f);
                }
            }
            assertEquals(shift(f).getJSONArray("offers").length(), 3);
            assertEquals(shift(f).getJSONArray("seals").length(), 6);
            assertEquals(shift(f).getJSONArray("pages").length(), 9);
            assertEquals(stall.getJSONObject("recipes").getJSONObject("clear-cup").getString("id"), original);
            var forged = new JSONObject(initial.toString()).put("runner", "3").put("cook", "4");
            stall.put("shiftOrders", new JSONObject().put("clear-cup", forged));
            sql(f.db, "UPDATE stall SET stateJson=?", stall.toString());
            error(409, () -> f.send("shift-start", start(f, "listen", "herb", original)));
        }
    }

    @Test
    public void strictShapesOrderRollbackAndUnknownResultRecovery() throws Exception {
        try (var f = new TownStoryFixture()) {
            error(422, () -> f.send("shift-start", start(f, "listen", "clear-cup", "")));
            error(422, () -> f.send("shift-start", start(f, "prep", "boat", "")));
            error(422, () -> f.send("shift-start", start(f, "listen", "boat", " 1")));
            error(422, () -> f.send("shift-start", start(f, "listen", "boat", "").put("peer", "2")));
            error(422, () -> f.send("shift-start", start(f, "listen", "boat", "").put("stars", 3)));
            var in = start(f, "listen", "boat", "");
            f.town.command(identity(), "shift-start", "start", in);
            f.town.command(identity(), "shift-start", "start", in);
            error(409, () -> f.send("shift-start", in));
            error(409, () -> f.send("shift-start", start(f, "listen", "herb", "")));
            error(409, () -> f.send("shift-serve", answer(f)));
            var bad = active(f).getJSONObject("board").getString("layout");
            for (String slots : List.of(bad, "000", "0", "１２３", "210 ")) {
                error(422, () -> f.send("shift-pass", answer(f).put("slots", slots)));
            }
            f.send("shift-pass", answer(f));
            error(409, () -> f.send("shift-pass", answer(f)));
            var ready = active(f);
            f.send("pinwheel", f.input(false).put("place", true));
            assertTrue(ready.similar(active(f)));
            var done = answer(f);
            f.failReceipt = true;
            expectThrows(RepositoryException.class, () -> f.town.command(identity(), "shift-serve", "finish", done));
            assertTrue(ready.similar(active(f)));
            f.failReceipt = false;
            f.town.command(identity(), "shift-serve", "finish", done);
            f.town.command(identity(), "shift-serve", "finish", done);
            assertEquals(f.home().getInt("revision"), 4);
            var pages = shift(f).getJSONArray("pages");
            f.send("shift-start", start(f, "cook", "kelp-pot", ""));
            f.send("shift-cancel", f.input(false));
            assertTrue(pages.similar(shift(f).getJSONArray("pages")));
            error(409, () -> f.send("shift-cancel", f.input(false)));
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "shift-serve", "finish", done));
        }
    }

    @Test
    public void cannotProjectInvalidSavedMenusOrUnexpectedPrivateFields() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.send("shift-start", start(f, "cook", "clear-cup", ""));
            var saved = f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson");
            for (String key : List.of("first", "second", "lead", "passed", "pick", "secret", "variant", "source")) {
                var broken = new JSONObject(saved);
                broken.getJSONObject("shift").getJSONObject("active").put(key, "bad");
                sql(f.db, "UPDATE town SET stateJson=?", broken.toString());
                assertThrows(RuntimeException.class, f::home);
            }
        }
    }
}
