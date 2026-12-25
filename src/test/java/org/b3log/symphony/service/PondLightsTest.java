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
import static org.testng.Assert.*;

public class PondLightsTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject choice(String color, String pattern) {
        return new JSONObject().put("color", color).put("pattern", pattern);
    }

    // 测试按屏幕上 1 到 8 号灯的实际连线逐盏翻转，独立于服务端出题和判题算法。
    private static String startFor(String pattern, String switches) {
        String edges = "12 23 34 56 67 78 48" + switch (pattern) {
            case "snake" -> "";
            case "ring" -> " 15";
            case "grid" -> " 15 26 37";
            default -> throw new AssertionError(pattern);
        };
        int[] lamps = new int[8];
        for (int i = 0; i < 8; i++) lamps[i] = 1 + switches.charAt(i) - '0';
        for (var edge : edges.split(" ")) {
            int a = edge.charAt(0) - '1', b = edge.charAt(1) - '1';
            lamps[a] += switches.charAt(b) - '0';
            lamps[b] += switches.charAt(a) - '0';
        }
        var result = new StringBuilder();
        for (int lamp : lamps) result.append(lamp % 2);
        return result.toString();
    }

    private static String bits(int n) {
        return Integer.toBinaryString(256 + n).substring(1);
    }

    static JSONObject solution(JSONObject state) {
        var run = state.getJSONObject("lights").getJSONObject("active");
        for (int n = 1; n < 256; n++) {
            if (startFor(run.getString("pattern"), bits(n)).equals(run.getString("initial")))
                return new JSONObject().put("switches", bits(n)).put("revision", state.getInt("revision"));
        }
        throw new AssertionError(run);
    }

    @Test
    public void everyPuzzleHasThePromisedDifficultyAndAcceptsEverySolution() {
        for (var pattern : List.of("snake", "ring", "grid")) {
            int steps = switch (pattern) { case "snake" -> 2; case "ring" -> 3; default -> 4; };
            int count = switch (pattern) { case "snake" -> 28; case "ring" -> 56; default -> 69; };
            var book = PondStory.blank();
            var seen = new HashSet<String>();
            String first = null;
            for (int i = 0; i <= count; i++) {
                PondLights.start(book, choice("mix", pattern).put("revision", 0));
                String start = book.getJSONObject("lightRun").getString("initial");
                PondLights.cancel(book, new JSONObject().put("revision", 0));
                if (i == count) {
                    assertEquals(start, first);
                    break;
                }
                if (i == 0) first = start;
                assertTrue(seen.add(start));
                assertTrue(start.contains("0") && start.contains("1"));
                int min = 9;
                for (int n = 0; n < 256; n++) {
                    boolean valid = startFor(pattern, bits(n)).equals(start);
                    assertEquals(LightPattern.of(pattern).solves(start, bits(n)), valid);
                    if (valid) min = Math.min(min, Integer.bitCount(n));
                }
                assertEquals(min, steps);
            }
        }
    }

    @Test
    public void onlyVerifiedFinishWritesTheBookAndTheWeeklyTotalTogether() throws Exception {
        try (var f = new PondFixture()) {
            var empty = f.pondState().getJSONObject("lights");
            assertEquals(empty.keySet(), Set.of("active", "pages"));
            assertTrue(empty.isNull("active") && empty.getJSONArray("pages").isEmpty());
            assertTrue(f.selectSQL("SELECT * FROM pond").isEmpty());
            error(422, () -> f.write(identity(), "light-start", choice("red", "snake")));
            error(422, () -> f.write(identity(), "light-start", choice("moon", "trip")));
            error(422, () -> f.write(identity(), "light-start", choice("mix", "grid").put("initial", "11111111")));
            error(409, () -> f.write(identity(), "light-cancel", new JSONObject()));
            error(409, () -> f.write(identity(), "light-finish", new JSONObject().put("switches", "11111111")));
            var start = choice("mix", "grid").put("revision", 0);
            f.pond.command(identity(), "light-start", "begin", start);
            var state = f.pondState();
            assertEquals(state.getJSONObject("lights").getJSONObject("active").keySet(), Set.of("color", "pattern", "initial"));
            assertEquals(state.getJSONObject("ferry").getInt("total"), 0);
            error(409, () -> f.write(identity(), "light-start", choice("sun", "snake")));
            for (Object mask : List.of(1, false, "0001010", "0111 010", "011001010", "１0001101", "0x000010")) {
                error(422, () -> f.write(identity(), "light-finish", new JSONObject().put("switches", mask)));
            }
            error(422, () -> f.write(identity(), "light-finish", solution(state).put("contributed", true)));
            error(409, () -> f.write(identity(), "light-finish", new JSONObject().put("switches", "00000000")));
            error(409, () -> f.pond.command(identity(), "light-finish", "stale", solution(state).put("revision", 0)));
            assertTrue(state.similar(f.pondState()));
            var input = solution(state);
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.pond.command(identity(), "light-finish", "finish", input));
            f.failReceipt = false;
            assertTrue(state.similar(f.pondState()));
            assertTrue(f.selectSQL("SELECT * FROM ferry").isEmpty());
            var receipt = f.pond.command(identity(), "light-finish", "finish", input);
            assertTrue(receipt.similar(f.pond.command(identity(), "light-finish", "finish", input)));
            error(409, () -> f.pond.command(identity(), "light-finish", "other", input));
            var done = f.pondState();
            assertEquals(done.getInt("revision"), 2);
            assertTrue(done.getJSONObject("lights").isNull("active"));
            assertEquals(done.getJSONObject("ferry").getInt("thisWeek"), 1);
            assertTrue(done.getJSONObject("lights").getJSONArray("pages").getJSONObject(0)
                    .similar(choice("mix", "grid").put("at", f.time).put("contributed", true)));
            for (String table : List.of("town", "farm", "inventory", "wallet", "ledger", "mail", "garage"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty(), table);
        }
    }

    private static boolean complete(PondFixture f, String color, String pattern) throws Exception {
        f.write(identity(), "light-start", choice(color, pattern));
        f.write(identity(), "light-finish", solution(f.pondState()));
        var pages = f.pondState().getJSONObject("lights").getJSONArray("pages");
        return pages.getJSONObject(pages.length() - 1).getBoolean("contributed");
    }

    @Test
    public void finishingAndTakingABoatHomeShareOneSlotInEitherOrderEvenAcrossMonday() throws Exception {
        for (boolean boatFirst : List.of(true, false)) {
            try (var f = new PondFixture()) {
                f.gather();
                f.dry("moon");
                var old = f.pondState();
                if (boatFirst) f.write(identity(), "home", new JSONObject());
                assertEquals(complete(f, "sun", "ring"), !boatFirst);
                if (!boatFirst) {
                    assertTrue(f.pondState().getJSONObject("draft").similar(old.getJSONObject("draft")));
                    f.write(identity(), "home", new JSONObject());
                }
                var state = f.pondState();
                assertEquals(state.getJSONArray("lamps").length(), 1);
                assertEquals(state.getInt("contributions"), 1);
                assertEquals(state.getJSONObject("ferry").getInt("total"), 1);
                f.time = state.getJSONObject("ferry").getLong("nextWeek") - 1;
                f.write(identity(), "light-start", choice("moon", "snake"));
                var input = solution(f.pondState());
                f.time++;
                assertFalse(f.pondState().getJSONObject("ferry").getBoolean("contributed"));
                f.pond.command(identity(), "light-finish", "new-week", input);
                var next = f.pondState().getJSONObject("ferry");
                assertEquals(next.getInt("total"), 2);
                assertEquals(next.getInt("thisWeek"), 1);
                assertTrue(next.getBoolean("contributed"));
                assertFalse(complete(f, "mix", "grid"));
                assertTrue(next.similar(f.pondState().getJSONObject("ferry")));
            }
        }
    }

    @Test
    public void visitsAndMailNeverRevealMyRunOrTakeMyFriendsSlot() throws Exception {
        try (var f = new PondFixture()) {
            f.openPonds();
            f.gather();
            f.dry("sun");
            var invitation = f.sendLamp();
            var visible = f.arrive();
            assertTrue(complete(f, "mix", "grid"));
            f.write(identity(), "light-start", choice("moon", "ring"));
            assertTrue(visible.similar(f.arrive()));
            assertTrue(f.pond.state(f.second()).getJSONObject("lights").getJSONArray("pages").isEmpty());
            var before = f.pondState();
            var switches = solution(before);
            f.write(f.second(), "accept", invitation);
            var mine = f.pondState();
            assertTrue(mine.getJSONObject("lights").similar(before.getJSONObject("lights")));
            assertEquals(mine.getInt("contributions"), 1);
            assertEquals(f.pond.state(f.second()).getInt("contributions"), 1);
            assertEquals(mine.getJSONObject("ferry").getInt("thisWeek"), 2);
            error(409, () -> f.pond.command(identity(), "light-finish", "old", switches));
            f.write(identity(), "light-finish", solution(mine));
            assertEquals(f.pondState().getJSONObject("ferry").getInt("total"), 2);
            sql(f.db, "UPDATE tokens SET scope='profile.read' WHERE oId='102'");
            error(403, () -> f.write(f.second(), "light-start", choice("moon", "ring")));
        }
    }

    @Test
    public void latestNineViewsAreBoundedAndCancelDoesNotEraseTheAlbum() throws Exception {
        try (var f = new PondFixture()) {
            for (String color : List.of("sun", "moon", "mix")) {
                for (String pattern : List.of("snake", "ring", "grid")) complete(f, color, pattern);
            }
            f.time++;
            assertFalse(complete(f, "sun", "snake"));
            var pages = f.pondState().getJSONObject("lights").getJSONArray("pages");
            assertEquals(pages.length(), 9);
            assertTrue(pages.getJSONObject(8).similar(choice("sun", "snake").put("at", f.time).put("contributed", false)));
            assertEquals(pages.getJSONObject(0).getString("pattern"), "ring");
            f.write(identity(), "light-start", choice("sun", "snake"));
            f.write(identity(), "light-cancel", new JSONObject());
            var state = f.pondState();
            assertTrue(state.getJSONObject("lights").isNull("active"));
            assertTrue(pages.similar(state.getJSONObject("lights").getJSONArray("pages")));
            assertEquals(state.getJSONObject("ferry").getInt("total"), 1);
        }
    }
}
