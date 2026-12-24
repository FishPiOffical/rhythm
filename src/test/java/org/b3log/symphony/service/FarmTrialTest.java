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

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class FarmTrialTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    private static JSONObject plot(int number) { return new JSONObject().put("plot", number); }
    private static JSONObject trial(TownFixture f) throws Exception { return f.state().getJSONObject("trial"); }
    private static void grow(TownFixture f, int number, String crop) throws Exception {
        f.act("sow", plot(number).put("crop", crop));
        f.time += DAY;
        f.act("harvest", plot(number));
    }

    @Test
    public void noBackfillOrWritesOnReadAndOnlyOneMarker() throws Exception {
        try (var f = new PondFixture()) {
            assertEquals(trial(f).getInt("plot"), 0);
            assertTrue(f.selectSQL("SELECT * FROM farm").isEmpty());
            error(409, () -> f.act("trial-mark", plot(1)));
            f.act("open", new JSONObject());
            grow(f, 2, "rice");
            assertFalse(f.stored().has("trial"));
            assertEquals(trial(f).getJSONArray("previous").length(), 6);
            assertTrue(trial(f).getJSONArray("previous").isNull(1));
            assertFalse(f.home().getJSONObject("farm").getJSONObject("trial").has("previous"));
            assertFalse(f.stored().has("trial"));
            error(422, () -> f.act("trial-mark", new JSONObject()));
            for (var bad : new Object[]{-1, 7, 1.5, "1", true, JSONObject.NULL})
                error(422, () -> f.act("trial-mark", new JSONObject().put("plot", bad)));
            error(422, () -> f.act("trial-mark", plot(2).put("previous", "rice")));
            error(409, () -> f.act("trial-mark", plot(0)));
            f.act("trial-mark", plot(2));
            error(409, () -> f.act("trial-mark", plot(2)));
            grow(f, 2, "scallion");
            assertTrue(trial(f).getJSONArray("recipes").isEmpty());
            var data = f.stored().put("xp", threshold(50));
            while (data.getJSONArray("beds").length() < 24) data.getJSONArray("beds").put(JSONObject.NULL);
            f.setData(data);
            assertEquals(trial(f).getJSONArray("previous").length(), 24);
            assertEquals(trial(f).getJSONArray("previous").getString(1), "scallion");
            assertTrue(trial(f).getJSONArray("previous").isNull(23));
            f.act("trial-mark", plot(24));
            grow(f, 24, "rice");
            grow(f, 24, "tomato");
            assertEquals(trial(f).getJSONArray("recipes").getJSONObject(0).getInt("plot"), 24);
            assertTrue(f.farm.state(f.second()).getJSONObject("trial").getJSONArray("recipes").isEmpty());
        }
    }

    @Test
    public void onlyTheOwnerCanUseDiscoveriesAndMenuOnlyExposesKnownFields() throws Exception {
        try (var f = new PondFixture()) {
            f.act("open", new JSONObject());
            f.act("trial-mark", plot(2));
            grow(f, 2, "rice");
            grow(f, 2, "tomato");
            var data = f.stored();
            var book = data.getJSONObject("trial").put("internal", true);
            book.getJSONArray("recipes").getJSONObject(0).put("internal", true);
            f.setData(data);
            assertFalse(trial(f).toString().contains("internal"));
            assertFalse(f.home().getJSONObject("farm").getJSONObject("trial").toString().contains("internal"));
            assertTrue(f.home().getJSONObject("farm").getJSONObject("trial").getJSONArray("recipes")
                    .getJSONObject(0).isNull("servedDay"));
            error(422, () -> f.act("trial-mark", plot(3).put("ownerId", "2")));
            error(422, () -> f.send("trial-serve", f.input(true).put("crop", "tomato").put("servedDay", "2026-12-20")));
            assertTrue(f.town.state(f.second()).isNull("farm"));
            var other = new JSONObject().put("day", f.home().getString("day")).put("revision", 0)
                    .put("crop", "tomato").put("farmRevision", f.state().getInt("revision"));
            error(409, () -> f.town.command(f.second(), "trial-serve", "other", other));
            assertTrue(f.stored().similar(data));
            // 清空仓库后仍可上菜，未声明的旧存档字段保持原样。
            data.getJSONObject("stock").put("rice", 0).put("tomato", 0);
            f.setData(data);
            f.send("trial-serve", f.input(true).put("crop", "tomato"));
            assertEquals(used(f.stored()), 0);
            assertTrue(f.stored().getJSONObject("trial").getBoolean("internal"));
        }
    }

    @Test
    public void rotationStaysWithThePlotAndOnlyHarvestWhileMarkedDiscovers() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            f.act("trial-mark", plot(1));
            grow(f, 1, "rice");
            f.act("trial-mark", plot(2));
            grow(f, 2, "tomato");
            assertEquals(trial(f).getJSONArray("previous").getString(0), "rice");
            assertTrue(trial(f).getJSONArray("recipes").isEmpty());
            f.act("trial-mark", plot(1));
            grow(f, 1, "tomato");
            var page = trial(f).getJSONArray("recipes").getJSONObject(0);
            assertEquals(page.getString("crop"), "tomato");
            assertEquals(page.getInt("plot"), 1);
            assertTrue(page.has("servedDay") && page.isNull("servedDay"));
            grow(f, 1, "rice");
            f.act("trial-mark", plot(0));
            grow(f, 1, "scallion");
            f.act("trial-mark", plot(1));
            grow(f, 1, "scallion");
            grow(f, 1, "rice");
            grow(f, 1, "lettuce");
            grow(f, 1, "scallion");
            grow(f, 1, "rice");
            grow(f, 1, "tomato");
            assertEquals(trial(f).getJSONArray("recipes").length(), 1);
            assertTrue(page.similar(trial(f).getJSONArray("recipes").getJSONObject(0)));
            assertEquals(used(f.stored()), 11);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void mixAndSupperHarvestAreAtomicWithTheLastCrop() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            f.act("trial-mark", plot(1));
            f.act("mix", new JSONObject().put("counts", new JSONObject().put("rice", 1)));
            error(409, () -> f.act("harvest", plot(1)));
            assertTrue(trial(f).getJSONArray("previous").isNull(0));
            f.time += DAY;
            f.act("harvest", plot(0));
            f.act("supper-sow", new JSONObject().put("route", "takeout").put("round", 1)
                    .put("counts", new JSONObject().put("scallion", 2).put("lettuce", 2).put("radish", 2)));
            f.time += DAY;
            var before = f.stored();
            var full = new JSONObject(before.toString());
            full.getJSONObject("stock").put("rice", 95);
            f.setData(full);
            error(409, () -> f.act("harvest", plot(0)));
            assertTrue(f.stored().similar(full));
            f.setData(before);
            f.failReceipt = true;
            var input = plot(0).put("revision", f.state().getInt("revision"));
            try {
                f.farm.command(identity(), "harvest", "reap", input);
                fail("必须回滚收获和新种法");
            } catch (RepositoryException expected) {
                assertTrue(f.stored().similar(before));
            }
            f.failReceipt = false;
            var receipt = f.farm.command(identity(), "harvest", "reap", input);
            assertTrue(f.farm.command(identity(), "harvest", "reap", input).similar(receipt));
            assertEquals(used(f.stored()), 7);
            assertEquals(f.stored().getJSONObject("stock").getInt("scallion"), 2);
            assertEquals(trial(f).getJSONArray("recipes").length(), 1);
            assertEquals(trial(f).getJSONArray("recipes").getJSONObject(0).getString("crop"), "scallion");
            assertEquals(trial(f).getJSONArray("previous").getString(5), "radish");
            assertTrue(f.state().getJSONObject("mix").getJSONObject("supper").getJSONObject("journey").isNull("pending"));
        }
    }

    @Test
    public void everyStarterHasTwoDistinctHarvestPairs() {
        var book = new JSONObject();
        var farm = initial(1);
        FarmTrial.mark(farm, plot(1).put("revision", 1));
        for (var first : CROPS) {
            int matched = 0;
            for (var second : CROPS) {
                var data = new JSONObject(farm.toString());
                assertEquals(FarmTrial.harvest(data, 1, first.id(), DAY), "");
                String message = FarmTrial.harvest(data, 1, second.id(), DAY * 2);
                var page = FarmTrial.view(data, true);
                var rice = page.getJSONArray("recipes");
                var other = page.getJSONObject("rotation").getJSONArray("recipes");
                assertEquals(page.getJSONArray("previous").getString(0), second.id());
                if (message.isEmpty()) {
                    assertTrue(rice.isEmpty() && other.isEmpty());
                    continue;
                }
                matched++;
                String id = first.id() + "-" + second.id();
                assertFalse(book.has(id));
                book.put(id, message);
                if ("rice".equals(first.id())) {
                    assertEquals(rice.getJSONObject(0).getString("crop"), second.id());
                    assertTrue(other.isEmpty());
                } else {
                    assertTrue(rice.isEmpty());
                    assertEquals(other.getJSONObject(0).getString("id"), id);
                }
            }
            assertEquals(matched, 2, first.id());
        }
        assertEquals(book.length(), 18);
    }

    @Test
    public void allEighteenCanBeLearnedInOneUnbrokenChainAndServed() throws Exception {
        try (var f = new PondFixture()) {
            f.act("open", new JSONObject());
            var farm = f.stored().put("xp", threshold(50));
            while (farm.getJSONArray("beds").length() < 24) farm.getJSONArray("beds").put(JSONObject.NULL);
            for (var crop : CROPS) farm.getJSONObject("seeds").put(crop.id(), 4);
            f.setData(farm);
            f.act("trial-mark", plot(24));
            String[] chain = {"scallion", "lettuce", "radish", "scallion", "wheat", "radish", "rice",
                    "tomato", "wheat", "goldrice", "apple", "berry", "lettuce", "tomato", "berry",
                    "apple", "goldrice", "rice", "scallion"};
            for (var id : chain) grow(f, 24, id);
            var book = trial(f);
            assertEquals(book.getJSONArray("recipes").length(), 2);
            var extra = book.getJSONObject("rotation").getJSONArray("recipes");
            assertEquals(extra.length(), 16);
            assertEquals(used(f.stored()), chain.length);
            var before = f.stored();
            var regular = f.home().getJSONObject("harvest");
            for (var value : extra) {
                var page = (JSONObject) value;
                assertEquals(page.getInt("plot"), 24);
                assertTrue(page.isNull("servedDay"));
                var id = page.getString("id");
                f.send("trial-serve", f.input(true).put("rotationId", id));
                var menu = f.home().getJSONObject("farm").getJSONObject("trial");
                assertFalse(menu.has("previous"));
                assertEquals(menu.getJSONObject("rotation").getString("featured"), id);
                assertTrue(menu.isNull("featured"));
            }
            f.send("trial-serve", f.input(true).put("crop", "scallion"));
            f.send("trial-serve", f.input(true).put("crop", "tomato"));
            var result = trial(f);
            assertTrue(result.getJSONObject("rotation").isNull("featured"));
            assertEquals(result.getString("featured"), "tomato");
            for (var value : result.getJSONObject("rotation").getJSONArray("recipes"))
                assertFalse(((JSONObject) value).isNull("servedDay"));
            assertTrue(f.home().getJSONObject("harvest").similar(regular));
            assertTrue(f.stored().getJSONObject("stock").similar(before.getJSONObject("stock")));
            assertTrue(f.stored().getJSONObject("seeds").similar(before.getJSONObject("seeds")));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void oldSavesCanSwitchMenusAndReplayWithoutLosingDates() throws Exception {
        try (var f = new PondFixture()) {
            f.act("open", new JSONObject());
            f.act("trial-mark", plot(1));
            grow(f, 1, "rice");
            grow(f, 1, "tomato");
            f.send("trial-serve", f.input(true).put("crop", "tomato"));
            var original = trial(f);
            assertFalse(f.stored().getJSONObject("trial").has("rotation"));
            assertTrue(original.getJSONObject("rotation").getJSONArray("recipes").isEmpty());
            String id = "tomato-wheat";
            error(409, () -> f.send("trial-serve", f.input(true).put("rotationId", id)));
            for (var bad : new Object[]{true, "scallion", "rice-tomato", "tomato-apple", id + " ", JSONObject.NULL})
                error(422, () -> f.send("trial-serve", f.input(true).put("rotationId", bad)));
            error(422, () -> f.send("trial-serve", f.input(true).put("crop", "tomato").put("rotationId", id)));
            error(422, () -> f.send("trial-serve", f.input(true).put("rotationId", id).put("ownerId", "2")));
            grow(f, 1, "wheat");
            var body = f.input(true).put("rotationId", id);
            var before = f.stored();
            f.failReceipt = true;
            try {
                f.town.command(identity(), "trial-serve", "menu-1", body);
                fail("回执写入失败必须回滚新主打菜");
            } catch (RepositoryException expected) {
                assertTrue(f.stored().similar(before));
                assertTrue(f.input(true).put("rotationId", id).similar(body));
            }
            f.failReceipt = false;
            var receipt = f.town.command(identity(), "trial-serve", "menu-1", body);
            var first = trial(f);
            assertEquals(first.getString("featured"), "tomato");
            assertTrue(first.getJSONArray("recipes").similar(original.getJSONArray("recipes")));
            assertEquals(first.getJSONObject("rotation").getString("featured"), id);
            error(409, () -> f.send("trial-serve", f.input(true).put("rotationId", id)));
            f.time += DAY;
            f.send("trial-serve", f.input(true).put("crop", "tomato"));
            assertTrue(trial(f).getJSONObject("rotation").isNull("featured"));
            assertTrue(f.town.command(identity(), "trial-serve", "menu-1", body).similar(receipt));
            assertTrue(trial(f).getJSONObject("rotation").isNull("featured"));
            f.send("trial-serve", f.input(true).put("rotationId", id));
            grow(f, 1, "tomato");
            grow(f, 1, "wheat");
            var data = f.stored();
            data.getJSONObject("trial").getJSONObject("rotation").put("internal", true)
                    .getJSONArray("recipes").getJSONObject(0).put("internal", true);
            f.setData(data);
            assertTrue(trial(f).similar(first));
            assertFalse(f.home().getJSONObject("farm").getJSONObject("trial").toString().contains("internal"));
            assertTrue(f.farm.state(f.second()).getJSONObject("trial").getJSONObject("rotation")
                    .getJSONArray("recipes").isEmpty());
        }
    }

    @Test
    public void newRecipesCannotBeDuplicatedByMovingTheMarkerOrRetryingABatch() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            f.act("trial-mark", plot(1));
            f.act("mix", new JSONObject().put("counts", new JSONObject().put("scallion", 2)));
            f.time += DAY;
            f.act("harvest", plot(0));
            f.act("mix", new JSONObject().put("counts", new JSONObject().put("lettuce", 2)));
            f.act("trial-mark", plot(2));
            f.time += DAY;
            var before = f.stored();
            var full = new JSONObject(before.toString());
            full.getJSONObject("stock").put("rice", 93);
            f.setData(full);
            error(409, () -> f.act("harvest", plot(0)));
            assertTrue(f.stored().similar(full));
            f.setData(before);
            var input = plot(0).put("revision", f.state().getInt("revision"));
            var receipt = f.farm.command(identity(), "harvest", "batch", input);
            assertTrue(f.farm.command(identity(), "harvest", "batch", input).similar(receipt));
            var recipes = trial(f).getJSONObject("rotation").getJSONArray("recipes");
            assertEquals(recipes.length(), 1);
            assertEquals(recipes.getJSONObject(0).getString("id"), "scallion-lettuce");
            assertEquals(recipes.getJSONObject(0).getInt("plot"), 2);
            assertEquals(used(f.stored()), 4);
            f.act("trial-mark", plot(0));
            grow(f, 2, "radish");
            assertTrue(trial(f).getJSONObject("rotation").getJSONArray("recipes").similar(recipes));
        }
    }

    @Test
    public void servingRequiresCurrentSaveAndPreservesStockGuestsAndFirstDay() throws Exception {
        try (var f = new PondFixture()) {
            f.act("open", new JSONObject());
            f.act("trial-mark", plot(3));
            error(422, () -> f.send("trial-serve", f.input(true).put("crop", "rice")));
            error(422, () -> f.send("trial-serve", f.input(true).put("crop", "tomato").put("plot", 2)));
            error(409, () -> f.send("trial-serve", f.input(true).put("crop", "tomato")));
            grow(f, 3, "rice");
            grow(f, 3, "scallion");
            var stale = f.input(true).put("crop", "scallion");
            f.act("trial-mark", plot(4));
            error(409, () -> f.send("trial-serve", stale));
            grow(f, 4, "rice");
            grow(f, 4, "tomato");
            f.act("trial-mark", plot(0));
            var yesterday = f.input(true).put("crop", "tomato");
            f.time += DAY;
            error(409, () -> f.send("trial-serve", yesterday));
            error(409, () -> f.send("trial-serve", f.input(true).put("revision", 9).put("crop", "tomato")));
            var input = f.input(true).put("crop", "scallion");
            var before = f.stored();
            var market = f.home().getJSONObject("harvest");
            f.failReceipt = true;
            try {
                f.town.command(identity(), "trial-serve", "first", input);
                fail("必须同时回滚小镇和试验田");
            } catch (RepositoryException expected) {
                assertTrue(f.stored().similar(before));
                assertTrue(f.input(true).put("crop", "scallion").similar(input));
            }
            f.failReceipt = false;
            var first = f.town.command(identity(), "trial-serve", "first", input);
            assertTrue(f.town.command(identity(), "trial-serve", "first", input).similar(first));
            assertTrue(f.home().getJSONObject("harvest").similar(market));
            assertEquals(f.input(true).getInt("revision"), input.getInt("revision") + 1);
            assertEquals(f.input(true).getInt("farmRevision"), input.getInt("farmRevision") + 1);
            error(409, () -> f.send("trial-serve", f.input(true).put("crop", "scallion")));
            f.send("trial-serve", f.input(true).put("crop", "tomato"));
            f.time += DAY;
            f.send("trial-serve", f.input(true).put("crop", "scallion"));
            var result = trial(f);
            assertEquals(result.getInt("plot"), 0);
            assertEquals(result.getString("featured"), "scallion");
            assertEquals(result.getJSONArray("recipes").getJSONObject(0).getString("servedDay"), input.getString("day"));
            assertTrue(f.stored().getJSONObject("stock").similar(before.getJSONObject("stock")));
            assertTrue(f.stored().getJSONObject("seeds").similar(before.getJSONObject("seeds")));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            result.remove("previous");
            assertTrue(result.similar(f.home().getJSONObject("farm").getJSONObject("trial")));
            sql(f.db, "UPDATE tokens SET scope='profile.read' WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "trial-serve", "first", input));
            error(403, () -> f.act("trial-mark", plot(1)));
        }
    }
}
