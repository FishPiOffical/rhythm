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
import org.b3log.symphony.util.ApiV3PetRules;
import org.json.JSONObject;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.testng.Assert.*;

public class PondTrailTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject start(String story, String route, String petId) {
        return new JSONObject().put("story", story).put("route", route).put("petId", petId);
    }

    static JSONObject stop(String spot) { return new JSONObject().put("spot", spot); }

    static void learn(PondFixture f) throws Exception {
        f.adopt();
        sql(f.db, "INSERT INTO skill VALUES ('1','1000','exploration',3),('1','1000','expression',10)");
    }

    private static JSONObject trail(PondFixture f) throws Exception {
        return f.pondState().getJSONObject("trail");
    }

    private static JSONObject active(PondFixture f) throws Exception {
        return trail(f).getJSONObject("active");
    }

    private static void step(PondFixture f, String spot) throws Exception {
        f.write(identity(), "trail-step", stop(spot));
    }

    @Test
    public void existingBookRemainsPlayableAndVisitingNeverIncludesTrails() throws Exception {
        try (var f = new PondFixture()) {
            assertTrue(trail(f).isNull("pet"));
            assertTrue(f.selectSQL("SELECT * FROM pond").isEmpty());
            f.openPonds();
            f.gather();
            f.dry("sun");
            var before = f.pondState();
            error(409, () -> f.write(identity(), "trail-start", start("letter", "ask", "")));
            error(409, () -> f.write(identity(), "trail-start", start("basket", "ask", "1000")));
            f.write(identity(), "trail-start", start("basket", "track", ""));
            assertFalse(f.arrive().has("trail"));
            step(f, "market");
            var run = active(f);
            assertTrue(run.getJSONArray("steps").isEmpty());
            assertEquals(run.getString("miss"), "market");
            assertFalse(run.getString("hint").isEmpty());
            error(409, () -> f.write(identity(), "trail-start", start("basket", "ask", "")));
            step(f, "willow");
            assertEquals(active(f).getString("hint"), "");
            error(409, () -> step(f, "willow"));
            step(f, "mill");
            step(f, "pier");
            assertTrue(trail(f).isNull("active"));
            assertTrue(f.pondState().getJSONObject("draft").similar(before.getJSONObject("draft")));
            assertTrue(f.pondState().getJSONObject("ferry").similar(before.getJSONObject("ferry")));
            assertTrue(f.arrive().keySet().stream().noneMatch(k -> k.startsWith("trail")));
            assertTrue(f.pond.state(f.second()).getJSONObject("trail").getJSONArray("pages").isEmpty());
            f.write(identity(), "home", new JSONObject());
            assertEquals(trail(f).getJSONArray("pages").length(), 1);
            f.write(identity(), "trail-start", start("letter", "ask", ""));
            f.write(identity(), "trail-leave", new JSONObject());
            assertTrue(trail(f).isNull("active"));
            assertEquals(trail(f).getJSONArray("pages").length(), 1);
            assertEquals(f.pondState().getJSONArray("lamps").length(), 1);
        }
    }

    @Test
    public void learnedSkillMustBelongToTheIdleCurrentPetAtEveryStop() throws Exception {
        try (var f = new PondFixture()) {
            f.adopt();
            var track = start("basket", "track", "1000");
            var ask = start("basket", "ask", "1000");
            sql(f.db, "INSERT INTO skill VALUES ('1','1000','expression',0),('1','99','exploration',20),"
                    + "('2','1000','exploration',8)");
            error(409, () -> f.write(identity(), "trail-start", track));
            error(409, () -> f.write(identity(), "trail-start", ask));
            sql(f.db, "UPDATE skill SET experience=1 WHERE skillId='expression'");
            sql(f.db, "UPDATE pet SET activityKind='rest',activityEndsAt=?", f.time + 1);
            error(409, () -> f.write(identity(), "trail-start", ask));
            f.time++;
            assertFalse(trail(f).getJSONObject("pet").getBoolean("busy"));
            error(409, () -> f.write(identity(), "trail-start", track));
            f.write(identity(), "trail-start", ask);
            step(f, "market");
            assertTrue(active(f).getString("clue").contains("伙伴"));
            sql(f.db, "INSERT INTO activity VALUES ('1','1000','course',?,0)", f.time - 1000);
            assertTrue(trail(f).getJSONObject("pet").getBoolean("busy"));
            assertTrue(active(f).isNull("clue"));
            error(409, () -> step(f, "pier"));
            sql(f.db, "UPDATE activity SET claimedAt=?", f.time);
            step(f, "pier");
            sql(f.db, "UPDATE pet SET oId='1001'");
            sql(f.db, "INSERT INTO skill VALUES ('1','1001','expression',10)");
            error(409, () -> step(f, "mill"));
            f.write(identity(), "trail-walk", new JSONObject());
            assertEquals(active(f).getJSONArray("steps").toList(), List.of("market", "pier"));
            step(f, "mill");
            assertTrue(trail(f).getJSONArray("pages").getJSONObject(0).getString("petName").isEmpty());
            assertFalse(trail(f).getJSONObject("pet").getBoolean("seat"));
        }
    }

    @Test
    public void recognizesAutomaticRestWithoutChangingThePet() throws Exception {
        try (var f = new PondFixture()) {
            learn(f);
            sql(f.db, "UPDATE pet SET energy=10,lastCalculatedAt=?", f.time);
            var stored = f.selectSQL("SELECT * FROM pet").getFirst();
            long start = ApiV3PetRules.autoRestAt(stored);
            assertTrue(start > f.time);
            f.time = start - 1;
            assertFalse(trail(f).getJSONObject("pet").getBoolean("busy"));
            f.time = start;
            assertTrue(trail(f).getJSONObject("pet").getBoolean("busy"));
            error(409, () -> f.write(identity(), "trail-start", start("basket", "track", "1000")));
            f.write(identity(), "trail-start", start("basket", "track", ""));
            f.time += ApiV3PetRules.REST_DURATION;
            assertFalse(trail(f).getJSONObject("pet").getBoolean("busy"));
            assertTrue(f.selectSQL("SELECT * FROM pet").getFirst().similar(stored));
        }
    }

    @Test
    public void canWalkFromAnyStepEvenWhenPetNeverReturns() throws Exception {
        for (int at = 0; at < 3; at++) {
            try (var f = new PondFixture()) {
                learn(f);
                f.write(identity(), "trail-start", start("basket", "track", "1000"));
                if (at > 0) step(f, "willow");
                if (at > 1) step(f, "lotus");
                sql(f.db, "DELETE FROM pet");
                assertTrue(active(f).isNull("clue"));
                f.write(identity(), "trail-walk", new JSONObject());
                if (at == 0) step(f, "willow");
                if (at < 2) step(f, "mill");
                step(f, "pier");
                assertEquals(trail(f).getJSONArray("pages").length(), 1);
            }
        }
    }

    private record Branch(String story, String route, String first, String foot, String pet, String end) { }

    @Test
    public void allTwelveRoutesCanBeRepeatedWithoutExpandingTheBookOrSpending() throws Exception {
        var paths = List.of(
                new Branch("basket", "track", "willow", "mill", "lotus", "pier"),
                new Branch("basket", "ask", "market", "bridge", "pier", "mill"),
                new Branch("letter", "track", "pier", "lotus", "willow", "bridge"),
                new Branch("letter", "ask", "bridge", "market", "mill", "pier"),
                new Branch("rain", "track", "mill", "pier", "bridge", "lotus"),
                new Branch("rain", "ask", "lotus", "willow", "market", "bridge"));
        try (var f = new PondFixture()) {
            learn(f);
            for (int round = 0; round < 2; round++) {
                for (var path : paths) {
                    for (var id : List.of("", "1000")) {
                        f.write(identity(), "trail-start", start(path.story, path.route, id));
                        var stops = List.of(path.first, id.isEmpty() ? path.foot : path.pet, path.end);
                        for (var stop : stops) {
                            assertFalse(active(f).getString("clue").isBlank());
                            step(f, stop);
                        }
                        assertTrue(trail(f).isNull("active"));
                        var pages = trail(f).getJSONArray("pages");
                        var last = pages.getJSONObject(pages.length() - 1);
                        assertEquals(last.keySet(), Set.of("story", "route", "steps", "petName", "at"));
                        assertEquals(last.getJSONArray("steps").toList(), stops);
                        assertEquals(last.getString("petName"), id.isEmpty() ? "" : "涼草");
                        assertEquals(last.getLong("at"), f.time++);
                    }
                }
                assertEquals(trail(f).getJSONArray("pages").length(), 12);
            }
            assertTrue(trail(f).getJSONObject("pet").getBoolean("seat"));
            sql(f.db, "UPDATE pet SET oId='2000'");
            assertFalse(trail(f).getJSONObject("pet").getBoolean("seat"));
            assertTrue(f.selectSQL("SELECT * FROM activity").isEmpty());
            assertEquals(f.selectSQL("SELECT quantity FROM inventory").getFirst().getInt("quantity"), 3);
            assertEquals(f.selectSQL("SELECT experience FROM pet").getFirst().getInt("experience"), 0);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            assertTrue(f.selectSQL("SELECT * FROM wallet").isEmpty());
            assertEquals(f.pondState().getInt("contributions"), 0);
            assertEquals(f.state().getInt("revision"), 0);
        }
    }

    @Test
    public void lastStepReceiptAndStoryCommitOrRollBackTogether() throws Exception {
        try (var f = new PondFixture()) {
            learn(f);
            f.write(identity(), "trail-start", start("basket", "track", "1000"));
            step(f, "willow");
            step(f, "lotus");
            var arrival = stop("pier").put("revision", 3);
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.pond.command(identity(), "trail-step", "finish", arrival));
            f.failReceipt = false;
            assertEquals(active(f).getJSONArray("steps").length(), 2);
            assertTrue(trail(f).getJSONArray("pages").isEmpty());
            var receipt = f.pond.command(identity(), "trail-step", "finish", arrival);
            assertTrue(receipt.similar(f.pond.command(identity(), "trail-step", "finish", arrival)));
            error(409, () -> f.pond.command(identity(), "trail-step", "another", arrival));
            assertEquals(f.pondState().getInt("revision"), 4);
            assertEquals(trail(f).getJSONArray("pages").length(), 1);
        }
    }
}
