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

import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.testng.Assert.*;

public class TownGuideTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject guide(TownStoryFixture f) throws Exception {
        return f.home().getJSONObject("guide");
    }

    static JSONObject start(TownStoryFixture f, String page, boolean borrowed) throws Exception {
        return f.input(false).put("stops", new JSONArray(List.of("farm", "valley", "delivery")))
                .put("page", page).put("borrowed", borrowed);
    }

    // 只从玩家能读到的风铃和画签推导下一步，不使用持久化的谜底。
    private static JSONObject play(JSONObject trip, int step) {
        var marks = trip.getJSONArray("marks");
        assertEquals(marks.length(), step);
        var stops = trip.getJSONArray("stops");
        if (step == 3) {
            assertTrue(trip.isNull("signal"));
            assertEquals(Set.copyOf(marks.toList()), Set.of(0, 1, 2));
            return new JSONObject().put("stop", stops.getString(marks.toList().indexOf(trip.get("detail"))));
        }
        assertTrue(trip.isNull("detail"));
        String notes = trip.getString("signal");
        assertEquals(notes.length(), step < 2 ? 2 : 3);
        assertEquals(notes.chars().distinct().count(), notes.length());
        assertTrue(notes.matches("[WLB]+"));
        StringBuilder answer = new StringBuilder();
        for (int pick : switch (step) {
            case 0 -> List.of(0, 1);
            case 1 -> List.of(1, 0);
            default -> List.of(1, 2, 0);
        }) answer.append(notes.charAt(pick));
        return new JSONObject().put("stop", stops.getString(step)).put("tones", answer.toString());
    }

    static JSONObject next(TownStoryFixture f, int step) throws Exception {
        var home = f.home();
        return play(home.getJSONObject("guide").getJSONObject("active"), step).put("revision", home.get("revision"));
    }

    @Test
    public void allItinerariesAndThreePicturesWorkAndReplayIsBounded() throws Exception {
        try (var f = new TownStoryFixture()) {
            var town = new JSONObject();
            assertTrue(TownGuide.view(town).isNull("active"));
            assertTrue(town.isEmpty());
            for (String page : TownService.ROUTES) {
                int count = 0;
                for (String a : TownService.STOPS) for (String b : TownService.STOPS) for (String c : TownService.STOPS) {
                    if (a.equals(b) || a.equals(c) || b.equals(c)) continue;
                    var stops = new JSONArray(List.of(a, b, c));
                    var order = new JSONObject().put("revision", 0).put("stops", stops).put("page", page).put("borrowed", true);
                    TownGuide.apply("guide-start", order, town, "1", f.time, f.neighbors);
                    for (int i = 0; i <= 3; i++) {
                        var trip = TownGuide.view(town).getJSONObject("active");
                        assertTrue(trip.getJSONArray("stops").similar(stops));
                        assertEquals(trip.getString("page"), page);
                        var move = play(trip, i).put("revision", 0);
                        TownGuide.apply(i == 3 ? "guide-find" : "guide-ring", move, town, "1", f.time, f.neighbors);
                    }
                    count++;
                }
                assertEquals(count, 120);
                var book = TownGuide.view(town);
                assertEquals(book.getJSONArray("done").length(), 120);
                assertTrue(book.isNull("active"));
                assertEquals(book.getJSONArray("pages").length(), 6);
                assertTrue(town.toString().length() < 5000);
            }
            assertEquals(town.keySet(), Set.of("guide"));
        }
    }

    @Test
    public void sampleStaysBorrowedAndRealPagesAreCheckedAgainstTheOwner() throws Exception {
        try (var f = new TownStoryFixture()) {
            assertTrue(guide(f).isNull("active"));
            assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
            error(409, () -> f.send("guide-start", start(f, "foot", false)));
            f.send("guide-start", start(f, "cart", true));
            f.send("guide-ring", next(f, 0));
            var trip = guide(f);
            var player = f.journey(true);
            assertTrue(guide(f).similar(trip));
            for (int i = 1; i <= 2; i++) f.send("guide-ring", next(f, i));
            f.send("guide-find", next(f, 3));
            assertTrue(guide(f).getJSONArray("pages").getJSONObject(0).getBoolean("borrowed"));
            error(409, () -> f.send("guide-start", start(f, "foot", true)));
            error(409, () -> f.send("guide-start", start(f, "pet", false)));
            f.send("guide-start", start(f, "foot", false));
            for (int i = 0; i < 3; i++) f.send("guide-ring", next(f, i));
            f.send("guide-find", next(f, 3));
            var book = guide(f);
            assertEquals(book.getJSONArray("done").length(), 1);
            assertEquals(book.getJSONArray("pages").length(), 1);
            var last = book.getJSONArray("pages").getJSONObject(0);
            assertFalse(last.getBoolean("borrowed"));
            assertEquals(last.getString("page"), "foot");
            assertEquals(last.getString("day"), f.home().getString("day"));
            assertEquals(last.keySet(), Set.of("page", "borrowed", "stops", "found", "day", "detail"));
            assertFalse(book.toString().contains("阿禾"));
            assertTrue(new JSONObject(f.selectSQL("SELECT stateJson FROM player").getFirst().getString("stateJson")).similar(player));
            var other = f.town.state(f.second()).getJSONObject("guide");
            assertTrue(other.getJSONArray("pages").isEmpty() && other.getJSONArray("done").isEmpty());
            assertTrue(f.home().getJSONArray("stamps").isEmpty());
            for (String table : List.of("wallet", "ledger", "farm", "pet", "drive", "stall"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty());
        }
    }

    @Test
    public void onlyFirstVisitsInTheOwnersBambooValleyCount() throws Exception {
        try (var f = new TownStoryFixture()) {
            var player = CultivationRules.initial(f.time);
            var route = CultivationJourneyService.Route.cart;
            CultivationJourneyService.collect(player, new JSONObject().put("region", 1).put("route", route.name())
                    .put("story", route.story(1)).put("completedAt", f.time));
            f.savePlayer(player);
            error(409, () -> f.send("guide-start", start(f, "cart", false)));
            f.send("guide-start", start(f, "cart", true));
            f.send("guide-cancel", f.input(false));
            // 兼容早期没有日期的青竹谷画页。加入其它画页以后，仍只允许本人用已有的路线。
            for (var own : CultivationJourneyService.Route.values()) {
                CultivationJourneyService.collect(player, new JSONObject().put("region", 0)
                        .put("route", own.name()).put("story", own.story(0)));
            }
            f.savePlayer(player);
            for (String page : TownService.ROUTES) {
                error(409, () -> f.send("guide-start", start(f, page, true)));
                error(409, () -> f.town.command(f.second(), "guide-start", "other-" + page,
                        start(f, page, false).put("revision", 0)));
                f.send("guide-start", start(f, page, false));
                var trip = guide(f).getJSONObject("active");
                assertEquals(trip.getString("page"), page);
                assertFalse(trip.getBoolean("borrowed"));
                f.send("guide-cancel", f.input(false));
            }
            assertTrue(new JSONObject(f.selectSQL("SELECT stateJson FROM player").getFirst().getString("stateJson")).similar(player));
            assertTrue(guide(f).getJSONArray("done").isEmpty());
        }
    }

    @Test
    public void invalidInputsStaleScreensAndReceiptFailureDoNotAdvanceTheGuide() throws Exception {
        try (var f = new TownStoryFixture()) {
            for (var stops : List.of(List.of("farm", "farm", "market"), List.of("home", "pond", "other"),
                    List.of("farm", "home"), List.of("home", "farm", "delivery", "valley"), List.of("farm", 2, "home"))) {
                error(422, () -> f.send("guide-start", start(f, "pet", true).put("stops", new JSONArray(stops))));
            }
            error(422, () -> f.send("guide-start", start(f, "ride", true)));
            error(422, () -> f.send("guide-start", start(f, "pet", true).put("borrowed", "true")));
            error(422, () -> f.send("guide-start", start(f, "pet", true).put("owner", "2")));
            var command = start(f, "pet", true);
            f.town.command(identity(), "guide-start", "start", command);
            var first = guide(f);
            f.town.command(identity(), "guide-start", "start", command);
            assertTrue(first.similar(guide(f)));
            error(409, () -> f.send("guide-start", command));
            error(409, () -> f.send("guide-start", start(f, "foot", true)));
            error(409, () -> f.send("guide-find", f.input(false).put("stop", "delivery")));
            error(422, () -> f.send("guide-ring", next(f, 0).put("stop", "valley")));
            error(422, () -> f.send("guide-ring", next(f, 0).put("tones", "WW")));
            error(422, () -> f.send("guide-ring", next(f, 0).put("marks", new JSONArray())));
            assertTrue(first.similar(guide(f)));
            for (int i = 0; i < 3; i++) f.send("guide-ring", next(f, i));
            var ready = guide(f);
            var finish = next(f, 3);
            error(422, () -> f.send("guide-find", next(f, 3).put("stop", "home")));
            error(409, () -> f.send("guide-ring", f.input(false).put("stop", "farm").put("tones", "LW")));
            f.failReceipt = true;
            expectThrows(RepositoryException.class, () -> f.town.command(identity(), "guide-find", "find", finish));
            f.failReceipt = false;
            assertTrue(ready.similar(guide(f)));
            f.town.command(identity(), "guide-find", "find", finish);
            var done = guide(f);
            f.send("guide-start", start(f, "pet", true));
            f.send("guide-ring", next(f, 0));
            f.send("guide-cancel", f.input(false));
            assertTrue(done.similar(guide(f)));
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "guide-find", "find", finish));
        }
    }

    @Test
    public void invalidOrPrivateExtrasCannotBeProjectedFromStorage() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.send("guide-start", start(f, "foot", true));
            var saved = f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson");
            for (String key : List.of("stops", "detail", "borrowed", "signals", "page", "heard", "cuts", "extra")) {
                var data = new JSONObject(saved);
                data.getJSONObject("guide").getJSONObject("active").put(key, "bad");
                assertThrows(RuntimeException.class, () -> TownGuide.view(data));
            }
        }
    }
}
