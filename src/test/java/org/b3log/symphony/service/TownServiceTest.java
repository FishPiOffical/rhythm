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

public class TownServiceTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    private static JSONObject order(TownStoryFixture f) throws Exception {
        return f.input(true).put("crop", "scallion").put("count", 3).put("total", 7).put("car", "");
    }

    @Test
    public void walkUsesOnlyVisibleCultivationLayersAndCompatibleDye() throws Exception {
        try (var f = new TownStoryFixture()) {
            var player = f.journey(false);
            player.remove("gear");
            f.savePlayer(player);
            var plain = f.home().getJSONObject("mountain");
            assertTrue(plain.getJSONObject("look").getBoolean("robe"));
            assertEquals(plain.getString("wornDye"), "");
            var equipped = new JSONObject().put("outfit", "fisher").put("dye", "mist-dye");
            var gear = new JSONObject().put("owned", new JSONObject()).put("equipped", equipped)
                    .put("face", new JSONObject().put("hair", "braid"));
            f.savePlayer(player.put("gear", gear));
            var dressed = f.home().getJSONObject("mountain");
            assertTrue(dressed.getJSONObject("look").getBoolean("basket"));
            assertFalse(dressed.getJSONObject("look").has("face"));
            assertFalse(dressed.has("gear"));
            assertEquals(dressed.getString("wornDye"), "mist-dye");
            var face = new JSONObject().put("hair", "short").put("skin", "wheat").put("shape", "oval")
                    .put("eyes", "smile").put("secret", 1);
            gear.put("paperDoll", new JSONObject().put("robe", false).put("hat", false).put("basket", false)
                    .put("sword", false).put("face", face).put("secret", true));
            equipped.put("dye", "unknown");
            f.savePlayer(player);
            var current = f.home().getJSONObject("mountain");
            var look = current.getJSONObject("look");
            assertFalse(look.getBoolean("hat") || look.getBoolean("robe") || look.has("secret"));
            assertEquals(look.getJSONObject("face").getString("hair"), "short");
            assertFalse(look.getJSONObject("face").has("secret"));
            assertEquals(current.getString("wornDye"), "");
            assertTrue(new JSONObject(f.selectSQL("SELECT stateJson FROM player").getFirst().getString("stateJson")).similar(player));
        }
    }

    @Test
    public void sixPrivateStampsNeedNoOtherGameAndKeepTheFirstDay() throws Exception {
        try (var f = new TownStoryFixture()) {
            assertTrue(f.home().getJSONArray("stamps").isEmpty());
            var stops = List.of("valley", "delivery", "market", "pond", "home", "farm");
            int index = 0;
            for (var stop : stops) {
                var day = f.home().getString("day");
                var in = f.input(false).put("stop", stop);
                var receipt = f.town.command(identity(), "stamp", "once-" + stop, in);
                f.time += DAY;
                f.town.command(identity(), "stamp", "once-" + stop, in);
                error(409, () -> f.send("stamp", f.input(false).put("stop", stop)));
                var saved = f.home().getJSONArray("stamps");
                var stamp = saved.getJSONObject(index++);
                assertEquals(stamp.length(), 2);
                assertEquals(stamp.getString("stop"), stop);
                assertEquals(stamp.getString("day"), day);
                assertEquals(saved.length(), index);
                assertEquals(f.home().getInt("revision"), index);
                assertEquals(receipt.getString("action"), "stamp");
            }
            assertTrue(f.town.state(f.second()).getJSONArray("stamps").isEmpty());
            assertEquals(f.selectSQL("SELECT * FROM receipt").size(), 6);
            for (String table : List.of("farm", "player", "stall", "wallet", "ledger"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty());
        }
    }

    @Test
    public void stampOnOlderSavesIsAtomicAndIndependentOfActiveOrders() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.stock("scallion", 6);
            f.send("dispatch", order(f));
            var delivery = f.home().getJSONObject("delivery");
            var farm = f.stored();
            var legacy = new JSONObject(f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"));
            legacy.remove("stamps");
            sql(f.db, "UPDATE town SET stateJson=?", legacy.toString());
            assertTrue(f.home().getJSONArray("stamps").isEmpty());
            assertEquals(f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"), legacy.toString());
            var input = f.input(false).put("stop", "home");
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.town.command(identity(), "stamp", "old", input));
            assertTrue(f.home().getJSONArray("stamps").isEmpty());
            f.failReceipt = false;
            f.town.command(identity(), "stamp", "old", input);
            error(409, () -> f.town.command(identity(), "stamp", "old", f.input(false).put("stop", "pond")));
            error(409, () -> f.send("stamp", new JSONObject(input.toString()).put("stop", "pond")));
            f.send("pinwheel", f.input(false).put("place", true));
            assertTrue(f.stored().similar(farm));
            assertTrue(f.home().getJSONObject("delivery").similar(delivery));
            assertEquals(f.home().getJSONArray("stamps").length(), 1);
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "stamp", "old", input));
        }
    }

    @Test
    public void stampsRejectCoordinatesExtraRewardsAndCorruptedEntries() throws Exception {
        try (var f = new TownStoryFixture()) {
            for (Object stop : List.of("", 1, false, " home", "user", "delivery!", "Home", JSONObject.NULL))
                error(422, () -> f.send("stamp", f.input(false).put("stop", stop)));
            for (String field : List.of("x", "day", "balance", "userId", "farmRevision"))
                error(422, () -> f.send("stamp", f.input(false).put("stop", "farm").put(field, 1)));
            assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
            f.send("stamp", f.input(false).put("stop", "farm"));
            var data = new JSONObject(f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"));
            var stamps = data.getJSONArray("stamps");
            stamps.put(stamps.getJSONObject(0));
            sql(f.db, "UPDATE town SET stateJson=?", data.toString());
            assertThrows(IllegalStateException.class, f::home);
            assertThrows(IllegalStateException.class, () -> f.send("stamp", new JSONObject().put("revision", 1).put("stop", "pond")));
            assertEquals(f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"), data.toString());
        }
    }

    @Test
    public void yardShowsOnlyTheFirstThreeFarmPlotsInPlace() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.stock("rice", 3);
            f.act("sow", new JSONObject().put("crop", "scallion").put("plot", 2));
            f.act("sow", new JSONObject().put("crop", "lettuce").put("plot", 4));
            var before = f.stored();
            var farm = f.home().getJSONObject("farm");
            var preview = farm.getJSONArray("preview");
            assertEquals(preview.length(), 3);
            assertTrue(preview.isNull(0) && preview.isNull(2));
            assertEquals(farm.getJSONArray("dates").length(), 2);
            var second = preview.getJSONObject(1);
            assertEquals(second.length(), 4);
            for (String key : List.of("crop", "plantedAt", "readyAt", "watered"))
                assertEquals(second.get(key), before.getJSONArray("beds").getJSONObject(1).get(key));
            assertTrue(f.stored().similar(before));
        }
    }

    @Test
    public void privateReadDoesNotSettleOrCreate() throws Exception {
        try (var f = new TownStoryFixture()) {
            var first = f.home();
            assertEquals(first.getInt("revision"), 0);
            for (String field : List.of("farm", "delivery", "pet", "parking", "mountain", "balance")) assertTrue(first.isNull(field));
            for (String table : List.of("farm", "town", "player", "stall", "wallet", "receipt"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty());
            f.adopt();
            f.car();
            f.journey(true);
            f.partnerOrder();
            f.stock("rice", 3);
            f.send("pinwheel", f.input(false).put("place", true));
            assertTrue(f.home().getBoolean("pinwheel"));
            var other = f.town.state(f.second());
            assertFalse(other.getBoolean("pinwheel"));
            assertTrue(other.isNull("pet") && other.isNull("farm") && other.isNull("mountain") && other.isNull("parking"));
            error(422, () -> f.send("pinwheel", f.input(false).put("place", false).put("userId", "2")));
            error(422, () -> f.send("pinwheel", f.input(false).put("place", "true")));
            error(409, () -> f.send("pinwheel", new JSONObject().put("revision", 0).put("place", false)));
            error(422, () -> f.send("gift", f.input(false)));
            f.time += DAY * 2;
            assertEquals(f.home().getJSONObject("market").getString("order"), "");
            var stall = new JSONObject(f.selectSQL("SELECT stateJson FROM stall").getFirst().getString("stateJson"));
            assertEquals(stall.getJSONObject("active").getString("status"), "invited");
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void undatedOldPageKeepsItsStoryWithoutInventingATimestamp() throws Exception {
        try (var f = new TownStoryFixture()) {
            var player = f.journey(false);
            var original = player.getJSONObject("journeyPages").getJSONObject("0/foot");
            original.remove("completedAt");
            f.savePlayer(player);
            var shown = f.home().getJSONObject("mountain").getJSONArray("pages").getJSONObject(0);
            assertEquals(shown.getString("story"), original.getString("story"));
            assertTrue(shown.has("completedAt") && shown.isNull("completedAt"));
            var saved = new JSONObject(f.selectSQL("SELECT stateJson FROM player").getFirst().getString("stateJson"));
            assertFalse(saved.getJSONObject("journeyPages").getJSONObject("0/foot").has("completedAt"));
        }
    }

    @Test
    public void beginnerCanFinishAloneInAnyOrder() throws Exception {
        try (var f = new TownStoryFixture()) {
            error(409, () -> f.send("chime", f.input(false).put("route", "foot")));
            error(422, () -> f.send("cook", f.input(false).put("customer", "fisher").put("first", "pot").put("second", "cup")));
            assertEquals(f.home().getInt("revision"), 0);
            for (var entry : PartnerStallService.MENU.entrySet()) {
                var recipe = entry.getValue();
                f.send("cook", f.input(false).put("customer", entry.getKey()).put("first", recipe.get(1)).put("second", recipe.get(0)));
                error(409, () -> f.send("cook", f.input(false).put("customer", entry.getKey()).put("first", recipe.get(0)).put("second", recipe.get(1))));
            }
            assertEquals(f.home().getJSONArray("recipes").length(), 3);
            assertTrue(f.home().getJSONObject("market").getJSONArray("recipes").isEmpty());
            var player = f.journey(false);
            var input = new JSONObject().put("region", 0);
            CultivationJourneyService.garden(player, "garden-gather", input, f.time);
            f.savePlayer(player);
            assertTrue(f.home().getJSONObject("mountain").getBoolean("hasSeed"));
            CultivationJourneyService.garden(player, "garden-plant", input, f.time);
            f.savePlayer(player);
            f.time += DAY / 3;
            assertEquals(f.home().getJSONObject("mountain").getJSONObject("plot").getLong("readyAt"), f.time);
            error(409, () -> f.send("chime", f.input(false).put("route", "foot")));
            CultivationJourneyService.garden(player, "garden-harvest", new JSONObject(), f.time);
            f.savePlayer(player);
            f.send("chime", f.input(false).put("route", "foot"));
            assertEquals(f.home().getString("tune"), "foot");
            f.send("chime", f.input(false).put("route", ""));
            f.time += 2 * DAY;
            f.send("chime", f.input(false).put("route", "foot"));
            assertEquals(f.home().getJSONArray("souvenirs").toList(), List.of("foot"));
            error(409, () -> f.send("chime", f.input(false).put("route", "cart")));
            assertTrue(f.home().isNull("balance"));
            assertTrue(f.selectSQL("SELECT * FROM stall").isEmpty());
        }
    }

    @Test
    public void onlyCompletedSharedRecipesCountAndOldDyeIsNotConsumed() throws Exception {
        try (var f = new TownStoryFixture()) {
            var player = f.journey(true);
            CultivationEquipment.grantGardenDye(player, "mist-dye");
            for (var route : List.of("pet", "cart")) {
                CultivationJourneyService.collect(player, new JSONObject().put("region", 0).put("route", route)
                        .put("story", "从山边经过").put("completedAt", f.time));
            }
            f.savePlayer(player);
            var stall = f.partnerOrder();
            assertEquals(f.home().getJSONObject("market").getString("order"), "invited");
            error(409, () -> f.send("chime", f.input(false).put("route", "foot")));
            f.finishStall(stall);
            var book = f.home().getJSONObject("market").getJSONArray("recipes");
            assertEquals(book.getJSONObject(0).getString("cookName"), "阿禾");
            assertEquals(book.getJSONObject(0).getInt("stars"), 3);
            assertFalse(f.home().toString().contains("private"));
            assertEquals(f.home().getJSONObject("mountain").getJSONArray("pages").getJSONObject(0).getString("guestName"), "阿禾");
            for (var route : List.of("foot", "cart", "pet")) f.send("chime", f.input(false).put("route", route));
            assertEquals(f.home().getJSONArray("souvenirs").length(), 3);
            assertTrue(f.home().getJSONObject("mountain").getBoolean("dye"));
            f.stock("scallion", 3);
            assertEquals(f.home().getJSONObject("farm").getInt("bonus"), 2);
            error(409, () -> f.send("dispatch", order(f)));
            f.send("dispatch", order(f).put("total", 9));
            assertEquals(f.home().getJSONObject("delivery").getInt("total"), 9);
        }
    }

    @Test
    public void dispatchCannotPayTwiceOrRaiseTheDailyLimit() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.stock("scallion", 6);
            var bad = order(f);
            error(409, () -> f.send("dispatch", order(f).put("car", "lotus")));
            error(409, () -> f.send("dispatch", order(f).put("total", 70)));
            f.act("sow", new JSONObject().put("crop", "scallion").put("plot", 1));
            error(409, () -> f.send("dispatch", bad));
            var input = order(f);
            f.town.command(identity(), "dispatch", "dispatch-once", input);
            f.town.command(identity(), "dispatch", "dispatch-once", input);
            assertEquals(f.stored().getJSONObject("stock").getInt("scallion"), 3);
            assertEquals(f.home().getJSONObject("delivery").getLong("readyAt"), f.time + 20 * 60_000);
            error(409, () -> f.send("collect", f.input(true)));
            error(409, () -> f.send("dispatch", order(f)));
            f.time += 20 * 60_000;
            f.setData(f.stored().put("sales", FarmRules.DAILY_SALES - 6));
            error(409, () -> f.send("collect", f.input(true)));
            assertEquals(f.home().getLong("balance"), 0L);
            assertFalse(f.home().isNull("delivery"));
            var previous = f.input(true);
            f.time += DAY;
            error(409, () -> f.send("collect", previous));
            var confirmation = f.input(true);
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.town.command(identity(), "collect", "collect-once", confirmation));
            assertEquals(f.home().getLong("balance"), 0);
            assertFalse(f.home().isNull("delivery"));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            f.failReceipt = false;
            f.town.command(identity(), "collect", "collect-once", confirmation);
            f.town.command(identity(), "collect", "collect-once", confirmation);
            assertEquals(f.home().getLong("balance"), 7);
            assertEquals(f.state().getInt("sales"), 7);
            assertTrue(f.home().isNull("delivery"));
            assertEquals(f.selectSQL("SELECT * FROM ledger").size(), 1);
            error(409, () -> f.send("collect", f.input(true)));
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "collect", "collect-once", confirmation));
        }
    }

    @Test
    public void parkingHasNoExtraIncomeAndReturnIsAllOrNothing() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.stock("scallion", 6);
            f.car();
            sql(f.db, "UPDATE drive SET endedAt=0");
            sql(f.db, "UPDATE garage SET driving='9'");
            assertEquals(f.home().getJSONObject("parking").getString("id"), "creek");
            error(409, () -> f.send("dispatch", order(f).put("car", "creek")));
            sql(f.db, "UPDATE garage SET driving=''");
            sql(f.db, "UPDATE drive SET endedAt=?", f.time);
            f.send("dispatch", order(f).put("car", "creek"));
            assertEquals(f.home().getJSONObject("delivery").getLong("readyAt"), f.time + 5 * 60_000L);
            f.stock("scallion", 96);
            error(409, () -> f.send("recall", f.input(true)));
            assertFalse(f.home().isNull("delivery"));
            f.stock("scallion", 93);
            f.send("recall", f.input(true));
            assertTrue(f.home().isNull("delivery"));
            assertEquals(f.stored().getJSONObject("stock").getInt("scallion"), 96);
            error(409, () -> f.send("dispatch", order(f)));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            assertEquals(f.selectSQL("SELECT * FROM drive").size(), 1);
        }
    }

    @Test
    public void foodRequiresCurrentPetAndAtomicJournal() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.stock("rice", 3);
            error(409, () -> f.send("food", f.input(true).put("petId", "1000")));
            f.adopt();
            var input = f.input(true).put("petId", "1000");
            error(409, () -> f.send("food", f.input(true).put("petId", "99")));
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.town.command(identity(), "food", "ration", input));
            assertEquals(f.home().getJSONObject("pet").getInt("food"), 3);
            assertEquals(f.stored().getJSONObject("stock").getInt("rice"), 3);
            assertTrue(f.selectSQL("SELECT * FROM pet_log").isEmpty());
            assertTrue(f.selectSQL("SELECT * FROM pet_ledger").isEmpty());
            f.failReceipt = false;
            f.town.command(identity(), "food", "ration", input);
            f.town.command(identity(), "food", "ration", input);
            assertEquals(f.home().getJSONObject("pet").getInt("food"), 4);
            assertEquals(f.stored().getJSONObject("stock").getInt("rice"), 1);
            assertEquals(f.selectSQL("SELECT * FROM pet_log").size(), 1);
            assertEquals(f.selectSQL("SELECT * FROM pet_ledger").getFirst().getInt("foodDelta"), 1);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            error(409, () -> f.send("food", f.input(true).put("petId", "1000")));
            f.time += DAY;
            error(409, () -> f.send("food", f.input(true).put("petId", "1000")));
        }
    }

    @Test
    public void restEndsWithoutClaimingAnActivity() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.stock("rice", 1);
            f.adopt();
            sql(f.db, "UPDATE pet SET activityKind='rest',activityEndsAt=?", f.time + 1000);
            assertEquals(f.home().getJSONObject("pet").getString("activity"), "rest");
            error(409, () -> f.send("search", f.input(true).put("petId", "1000")));
            f.time += 1000;
            assertEquals(f.home().getJSONObject("pet").getString("activity"), "");
            f.send("search", f.input(true).put("petId", "1000"));
            assertTrue(f.home().getBoolean("searchedToday"));
        }
    }

    @Test
    public void activePetsCannotSearchEvenAfterDeadlineUntilClaimed() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.stock("rice", 1);
            f.adopt();
            sql(f.db, "INSERT INTO activity VALUES('1','1000','work',?,0)", f.time + 1000);
            f.time += 2000;
            error(409, () -> f.send("search", f.input(true).put("petId", "1000")));
            sql(f.db, "UPDATE activity SET claimedAt=?", f.time);
            int seeds = f.stored().getJSONObject("seeds").getInt("radish");
            f.send("search", f.input(true).put("petId", "1000"));
            assertEquals(f.stored().getJSONObject("seeds").getInt("radish"), seeds + 2);
            error(409, () -> f.send("search", f.input(true).put("petId", "1000")));
            assertTrue(f.home().getBoolean("searchedToday"));
            f.time += DAY;
            assertFalse(f.home().getBoolean("searchedToday"));
        }
    }
}
