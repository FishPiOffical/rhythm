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

import java.util.List;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class HarvestTablesTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject plot(int n) { return new JSONObject().put("plot", n); }
    static JSONObject tables(JSONObject home) { return home.getJSONObject("harvest").getJSONObject("tables"); }
    static JSONObject active(TownStoryFixture f) throws Exception { return tables(f.home()).getJSONObject("active"); }
    static JSONObject order(TownStoryFixture f, String story, String guest) throws Exception {
        return f.input(true).put("story", story).put("guest", guest);
    }
    static JSONObject serve(JSONObject input, int a, int b, int c) {
        return input.put("starter", a).put("main", b).put("finish", c);
    }
    private void prepare(TownStoryFixture f, String story) throws Exception {
        f.send("table-prepare", f.input(true).put("story", story));
    }

    @Test
    public void onlyActualDistinctPlotsAfterEnrollmentCount() throws Exception {
        try (var f = new TownStoryFixture()) {
            assertTrue(tables(f.home()).isNull("active"));
            assertTrue(f.state().isNull("tablePrep"));
            error(409, () -> f.send("table-prepare", f.input(false).put("story", "swap")
                    .put("day", f.home().getString("day")).put("farmRevision", 1)));
            f.stock("scallion", 6);
            f.act("sow", plot(0).put("crop", "scallion"));
            assertFalse(f.stored().has("tables"));
            error(409, () -> prepare(f, "taste"));
            error(409, () -> prepare(f, "return"));
            prepare(f, "swap");
            error(409, () -> prepare(f, "swap"));
            error(409, () -> f.send("table-open", order(f, "swap", "boat")));
            error(422, () -> f.send("table-open", order(f, "swap", "boat").put("harvest", new JSONArray())));
            error(409, () -> f.act("harvest", plot(0)));
            assertTrue(active(f).getJSONArray("harvest").isEmpty());
            f.time += DAY;
            f.act("harvest", plot(4));
            f.act("sow", plot(4).put("crop", "tomato"));
            f.time += DAY;
            f.act("harvest", plot(4));
            assertEquals(f.state().getJSONObject("tablePrep").getJSONArray("plots").toString(), "[4]");
            assertEquals(active(f).getJSONArray("harvest").getJSONObject(0).getString("crop"), "scallion");
            for (int i : List.of(1, 3, 2, 5)) f.act("harvest", plot(i));
            assertEquals(f.state().getJSONObject("tablePrep").getJSONArray("plots").length(), 5);
            error(409, () -> f.send("table-open", order(f, "swap", "boat")));
            f.act("harvest", plot(0));
            assertEquals(f.state().getJSONObject("tablePrep").getJSONArray("plots").toString(), "[4,1,3,2,5,6]");
            var six = active(f).getJSONArray("harvest");
            f.act("sow", plot(0).put("crop", "lettuce"));
            f.time += DAY;
            f.act("harvest", plot(0));
            assertTrue(six.similar(active(f).getJSONArray("harvest")));
            f.send("table-stop", f.input(true).put("story", "swap"));
            assertTrue(f.state().isNull("tablePrep"));
            assertTrue(tables(f.home()).isNull("active"));
            prepare(f, "swap");
            assertTrue(active(f).getJSONArray("harvest").isEmpty());
            assertEquals(f.stored().getJSONObject("stock").getInt("scallion"), 12);
        }
    }

    @Test
    public void fullWarehouseAndFailedReceiptsRollbackEntireRound() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.stock("rice", 91);
            prepare(f, "swap");
            f.act("mix", new JSONObject().put("counts", new JSONObject().put("scallion", 2).put("lettuce", 4)));
            f.time += DAY;
            error(409, () -> f.act("harvest", plot(0)));
            assertTrue(active(f).getJSONArray("harvest").isEmpty());
            assertFalse(f.state().getJSONArray("beds").isNull(0));
            f.stock("rice", 90);
            var input = plot(0).put("revision", f.state().getInt("revision"));
            f.failReceipt = true;
            expectThrows(RepositoryException.class, () -> f.farm.command(identity(), "harvest", "pick", input));
            assertTrue(active(f).getJSONArray("harvest").isEmpty());
            f.failReceipt = false;
            f.farm.command(identity(), "harvest", "pick", input);
            f.farm.command(identity(), "harvest", "pick", input);
            assertEquals(active(f).getJSONArray("harvest").length(), 6);
            assertEquals(f.stored().getJSONObject("stock").getInt("lettuce"), 4);
            var open = order(f, "swap", "boat");
            f.failReceipt = true;
            expectThrows(RepositoryException.class, () -> f.town.command(identity(), "table-open", "open", open));
            assertTrue(active(f).getJSONArray("orders").isEmpty());
            assertTrue(f.input(true).similar(new JSONObject(open, new String[]{"day", "revision", "farmRevision"})));
            f.failReceipt = false;
            f.town.command(identity(), "table-open", "open", open);
            f.town.command(identity(), "table-open", "open", open);
            assertEquals(f.input(true).getInt("revision"), open.getInt("revision") + 1);
            assertEquals(f.input(true).getInt("farmRevision"), open.getInt("farmRevision") + 1);
        }
    }

    @Test
    public void protectBothMenusAndBothVersions() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.act("open", new JSONObject());
            prepare(f, "swap");
            var staleFarm = order(f, "swap", "boat");
            f.act("sow", plot(0).put("crop", "scallion"));
            f.time += DAY;
            f.act("harvest", plot(0));
            error(409, () -> f.send("table-open", staleFarm.put("day", f.home().getString("day"))));
            var opening = order(f, "swap", "boat");
            f.time += DAY;
            error(409, () -> f.send("table-open", opening));
            error(409, () -> f.send("table-open", order(f, "swap", "boat").put("revision", 0)));
            error(409, () -> f.send("table-serve", serve(order(f, "swap", "boat"), 1, 3, 5)));
            f.send("table-open", order(f, "swap", "post"));
            f.send("table-open", order(f, "swap", "boat"));
            error(409, () -> f.send("table-open", order(f, "swap", "boat")));
            error(409, () -> f.send("table-serve", serve(order(f, "swap", "post"), 1, 3, 5)));
            error(409, () -> f.send("table-serve", serve(order(f, "swap", "boat"), 1, 1, 5)));
            error(409, () -> f.send("table-serve", serve(order(f, "swap", "boat"), 1, 3, 7)));
            error(409, () -> f.send("table-serve", serve(order(f, "swap", "boat"), 1, 4, 5)));
            assertTrue(active(f).getJSONArray("orders").getJSONObject(0).getJSONArray("served").isEmpty());
            f.send("table-serve", serve(order(f, "swap", "boat"), 1, 3, 5));
            f.time += DAY;
            error(409, () -> f.send("table-open", order(f, "swap", "post")));
            error(409, () -> f.send("table-serve", serve(order(f, "swap", "post"), 1, 4, 6)));
            var input = serve(order(f, "swap", "post"), 2, 4, 6);
            f.failReceipt = true;
            expectThrows(RepositoryException.class, () -> f.send("table-serve", input));
            assertTrue(tables(f.home()).getJSONArray("memories").isEmpty());
            assertEquals(active(f).getJSONArray("orders").getJSONObject(0).getJSONArray("served").length(), 3);
            f.failReceipt = false;
            f.send("table-serve", input);
            assertEquals(tables(f.home()).getJSONArray("memories").length(), 1);
            assertEquals(f.stored().getJSONObject("stock").getInt("scallion"), 6);
            assertEquals(f.home().getJSONObject("harvest").getInt("rounds"), 0);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            prepare(f, "taste");
            error(409, () -> f.send("table-open", order(f, "taste", "herb")));
        }
    }

    @Test
    public void otherAccountsAndMutualFriendsCannotSeeOrServe() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.act("open", new JSONObject());
            prepare(f, "swap");
            f.act("sow", plot(0).put("crop", "wheat"));
            f.act("visits", new JSONObject().put("allow", true));
            sql(f.db, "INSERT INTO follow VALUES ('2','1',0), ('1','2',0)");
            var peer = f.farm.friends(f.second(), 1).getJSONArray("items").getJSONObject(0);
            assertEquals(peer.keySet(), java.util.Set.of("name", "id", "level", "count", "revision"));
            f.time += DAY;
            f.act("harvest", plot(0));
            var request = order(f, "swap", "boat");
            assertTrue(tables(f.town.state(f.second())).isNull("active"));
            assertTrue(f.farm.state(f.second()).isNull("tablePrep"));
            error(409, () -> f.town.command(f.second(), "table-open", "other", request));
            error(422, () -> f.send("table-open", request.put("ownerId", "2")));
            assertTrue(active(f).getJSONArray("orders").isEmpty());
        }
    }

    @Test
    public void bulkHarvestSharesTheRealCropsWithSupperAndTrialButStopsAtSix() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.act("open", new JSONObject());
            var data = f.stored().put("xp", FarmRules.threshold(5));
            while (data.getJSONArray("beds").length() < 9) data.getJSONArray("beds").put(JSONObject.NULL);
            f.setData(data);
            prepare(f, "swap");
            f.act("trial-mark", plot(1));
            var menu = new JSONObject().put("scallion", 2).put("lettuce", 2).put("radish", 2);
            f.act("supper-sow", new JSONObject().put("route", "takeout").put("round", 1).put("counts", menu));
            f.act("sow", plot(0).put("crop", "tomato"));
            f.time += DAY;
            f.act("harvest", plot(9));
            f.act("harvest", plot(0));
            var farm = f.state();
            assertEquals(farm.getJSONObject("tablePrep").getJSONArray("plots").toString(), "[9,1,2,3,4,5]");
            assertEquals(active(f).getJSONArray("harvest").getJSONObject(0).getString("crop"), "tomato");
            var journey = farm.getJSONObject("mix").getJSONObject("supper").getJSONObject("journey");
            assertTrue(journey.isNull("pending"));
            assertTrue(journey.getJSONArray("rounds").getJSONObject(0).similar(menu));
            assertEquals(farm.getJSONObject("trial").getJSONArray("previous").getString(0), "scallion");
            assertEquals(FarmRules.used(f.stored()), 9);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void returningGuestsRecognizeTheirActualStartersEvenWhenServedSecond() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.act("open", new JSONObject());
            prepare(f, "swap");
            f.act("sow", plot(0).put("crop", "scallion"));
            f.time += DAY;
            f.act("harvest", plot(0));
            f.send("table-open", order(f, "swap", "boat"));
            f.send("table-serve", serve(order(f, "swap", "boat"), 1, 3, 5));
            f.send("table-serve", serve(order(f, "swap", "post"), 2, 4, 6));
            prepare(f, "taste");
            f.act("mix", new JSONObject().put("counts", new JSONObject().put("lettuce", 3).put("tomato", 3)));
            f.time += DAY;
            f.act("harvest", plot(0));
            f.send("table-open", order(f, "taste", "post"));
            f.send("table-serve", serve(order(f, "taste", "post"), 1, 3, 5));
            f.send("table-serve", serve(order(f, "taste", "herb"), 2, 4, 6));

            // 阿桂通常点水稻，婆婆通常点萝卜。两人上回吃的却是最后收的生菜和小葱。
            prepare(f, "return");
            int plot = 1;
            for (String crop : List.of("rice", "radish", "wheat", "tomato", "lettuce", "scallion"))
                f.act("sow", plot(plot++).put("crop", crop));
            f.time += DAY;
            f.act("harvest", plot(0));
            for (String guest : List.of("herb", "boat")) {
                f.send("table-open", order(f, "return", guest));
                var orders = active(f).getJSONArray("orders");
                assertEquals(orders.getJSONObject(0).getJSONArray("courses").getJSONArray(0).toString(), "[5,6]");
                assertTrue(orders.getJSONObject(1).getJSONArray("courses").getJSONArray(0).toList()
                        .contains("herb".equals(guest) ? 6 : 5));
            }
        }
    }

    private static JSONObject direct(String story, String guest) {
        return new JSONObject().put("story", story).put("day", "2026-12-25").put("revision", 1).put("farmRevision", 1)
                .put("guest", guest);
    }

    private static int solutions(JSONArray orders, int index, int used, int[] selected) {
        if (index == 6) return 1;
        var choices = orders.getJSONObject(index / 3).getJSONArray("courses").getJSONArray(index % 3);
        int total = 0;
        for (int i = 0; i < choices.length(); i++) {
            int plot = choices.getInt(i);
            if ((used & (1 << plot)) != 0) continue;
            var path = selected.clone();
            path[index] = plot;
            int found = solutions(orders, index + 1, used | (1 << plot), path);
            if (total == 0 && found > 0) System.arraycopy(path, index, selected, index, selected.length - index);
            total += found;
        }
        return total;
    }

    @Test
    public void allStoriesAndOrdersHaveSolutionsAndOnlyKeepLatestMemories() {
        var farm = new JSONObject();
        for (int round = 0; round < 4; round++) {
            for (String story : List.of("swap", "taste", "return")) {
                String[] pair = switch (story) {
                    case "swap" -> new String[]{"boat", "post"};
                    case "taste" -> new String[]{"post", "herb"};
                    default -> new String[]{"herb", "boat"};
                };
                String first = pair[round % 2], second = pair[1 - round % 2];
                String day = "2026-12-2" + round;
                HarvestTables.apply(farm, "table-prepare", direct(story, null), day);
                for (int i = 0; i < 7; i++)
                    HarvestTables.harvest(farm, 24 - i, round < 2 ? "rice" : FarmRules.CROPS.get(i + round - 2).id());
                HarvestTables.apply(farm, "table-open", direct(story, first), day);
                var active = HarvestTables.view(farm).getJSONObject("active");
                assertEquals(active.getJSONArray("harvest").length(), 6);
                var orders = active.getJSONArray("orders");
                int[] solution = new int[6];
                assertEquals(solutions(orders, 0, 0, solution), story.equals("return") ? 2 : 4);
                HarvestTables.apply(farm, "table-serve", serve(direct(story, first), solution[0], solution[1], solution[2]), day);
                HarvestTables.apply(farm, "table-serve", serve(direct(story, second), solution[3], solution[4], solution[5]), day);
                assertTrue(HarvestTables.view(farm).isNull("active"));
            }
        }
        var pages = HarvestTables.view(farm).getJSONArray("memories");
        assertEquals(pages.length(), 6);
        for (var page : pages) assertTrue(((JSONObject) page).getString("day").compareTo("2026-12-22") >= 0);
    }
}
