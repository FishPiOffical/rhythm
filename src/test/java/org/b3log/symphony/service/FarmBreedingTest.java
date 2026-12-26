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

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class FarmBreedingTest {
    @BeforeClass public void setup() { TownFixture.initialize(); }

    private static JSONObject plot(int plot) {
        return new JSONObject().put("plot", plot);
    }

    private static JSONObject breed(int plot, String crop, String mode) {
        return plot(plot).put("crop", crop).put("mode", mode);
    }

    private static JSONObject upgrade(int plot, int rank, int cost) {
        return plot(plot).put("rank", rank).put("cost", cost);
    }

    static void collect(TownFixture f, int plot) throws Exception {
        f.time += DAY;
        f.act("harvest", plot(plot).put("nurseryVersion", 1));
    }

    static void lettuce(TownFixture f) throws Exception {
        f.act("open", new JSONObject());
        f.act("trial-mark", plot(1));
        f.act("sow", plot(1).put("crop", "scallion"));
        collect(f, 1);
        f.act("soil-upgrade", upgrade(1, 0, 0));
        for (String mode : List.of("trial", "grow", "grow")) {
            f.act("breed", breed(1, "lettuce", mode));
            collect(f, 1);
        }
    }

    @Test
    public void allLinesHaveRealPartnersAndTerminateEvenWithNoLuck() {
        assertEquals(FarmCatalog.ALL.size(), 48);
        assertEquals(FarmCatalog.LINES.size(), 48);
        assertEquals(FarmCatalog.LINES.stream().map(FarmCatalog.Line::family).distinct().count(), 8L);
        assertEquals(FarmPuzzleRules.SEEDS.size(), 6);
        var names = new HashSet<String>();
        long now = GardenWalletService.start(java.time.LocalDate.of(2026, 1, 1));
        var farm = initial(now).put("xp", threshold(50));
        var beds = farm.getJSONArray("beds");
        while (beds.length() < 24) beds.put(JSONObject.NULL);
        farm.put("soil", new JSONObject().put("1", new JSONObject().put("rank", 3).put("days", 18)
                .put("types", new JSONArray(List.of("lettuce", "rice", "wheat", "radish", "tomato", "scallion")))));
        int attempts = 0;
        for (var line : FarmCatalog.LINES) {
            String id = line.id();
            assertTrue(names.add(line.variant()));
            assertNotEquals(id, line.partner());
            assertTrue(FarmCatalog.unlocked(farm, crop(id)), id);
            assertTrue(FarmCatalog.unlocked(farm, crop(line.partner())), line.partner());
            farm.getJSONObject("seeds").put(id, 7);
            farm.getJSONObject("seeds").put(line.partner(), 1);
            if (line.adjacent()) sow(farm, 1, crop(line.partner()), now);
            else FarmSoil.harvest(farm, 1, line.partner(), GardenWalletService.date(now));
            int required = id.equals("lettuce") ? 1 : 4;
            for (int i = 1; i <= required + 2; i++) {
                var input = breed(1, id, i > required ? "grow" : "trial").put("revision", 0);
                FarmBreeding.sowLine(farm, input, now);
                // 播种后收走邻作、换茬，甚至过季，不能取消已满足的配方。
                beds.put(1, JSONObject.NULL);
                now += DAY * 2;
                FarmBreeding.harvest(farm, 1, beds.getJSONObject(0), now, () -> 3);
                beds.put(0, JSONObject.NULL);
                attempts++;
                var progress = farm.getJSONObject("lines").getJSONObject(id);
                assertEquals(progress.getInt("tries"), Math.min(i, required));
                assertEquals(progress.getBoolean("found"), i >= required);
                assertEquals(progress.getInt("grown"), Math.max(0, i - required));
                assertEquals(FarmBreeding.stable(farm, id), i == required + 2);
            }
        }
        assertEquals(attempts, 285);
        assertEquals(FarmBreeding.stableIds(farm).size(), 48);
        assertTrue(farm.toString().getBytes(StandardCharsets.UTF_8).length < 16000);
    }

    @Test
    public void partialOrBrokenStockMustNotBecomeAnEmptyLegacyBag() {
        var farm = initial(1_797_818_400_000L);
        var bag = farm.getJSONObject("seeds");
        bag.remove("sunflower");
        assertThrows(IllegalStateException.class, () -> FarmCatalog.prepare(farm));
        assertFalse(bag.has("sunflower"));
        bag.put("sunflower", -1);
        assertThrows(IllegalStateException.class, () -> FarmCatalog.prepare(farm));
        bag.put("sunflower", "1");
        assertThrows(IllegalStateException.class, () -> FarmCatalog.prepare(farm));
        bag.put("sunflower", 1);
        farm.getJSONObject("stock").put("unknown", 1);
        assertThrows(IllegalStateException.class, () -> FarmCatalog.prepare(farm));
    }

    @Test
    public void oldSaveMigratesOnlyOnWriteAndNewGoodsAreOrdinaryInventory() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.act("open", new JSONObject());
            f.act("trial-mark", plot(1));
            f.act("sow", plot(1).put("crop", "rice"));
            collect(f, 1);
            var old = f.stored();
            old.remove("soil");
            for (var seed : FarmCatalog.EXTRA) {
                old.getJSONObject("stock").remove(seed.id());
                old.getJSONObject("seeds").remove(seed.id());
            }
            f.setData(old);
            var state = f.state();
            assertEquals(state.getJSONArray("crops").length(), 9);
            var extension = state.getJSONObject("nursery");
            assertEquals(extension.getJSONArray("extraCrops").length(), 39);
            var soil = extension.getJSONArray("soil").getJSONObject(0);
            assertEquals(soil.getInt("days"), 0);
            assertEquals(soil.getString("previous"), "rice");
            assertTrue(f.stored().similar(old));
            error(409, () -> f.act("soil-upgrade", upgrade(1, 0, 0)));
            f.act("sell", new JSONObject().put("crop", "rice").put("price", 25).put("count", 1));
            f.act("buy", new JSONObject().put("crop", "potato").put("price", 5).put("count", 3));
            var plan = new JSONObject().put("counts", new JSONObject().put("potato", 3).put("lettuce", 3));
            f.act("plan-save", new JSONObject(plan.toString()).put("slot", 1));
            f.act("mix", plan);
            assertEquals(f.home().getJSONObject("farm").getJSONArray("preview").getJSONObject(0).getString("crop"), "lettuce");
            assertEquals(f.stored().getJSONArray("beds").getJSONObject(5).getString("crop"), "potato");
            assertFalse(f.stored().has("puzzles"));
            error(409, () -> f.act("water", plot(0)));
            collect(f, 0);
            assertEquals(used(f.stored()), 6);
            var input = f.input(true).put("crop", "potato").put("count", 3).put("car", "").put("total", 33);
            f.send("dispatch", input);
            assertEquals(used(f.stored()), 3);
            f.send("recall", f.input(true));
            assertEquals(used(f.stored()), 6);
            f.act("sell", new JSONObject().put("crop", "potato").put("price", 10).put("count", 3));
            assertEquals(f.state().getInt("balance"), 40);
            assertFalse(FerrySupper.fits("takeout", 1, new JSONObject().put("scallion", 2)
                    .put("lettuce", 2).put("mint", 2), null));
        }
    }

    @Test
    public void oneFreeFieldAndFourRanksUseDistinctDaysAndRealFertilizer() throws Exception {
        try (var f = new TownFixture()) {
            lettuce(f);
            var data = f.stored();
            assertEquals(data.getJSONObject("stock").getInt("lettuce"), 3);
            assertEquals(data.getJSONObject("seeds").getInt("lettuce"), 3);
            assertEquals(data.getInt("fertilizer"), 6);
            assertEquals(data.getJSONObject("trial").getJSONObject("rotation").getJSONArray("recipes").length(), 1);
            assertTrue(FarmBreeding.stable(data, "lettuce"));
            assertEquals(data.getJSONObject("lines").getJSONObject("lettuce").getInt("tries"), 1);
            error(409, () -> f.act("soil-upgrade", upgrade(1, 1, 6)));
            data.put("xp", threshold(20)).put("fertilizer", 20);
            while (data.getJSONArray("beds").length() < 16) data.getJSONArray("beds").put(JSONObject.NULL);
            f.setData(data);
            f.act("breed", breed(2, "lettuce", "stable"));
            collect(f, 2);
            error(409, () -> f.act("soil-upgrade", upgrade(2, 0, 0)));
            f.act("sow", plot(2).put("crop", "scallion"));
            collect(f, 2);
            error(409, () -> f.act("soil-upgrade", upgrade(2, 0, 0)));
            f.act("soil-upgrade", upgrade(2, 0, 2));
            for (var id : List.of("wheat", "rice", "tomato", "radish")) {
                f.act("sow", plot(1).put("crop", id));
                collect(f, 1);
            }
            f.act("soil-upgrade", upgrade(1, 1, 6));
            error(409, () -> f.act("soil-upgrade", upgrade(1, 2, 12)));
            for (int i = 0; i < 10; i++) {
                f.act("sow", plot(1).put("crop", "scallion"));
                collect(f, 1);
            }
            f.act("soil-upgrade", upgrade(1, 2, 12));
            assertEquals(f.stored().getInt("fertilizer"), 0);
            assertEquals(FarmSoil.rank(f.stored(), 1), 3);
            assertEquals(FarmSoil.rank(f.stored(), 2), 1);
            f.act("plot-sign", plot(1).put("crop", "lettuce"));
            error(409, () -> f.act("plot-sign", plot(2).put("crop", "lettuce")));
            var today = GardenWalletService.date(f.time);
            var other = f.stored();
            FarmSoil.harvest(other, 2, "potato", today);
            FarmSoil.harvest(other, 2, "mint", today);
            assertEquals(FarmSoil.view(other).getJSONObject(1).getInt("days"), 3);
        }
    }

    @Test
    public void fullWarehouseUnknownReceiptAndTwoSlots() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            f.act("sow", plot(1).put("crop", "scallion"));
            collect(f, 1);
            f.act("soil-upgrade", upgrade(1, 0, 0));
            error(409, () -> f.act("breed", breed(1, "lettuce", "stable")));
            error(409, () -> f.act("breed", breed(1, "radish", "trial")));
            f.act("breed", breed(1, "lettuce", "trial"));
            f.act("sow", plot(2).put("crop", "rice"));
            f.time += DAY;
            var before = f.stored();
            before.getJSONObject("stock").put("rice", 94);
            f.setData(before);
            error(409, () -> f.act("harvest", plot(0).put("nurseryVersion", 1)));
            assertTrue(f.stored().similar(before));
            error(409, () -> f.act("harvest", plot(1)));
            f.failReceipt = true;
            var input = plot(1).put("nurseryVersion", 1).put("revision", before.getInt("revision"));
            try {
                f.farm.command(identity(), "harvest", "retry-harvest", input);
                fail("回执失败必须回滚");
            } catch (RepositoryException expected) {
                assertTrue(f.stored().similar(before));
            }
            f.failReceipt = false;
            var receipt = f.farm.command(identity(), "harvest", "retry-harvest", input);
            assertTrue(receipt.similar(f.farm.command(identity(), "harvest", "retry-harvest", input)));
            assertEquals(f.stored().getJSONObject("stock").getInt("lettuce"), 1);
            var saved = f.stored();
            saved.getJSONObject("stock").put("rice", 0);
            saved.getJSONObject("soil").put("3", new JSONObject(saved.getJSONObject("soil").getJSONObject("1").toString()));
            saved.getJSONObject("soil").put("4", new JSONObject(saved.getJSONObject("soil").getJSONObject("1").toString()));
            f.setData(saved);
            f.act("breed", breed(1, "lettuce", "grow"));
            error(409, () -> f.act("breed", breed(3, "lettuce", "grow")));
            f.act("sow", plot(5).put("crop", "scallion"));
            error(409, () -> f.act("breed", breed(4, "radish", "trial")));
            saved = f.stored();
            while (saved.getJSONArray("beds").length() < 12) saved.getJSONArray("beds").put(JSONObject.NULL);
            f.setData(saved.put("xp", threshold(10)));
            error(409, () -> f.act("breed", breed(3, "lettuce", "grow")));
            f.act("breed", breed(4, "radish", "trial"));
            assertEquals(FarmSoil.neighbors(1, 24), List.of(13, 18, 2, 4));
            assertFalse(FarmSoil.neighbors(21, 24).contains(18));
            assertTrue(FarmSoil.neighbors(3, 12).contains(10));
        }
    }

    @Test
    public void fifthGradeRequiresItsFamilyAndCraftsConsumeOnce() throws Exception {
        try (var f = new PondFixture()) {
            lettuce(f);
            var data = f.stored().put("xp", threshold(50));
            while (data.getJSONArray("beds").length() < 24) data.getJSONArray("beds").put(JSONObject.NULL);
            f.setData(data);
            assertTrue(FarmCatalog.unlocked(data, crop("goldrice")));
            assertTrue(FarmCatalog.unlocked(data, crop("iceplant")));
            assertFalse(FarmCatalog.unlocked(data, crop("lily")));
            error(409, () -> f.act("buy", new JSONObject().put("crop", "lily").put("count", 1).put("price", 24)));
            error(409, () -> f.act("plan-save", new JSONObject().put("slot", 1).put("counts", new JSONObject().put("lily", 1))));
            error(409, () -> f.act("mix", new JSONObject().put("counts", new JSONObject().put("lily", 1))));
            error(409, () -> f.act("windmill", new JSONObject().put("crop", "rice")));
            f.act("windmill", new JSONObject().put("crop", "lettuce"));
            var craft = new JSONObject().put("count", 3).put("crop", "lettuce");
            error(422, () -> f.act("craft", new JSONObject().put("count", 1).put("crop", "lettuce")));
            f.act("craft", craft);
            error(409, () -> f.act("craft", craft));
            assertEquals(f.stored().getJSONObject("stock").getInt("lettuce"), 0);
            assertEquals(f.state().getInt("sales"), 0);
            f.act("place-craft", new JSONObject().put("crop", "lettuce").put("place", "yard"));
            f.act("place-craft", new JSONObject().put("crop", "lettuce").put("place", "ferry"));
            assertEquals(f.pondState().getString("craft"), "lettuce");
            assertFalse(f.home().getJSONObject("farm").getJSONObject("workshop").getJSONObject("placed").has("yard"));
            f.act("place-craft", new JSONObject().put("crop", "").put("place", "ferry"));
            assertEquals(f.pondState().getString("craft"), "");
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }
}
