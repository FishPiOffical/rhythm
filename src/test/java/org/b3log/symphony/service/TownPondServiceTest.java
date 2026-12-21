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
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class TownPondServiceTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    private static JSONObject note() {
        return new JSONObject().put("peerId", "2").put("wish", "dream");
    }

    @Test
    public void readingNeverEnrollsAndEveryWriteChecksTheOwnerAndShape() throws Exception {
        try (var f = new PondFixture()) {
            var first = f.pondState();
            assertFalse(first.getBoolean("visits"));
            assertEquals(first.getInt("revision"), 0);
            assertEquals(first.getJSONObject("ferry").getInt("total"), 0);
            assertTrue(first.isNull("draft") && first.isNull("car"));
            error(403, () -> f.pond.friends(identity(), 1, null));
            error(422, () -> f.write(identity(), "visits", new JSONObject().put("allow", "yes")));
            error(422, () -> f.write(identity(), "visits", new JSONObject().put("allow", true).put("actor", "2")));
            error(422, () -> f.write(identity(), "unknown", new JSONObject()));
            error(422, () -> f.write(identity(), "wave", note().put("peerId", "1")));
            error(422, () -> f.write(identity(), "invite", note().put("peerId", " 2")));
            error(422, () -> f.write(identity(), "wave", note().put("wish", "自选内容")));
            error(403, () -> f.write(identity(), "wave", note()));
            error(409, () -> f.write(identity(), "gather", new JSONObject().put("spot", "pattern")));
            error(409, () -> f.write(identity(), "fold", new JSONObject().put("color", "moon").put("car", "")));
            error(409, () -> f.write(identity(), "home", new JSONObject()));
            error(409, () -> f.write(identity(), "place", new JSONObject().put("slot", "lotus").put("color", "moon")));
            error(409, () -> f.write(identity(), "place", new JSONObject().put("slot", "stall").put("color", "sun")));
            for (String table : List.of("pond", "mail", "ferry", "receipt", "town", "farm", "garage", "inventory", "wallet", "ledger"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty(), table);
            sql(f.db, "UPDATE tokens SET scope='profile.read' WHERE oId='102'");
            error(403, () -> f.write(f.second(), "visits", new JSONObject().put("allow", true)));
        }
    }

    @Test
    public void soloOfflineRoundTripReplaysOnceAndPreservesOwnership() throws Exception {
        try (var f = new PondFixture()) {
            f.gather();
            assertEquals(f.pondState().getJSONArray("spots").length(), 3);
            var fold = new JSONObject().put("revision", 3).put("color", "sun").put("car", "");
            error(409, () -> f.pond.command(identity(), "fold", "car", new JSONObject(fold.toString()).put("car", "creek")));
            f.pond.command(identity(), "fold", "fold", fold);
            f.time += PondStory.DRY_MS - 1;
            error(409, () -> f.write(identity(), "home", new JSONObject()));
            f.time++;
            var input = new JSONObject().put("revision", 4);
            var receipt = f.pond.command(identity(), "home", "home", input);
            assertTrue(receipt.similar(f.pond.command(identity(), "home", "home", input)));
            error(409, () -> f.pond.command(identity(), "home", "other", input));
            error(409, () -> f.pond.command(identity(), "home", "home", input.put("revision", 5)));
            var state = f.pondState();
            assertTrue(state.isNull("draft"));
            assertEquals(state.getString("placed"), "sun");
            assertEquals(state.getJSONObject("ferry").getInt("stage"), 1);
            assertTrue(state.getJSONObject("ferry").getBoolean("contributed"));
            f.write(identity(), "place", new JSONObject().put("slot", "lotus").put("color", "sun"));
            assertEquals(f.pondState().getString("bank"), "lotus");
            f.write(identity(), "place", new JSONObject().put("slot", "lotus").put("color", ""));
            assertEquals(f.pondState().getString("placed"), "");
            assertEquals(f.pondState().getJSONArray("lamps").length(), 1);
            assertEquals(f.pond.state(f.second()).getJSONArray("lamps").length(), 0);
            f.dry("sun");
            f.write(identity(), "home", new JSONObject());
            assertEquals(f.pondState().getJSONArray("lamps").length(), 1);
            f.time = state.getJSONObject("ferry").getLong("nextWeek") - PondStory.DRY_MS;
            f.dry("moon");
            assertFalse(f.pondState().getJSONObject("ferry").getBoolean("contributed"));
            f.write(identity(), "home", new JSONObject());
            var ferry = f.pondState().getJSONObject("ferry");
            assertEquals(ferry.getInt("stage"), 2);
            assertEquals(ferry.getInt("thisWeek"), 1);
            assertEquals(ferry.getInt("total"), 2);
            assertEquals(f.pondState().getInt("contributions"), 2);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            assertEquals(f.home().getInt("revision"), 0);
        }
    }

    @Test
    public void oldMaterialsAndCarAffectOnlyTheKeepsake() throws Exception {
        try (var f = new PondFixture()) {
            f.adopt();
            f.car();
            sql(f.db, "INSERT INTO inventory VALUES('1:reed','1','reed',1,0)");
            assertTrue(f.pondState().getBoolean("pattern"));
            sql(f.db, "UPDATE inventory SET quantity=0 WHERE itemId='reed'");
            assertFalse(f.pondState().getBoolean("pattern"));
            sql(f.db, "INSERT INTO collection VALUES ('31','1','reed-boat')");
            assertTrue(f.pondState().getBoolean("pattern"));
            var old = f.home();
            f.write(identity(), "gather", new JSONObject().put("spot", "pattern"));
            assertEquals(f.pondState().getJSONObject("car").getString("id"), "creek");
            var car = new JSONObject().put("car", "creek").put("color", "moon");
            sql(f.db, "UPDATE garage SET driving='9'");
            sql(f.db, "UPDATE drive SET endedAt=0");
            assertTrue(f.pondState().isNull("car"));
            error(409, () -> f.write(identity(), "fold", car));
            sql(f.db, "UPDATE garage SET driving=''");
            sql(f.db, "UPDATE drive SET endedAt=?", f.time - DAY / 2);
            f.write(identity(), "fold", car);
            assertTrue(old.similar(f.home()));
            f.time += DAY;
            f.write(identity(), "home", new JSONObject());
            assertEquals(f.pondState().getJSONArray("lamps").getJSONObject(0).getString("car"), "creek");
            assertEquals(f.selectSQL("SELECT * FROM collection").size(), 1);
            assertTrue(f.selectSQL("SELECT * FROM pet_ledger").isEmpty());
        }
    }

    @Test
    public void waveAndLampAreIndependentAndDoNotExposePrivateProgress() throws Exception {
        try (var f = new PondFixture()) {
            f.openPonds();
            f.gather();
            f.dry("moon");
            f.write(identity(), "wave", note());
            var ticket = f.sendLamp();
            var visit = f.arrive();
            assertEquals(visit.keySet(), Set.of("id", "name", "placed", "bank", "stall", "canInvite", "canWave", "wave", "invite"));
            assertEquals(visit.getJSONObject("invite").keySet(), Set.of("color", "ticket", "expiresAt", "wish"));
            assertEquals(visit.getJSONObject("wave").getString("wish"), "dream");
            assertTrue(f.pondState().getJSONObject("draft").getJSONObject("offer").getBoolean("active"));
            error(409, () -> f.write(identity(), "wave", note()));
            error(409, () -> f.write(identity(), "invite", note()));
            error(409, () -> f.write(f.second(), "accept", new JSONObject(ticket.toString()).put("ticket", 999)));
            var confirm = ticket.put("revision", f.pond.state(f.second()).getInt("revision"));
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.pond.command(f.second(), "accept", "pair", confirm));
            f.failReceipt = false;
            assertTrue(f.pondState().getJSONObject("draft").has("offer"));
            assertEquals(f.pondState().getJSONObject("ferry").getInt("total"), 0);
            assertTrue(f.pond.state(f.second()).getJSONArray("memories").isEmpty());
            var result = f.pond.command(f.second(), "accept", "pair", confirm);
            assertTrue(result.similar(f.pond.command(f.second(), "accept", "pair", confirm)));
            error(409, () -> f.write(f.second(), "accept", ticket));
            error(409, () -> f.write(identity(), "home", new JSONObject()));
            assertTrue(f.arrive().isNull("invite"));
            var mine = f.pondState();
            var theirs = f.pond.state(f.second());
            assertEquals(mine.getString("placed"), "moon");
            assertEquals(theirs.getString("stall"), "moon");
            assertEquals(theirs.getJSONArray("lamps").length(), 0);
            assertEquals(mine.getJSONArray("memories").getJSONObject(0).getString("role"), "guest");
            assertEquals(theirs.getJSONArray("memories").getJSONObject(0).getString("role"), "host");
            assertEquals(mine.getJSONObject("ferry").getInt("total"), 2);
            assertEquals(theirs.getInt("contributions"), 1);
            f.write(f.second(), "place", new JSONObject().put("slot", "stall").put("color", ""));
            assertEquals(f.pond.state(f.second()).getString("stall"), "");
            error(409, () -> f.write(f.second(), "place", new JSONObject().put("slot", "willow").put("color", "moon")));
            f.time += DAY;
            assertTrue(f.arrive().isNull("wave"));
            f.write(identity(), "wave", note());
            assertEquals(f.selectSQL("SELECT * FROM mail").size(), 1);
        }
    }

    @Test
    public void oneWeeklyMarkPerParticipantEvenWithDifferentRoutes() throws Exception {
        try (var f = new PondFixture()) {
            f.openPonds();
            f.gather();
            f.dry("sun");
            f.write(identity(), "home", new JSONObject());
            f.dry("moon");
            f.write(f.second(), "accept", f.sendLamp());
            assertEquals(f.pondState().getJSONObject("ferry").getInt("total"), 2);
            f.time += DAY * 7;
            f.dry("moon");
            f.write(f.second(), "accept", f.sendLamp());
            var ferry = f.pondState().getJSONObject("ferry");
            assertEquals(ferry.getInt("thisWeek"), 2);
            assertEquals(ferry.getInt("total"), 4);
            assertEquals(ferry.getInt("stage"), 3);
            assertEquals(f.pondState().getJSONArray("memories").length(), 1);
            assertEquals(f.pondState().getInt("contributions"), 2);
            assertEquals(f.pond.state(f.second()).getInt("contributions"), 2);
            assertTrue(f.selectSQL("SELECT * FROM wallet").isEmpty());
        }
    }

    @Test
    public void declineWithdrawTimeoutAndHomeBeforeAnswerKeepTheOriginal() throws Exception {
        try (var f = new PondFixture()) {
            f.openPonds();
            f.gather();
            f.dry("sun");
            var ticket = f.sendLamp();
            f.write(f.second(), "decline", ticket);
            assertTrue(f.pondState().getJSONObject("draft").getBoolean("returned"));
            assertTrue(f.arrive().isNull("invite"));
            f.time += DAY;
            f.sendLamp();
            error(409, () -> f.write(f.second(), "accept", ticket));
            f.write(identity(), "withdraw", new JSONObject());
            assertTrue(f.arrive().isNull("invite"));
            f.time += DAY;
            var expired = f.sendLamp();
            f.time += DAY;
            error(409, () -> f.write(f.second(), "accept", expired));
            assertFalse(f.pondState().getJSONObject("draft").getJSONObject("offer").getBoolean("active"));
            f.write(identity(), "withdraw", new JSONObject());
            var current = f.sendLamp();
            f.write(identity(), "home", new JSONObject());
            error(409, () -> f.write(f.second(), "accept", current));
            assertEquals(f.pondState().getString("placed"), "sun");
            assertEquals(f.pondState().getJSONObject("ferry").getInt("total"), 1);
            assertEquals(f.pond.state(f.second()).getInt("contributions"), 0);
        }
    }

    @Test
    public void consentAndLiveFollowRecordsAreRequiredOnEveryVisitAndAnswer() throws Exception {
        for (String change : List.of("close", "unfollow", "sender")) {
            try (var f = new PondFixture()) {
                f.openPonds();
                f.gather();
                f.dry("moon");
                var ticket = f.sendLamp();
                f.write(identity(), "wave", note());
                var who = change.equals("sender") ? identity() : f.second();
                if (change.equals("unfollow")) sql(f.db, "DELETE FROM follow WHERE followerId='2'");
                else f.write(who, "visits", new JSONObject().put("allow", false));
                error(403, f::arrive);
                error(403, () -> f.write(f.second(), "accept", ticket));
                if (change.equals("unfollow")) sql(f.db, "INSERT INTO follow VALUES('2','1',0,'77')");
                else f.write(who, "visits", new JSONObject().put("allow", true));
                assertTrue(f.arrive().isNull("wave") && f.arrive().isNull("invite"));
                error(409, () -> f.write(f.second(), "accept", ticket));
                sql(f.db, "UPDATE u SET userStatus=1 WHERE oId='2'");
                error(403, () -> f.pond.friends(identity(), 1, "2"));
                f.write(identity(), "home", new JSONObject());
                assertEquals(f.pondState().getString("placed"), "moon");
            }
        }
    }

    @Test
    public void listOnlyIncludesActiveMutualPondsAndUsesRealPagination() throws Exception {
        try (var f = new PondFixture()) {
            f.openPonds();
            sql(f.db, "INSERT INTO follow VALUES('2','1',0,'31')");
            assertEquals(f.pond.friends(identity(), 1, null).getJSONArray("items").length(), 1);
            error(422, () -> f.pond.friends(identity(), 0, null));
            error(422, () -> f.pond.friends(identity(), 1, "1"));
            for (int i = 3; i <= 10; ++i) {
                String id = Integer.toString(i);
                sql(f.db, "INSERT INTO u(oId,userStatus) VALUES(?,?)", id, i == 9 ? 1 : 0);
                sql(f.db, "INSERT INTO pond SELECT ?,?,stateJson FROM pond WHERE oId='2'", id, i == 10 ? 0 : 1);
                sql(f.db, "INSERT INTO follow VALUES('1',?,0,?),(?,'1',0,?)", id, "4" + id, id, "5" + id);
            }
            var first = f.pond.friends(identity(), 1, null);
            var last = f.pond.friends(identity(), 2, null);
            assertTrue(first.getBoolean("more"));
            assertEquals(first.getJSONArray("items").length(), 6);
            assertFalse(last.getBoolean("more"));
            assertEquals(last.getJSONArray("items").length(), 1);
        }
    }
}
