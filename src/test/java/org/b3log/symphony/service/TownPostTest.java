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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class TownPostTest {
    private static final List<String> LETTERS = List.of("lantern", "reed", "swallow", "patch", "color",
            "sequel", "spring", "glaze", "song");
    private static final List<String> RECIPIENTS = List.of("maker", "sailor", "kite", "tailor", "painter",
            "teller", "picker", "potter", "musician");

    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    // 只根据玩家拿到的格子试走，不读取服务端路径模板或预设答案。
    private static final List<String> SIDES = List.of("NS", "EW", "NE", "ES", "SW", "WN");
    private static boolean trace(int cell, char enter, int end, char[] tiles, int seen) {
        if (cell < 0 || cell >= 6 || (seen & (1 << cell)) != 0) return false;
        int original = tiles[cell] - '0';
        for (int part = 0; part < 6; part++) {
            if ((part < 2) != (original < 2)) continue;
            var sides = SIDES.get(part);
            int i = sides.indexOf(enter);
            if (i < 0) continue;
            int visited = seen | (1 << cell);
            tiles[cell] = (char) ('0' + part);
            boolean found = switch (sides.charAt(1 - i)) {
                case 'W' -> cell % 2 == 1 && trace(cell - 1, 'E', end, tiles, visited);
                case 'N' -> trace(cell - 2, 'S', end, tiles, visited);
                case 'S' -> trace(cell + 2, 'N', end, tiles, visited);
                default -> cell == end || (cell % 2 == 0 && trace(cell + 1, 'W', end, tiles, visited));
            };
            if (found) return true;
        }
        tiles[cell] = (char) ('0' + original);
        return false;
    }

    static String solve(JSONObject side) {
        char[] tiles = side.getString("tiles").toCharArray();
        assertTrue(trace(side.getInt("entry") * 2 - 2, 'W', side.getInt("exit") * 2 - 1, tiles, 0));
        return new String(tiles);
    }

    @Test
    public void everyMapNeedsARealTurnAndCanBeSolvedFromPublicTiles() {
        for (int number = 0; number < 9000; number++) {
            for (boolean car : List.of(true, false)) {
                var west = PostRoad.draw(number, car, false);
                var east = PostRoad.draw(number, car, true);
                assertEquals(west.exit(), car ? 1 : 3);
                assertEquals(east.entry(), west.exit());
                for (var board : List.of(west, east)) {
                    assertFalse(board.connected(board.tiles()));
                    String answer = solve(board.view(board.tiles()));
                    assertTrue(board.connected(answer));
                    for (int i = 0; i < 6; i++) {
                        String forged = answer.substring(0, i) + (answer.charAt(i) < '2' ? "4" : "0") + answer.substring(i + 1);
                        assertFalse(board.connected(forged));
                    }
                }
            }
        }
        // 允许换一条连通的路，不能从右边缘绕到下一排左边，或错误接入其他出口。
        var straight = new PostRoad(1, 1, "000000");
        assertTrue(straight.connected("110000"));
        assertTrue(straight.connected("111111"));
        assertFalse(new PostRoad(1, 2, "000000").connected("111111"));
        assertFalse(straight.connected("11111x"));
    }

    static JSONObject post(TownStoryFixture f) throws Exception { return f.home().getJSONObject("post"); }
    static JSONObject trip(TownStoryFixture f) throws Exception { return post(f).getJSONObject("active"); }
    static JSONObject start(TownStoryFixture f, String letter, String car) throws Exception {
        return f.input(false).put("letter", letter).put("car", car);
    }
    static JSONObject stamp(TownStoryFixture f, int index) throws Exception {
        var side = trip(f).getJSONArray("banks").getJSONObject(index);
        return f.input(false).put("bank", index == 0 ? "west" : "east").put("tiles", solve(side));
    }
    static JSONObject give(TownStoryFixture f, String recipient) throws Exception {
        return f.input(false).put("recipient", recipient);
    }
    private static void finish(TownStoryFixture f, String recipient) throws Exception {
        f.send("post-stamp", stamp(f, 0));
        f.send("post-stamp", stamp(f, 1));
        f.send("post-give", give(f, recipient));
    }

    @Test
    public void firstWalkResumesAndFindsTheRecipientWithoutAnyOtherSave() throws Exception {
        try (var f = new TownStoryFixture()) {
            assertTrue(post(f).isNull("active"));
            assertTrue(post(f).isNull("idleCar"));
            assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
            f.send("post-start", start(f, "lantern", ""));
            var start = trip(f);
            assertEquals(start.getInt("stamps"), 0);
            assertFalse(start.has("number"));
            assertTrue(f.town.state(f.second()).getJSONObject("post").isNull("active"));
            error(409, () -> f.send("post-start", start(f, "song", "")));
            error(409, () -> f.send("post-stamp", stamp(f, 1)));
            error(409, () -> f.send("post-give", give(f, "maker")));
            var west = stamp(f, 0);
            f.send("post-stamp", west);
            f.send("pinwheel", f.input(false).put("place", true));
            f.time += DAY;
            var current = trip(f);
            assertEquals(current.getJSONArray("banks").getJSONObject(0).getString("tiles"), west.getString("tiles"));
            assertTrue(current.getJSONArray("banks").get(1) instanceof JSONObject east
                    && east.similar(start.getJSONArray("banks").getJSONObject(1)));
            error(409, () -> f.send("post-stamp", stamp(f, 0)));
            f.send("post-stamp", stamp(f, 1));
            error(422, () -> f.send("post-give", give(f, "painter")));
            f.send("post-give", give(f, "kite"));
            error(409, () -> f.send("post-give", give(f, "kite")));
            f.send("post-give", give(f, "sailor"));
            assertEquals(trip(f).getJSONArray("misses").toList(), List.of("kite", "sailor"));
            assertTrue(post(f).getJSONArray("letters").isEmpty());
            f.send("post-give", give(f, "maker"));
            assertTrue(post(f).isNull("active"));
            var saved = post(f).getJSONArray("letters").getJSONObject(0);
            assertEquals(saved.keySet(), Set.of("letter", "car", "day"));
            assertEquals(saved.getString("day"), f.home().getString("day"));
            assertTrue(f.home().getBoolean("pinwheel"));
            assertTrue(f.town.state(f.second()).getJSONObject("post").getJSONArray("letters").isEmpty());
            for (String table : List.of("farm", "wallet", "ledger", "drive", "garage", "member", "stall", "inventory"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty());
        }
    }

    @Test
    public void carIsOnlyCheckedWhenSettingOut() throws Exception {
        try (var f = new TownStoryFixture()) {
            error(409, () -> f.send("post-start", start(f, "reed", "creek")));
            f.car();
            error(409, () -> f.send("post-start", start(f, "reed", "lotus")));
            error(409, () -> f.town.command(f.second(), "post-start", "foreign", start(f, "reed", "creek")));
            sql(f.db, "UPDATE garage SET driving='9'");
            sql(f.db, "UPDATE drive SET endedAt=0");
            error(409, () -> f.send("post-start", start(f, "reed", "creek")));
            f.send("post-start", start(f, "reed", ""));
            f.send("post-cancel", f.input(false));
            sql(f.db, "UPDATE garage SET driving=''");
            sql(f.db, "UPDATE drive SET endedAt=?", f.time);
            var before = f.selectSQL("SELECT * FROM garage").getFirst();
            f.send("post-start", start(f, "reed", "creek"));
            assertTrue(before.similar(f.selectSQL("SELECT * FROM garage").getFirst()));
            assertEquals(1, f.selectSQL("SELECT * FROM drive").size());
            sql(f.db, "UPDATE garage SET driving='9'");
            sql(f.db, "UPDATE drive SET endedAt=0");
            finish(f, "sailor");
            assertEquals(post(f).getJSONArray("letters").getJSONObject(0).getString("car"), "creek");
            assertEquals(f.selectSQL("SELECT driving FROM garage").getFirst().getString("driving"), "9");
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void spareCarCanLeaveWithoutChangingTheParkedCarOrAPendingOrder() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.car();
            f.stock("scallion", 6);
            assertEquals(post(f).getJSONObject("idleCar").getString("id"), "creek");
            assertTrue(f.town.state(f.second()).getJSONObject("post").isNull("idleCar"));
            f.send("dispatch", f.input(true).put("crop", "scallion").put("count", 3).put("total", 7).put("car", "creek"));
            JSONObject order = f.home().getJSONObject("delivery");
            assertEquals(post(f).getJSONObject("idleCar").getString("id"), "lotus");
            f.send("post-start", start(f, "color", "lotus"));
            assertEquals(trip(f).getString("car"), "lotus");
            f.send("post-cancel", f.input(false));
            sql(f.db, "UPDATE garage SET driving='9'");
            sql(f.db, "UPDATE drive SET car='lotus',endedAt=0");
            assertTrue(post(f).isNull("idleCar"));
            error(409, () -> f.send("post-start", start(f, "color", "lotus")));
            error(409, () -> f.send("post-start", start(f, "color", "creek")));
            sql(f.db, "UPDATE garage SET cars='[\"lotus\",\"creek\",\"punch\"]'");
            assertEquals(post(f).getJSONObject("idleCar").getString("id"), "punch");
            f.send("post-start", start(f, "color", "punch"));
            finish(f, "painter");
            assertTrue(f.home().getJSONObject("parking").getLong("parkedUntil") > 0);
            assertEquals(f.home().getJSONObject("parking").getString("id"), "lotus");
            assertTrue(order.similar(f.home().getJSONObject("delivery")));
            assertFalse(new JSONObject(f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"))
                    .getJSONObject("post").has("idleCar"));
        }
    }

    @Test
    public void dispatchKeepsItsOwnCarAndOriginalOrder() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.car();
            f.stock("scallion", 6);
            f.send("post-start", start(f, "spring", "creek"));
            f.send("dispatch", f.input(true).put("crop", "scallion").put("count", 3).put("total", 7).put("car", "creek"));
            var order = f.home().getJSONObject("delivery");
            var farm = f.stored();
            finish(f, "picker");
            f.time += DAY;
            error(409, () -> f.send("post-start", start(f, "spring", "creek")));
            f.send("post-start", start(f, "spring", ""));
            finish(f, "picker");
            assertEquals(post(f).getJSONArray("letters").length(), 2);
            assertTrue(f.stored().similar(farm));
            assertTrue(order.similar(f.home().getJSONObject("delivery")));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void allNineMessagesKeepOneReplyPerRouteAndCanBeReplayed() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.car();
            var keys = new HashSet<String>();
            for (String car : List.of("", "creek")) {
                for (int i = 0; i < LETTERS.size(); i++) {
                    String letter = LETTERS.get(i);
                    f.send("post-start", start(f, letter, car));
                    finish(f, RECIPIENTS.get(i));
                    keys.add(letter + car);
                    assertEquals(post(f).getJSONArray("letters").length(), keys.size());
                }
            }
            f.time += DAY;
            f.send("post-start", start(f, "lantern", ""));
            finish(f, "maker");
            var pages = post(f).getJSONArray("letters");
            assertEquals(pages.length(), 18);
            assertEquals(pages.getJSONObject(17).getString("day"), f.home().getString("day"));
            for (int i = 0; i < pages.length(); i++) {
                var page = pages.getJSONObject(i);
                assertTrue(keys.remove(page.getString("letter") + page.getString("car")));
            }
            f.send("post-start", start(f, "sequel", "creek"));
            f.send("post-stamp", stamp(f, 0));
            f.send("post-cancel", f.input(false));
            assertTrue(post(f).getJSONArray("letters").similar(pages));
            assertTrue(post(f).isNull("active"));
        }
    }

    @Test
    public void oldProgressAndReceiptsSurviveRetriesAndRollback() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.send("stamp", f.input(false).put("stop", "farm"));
            var old = f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson");
            assertFalse(new JSONObject(old).has("post"));
            assertTrue(post(f).getJSONArray("letters").isEmpty());
            assertEquals(f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"), old);
            error(422, () -> f.send("post-start", start(f, "x", "")));
            error(422, () -> f.send("post-start", start(f, "reed", "").put("actor", "2")));
            error(422, () -> f.send("post-start", start(f, "reed", "").put("car", JSONObject.NULL)));
            f.send("post-start", start(f, "sequel", ""));
            var west = stamp(f, 0);
            String tiles = trip(f).getJSONArray("banks").getJSONObject(0).getString("tiles");
            for (String invalid : List.of(tiles, "00000", "00000x", "1234567", "000000"))
                error(422, () -> f.send("post-stamp", stamp(f, 0).put("tiles", invalid)));
            error(422, () -> f.send("post-stamp", stamp(f, 0).put("bank", "both")));
            f.send("post-stamp", west);
            error(409, () -> f.send("post-stamp", west));
            f.send("post-stamp", stamp(f, 1));
            var before = f.home();
            var input = give(f, "teller");
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.town.command(identity(), "post-give", "give-once", input));
            assertTrue(before.similar(f.home()));
            f.failReceipt = false;
            f.town.command(identity(), "post-give", "give-once", input);
            f.town.command(identity(), "post-give", "give-once", input);
            error(409, () -> f.town.command(identity(), "post-give", "give-once", give(f, "tailor")));
            assertEquals(f.home().getInt("revision"), 5);
            assertTrue(before.getJSONArray("stamps").similar(f.home().getJSONArray("stamps")));
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "post-give", "give-once", input));
        }
    }

    @Test
    public void aDamagedTripIsNeverShownAsAnEmptyOrCompletedOne() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.send("post-start", start(f, "lantern", ""));
            var raw = new JSONObject(f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"));
            var run = raw.getJSONObject("post").getJSONObject("active");
            run.getJSONArray("stamps").put("000000");
            assertThrows(IllegalStateException.class, () -> TownPost.view(raw, f.neighbors.garage("1", false)));
            run.getJSONArray("stamps").remove(0);
            run.getJSONArray("misses").put("tailor");
            assertThrows(IllegalStateException.class, () -> TownPost.view(raw, f.neighbors.garage("1", false)));
            run.getJSONArray("misses").remove(0);
            run.put("actor", "not-for-the-client");
            assertThrows(IllegalStateException.class, () -> TownPost.view(raw, f.neighbors.garage("1", false)));
        }
    }
}
