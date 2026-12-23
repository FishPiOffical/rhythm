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

import java.util.ArrayList;
import java.util.List;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class FarmPlantingTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    private static JSONObject counts(int... quantities) {
        var result = new JSONObject();
        for (int i = 0; i < quantities.length; i++) {
            if (quantities[i] > 0) result.put(CROPS.get(i).id(), quantities[i]);
        }
        return result;
    }

    private static JSONObject planting(JSONObject counts) { return new JSONObject().put("counts", counts); }
    private static JSONObject plot(int n) { return new JSONObject().put("plot", n); }
    private static JSONObject menu(String route, int round) {
        return new JSONObject().put("route", route).put("round", round);
    }
    private static JSONObject batch(String route, int round, JSONObject counts) {
        return menu(route, round).put("counts", counts);
    }
    private static JSONObject supper(TownFixture f) throws Exception {
        return f.state().getJSONObject("mix").getJSONObject("supper");
    }
    private static JSONObject journey(TownFixture f) throws Exception { return supper(f).getJSONObject("journey"); }

    @Test
    public void oldFarmAndPrivatePlans() throws Exception {
        try (var f = new TownFixture()) {
            assertEquals(f.state().getJSONObject("mix").getJSONArray("plans").length(), 3);
            assertTrue(f.selectSQL("SELECT * FROM farm").isEmpty());
            error(409, () -> f.act("mix", planting(counts(1))));
            f.act("open", new JSONObject());
            assertTrue(supper(f).isNull("journey"));
            assertFalse(f.stored().has("plans") || f.stored().has("supper"));
            f.act("sow", plot(0).put("crop", "rice"));
            var planted = f.stored();
            f.act("plan-save", planting(counts(0, 0, 0, 0, 0, 6)).put("slot", 1));
            f.act("plan-save", planting(counts(1, 2)).put("slot", 3));
            f.act("plan-save", planting(counts(3, 2)).put("slot", 1));
            assertTrue(f.stored().getJSONObject("seeds").similar(planted.getJSONObject("seeds")));
            assertTrue(f.stored().getJSONArray("beds").similar(planted.getJSONArray("beds")));
            var plans = f.state().getJSONObject("mix").getJSONArray("plans");
            assertTrue(plans.getJSONObject(0).similar(counts(3, 2)) && plans.isNull(1) && plans.getJSONObject(2).similar(counts(1, 2)));
            assertTrue(f.farm.state(f.second()).getJSONObject("mix").getJSONArray("plans").isNull(0));
            error(422, () -> f.act("plan-save", planting(counts(2)).put("slot", 4)));
            error(422, () -> f.act("plan-remove", new JSONObject().put("slot", 0)));
            error(409, () -> f.act("plan-remove", new JSONObject().put("slot", 2)));
            f.act("plan-remove", new JSONObject().put("slot", 1));
            assertTrue(f.state().getJSONObject("mix").getJSONArray("plans").isNull(0));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void validatesTheWholeMixAndOnlyFillsEmptyPlots() throws Exception {
        try (var f = new TownFixture()) {
            while (!"rain".equals(weather(GardenWalletService.date(f.time)))) f.time += DAY;
            f.act("open", new JSONObject());
            f.act("sow", plot(2).put("crop", "tomato"));
            f.act("sow", plot(4).put("crop", "scallion"));
            f.time += 600_000L;
            var before = f.stored();
            error(422, () -> f.act("mix", new JSONObject()));
            for (Object bad : List.of(0, false, "1", 25, -1, 1.5, JSONObject.NULL, new JSONObject())) {
                error(422, () -> f.act("mix", planting(counts(1).put("rice", bad))));
            }
            error(422, () -> f.act("mix", planting(new JSONObject())));
            error(422, () -> f.act("mix", planting(counts(1).put("__proto__", 1))));
            error(422, () -> f.act("mix", planting(counts(1)).put("actor", "2")));
            error(422, () -> f.act("mix", planting(counts(1)).put("readyAt", 0)));
            error(409, () -> f.act("mix", planting(counts(1).put("apple", 1))));
            error(409, () -> f.act("plan-save", planting(counts(7)).put("slot", 2)));
            error(409, () -> f.act("mix", planting(counts(4, 1))));
            assertTrue(f.stored().similar(before));
            f.act("mix", planting(new JSONObject().put("rice", 1).put("lettuce", 2)));
            var beds = f.state().getJSONArray("beds");
            for (int i : List.of(0, 2, 4)) {
                var bed = beds.getJSONObject(i);
                var crop = crop(i == 4 ? "rice" : "lettuce");
                assertEquals(bed.getString("crop"), crop.id());
                assertEquals(bed.getInt("xp"), crop.experience(GardenWalletService.date(f.time)));
                assertTrue(bed.getBoolean("watered"));
                assertEquals(bed.getLong("readyAt"), f.time + crop.duration() * 90 / 100);
            }
            for (int i : List.of(1, 3)) assertTrue(beds.getJSONObject(i).similar(before.getJSONArray("beds").getJSONObject(i)));
            assertTrue(beds.isNull(5));
            assertEquals(f.stored().getJSONObject("seeds").getInt("lettuce"), 4);
            assertTrue(supper(f).isNull("journey"));
        }
    }

    @Test
    public void versionIdempotencyPermissionsAndFailureRollback() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            var before = f.stored();
            before.getJSONObject("seeds").put("lettuce", 1);
            f.setData(before);
            error(409, () -> f.act("supper-sow", batch("takeout", 1, counts(2, 2, 2))));
            error(409, () -> f.act("mix", planting(counts(1, 2))));
            var input = batch("takeout", 1, counts(3, 1, 2)).put("revision", 1);
            f.failReceipt = true;
            try {
                f.farm.command(identity(), "supper-sow", "same", input);
                fail("回执异常必须回滚整批");
            } catch (RepositoryException expected) {
                assertTrue(f.stored().similar(before));
            }
            f.failReceipt = false;
            var result = f.farm.command(identity(), "supper-sow", "same", input);
            assertTrue(result.similar(f.farm.command(identity(), "supper-sow", "same", input)));
            error(409, () -> f.farm.command(identity(), "supper-sow", "other", input));
            error(409, () -> f.farm.command(identity(), "supper-sow", "same", batch("takeout", 1, counts(2, 1, 3)).put("revision", 1)));
            assertEquals(f.stored().getJSONObject("seeds").getInt("scallion"), 9);
            assertEquals(f.state().getInt("revision"), 2);
            sql(f.db, "UPDATE tokens SET scope='profile.read' WHERE oId='100'");
            error(403, () -> f.farm.command(identity(), "supper-sow", "same", input));
            error(403, () -> f.act("plan-save", planting(counts(2)).put("slot", 1)));
            error(403, () -> f.act("supper-stop", new JSONObject().put("route", "takeout")));
        }
    }

    @Test
    public void onlyHarvestOfOriginalPlotsCountsAndFullWarehouseCannotAdvance() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            var data = f.stored().put("xp", threshold(5));
            while (data.getJSONArray("beds").length() < 9) data.getJSONArray("beds").put(JSONObject.NULL);
            f.setData(data);
            f.act("sow", plot(2).put("crop", "scallion"));
            f.act("supper-sow", batch("takeout", 1, counts(2, 2, 2)));
            f.act("mix", planting(counts(1, 1)));
            f.time += 600_000L;
            f.act("harvest", plot(2));
            assertEquals(journey(f).getJSONObject("pending").getJSONArray("plots").length(), 6);
            f.act("harvest", plot(1));
            f.act("sow", plot(1).put("crop", "scallion"));
            f.time += 600_000L;
            f.act("harvest", plot(0));
            var pending = journey(f).getJSONObject("pending");
            assertEquals(pending.getJSONArray("plots").toString(), "[4,5,6,7]");
            assertTrue(journey(f).getJSONArray("rounds").isEmpty());
            error(409, () -> f.act("supper-sow", batch("takeout", 2, counts(2, 2, 2))));
            error(409, () -> f.act("supper-open", menu("takeout", 1)));
            f.time += DAY * 60;
            var full = f.stored();
            full.getJSONObject("stock").put("rice", 144 - used(full));
            f.setData(full);
            error(409, () -> f.act("harvest", plot(0)));
            assertTrue(f.stored().similar(full));
            f.act("sell", new JSONObject().put("crop", "rice").put("price", 25).put("count", 5));
            f.act("harvest", plot(0));
            assertTrue(journey(f).isNull("pending"));
            assertTrue(journey(f).getJSONArray("rounds").getJSONObject(0).similar(counts(2, 2, 2)));
            assertEquals(used(f.stored()), 144);
            assertEquals(f.state().getInt("balance"), 125);
        }
    }

    private static void play(PondFixture f, String route, JSONObject... recipes) throws Exception {
        for (int i = 0; i < recipes.length; i++) {
            f.act("supper-sow", batch(route, i + 1, recipes[i]));
            error(409, () -> f.act("harvest", plot(0)));
            f.time += DAY;
            f.act("harvest", plot(0));
            var rounds = journey(f).getJSONArray("rounds");
            assertEquals(rounds.length(), i + 1);
            assertTrue(rounds.getJSONObject(i).similar(recipes[i]));
        }
    }

    @Test
    public void bothOpeningsUseRealMenusRemainPrivateAndNeverCharge() throws Exception {
        try (var f = new PondFixture()) {
            assertTrue(f.pondState().isNull("supper"));
            assertTrue(f.selectSQL("SELECT * FROM farm").isEmpty());
            f.act("open", new JSONObject());
            error(422, () -> f.act("supper-sow", batch("other", 1, counts(2, 2, 2))));
            error(422, () -> f.act("supper-sow", batch("takeout", 4, counts(2, 2, 2))));
            error(409, () -> f.act("supper-sow", batch("table", 1, counts(2, 2, 2))));
            error(409, () -> f.act("supper-sow", batch("takeout", 1, counts(2, 1, 1, 2))));
            error(409, () -> f.act("supper-sow", batch("takeout", 2, counts(2, 2, 2))));
            error(409, () -> f.act("supper-show", new JSONObject().put("route", "table")));
            play(f, "takeout", counts(2, 2, 2), counts(2, 2, 1, 1), counts(0, 2, 1, 1, 2));
            error(422, () -> f.act("supper-open", menu("takeout", 3).put("counts", counts(1))));
            error(422, () -> f.act("supper-open", menu("takeout", 0)));
            error(409, () -> f.act("supper-open", menu("table", 3)));
            f.act("supper-open", menu("takeout", 2));
            assertTrue(supper(f).isNull("journey"));
            assertEquals(used(f.stored()), 18);
            var displayed = f.pondState().getJSONObject("supper");
            assertTrue(displayed.similar(batch("takeout", 2, counts(2, 2, 1, 1))));
            assertTrue(f.pond.state(f.second()).isNull("supper"));
            // 两轮之间只为隔离测试补足第一轮已经用掉的赠种。
            var data = f.stored().put("seeds", initial(f.time).getJSONObject("seeds"));
            f.setData(data);
            play(f, "table", counts(0, 0, 2, 0, 2, 2), counts(1, 1, 1, 0, 1, 2), counts(0, 1, 0, 1, 2, 2));
            assertTrue(displayed.similar(f.pondState().getJSONObject("supper")));
            f.act("supper-open", menu("table", 3));
            assertTrue(f.pondState().getJSONObject("supper").similar(batch("table", 3, counts(0, 1, 0, 1, 2, 2))));
            assertEquals(supper(f).getJSONObject("opened").length(), 2);
            f.act("supper-show", new JSONObject().put("route", "takeout"));
            assertTrue(displayed.similar(f.pondState().getJSONObject("supper")));
            assertEquals(used(f.stored()), 36);
            f.act("supper-sow", batch("takeout", 1, counts(2, 2, 2)));
            error(409, () -> f.act("supper-stop", new JSONObject().put("route", "table")));
            f.act("supper-stop", new JSONObject().put("route", "takeout"));
            assertTrue(supper(f).isNull("journey"));
            f.time += DAY;
            f.act("harvest", plot(0));
            assertEquals(used(f.stored()), 42);
            assertEquals(supper(f).getJSONObject("opened").length(), 2);
            assertTrue(displayed.similar(f.pondState().getJSONObject("supper")));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            assertTrue(f.selectSQL("SELECT * FROM pond").isEmpty());
            assertEquals(f.state().getInt("balance"), 0);
            assertEquals(f.state().getInt("sales"), 0);
        }
    }

    private static void enumerate(List<JSONObject> result, int[] recipe, int index, int left) {
        if (index == recipe.length - 1) {
            recipe[index] = left;
            result.add(counts(recipe));
            return;
        }
        for (int n = 0; n <= left; n++) {
            recipe[index] = n;
            enumerate(result, recipe, index + 1, left - n);
        }
    }

    @Test
    public void starterSeedsCanFinishEveryFirstAndSecondRoundPair() {
        var recipes = new ArrayList<JSONObject>();
        enumerate(recipes, new int[6], 0, 6);
        assertEquals(recipes.size(), 462);
        var seeds = initial(1).getJSONObject("seeds");
        for (String route : List.of("takeout", "table")) {
            var first = recipes.stream().filter(c -> FerrySupper.fits(route, 1, c, null)).toList();
            var second = recipes.stream().filter(c -> FerrySupper.fits(route, 2, c, null)).toList();
            assertEquals(first.size(), 6);
            assertEquals(second.size(), "takeout".equals(route) ? 3 : 9);
            int paths = 0;
            for (var a : first) for (var b : second) {
                long completions = recipes.stream().filter(c -> FerrySupper.fits(route, 3, c, b))
                        .filter(c -> seeds.keySet().stream().allMatch(id ->
                                a.optInt(id, 0) + b.optInt(id, 0) + c.optInt(id, 0) <= seeds.getInt(id)))
                        .count();
                assertTrue(completions > 0, "赠种不足：" + a + "、" + b);
                paths += (int) completions;
            }
            assertEquals(paths, "takeout".equals(route) ? 129 : 150);
        }
    }
}
