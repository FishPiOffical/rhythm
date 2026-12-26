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

import java.util.List;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class TownAlbumTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    private static JSONObject draft(PondFixture f) throws Exception {
        return f.input(false).put("snow", "cat").put("seat", "yard").put("note", "home")
                .put("route", "").put("lamp", "").put("lampAt", 0).put("recipe", "").put("seal", "");
    }

    private static JSONObject album(PondFixture f) throws Exception { return f.home().getJSONObject("album"); }

    private static String stored(PondFixture f) throws Exception {
        return f.selectSQL("SELECT stateJson FROM town WHERE oId='1'").getFirst().getString("stateJson");
    }

    @Test
    public void noPrerequisiteAndOnlyOneEdition() throws Exception {
        try (var f = new PondFixture()) {
            assertTrue(f.home().isNull("album"));
            assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
            f.send("album-bind", draft(f));
            var first = album(f);
            assertEquals(first.getInt("edition"), 1);
            assertEquals(first.getString("day"), "2026-12-21");
            for (String slot : List.of("spring", "summer", "autumn", "stamp")) assertTrue(first.isNull(slot));
            f.time += DAY;
            error(409, () -> f.send("album-bind", draft(f)));
            assertTrue(first.similar(album(f)));
            f.send("album-bind", draft(f).put("snow", "bird").put("seat", "window").put("note", "friends"));
            assertEquals(album(f).getInt("edition"), 2);
            assertEquals(album(f).getString("day"), "2026-12-22");
            assertEquals(album(f).getString("snow"), "bird");
            assertFalse(stored(f).contains("\"cat\""));
            assertEquals(f.selectSQL("SELECT * FROM town").size(), 1);
            assertTrue(f.town.state(f.second()).isNull("album"));
            for (String t : List.of("farm", "pond", "ledger", "player", "stall", "mail", "garage", "pet"))
                assertTrue(f.selectSQL("SELECT * FROM " + t).isEmpty(), t);
        }
    }

    @Test
    public void everySeasonUsesTheOriginalDateWithoutTakingAnything() throws Exception {
        try (var f = new PondFixture()) {
            f.journey(true);
            f.stock("tomato", 1);
            f.send("stamp", f.input(false).put("stop", "pond"));
            f.time += DAY;
            f.gather();
            f.dry("moon");
            f.write(identity(), "home", new JSONObject());
            long at = f.time;
            f.time += DAY;
            f.send("harvest-open", f.input(false).put("car", ""));
            f.send("harvest-serve", f.input(false).put("guest", "boat").put("dish", "soup").put("crop", "tomato"));
            f.time += DAY;
            var town = f.home();
            var pond = f.pondState();
            var farm = f.stored();
            var before = stored(f);
            assertFalse(before.contains("\"album\""));
            assertTrue(f.home().isNull("album"));
            assertEquals(stored(f), before);
            f.send("album-bind", draft(f).put("route", "foot").put("lamp", "moon-foot").put("lampAt", at)
                    .put("recipe", "soup-tomato").put("seal", "pond"));
            var result = album(f);
            assertEquals(result.getJSONObject("spring").getString("day"), "2026-12-21");
            assertEquals(result.getJSONObject("summer").getLong("at"), at);
            assertEquals(result.getJSONObject("autumn").getString("day"), "2026-12-23");
            assertEquals(result.getJSONObject("autumn").getString("guest"), "boat");
            assertEquals(result.getJSONObject("stamp").getString("day"), "2026-12-21");
            assertEquals(result.getString("day"), "2026-12-24");
            assertFalse(result.toString().contains("阿禾"));
            assertFalse(result.toString().contains("涼草"));
            var after = f.home();
            // 装订只给三年小展多一项可选回忆，不改展览进度和其他来源。
            town.getJSONObject("exhibit").getJSONArray("choices").put(new JSONObject()
                    .put("piece", "album").put("stop", "home").put("day", "2026-12-24"));
            for (var state : List.of(town, after)) {
                state.remove("revision");
                state.remove("album");
            }
            assertTrue(town.similar(after));
            assertTrue(pond.similar(f.pondState()));
            assertTrue(farm.similar(f.stored()));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void preservesSelectedLampAfterRelightingAndRejectsStaleDraft() throws Exception {
        try (var f = new PondFixture()) {
            f.gather();
            f.dry("sun");
            f.write(identity(), "home", new JSONObject());
            long first = f.time;
            f.send("album-bind", draft(f).put("lamp", "sun-foot").put("lampAt", first));
            f.dry("sun");
            f.write(identity(), "home", new JSONObject());
            long second = f.time;
            assertEquals(album(f).getJSONObject("summer").getLong("at"), first);
            f.send("album-bind", draft(f).put("lamp", "sun-foot").put("lampAt", first).put("note", "bloom"));
            assertEquals(album(f).getJSONObject("summer").getLong("at"), first);
            f.send("album-bind", draft(f).put("lamp", "sun-foot").put("lampAt", second));
            assertEquals(album(f).getJSONObject("summer").getLong("at"), second);
            error(409, () -> f.send("album-bind", draft(f).put("lamp", "sun-foot").put("lampAt", first)));
            error(409, () -> f.send("album-bind", draft(f).put("lamp", "sun-cart").put("lampAt", second)));
            f.send("album-bind", draft(f));
            assertTrue(album(f).isNull("summer"));
            assertEquals(album(f).getInt("edition"), 4);
        }
    }

    @Test
    public void notesAndRecipesDoNotRetainTheOtherPlayer() throws Exception {
        try (var f = new PondFixture()) {
            f.openPonds();
            f.gather();
            f.dry("moon");
            f.write(f.second(), "accept", f.sendLamp());
            long at = f.time;
            f.finishStall(f.partnerOrder());
            f.send("cook", f.input(false).put("customer", "commuter").put("first", "cup").put("second", "broth"));
            var old = f.journey(true);
            old.getJSONObject("journeyPages").getJSONObject("0/foot").remove("completedAt");
            f.savePlayer(old);
            f.send("album-bind", draft(f).put("lamp", "moon-guest").put("lampAt", at)
                    .put("recipe", "joint-clear-cup").put("route", "foot"));
            var saved = album(f);
            assertEquals(saved.getJSONObject("summer").getString("wish"), "wind");
            assertTrue(saved.getJSONObject("spring").isNull("day"));
            assertTrue(saved.getJSONObject("autumn").getInt("stars") > 0);
            assertTrue(saved.getJSONObject("autumn").isNull("day"));
            assertFalse(saved.toString().contains("涼草"));
            assertFalse(saved.toString().contains("阿禾"));
            error(409, () -> f.send("album-bind", draft(f).put("lamp", "moon-host").put("lampAt", at)));
            f.town.command(f.second(), "album-bind", "mine", draft(f).put("revision", 0)
                    .put("lamp", "moon-host").put("lampAt", at));
            var other = f.town.state(f.second()).getJSONObject("album");
            assertEquals(other.getJSONObject("summer").getString("lamp"), "moon-host");
            assertTrue(other.isNull("spring"));
            assertTrue(other.isNull("autumn"));
            f.send("album-bind", draft(f).put("recipe", "solo-clear-cup"));
            assertEquals(album(f).getJSONObject("autumn").getInt("stars"), 0);
            assertTrue(album(f).isNull("stamp"));
        }
    }

    @Test
    public void retriesPermissionsAndConcurrentEdits() throws Exception {
        try (var f = new PondFixture()) {
            var in = draft(f);
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.town.command(identity(), "album-bind", "bind-1", in));
            assertTrue(f.home().isNull("album"));
            f.failReceipt = false;
            f.town.command(identity(), "album-bind", "bind-1", in);
            f.town.command(identity(), "album-bind", "bind-1", in);
            error(409, () -> f.send("album-bind", in));
            error(409, () -> f.town.command(identity(), "album-bind", "bind-1", draft(f).put("seat", "pond")));
            var later = draft(f).put("snow", "rabbit");
            f.send("stamp", f.input(false).put("stop", "home"));
            error(409, () -> f.send("album-bind", later));
            assertEquals(album(f).getInt("edition"), 1);
            assertEquals(f.home().getInt("revision"), 2);
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "album-bind", "bind-1", in));
        }
    }

    @Test
    public void malformedSourceCannotOverwriteAReadableAlbum() throws Exception {
        try (var f = new PondFixture()) {
            f.finishStall(f.partnerOrder());
            f.send("album-bind", draft(f));
            var original = stored(f);
            var input = draft(f).put("recipe", "joint-clear-cup");
            sql(f.db, "UPDATE stall SET stateJson=replace(stateJson, '\"stars\":3', '\"stars\":7') WHERE oId='1'");
            assertThrows(IllegalStateException.class, () -> f.send("album-bind", input));
            assertEquals(stored(f), original);
            assertEquals(album(f).getInt("edition"), 1);
        }
    }

    @Test
    public void rejectsForgedAndDamagedPages() throws Exception {
        try (var f = new PondFixture()) {
            for (String field : List.of("snow", "seat", "note", "route", "lamp", "lampAt", "seal", "recipe")) {
                error(422, () -> f.send("album-bind", draft(f).put(field, "unknown")));
                var missing = draft(f);
                missing.remove(field);
                error(422, () -> f.send("album-bind", missing));
            }
            error(422, () -> f.send("album-bind", draft(f).put("note", "<h1>名字</h1>")));
            error(422, () -> f.send("album-bind", draft(f).put("edition", 1)));
            error(422, () -> f.send("album-bind", draft(f).put("lampAt", 1)));
            error(422, () -> f.send("album-bind", draft(f).put("lamp", "moon-foot")));
            error(422, () -> f.send("album-bind", draft(f).put("recipe", "soup-rice")));
            error(422, () -> f.send("album-bind", draft(f).put("lamp", "moon-foot").put("lampAt", f.time + 1)));
            error(409, () -> f.send("album-bind", draft(f).put("route", "cart")));
            error(409, () -> f.send("album-bind", draft(f).put("seal", "farm")));
            error(409, () -> f.send("album-bind", draft(f).put("lamp", "moon-foot").put("lampAt", f.time)));
            for (String id : List.of("joint-pepper-skewer", "solo-kelp-pot", "soup", "soup-tomato"))
                error(409, () -> f.send("album-bind", draft(f).put("recipe", id)));
            assertTrue(f.home().isNull("album"));
            f.send("album-bind", draft(f));
            String original = stored(f);
            for (String key : List.of("note", "edition", "summer", "stamp", "other")) {
                var data = new JSONObject(original);
                data.getJSONObject("album").put(key, "forged");
                sql(f.db, "UPDATE town SET stateJson=?", data.toString());
                assertThrows(RuntimeException.class, f::home);
                assertEquals(stored(f), data.toString());
            }
        }
    }
}
