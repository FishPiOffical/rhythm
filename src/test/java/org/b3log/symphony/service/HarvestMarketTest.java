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

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class HarvestMarketTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    private static JSONObject market(TownStoryFixture f) throws Exception {
        return f.home().getJSONObject("harvest");
    }

    private static JSONArray orders(TownStoryFixture f) throws Exception {
        return market(f).getJSONObject("shift").getJSONArray("orders");
    }

    private static void open(TownStoryFixture f, String car) throws Exception {
        f.send("harvest-open", f.input(false).put("car", car));
    }

    private static JSONObject order(TownStoryFixture f, int index, String crop) throws Exception {
        var order = orders(f).getJSONObject(index);
        return f.input(false).put("guest", order.getString("guest")).put("dish", order.getString("dish")).put("crop", crop);
    }

    private static void banner(TownStoryFixture f, String id) throws Exception {
        f.send("harvest-banner", f.input(false).put("banner", id));
    }

    @Test
    public void handcartCanFinishAcrossMidnightWithoutOpeningAnyOtherGame() throws Exception {
        try (var f = new TownStoryFixture()) {
            assertTrue(market(f).isNull("shift"));
            assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
            f.time += DAY - 1_000;
            var firstDay = f.home().getString("day");
            error(409, () -> banner(f, "boat"));
            error(409, () -> open(f, "creek"));
            open(f, "");
            var initial = orders(f);
            assertEquals(initial.getJSONObject(0).getLong("readyAt"), f.time);
            assertEquals(initial.getJSONObject(2).getLong("readyAt"), f.time + 120_000);
            assertEquals(initial.getJSONObject(0).getString("guest"), "boat");
            assertTrue(initial.getJSONObject(0).isNull("crop"));
            error(409, () -> open(f, ""));
            error(409, () -> f.send("harvest-serve", order(f, 1, "")));
            error(422, () -> f.send("harvest-serve", order(f, 0, "").put("dish", "cake")));
            error(422, () -> f.send("harvest-serve", order(f, 0, "berry")));
            error(409, () -> f.send("harvest-serve", order(f, 0, "radish")));
            f.send("harvest-serve", order(f, 0, ""));
            banner(f, "boat");
            assertEquals(orders(f).getJSONObject(0).getString("crop"), "");
            assertEquals(market(f).getJSONArray("banners").toList(), List.of("boat"));
            error(409, () -> banner(f, "post"));
            f.time += 59_999;
            error(409, () -> f.send("harvest-serve", order(f, 1, "")));
            f.time++;
            f.send("harvest-serve", order(f, 1, ""));
            f.time += DAY * 5;
            assertEquals(market(f).getInt("rounds"), 0);
            f.send("harvest-serve", order(f, 2, ""));
            error(409, () -> f.send("harvest-serve", order(f, 2, "")));
            var done = market(f);
            assertEquals(done.getInt("rounds"), 1);
            assertEquals(done.getJSONArray("pages").getJSONObject(0).getString("day"), firstDay);
            assertEquals(done.getJSONArray("pages").getJSONObject(2).getString("day"), f.home().getString("day"));
            assertEquals(done.getJSONArray("banners").toList(), List.of("boat", "post", "herb"));
            error(409, () -> banner(f, "koi"));
            banner(f, "herb");
            open(f, "");
            assertEquals(market(f).getString("banner"), "herb");
            assertEquals(orders(f).getJSONObject(0).getString("guest"), "post");
            assertEquals(orders(f).getJSONObject(0).getString("dish"), "cake");
            banner(f, "");
            assertTrue(market(f).getString("banner").isEmpty());
            assertTrue(f.town.state(f.second()).getJSONObject("harvest").isNull("shift"));
            for (String table : List.of("farm", "wallet", "ledger", "member", "stall", "account", "garage"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty());
        }
    }

    @Test
    public void activeParkingAndDeliveryCannotBeUsedToBringSupplies() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.car();
            f.stock("scallion", 6);
            sql(f.db, "UPDATE drive SET endedAt=0");
            sql(f.db, "UPDATE garage SET driving='9'");
            error(409, () -> open(f, "creek"));
            sql(f.db, "UPDATE garage SET driving=''");
            sql(f.db, "UPDATE drive SET endedAt=?", f.time);
            error(409, () -> open(f, "punch"));
            f.send("dispatch", f.input(true).put("crop", "scallion").put("count", 3).put("total", 7).put("car", "creek"));
            var delivery = f.home().getJSONObject("delivery");
            var before = f.stored();
            error(409, () -> open(f, "creek"));
            open(f, "");
            assertTrue(delivery.similar(f.home().getJSONObject("delivery")));
            assertTrue(before.similar(f.stored()));
            assertEquals(f.selectSQL("SELECT * FROM drive").size(), 1);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void kitchenChecksCurrentStockAndNeverAdvancesTheFarm() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.car();
            f.stock("tomato", 1);
            f.stock("scallion", 1);
            f.stock("rice", 1);
            open(f, "creek");
            assertEquals(orders(f).getJSONObject(2).getLong("readyAt"), f.time + 60_000);
            var in = order(f, 0, "tomato");
            f.stock("tomato", 0);
            error(409, () -> f.send("harvest-serve", in));
            f.stock("tomato", 1);
            var original = f.stored();
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.town.command(identity(), "harvest-serve", "first-tomato", in));
            assertTrue(market(f).getJSONArray("pages").isEmpty());
            assertTrue(orders(f).getJSONObject(0).isNull("crop"));
            assertTrue(original.similar(f.stored()));
            f.failReceipt = false;
            f.town.command(identity(), "harvest-serve", "first-tomato", in);
            f.time += DAY;
            f.send("harvest-serve", order(f, 1, "scallion"));
            error(409, () -> banner(f, "koi"));
            error(409, () -> f.send("harvest-serve", order(f, 2, "berry")));
            f.send("harvest-serve", order(f, 2, "rice"));
            banner(f, "koi");
            assertEquals(market(f).getString("banner"), "koi");
            assertTrue(f.stored().similar(original));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            assertEquals(f.home().getLong("balance"), 0);

            var book = market(f).getJSONArray("pages");
            for (var crop : List.of("rice", "tomato", "scallion")) f.stock(crop, 0);
            var sold = f.stored();
            open(f, "");
            f.time += DAY;
            f.send("harvest-serve", order(f, 0, "rice"));
            f.send("harvest-serve", order(f, 1, "tomato"));
            f.send("harvest-serve", order(f, 2, "scallion"));
            assertTrue(book.similar(market(f).getJSONArray("pages")));
            assertTrue(f.stored().similar(sold));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void earlierSavesAndRetriesAreAtomic() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.send("stamp", f.input(false).put("stop", "market"));
            var saved = f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson");
            assertFalse(new JSONObject(saved).has("harvest"));
            assertTrue(market(f).isNull("shift"));
            assertEquals(saved, f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"));
            open(f, "");
            var initial = order(f, 0, "");
            var before = f.home();
            f.failReceipt = true;
            assertThrows(RepositoryException.class, () -> f.town.command(identity(), "harvest-serve", "serve-once", initial));
            assertTrue(f.home().similar(before));
            f.failReceipt = false;
            f.town.command(identity(), "harvest-serve", "serve-once", initial);
            f.town.command(identity(), "harvest-serve", "serve-once", initial);
            error(409, () -> f.send("harvest-serve", initial));
            error(409, () -> f.town.command(identity(), "harvest-serve", "serve-once", order(f, 1, "")));
            assertEquals(market(f).getJSONArray("pages").length(), 1);
            assertTrue(before.getJSONArray("stamps").similar(f.home().getJSONArray("stamps")));
            assertEquals(f.home().getInt("revision"), 3);
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "harvest-serve", "serve-once", initial));
        }
    }

    @Test
    public void recipeBookIsBoundedAndEachGuestTriesAllThreeDishes() throws Exception {
        try (var f = new TownStoryFixture()) {
            var choices = Map.of("soup", List.of("", "lettuce", "radish", "tomato"),
                    "bread", List.of("", "scallion", "wheat", "goldrice"),
                    "cake", List.of("", "rice", "berry", "apple"));
            for (var c : FarmRules.CROPS) f.stock(c.id(), 1);
            var data = f.stored();
            while (data.getJSONArray("beds").length() < 24) data.getJSONArray("beds").put(JSONObject.NULL);
            f.setData(data.put("xp", FarmRules.threshold(50)));
            var original = f.stored();
            var pairings = new HashSet<String>();
            for (int round = 0; round < 5; round++) {
                open(f, "");
                f.time += DAY;
                for (int i = 0; i < 3; i++) {
                    var order = orders(f).getJSONObject(i);
                    var dish = order.getString("dish");
                    pairings.add(order.getString("guest") + ":" + dish);
                    f.send("harvest-serve", order(f, i, choices.get(dish).get(round % 4)));
                }
            }
            assertEquals(pairings.size(), 9);
            var result = market(f);
            assertEquals(result.getInt("rounds"), 5);
            assertEquals(result.getJSONArray("pages").length(), 12);
            assertEquals(result.getJSONArray("pages").getJSONObject(0).getString("day"), "2026-12-22");
            assertTrue(original.similar(f.stored()));
        }
    }

    @Test
    public void rejectsInventedOrdersAndCorruptProgress() throws Exception {
        try (var f = new TownStoryFixture()) {
            error(422, () -> f.send("harvest-open", f.input(false)));
            error(422, () -> f.send("harvest-open", f.input(false).put("car", "").put("openedAt", 1)));
            open(f, "");
            error(422, () -> f.send("harvest-serve", order(f, 0, "").put("guest", "stranger")));
            error(422, () -> f.send("harvest-serve", order(f, 0, "").put("crop", 1)));
            error(422, () -> f.send("harvest-serve", order(f, 0, "").put("amount", 1)));
            error(422, () -> banner(f, "custom"));
            f.send("harvest-serve", order(f, 0, ""));
            var data = new JSONObject(f.selectSQL("SELECT stateJson FROM town").getFirst().getString("stateJson"));
            var h = data.getJSONObject("harvest");
            h.getJSONArray("pages").getJSONObject(0).put("guest", "post");
            sql(f.db, "UPDATE town SET stateJson=?", data.toString());
            assertThrows(IllegalStateException.class, f::home);
            h.getJSONArray("pages").getJSONObject(0).put("guest", "boat");
            h.put("rounds", 0.5);
            sql(f.db, "UPDATE town SET stateJson=?", data.toString());
            assertThrows(IllegalStateException.class, f::home);
            h.put("rounds", 0).put("banner", "koi");
            sql(f.db, "UPDATE town SET stateJson=?", data.toString());
            assertThrows(IllegalStateException.class, f::home);
            data.getJSONObject("harvest").put("banner", "").getJSONArray("served").put("berry");
            sql(f.db, "UPDATE town SET stateJson=?", data.toString());
            assertThrows(IllegalStateException.class, f::home);
        }
    }
}
