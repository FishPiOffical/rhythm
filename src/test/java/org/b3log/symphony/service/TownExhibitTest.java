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
import java.util.Map;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.HarvestTablesTest.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class TownExhibitTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject book(TownStoryFixture f) throws Exception { return f.home().getJSONObject("exhibit"); }
    static JSONObject start(TownStoryFixture f, String piece) throws Exception { return f.input(false).put("piece", piece); }
    static JSONObject steps(TownStoryFixture f, String... ids) throws Exception {
        return f.input(false).put("steps", new JSONArray(List.of(ids)));
    }
    static JSONObject bind(TownStoryFixture f) throws Exception {
        return f.input(false).put("question", new JSONArray(List.of("bamboo", "mail", "bowl"))).put("cover", "snow");
    }

    private static JSONObject edition(TownStoryFixture f) throws Exception { return book(f).getJSONObject("edition"); }
    private static JSONObject active(TownStoryFixture f) throws Exception { return book(f).getJSONObject("active"); }

    private static void stampAndRevisit(TownStoryFixture f) throws Exception {
        f.send("exhibit-start", start(f, "stamp-home"));
        f.send("exhibit-revisit", steps(f, "walk", "arrive", "stamp"));
    }

    @Test
    public void firstStampIsEnoughButNoOneCanInventAPageOrUseAnotherAccount() throws Exception {
        try (var f = new PondFixture()) {
            var empty = book(f);
            assertEquals(empty.keySet(), Set.of("active", "edition", "choices"));
            assertTrue(empty.getJSONArray("choices").isEmpty() && empty.isNull("active") && empty.isNull("edition"));
            assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
            for (String id : List.of("stamp-home", "album", "guide", "host", "post", "window", "shift"))
                error(409, () -> f.send("exhibit-start", start(f, id)));
            for (String id : List.of("stamp-me", "guide ", "stamp", "road", ""))
                error(422, () -> f.send("exhibit-start", start(f, id)));
            error(409, () -> f.send("exhibit-cancel", f.input(false)));
            f.send("stamp", f.input(false).put("stop", "home"));
            for (String k : List.of("actor", "day", "stop", "farmRevision", "pondRevision"))
                error(422, () -> f.send("exhibit-start", start(f, "stamp-home").put(k, "1")));
            error(409, () -> f.town.command(f.second(), "exhibit-start", "other", start(f, "stamp-home").put("revision", 0)));
            var selected = start(f, "stamp-home");
            f.town.command(identity(), "exhibit-start", "first", selected);
            f.town.command(identity(), "exhibit-start", "first", selected);
            error(409, () -> f.send("exhibit-start", selected));
            error(409, () -> f.send("exhibit-start", start(f, "stamp-home")));
            error(409, () -> f.send("exhibit-bind", bind(f)));
            error(422, () -> f.send("exhibit-cancel", f.input(false).put("edition", 1)));
            assertEquals(active(f).keySet(), Set.of("piece", "day", "stop", "revisited"));
            assertFalse(active(f).getBoolean("revisited"));
            for (var bad : List.of(steps(f, "stamp", "arrive", "walk"), steps(f, "sow", "reap", "open"),
                    steps(f, "walk", "stamp"), steps(f, "walk", "arrive", "stamp", "stamp"),
                    steps(f, "walk", "arrive", "stamp").put("stop", "home"), steps(f).put("steps", "walk")))
                error(422, () -> f.send("exhibit-revisit", bad));
            f.send("exhibit-revisit", steps(f, "walk", "arrive", "stamp"));
            error(409, () -> f.send("exhibit-revisit", steps(f, "walk", "arrive", "stamp")));
            for (var invalid : List.of(List.of("boat", "boat", "mail"), List.of("boat", "not-me", "bamboo"),
                    List.of("boat", 1, "mail"), List.of("basket", "boat"), List.of("basket", "boat", "pinwheel", "mail")))
                error(422, () -> f.send("exhibit-bind", bind(f).put("question", new JSONArray(invalid))));
            for (var bad : List.of(bind(f).put("cover", "lake"), bind(f).put("share", true),
                    bind(f).put("question", JSONObject.NULL), bind(f).put("edition", 1)))
                error(422, () -> f.send("exhibit-bind", bad));
            var last = bind(f);
            f.failReceipt = true;
            expectThrows(RepositoryException.class, () -> f.town.command(identity(), "exhibit-bind", "save", last));
            assertTrue(active(f).getBoolean("revisited") && book(f).isNull("edition"));
            f.failReceipt = false;
            f.town.command(identity(), "exhibit-bind", "save", last);
            f.town.command(identity(), "exhibit-bind", "save", last);
            var result = edition(f);
            assertTrue(book(f).isNull("active"));
            assertEquals(result.keySet(), Set.of("piece", "day", "stop", "question", "cover", "boundDay", "edition"));
            assertEquals(result.getInt("edition"), 1);
            assertTrue(result.getJSONArray("question").similar(last.getJSONArray("question")));
            assertTrue(f.town.state(f.second()).getJSONObject("exhibit").similar(empty));
            for (String table : List.of("wallet", "ledger", "farm", "pond", "mail", "pet", "drive", "stall", "player"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty(), table);
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "exhibit-bind", "save", last));
        }
    }

    @Test
    public void rebindKeepsTheLastEditionUntilChangedAndNeverRewritesTheAlbum() throws Exception {
        try (var f = new PondFixture()) {
            f.send("stamp", f.input(false).put("stop", "home"));
            stampAndRevisit(f);
            f.send("exhibit-bind", bind(f));
            var first = edition(f);
            f.time += DAY;
            stampAndRevisit(f);
            f.send("exhibit-bind", bind(f));
            assertTrue(book(f).isNull("active") && edition(f).similar(first));
            stampAndRevisit(f);
            assertTrue(edition(f).similar(first));
            f.send("exhibit-cancel", f.input(false));
            assertTrue(book(f).isNull("active") && edition(f).similar(first));
            stampAndRevisit(f);
            f.send("exhibit-bind", bind(f).put("question", new JSONArray(List.of("mail", "bamboo", "bowl"))));
            assertEquals(edition(f).getInt("edition"), 2);
            assertEquals(edition(f).getString("boundDay"), "2026-12-22");
            assertEquals(edition(f).getString("day"), "2026-12-21");

            for (var snow : List.of("cat", "bird")) {
                f.send("album-bind", f.input(false).put("snow", snow).put("seat", "yard").put("note", "home")
                        .put("route", "").put("lamp", "").put("lampAt", 0).put("recipe", "").put("seal", "home"));
                if (snow.equals("cat")) {
                    f.send("exhibit-start", start(f, "album"));
                    f.time += DAY;
                }
            }
            var latest = f.home().getJSONObject("album");
            assertEquals(latest.getString("day"), "2026-12-23");
            assertEquals(active(f).getString("day"), "2026-12-22");
            f.send("exhibit-revisit", steps(f, "select", "decorate", "bind"));
            f.send("exhibit-bind", bind(f).put("cover", "pine"));
            assertEquals(edition(f).getInt("edition"), 3);
            assertEquals(edition(f).getString("day"), "2026-12-22");
            assertTrue(f.home().getJSONObject("album").similar(latest));
        }
    }

    private static JSONObject farmPiece(PondFixture f, String id) throws Exception {
        return start(f, id).put("farmRevision", f.home().getJSONObject("farm").getInt("revision"));
    }

    private static void farmMemories(PondFixture f) throws Exception {
        f.act("open", new JSONObject());
        for (var id : List.of("supper", "tables", "seeds", "shop")) {
            error(422, () -> f.send("exhibit-start", start(f, id)));
            error(409, () -> f.send("exhibit-start", farmPiece(f, id)));
        }
        int round = 1;
        for (var counts : List.of("{scallion:2,lettuce:2,radish:2}", "{scallion:2,lettuce:2,radish:1,tomato:1}",
                "{lettuce:2,radish:1,tomato:1,wheat:2}")) {
            f.act("supper-sow", new JSONObject().put("route", "takeout").put("round", round++).put("counts", new JSONObject(counts)));
            f.time += DAY;
            f.act("harvest", plot(0));
        }
        f.act("supper-open", new JSONObject().put("route", "takeout").put("round", 2));
        var stale = farmPiece(f, "supper");
        f.send("table-prepare", f.input(true).put("story", "swap"));
        f.act("sow", plot(0).put("crop", "scallion"));
        f.time += DAY;
        f.act("harvest", plot(0));
        f.send("table-open", order(f, "swap", "boat"));
        f.send("table-serve", serve(order(f, "swap", "boat"), 1, 3, 5));
        error(409, () -> f.send("exhibit-start", farmPiece(f, "tables")));
        f.send("table-serve", serve(order(f, "swap", "post"), 2, 4, 6));
        f.act("seed-join", FarmSeedFairTest.village(1));
        f.act("seed-rotate", FarmSeedFairTest.gold());
        f.act("seed-finish", FarmSeedFairTest.keep(1, 5));
        f.act("shop-start", FarmShopTest.order());
        f.act("shop-first", FarmShopTest.answer(4, 1, 0, 1));
        error(409, () -> f.send("exhibit-start", farmPiece(f, "shop")));
        f.act("shop-finish", FarmShopTest.answer(3, 1, 2));
        error(409, () -> f.send("exhibit-start", stale.put("revision", f.home().getInt("revision"))));
    }

    private static void townMemories(PondFixture f) throws Exception {
        for (String stop : TownService.STOPS) f.send("stamp", f.input(false).put("stop", stop));
        f.send("album-bind", f.input(false).put("snow", "cat").put("seat", "yard").put("note", "home")
                .put("route", "").put("lamp", "").put("lampAt", 0).put("recipe", "").put("seal", "farm"));
        f.send("window-show", TownWindowTest.exhibit(f, "stamp-home"));
        f.send("window-step", TownWindowTest.guess(f, "wheel", "farm"));
        f.send("window-step", TownWindowTest.guess(f, "wok", "market"));
        f.send("window-step", TownWindowTest.guess(f, "oar", "pond"));
        f.send("window-mail", f.input(false).put("note", "invite"));
        f.send("post-start", TownPostTest.start(f, "lantern", ""));
        for (int i = 0; i < 2; i++) f.send("post-stamp", TownPostTest.stamp(f, i));
        f.send("post-give", TownPostTest.give(f, "maker"));
        f.send("shift-start", TownShiftTest.start(f, "listen", "boat", ""));
        f.send("shift-pass", TownShiftTest.answer(f));
        f.send("shift-serve", TownShiftTest.answer(f));
        completeGuide(f, List.of("farm", "valley", "delivery"));
        f.send("host-start", TownHostTest.start(f, "street"));
        f.send("host-menu", TownHostTest.menu(f));
        f.send("host-serve", TownHostTest.order(f));
        f.send("host-return", TownHostTest.visit(f));
    }

    @Test
    public void allSixteenChoicesAreVerifiedAndCanBeRevisitedWithoutChargingAgain() throws Exception {
        try (var f = new PondFixture()) {
            farmMemories(f);
            townMemories(f);
            var before = f.stored();
            int balance = f.home().getInt("balance");
            var seen = new HashSet<String>();
            var actions = Map.of("album", "select decorate bind", "window", "show listen send", "post", "collect cross deliver",
                    "shift", "choose pass serve", "guide", "plan ring find", "host", "invite menu welcome",
                    "supper", "sow reap open", "tables", "reap seat serve", "seeds", "pick rotate save", "shop", "order solve change");
            for (Object value : book(f).getJSONArray("choices")) {
                var item = (JSONObject) value;
                assertEquals(item.keySet(), Set.of("piece", "day", "stop"));
                var id = item.getString("piece");
                assertTrue(seen.add(id));
                assertEquals(item.isNull("day"), id.equals("supper"));
                if (id.equals("guide")) {
                    var pages = TownGuideTest.guide(f).getJSONArray("pages");
                    assertEquals(item.getString("stop"), pages.getJSONObject(pages.length() - 1).getString("found"));
                }
                var input = Set.of("supper", "tables", "seeds", "shop").contains(id) ? farmPiece(f, id) : start(f, id);
                f.send("exhibit-start", input);
                assertTrue(active(f).similar(item.put("revisited", false)));
                f.send("exhibit-revisit", steps(f, actions.getOrDefault(id, "walk arrive stamp").split(" ")));
                assertTrue(active(f).getBoolean("revisited"));
                f.send("exhibit-cancel", f.input(false));
            }
            assertEquals(seen.size(), 16);
            assertTrue(seen.containsAll(actions.keySet()));
            for (String stop : TownService.STOPS) assertTrue(seen.contains("stamp-" + stop));
            assertTrue(before.similar(f.stored()));
            assertEquals(f.home().getInt("balance"), balance);
            assertTrue(f.town.state(f.second()).getJSONObject("exhibit").getJSONArray("choices").isEmpty());
        }
    }

    private static String completeGuide(TownStoryFixture f, List<String> stops) throws Exception {
        f.send("guide-start", TownGuideTest.start(f, "foot", true).put("stops", new JSONArray(stops)));
        for (int i = 0; i < 3; i++) f.send("guide-ring", TownGuideTest.next(f, i));
        var find = TownGuideTest.next(f, 3);
        f.send("guide-find", find);
        return find.getString("stop");
    }

    @Test
    public void replayedGuideUpdatesTheChoiceButNotTheDraftOrEdition() throws Exception {
        try (var f = new PondFixture()) {
            // 两条路线没有共同站点，随机画签指向哪一站都能区分手记。
            var first = List.of("farm", "valley", "delivery");
            var second = List.of("home", "pond", "market");
            String original = completeGuide(f, first);
            f.send("exhibit-start", start(f, "guide"));
            f.send("exhibit-revisit", steps(f, "plan", "ring", "find"));
            f.send("exhibit-bind", bind(f));
            var previous = edition(f);
            assertEquals(previous.getString("stop"), original);
            assertEquals(previous.getString("day"), "2026-12-21");

            f.time += DAY;
            String selected = completeGuide(f, second);
            f.send("exhibit-start", start(f, "guide"));
            var draft = active(f);
            assertEquals(draft.getString("stop"), selected);
            assertEquals(draft.getString("day"), "2026-12-22");

            f.time += DAY;
            String latest = completeGuide(f, first);
            var pages = TownGuideTest.guide(f).getJSONArray("pages");
            assertEquals(pages.length(), 2);
            assertEquals(pages.getJSONObject(0).getJSONArray("stops").toList(), second);
            assertEquals(pages.getJSONObject(1).getJSONArray("stops").toList(), first);
            var exhibit = book(f);
            var choices = exhibit.getJSONArray("choices");
            assertEquals(choices.length(), 1);
            assertEquals(choices.getJSONObject(0).getString("piece"), "guide");
            assertEquals(choices.getJSONObject(0).getString("stop"), latest);
            assertEquals(choices.getJSONObject(0).getString("day"), "2026-12-23");
            assertTrue(exhibit.getJSONObject("active").similar(draft));
            assertTrue(exhibit.getJSONObject("edition").similar(previous));

            f.send("exhibit-revisit", steps(f, "plan", "ring", "find"));
            f.send("exhibit-bind", bind(f));
            var revised = edition(f);
            assertEquals(revised.getInt("edition"), 2);
            assertEquals(revised.getString("stop"), selected);
            assertEquals(revised.getString("day"), "2026-12-22");
            assertEquals(revised.getString("boundDay"), "2026-12-23");
        }
    }

    private static JSONObject pondPiece(PondFixture f, String id) throws Exception {
        return start(f, id).put("pondRevision", f.pondState().getInt("revision"));
    }

    @Test
    public void pondRechecksLatestCompletedPageAndNeverAddsAnotherContribution() throws Exception {
        try (var f = new PondFixture()) {
            f.write(identity(), "trail-start", PondTrailTest.start("basket", "track", ""));
            var stale = pondPiece(f, "trail");
            error(409, () -> f.send("exhibit-start", stale));
            for (String spot : List.of("willow", "mill", "pier")) f.write(identity(), "trail-step", PondTrailTest.stop(spot));
            error(409, () -> f.send("exhibit-start", stale));
            f.time += DAY;
            f.write(identity(), "light-start", PondLightsTest.choice("moon", "snake"));
            error(409, () -> f.send("exhibit-start", pondPiece(f, "lights")));
            f.write(identity(), "light-finish", PondLightsTest.solution(f.pondState()));
            var before = f.pondState();
            assertTrue(book(f).getJSONArray("choices").isEmpty());
            for (String piece : List.of("trail", "lights")) {
                error(422, () -> f.send("exhibit-start", start(f, piece)));
                error(409, () -> f.town.command(f.second(), "exhibit-start", piece, pondPiece(f, piece).put("revision", 0)));
                f.send("exhibit-start", pondPiece(f, piece));
                assertEquals(active(f).getString("day"), piece.equals("trail") ? "2026-12-21" : "2026-12-22");
                f.send("exhibit-revisit", piece.equals("trail") ? steps(f, "ask", "search", "return")
                        : steps(f, "color", "arrange", "light"));
                f.send("exhibit-bind", bind(f).put("cover", "lamp"));
                assertEquals(edition(f).getString("piece"), piece);
            }
            assertTrue(f.pondState().similar(before));
        }
    }

    private static void completeLights(PondFixture f, String pattern) throws Exception {
        f.write(identity(), "light-start", PondLightsTest.choice("moon", pattern));
        f.write(identity(), "light-finish", PondLightsTest.solution(f.pondState()));
    }

    @Test
    public void replayedLightsBecomeTheLatestOnlyForNewSelections() throws Exception {
        try (var f = new PondFixture()) {
            completeLights(f, "snake");
            f.send("exhibit-start", pondPiece(f, "lights"));
            f.send("exhibit-revisit", steps(f, "color", "arrange", "light"));
            f.send("exhibit-bind", bind(f));
            var previous = edition(f);
            assertEquals(previous.getString("day"), "2026-12-21");

            f.time += DAY;
            completeLights(f, "ring");
            f.send("exhibit-start", pondPiece(f, "lights"));
            f.send("exhibit-revisit", steps(f, "color", "arrange", "light"));
            var draft = active(f);
            assertEquals(draft.getString("day"), "2026-12-22");

            f.time += DAY;
            completeLights(f, "snake");
            var pages = f.pondState().getJSONObject("lights").getJSONArray("pages");
            assertEquals(pages.length(), 2);
            assertEquals(pages.getJSONObject(0).getString("pattern"), "ring");
            assertEquals(pages.getJSONObject(1).getString("pattern"), "snake");
            assertEquals(pages.getJSONObject(1).getLong("at"), f.time);
            assertTrue(active(f).similar(draft));
            assertTrue(edition(f).similar(previous));

            f.send("exhibit-cancel", f.input(false));
            f.send("exhibit-start", pondPiece(f, "lights"));
            assertEquals(active(f).getString("day"), "2026-12-23");
            assertTrue(edition(f).similar(previous));
            assertTrue(book(f).getJSONArray("choices").isEmpty());
        }
    }

    @Test
    public void corruptedSnapshotsDoNotLeakPrivateFieldsOrPermitSilentOverwrite() throws Exception {
        try (var f = new PondFixture()) {
            f.send("stamp", f.input(false).put("stop", "home"));
            stampAndRevisit(f);
            f.send("exhibit-bind", bind(f));
            f.send("exhibit-start", start(f, "stamp-home"));
            var raw = f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson");
            for (var key : List.of("piece", "day", "stop", "revisited", "ownerId")) {
                var damaged = new JSONObject(raw);
                damaged.getJSONObject("exhibit").getJSONObject("active").put(key, "farm");
                assertThrows(RuntimeException.class, () -> TownExhibit.view(damaged, new JSONObject(), f.time));
            }
            for (var key : List.of("cover", "boundDay", "question", "edition", "ownerId")) {
                var damaged = new JSONObject(raw);
                damaged.getJSONObject("exhibit").getJSONObject("edition").put(key, "bad");
                assertThrows(RuntimeException.class, () -> TownExhibit.view(damaged, new JSONObject(), f.time));
            }
            var impossible = new JSONObject(raw);
            impossible.getJSONObject("exhibit").getJSONObject("edition").put("edition", 2);
            assertThrows(IllegalStateException.class, () -> TownExhibit.view(impossible, new JSONObject(), f.time));
        }
    }
}
