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

import java.time.LocalDate;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class TownFlowerFairTest {
    @BeforeClass public void setup() { TownFixture.initialize(); }

    private static JSONObject sample(TownStoryFixture f) throws Exception {
        return f.input(false).put("day", f.home().getString("day")).put("farmRevision", 0)
                .put("crop", "").put("route", "walk").put("petId", "");
    }

    private static JSONObject scene(PondFixture f) throws Exception {
        return f.pondState().getJSONObject("ferry").getJSONObject("scenery");
    }

    @Test
    public void ticketOrIdentityNeverLeaksFromAnUnexpectedSave() {
        var source = new JSONObject().put("role", "cook").put("dish", "clear-cup").put("stars", 2);
        var run = new JSONObject().put("crop", "").put("guest", "gardener").put("route", "walk")
                .put("fresh", false).put("byCar", false).put("destination", "market")
                .put("decoration", "stall").put("source", source);
        var book = new JSONObject("{\"visits\":[],\"pages\":[]}").put("active", run);
        var town = new JSONObject().put("flowerFair", book);
        var day = LocalDate.of(2026, 12, 25);
        assertTrue(TownFlowerFair.view(town, new JSONObject(), day, null).has("active"));
        source.put("ticket", "1234");
        assertThrows(IllegalStateException.class, () -> TownFlowerFair.view(town, new JSONObject(), day, null));
        source.remove("ticket");
        run.put("partnerId", "42");
        assertThrows(IllegalStateException.class, () -> TownFlowerFair.view(town, new JSONObject(), day, null));
    }

    @Test
    public void newVisitorCanCompleteAllFourStepsAndTryAgainWithoutAnyGames() throws Exception {
        try (var f = new TownStoryFixture()) {
            assertTrue(f.home().getJSONObject("fair").isNull("active"));
            f.send("fair-start", sample(f));
            error(409, () -> f.send("fair-start", sample(f)));
            error(409, () -> f.send("fair-help", f.input(false).put("decoration", "box").put("ticket", "")));
            error(409, () -> f.send("fair-send", f.input(false).put("destination", "market").put("car", "lotus")));
            f.send("fair-send", f.input(false).put("destination", "bridge").put("car", ""));
            error(409, () -> f.send("fair-help", f.input(false).put("decoration", "box").put("ticket", "1234")));
            f.time += DAY * 100;
            f.send("fair-help", f.input(false).put("decoration", "box").put("ticket", ""));
            error(409, () -> f.send("fair-finish", f.input(false).put("motif", "pet").put("dye", false)));
            error(409, () -> f.send("fair-finish", f.input(false).put("motif", "sample").put("dye", true)));
            f.send("fair-finish", f.input(false).put("motif", "sample").put("dye", false));
            var page = f.home().getJSONObject("fair").getJSONArray("pages").getJSONObject(0);
            assertEquals(page.getString("guest"), "gardener");
            assertFalse(page.getBoolean("byCar"));
            assertTrue(page.isNull("source"));
            f.send("fair-start", sample(f));
            f.send("fair-cancel", f.input(false));
            assertEquals(f.home().getJSONObject("fair").getJSONArray("pages").length(), 1);
            for (String table : Set.of("farm", "wallet", "ledger", "pet", "stall", "garage", "player"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty(), table);
        }
    }

    @Test
    public void linksRequireThisOwnersRealSkillOrderCarAndPage() throws Exception {
        try (var f = new PondFixture()) {
            FarmBreedingTest.lettuce(f);
            var old = f.stored();
            var input = f.input(true).put("crop", "lettuce").put("route", "exploration").put("petId", "1000");
            error(409, () -> f.send("fair-start", input));
            PondTrailTest.learn(f);
            sql(f.db, "INSERT INTO activity VALUES ('1','1000','course',?,0)", f.time - 1);
            error(409, () -> f.send("fair-start", input));
            sql(f.db, "UPDATE activity SET claimedAt=?", f.time);
            sql(f.db, "UPDATE pet SET lastCalculatedAt=?", f.time);
            assertEquals(f.home().getJSONObject("fair").getJSONArray("skills").length(), 2);
            error(409, () -> f.send("fair-start", new JSONObject(input.toString()).put("farmRevision", 0)));
            error(409, () -> f.send("fair-start", new JSONObject(input.toString()).put("crop", "rice")));
            f.send("fair-start", input);
            f.car();
            var id = f.home().getJSONObject("post").getJSONObject("idleCar").getString("id");
            f.send("fair-send", f.input(false).put("destination", "market").put("car", id));
            var stall = f.partnerOrder();
            String ticket = stall.getJSONObject("active").getString("id");
            var sign = f.input(false).put("ticket", ticket).put("decoration", "stall");
            error(409, () -> f.send("fair-help", sign));
            f.finishStall(stall);
            f.send("fair-help", sign);
            f.journey(false);
            f.send("fair-finish", f.input(false).put("motif", "foot").put("dye", false));
            var page = f.home().getJSONObject("fair").getJSONArray("pages").getJSONObject(0);
            assertEquals(page.getJSONObject("source").keySet(), Set.of("role", "dish", "stars"));
            assertTrue(page.getBoolean("byCar"));
            assertTrue(page.getBoolean("fresh"));
            assertEquals(page.getString("guest"), "herb");
            assertTrue(f.home().isNull("delivery"));
            assertTrue(f.stored().similar(old));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void weeklyGuestChecksRealRecentHarvestNotStock() throws Exception {
        try (var f = new TownStoryFixture()) {
            FarmBreedingTest.lettuce(f);
            f.act("craft", new JSONObject().put("crop", "lettuce").put("count", 3));
            var input = f.input(true).put("crop", "lettuce").put("style", "carry");
            var old = f.stored();
            var result = f.town.command(identity(), "fair-visit", "guest", input);
            assertTrue(result.similar(f.town.command(identity(), "fair-visit", "guest", input)));
            error(409, () -> f.send("fair-visit", f.input(true).put("crop", "lettuce").put("style", "display")));
            assertTrue(f.stored().similar(old));
            f.time += DAY * 7;
            f.act("sow", new JSONObject().put("plot", 1).put("crop", "lettuce"));
            FarmBreedingTest.collect(f, 1);
            error(409, () -> f.send("fair-visit", f.input(true).put("crop", "lettuce").put("style", "display")));
            f.act("breed", new JSONObject().put("plot", 2).put("crop", "lettuce").put("mode", "stable"));
            FarmBreedingTest.collect(f, 2);
            f.send("fair-visit", f.input(true).put("crop", "lettuce").put("style", "display"));
            assertEquals(f.home().getJSONObject("fair").getJSONArray("visits").length(), 2);
            assertEquals(f.stored().getJSONObject("stock").getInt("lettuce"), 2);
        }
    }

    @Test
    public void weeklyChoiceNeedsContributionAndRollsBackWithReceiptAcrossMonths() throws Exception {
        try (var f = new PondFixture()) {
            f.time = GardenWalletService.start(LocalDate.parse("2026-12-30"));
            var vote = new JSONObject().put("week", "2026-12-28").put("month", "2026-12").put("choice", "flowers");
            error(409, () -> f.write(identity(), "scenery", vote));
            f.gather();
            f.dry("sun");
            f.write(identity(), "home", new JSONObject());
            vote.put("revision", f.pondState().getInt("revision"));
            f.failReceipt = true;
            try {
                f.pond.command(identity(), "scenery", "scenery-vote", vote);
                fail("回执失败时不得保留一票");
            } catch (RepositoryException expected) {
                assertTrue(scene(f).getJSONArray("months").isEmpty());
                assertEquals(scene(f).getString("choice"), "");
            }
            f.failReceipt = false;
            var result = f.pond.command(identity(), "scenery", "scenery-vote", vote);
            assertTrue(result.similar(f.pond.command(identity(), "scenery", "scenery-vote", vote)));
            assertEquals(scene(f).getJSONArray("months").getJSONObject(0).getInt("flowers"), 1);
            f.time += DAY * 2;
            // 新月哪怕已预建零票行，也要沿用上一个有票月份，不能让空记录遮住旧月景。
            sql(f.db, "INSERT INTO scenery VALUES ('2027-01',0,0)");
            assertEquals(scene(f).getJSONArray("months").getJSONObject(0).getString("month"), "2026-12");
            assertEquals(scene(f).getString("month"), "2027-01");
            assertEquals(scene(f).getString("choice"), "flowers");
            error(409, () -> f.write(identity(), "scenery", vote.put("month", "2027-01").put("choice", "lanterns")));
            assertEquals(f.pondState().getJSONObject("ferry").getInt("total"), 1);
            f.time = f.pondState().getJSONObject("ferry").getLong("nextWeek");
            assertEquals(scene(f).getString("choice"), "");
            f.dry("moon");
            f.write(identity(), "home", new JSONObject());
            f.write(identity(), "scenery", vote.put("week", "2027-01-04"));
            var months = scene(f).getJSONArray("months");
            assertEquals(months.length(), 2);
            assertEquals(months.getJSONObject(0).getInt("lanterns"), 1);
            assertEquals(months.getJSONObject(1).getString("month"), "2026-12");
            assertEquals(f.pondState().getJSONObject("ferry").getInt("total"), 2);
            assertEquals(f.pond.state(f.second()).getJSONObject("ferry").getJSONObject("scenery").getString("choice"), "");
        }
    }
}
