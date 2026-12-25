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
import java.util.Map;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.HarvestTablesTest.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class TownWindowTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject window(TownStoryFixture f) throws Exception { return f.home().getJSONObject("window"); }
    static JSONObject current(TownStoryFixture f) throws Exception { return window(f).getJSONObject("active"); }
    static JSONObject exhibit(TownStoryFixture f, String piece) throws Exception {
        return f.input(false).put("piece", piece).put("ribbon", "wheat");
    }
    static JSONObject guess(TownStoryFixture f, String sound, String stop) throws Exception {
        return f.input(false).put("sound", sound).put("stop", stop);
    }
    private static JSONObject farmPiece(TownStoryFixture f, String piece) throws Exception {
        return exhibit(f, piece).put("farmRevision", f.state().getInt("revision"));
    }
    private static JSONObject trailPiece(PondFixture f, String piece) throws Exception {
        return exhibit(f, piece).put("pondRevision", f.pondState().getInt("revision"));
    }
    private static void stamp(TownStoryFixture f) throws Exception {
        f.send("stamp", f.input(false).put("stop", "home"));
    }

    @Test
    public void oneRealStampIsEnoughAndNoOtherGameIsRequired() throws Exception {
        try (var f = new PondFixture()) {
            assertTrue(window(f).isNull("active"));
            assertTrue(window(f).getJSONArray("letters").isEmpty());
            assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
            error(409, () -> f.send("window-show", exhibit(f, "stamp-home")));
            error(409, () -> f.send("window-step", guess(f, "wheel", "farm")));
            error(409, () -> f.send("window-mail", f.input(false).put("note", "thanks")));
            stamp(f);
            var input = exhibit(f, "stamp-home");
            error(422, () -> f.send("window-show", exhibit(f, "stamp-home").put("fromDay", "2026-01-01")));
            error(422, () -> f.send("window-show", exhibit(f, "stamp-home").put("ribbon", "bad")));
            error(422, () -> f.send("window-show", exhibit(f, "stamp-pond ")));
            error(409, () -> f.town.command(f.second(), "window-show", "other", exhibit(f, "stamp-home").put("revision", 0)));
            f.time += DAY;
            f.send("window-show", input);
            assertEquals(current(f).getString("fromDay"), "2026-12-21");
            assertTrue(f.town.state(f.second()).getJSONObject("window").isNull("active"));
            assertEquals(f.home().getJSONArray("stamps").length(), 1);
            assertTrue(f.home().isNull("album"));
            for (String table : List.of("farm", "pond", "wallet", "ledger", "player", "stall"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty());
        }
    }

    @Test
    public void forkWrongTurnRereadAndMailRollback() throws Exception {
        try (var f = new PondFixture()) {
            stamp(f);
            f.send("window-show", exhibit(f, "stamp-home"));
            error(409, () -> f.send("window-mail", f.input(false).put("note", "invite")));
            error(409, () -> f.send("window-step", guess(f, "oar", "pond")));
            error(422, () -> f.send("window-step", guess(f, "wheel", "home")));
            var stale = guess(f, "wheel", "farm");
            f.send("window-step", guess(f, "wheel", "pond"));
            assertTrue(current(f).getJSONArray("steps").isEmpty());
            assertEquals(current(f).getString("miss"), "wheel");
            error(409, () -> f.send("window-step", stale));
            var first = guess(f, "wheel", "farm");
            f.town.command(identity(), "window-step", "step", first);
            f.town.command(identity(), "window-step", "step", first);
            assertEquals(current(f).getString("miss"), "");
            assertEquals(current(f).getJSONArray("sounds").toList(), List.of("leaves", "wok"));
            f.send("window-step", guess(f, "leaves", "market"));
            assertEquals(current(f).getJSONArray("steps").length(), 1);
            f.time += 8 * DAY;
            f.send("window-step", guess(f, "wok", "market"));
            f.send("window-step", guess(f, "oar", "pond"));
            assertTrue(current(f).getJSONArray("sounds").isEmpty());
            error(409, () -> f.send("window-step", guess(f, "oar", "pond")));
            error(422, () -> f.send("window-mail", f.input(false).put("note", "text")));
            error(422, () -> f.send("window-mail", f.input(false).put("note", "thanks").put("to", "2")));
            var mail = f.input(false).put("note", "invite");
            f.failReceipt = true;
            expectThrows(RepositoryException.class, () -> f.town.command(identity(), "window-mail", "mail", mail));
            assertEquals(current(f).getJSONArray("steps").length(), 3);
            assertTrue(window(f).getJSONArray("letters").isEmpty());
            f.failReceipt = false;
            f.town.command(identity(), "window-mail", "mail", mail);
            f.town.command(identity(), "window-mail", "mail", mail);
            assertTrue(window(f).isNull("active"));
            assertEquals(window(f).getJSONArray("letters").length(), 1);
            assertEquals(window(f).getJSONArray("letters").getJSONObject(0).getString("day"), "2026-12-29");
            assertTrue(f.town.state(f.second()).getJSONObject("window").getJSONArray("letters").isEmpty());
            assertTrue(f.selectSQL("SELECT * FROM pond").isEmpty());
            assertTrue(f.selectSQL("SELECT * FROM mail").isEmpty());
        }
    }

    @Test
    public void allSixRoutesAndBothNotesStayBoundedWhenRedisplayed() throws Exception {
        var sounds = Map.of("farm", "wheel", "market", "wok", "delivery", "hooves", "valley", "leaves", "pond", "oar");
        var routes = List.of("wheat farm valley delivery", "wheat farm market pond", "wave pond farm valley",
                "wave pond market delivery", "lantern market farm pond", "lantern market delivery valley");
        try (var f = new PondFixture()) {
            stamp(f);
            f.send("window-show", exhibit(f, "stamp-home"));
            f.send("window-step", guess(f, "wheel", "farm"));
            for (String note : List.of("invite", "thanks")) {
                for (var route : routes) {
                    var path = route.split(" ");
                    f.send("window-show", exhibit(f, "stamp-home").put("ribbon", path[0]));
                    assertTrue(current(f).getJSONArray("steps").isEmpty());
                    for (int i = 1; i <= 3; i++) {
                        assertTrue(current(f).getJSONArray("sounds").toList().contains(sounds.get(path[i])));
                        f.send("window-step", guess(f, sounds.get(path[i]), path[i]));
                    }
                    f.send("window-mail", f.input(false).put("note", note));
                    f.time += DAY;
                }
            }
            var letters = window(f).getJSONArray("letters");
            assertEquals(letters.length(), 6);
            for (int i = 0; i < letters.length(); i++) {
                var letter = letters.getJSONObject(i);
                assertEquals(letter.getString("note"), i < 3 ? "invite" : "thanks");
                assertEquals(letter.getString("fromDay"), "2026-12-21");
            }
            assertEquals(letters.getJSONObject(5).getString("ribbon"), "lantern");
        }
    }

    @Test
    public void trailRequiresTheOwnersCompletedMatchingWalkOrPetPage() throws Exception {
        try (var f = new PondFixture()) {
            var id = "trail-basket-track-walk";
            f.write(identity(), "trail-start", PondTrailTest.start("basket", "track", ""));
            var stale = trailPiece(f, id);
            error(409, () -> f.send("window-show", stale));
            for (String spot : List.of("willow", "mill", "pier")) f.write(identity(), "trail-step", PondTrailTest.stop(spot));
            error(409, () -> f.send("window-show", stale));
            error(409, () -> f.send("window-show", trailPiece(f, "trail-basket-track-pet")));
            error(422, () -> f.send("window-show", exhibit(f, id)));
            var original = f.pondState();
            f.send("window-show", trailPiece(f, id));
            assertEquals(current(f).getString("piece"), id);
            assertTrue(original.similar(f.pondState()));
            error(409, () -> f.town.command(f.second(), "window-show", "other", trailPiece(f, id).put("revision", 0)));
            PondTrailTest.learn(f);
            f.write(identity(), "trail-start", PondTrailTest.start("basket", "track", "1000"));
            for (String spot : List.of("willow", "lotus", "pier")) f.write(identity(), "trail-step", PondTrailTest.stop(spot));
            f.send("window-show", trailPiece(f, "trail-basket-track-pet"));
            assertFalse(window(f).toString().contains("petName"));
            assertFalse(window(f).toString().contains("1000"));
        }
    }

    @Test
    public void onlyOpenMenusAndServedTablesCountAndFarmDoesNotChange() throws Exception {
        try (var f = new PondFixture()) {
            f.act("open", new JSONObject());
            var id = "supper-takeout-2";
            var old = farmPiece(f, id);
            error(409, () -> f.send("window-show", old));
            int round = 1;
            for (var counts : List.of("{scallion:2,lettuce:2,radish:2}", "{scallion:2,lettuce:2,radish:1,tomato:1}",
                    "{lettuce:2,radish:1,tomato:1,wheat:2}")) {
                f.act("supper-sow", new JSONObject().put("route", "takeout").put("round", round++).put("counts", new JSONObject(counts)));
                f.time += DAY;
                f.act("harvest", plot(0));
            }
            error(409, () -> f.send("window-show", farmPiece(f, id)));
            f.act("supper-open", new JSONObject().put("route", "takeout").put("round", 2));
            assertEquals(window(f).getJSONArray("suppers").toList(), List.of(id));
            error(409, () -> f.send("window-show", old));
            error(409, () -> f.send("window-show", farmPiece(f, "supper-takeout-1")));
            var before = f.stored();
            f.send("window-show", farmPiece(f, id));
            assertEquals(current(f).getString("fromDay"), "");
            assertTrue(before.similar(f.stored()));
            f.send("table-prepare", f.input(true).put("story", "swap"));
            f.act("sow", plot(0).put("crop", "scallion"));
            f.time += DAY;
            f.act("harvest", plot(0));
            f.send("table-open", order(f, "swap", "boat"));
            f.send("table-serve", serve(order(f, "swap", "boat"), 1, 3, 5));
            error(409, () -> f.send("window-show", farmPiece(f, "tables-swap-boat")));
            f.send("table-serve", serve(order(f, "swap", "post"), 2, 4, 6));
            error(409, () -> f.send("window-show", farmPiece(f, "tables-swap-post")));
            var balance = f.home().getInt("balance");
            var data = f.stored();
            f.send("window-show", farmPiece(f, "tables-swap-boat"));
            assertEquals(current(f).getString("piece"), "tables-swap-boat");
            assertEquals(current(f).getString("fromDay"), f.home().getString("day"));
            assertTrue(data.similar(f.stored()));
            assertEquals(f.home().getInt("balance"), balance);
        }
    }

    @Test
    public void editingTheOldAlbumKeepsTheSameExhibitAndRejectsStaleSteps() throws Exception {
        try (var f = new PondFixture()) {
            var draft = f.input(false).put("snow", "cat").put("seat", "yard").put("note", "home")
                    .put("route", "").put("lamp", "").put("lampAt", 0).put("recipe", "").put("seal", "");
            f.send("album-bind", draft);
            var original = f.home().getJSONObject("album");
            assertTrue(window(f).isNull("active"));
            error(409, () -> f.send("window-show", exhibit(f, "stamp-home")));
            stamp(f);
            f.send("window-show", exhibit(f, "stamp-home"));
            assertTrue(original.similar(f.home().getJSONObject("album")));
            var first = current(f);
            var stale = guess(f, "wheel", "farm");
            f.send("album-bind", draft.put("revision", f.home().getInt("revision")).put("seat", "window"));
            assertTrue(first.similar(current(f)));
            error(409, () -> f.send("window-step", stale));
            f.send("window-step", guess(f, "wheel", "farm"));
            assertEquals(f.home().getJSONObject("album").getString("seat"), "window");
        }
    }

    @Test
    public void neverExposeBrokenRoutesOrUnexpectedStoredFields() throws Exception {
        try (var f = new PondFixture()) {
            stamp(f);
            f.send("window-show", exhibit(f, "stamp-home"));
            var home = new JSONObject(f.selectSQL("SELECT stateJson FROM town WHERE oId='1'").getFirst().getString("stateJson"));
            var active = home.getJSONObject("window").getJSONObject("active");
            active.put("steps", new JSONArray().put("market"));
            expectThrows(IllegalStateException.class, () -> TownWindow.view(home, new JSONObject()));
            active.put("steps", new JSONArray()).put("who", "extra");
            expectThrows(IllegalStateException.class, () -> TownWindow.view(home, new JSONObject()));
        }
    }
}
