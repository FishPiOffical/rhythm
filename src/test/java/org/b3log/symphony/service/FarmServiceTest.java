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
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.time.LocalDate;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.service.TownFixture.DAY;

public class FarmServiceTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    private static JSONObject plot(int n) { return new JSONObject().put("plot", n); }
    private static JSONObject offer(String crop, int count, int price) {
        return new JSONObject().put("crop", crop).put("count", count).put("price", price);
    }

    @Test
    public void seasonsAndSprinkler() throws Exception {
        for (int month = 1; month <= 12; month++) {
            Assert.assertEquals(season(LocalDate.of(2026, month, 1)), "冬冬春春春夏夏夏秋秋秋冬".substring(month - 1, month));
        }
        try (var f = new TownFixture()) {
            while ("rain".equals(weather(GardenWalletService.date(f.time)))) f.time += DAY;
            f.act("open", new JSONObject());
            f.act("sow", plot(0).put("crop", "scallion"));
            f.act("water", plot(0));
            var bed = f.state().getJSONArray("beds").getJSONObject(0);
            Assert.assertEquals(bed.getLong("readyAt") - f.time, 540000L);
            error(409, () -> f.act("water", plot(0)));
            f.time += 539999;
            error(409, () -> f.act("harvest", plot(0)));
            f.time++;
            f.act("harvest", plot(0));
        }
    }

    @Test
    public void freeStartAndOfflineHarvest() throws Exception {
        try (var f = new TownFixture()) {
            Assert.assertEquals(f.state().getInt("revision"), 0);
            Assert.assertTrue(f.state().isNull("balance"));
            Assert.assertTrue(f.selectSQL("SELECT * FROM farm").isEmpty());
            Assert.assertTrue(f.selectSQL("SELECT * FROM wallet").isEmpty());
            f.act("open", new JSONObject());
            error(409, () -> f.act("open", new JSONObject()));
            Assert.assertEquals(f.state().getInt("balance"), 0);
            f.act("sow", plot(0).put("crop", "scallion"));
            Assert.assertEquals(f.stored().getJSONObject("seeds").getInt("scallion"), 6);
            error(409, () -> f.act("harvest", plot(0)));
            error(409, () -> f.act("sow", plot(1).put("crop", "tomato")));
            f.act("fertilize", plot(1));
            Assert.assertEquals(f.state().getInt("fertilizer"), 5);
            f.setData(f.stored().put("fertilizer", 4));
            error(409, () -> f.act("fertilize", plot(0)));
            Assert.assertEquals(f.state().getInt("fertilizer"), 4);
            error(409, () -> f.act("fertilize", plot(1)));
            f.time += DAY * 365;
            f.act("harvest", plot(0));
            error(409, () -> f.act("harvest", plot(0)));
            Assert.assertEquals(f.stored().getJSONObject("stock").getInt("scallion"), 6);
            Assert.assertEquals(f.state().getInt("xp"), 24);
            f.act("compost", new JSONObject().put("crop", "scallion"));
            Assert.assertEquals(f.state().getInt("fertilizer"), 10);
            f.act("sell", offer("scallion", 3, 2));
            Assert.assertEquals(f.state().getInt("balance"), 6);
            Assert.assertEquals(f.state().getInt("sales"), 6);
            f.time += DAY;
            Assert.assertEquals(f.state().getInt("sales"), 0);
        }
    }

    @Test
    public void inputsPermissionsAndRescue() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            error(422, () -> f.act("sow", plot(7).put("crop", "rice")));
            error(422, () -> f.act("sow", plot(1).put("crop", "rice").put("readyAt", 1)));
            error(422, () -> f.act("sow", plot(1).put("crop", "unknown")));
            error(422, () -> f.act("water", new JSONObject().put("plot", "0")));
            error(422, () -> f.act("sell", offer("rice", -1, 25)));
            error(409, () -> f.act("sell", offer("rice", 1, 99)));
            error(409, () -> f.act("buy", offer("rice", 1, 12)));
            error(409, () -> f.act("buy", offer("apple", 1, 24)));
            error(409, () -> f.act("relief", new JSONObject()));
            var data = f.stored();
            for (var crop : CROPS) data.getJSONObject("seeds").put(crop.id(), 0);
            f.setData(data);
            Assert.assertTrue(f.state().getBoolean("relief"));
            f.act("relief", new JSONObject());
            Assert.assertFalse(f.state().getBoolean("relief"));
            sql(f.db, "UPDATE tokens SET clientId='third' WHERE oId='100'");
            error(403, f::state);
            error(403, () -> f.farm.command(identity(), "open", "test", new JSONObject().put("revision", 0)));
        }
    }

    @Test
    public void versionReceiptAndRollback() throws Exception {
        try (var f = new TownFixture()) {
            sql(f.db, "INSERT INTO wallet VALUES('1',1000)");
            f.act("open", new JSONObject());
            Assert.assertEquals(f.state().getInt("balance"), 1000);
            final var input = offer("rice", 2, 12).put("revision", 1);
            f.failReceipt = true;
            try {
                f.farm.command(identity(), "buy", "first", input);
                Assert.fail("回执失败时不能提交");
            } catch (RepositoryException expected) {
                Assert.assertEquals(f.state().getInt("balance"), 1000);
                Assert.assertEquals(f.stored().getJSONObject("seeds").getInt("rice"), 6);
                Assert.assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            }
            f.failReceipt = false;
            var receipt = f.farm.command(identity(), "buy", "first", input);
            Assert.assertEquals(f.farm.command(identity(), "buy", "first", input).toString(), receipt.toString());
            error(409, () -> f.farm.command(identity(), "buy", "second", input));
            error(409, () -> f.farm.command(identity(), "buy", "first", offer("wheat", 3, 8).put("revision", 2)));
            Assert.assertEquals(f.state().getInt("balance"), 976);
            Assert.assertEquals(f.selectSQL("SELECT * FROM ledger").size(), 1);
            Assert.assertEquals(f.stored().getJSONObject("seeds").getInt("rice"), 8);
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.farm.command(identity(), "buy", "first", input));
        }
    }

    @Test
    public void storageAndDailyBudgetNeverDiscardGoods() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            f.act("sow", plot(0).put("crop", "rice"));
            var data = f.stored();
            data.getJSONObject("stock").put("rice", 96);
            f.setData(data);
            f.time += DAY;
            error(409, () -> f.act("harvest", plot(0)));
            Assert.assertNotNull(f.stored().getJSONArray("beds").optJSONObject(5));
            error(409, () -> f.act("sell", offer("rice", 15, 25)));
            f.act("sell", offer("rice", 14, 25));
            error(409, () -> f.act("sell", offer("rice", 1, 25)));
            f.act("harvest", plot(0));
            Assert.assertEquals(f.stored().getJSONObject("stock").getInt("rice"), 88);
            Assert.assertEquals(f.state().getInt("balance"), 350);
            f.time += DAY;
            f.act("sell", offer("rice", 1, 25));
            Assert.assertEquals(f.state().getInt("balance"), 375);
        }
    }

    @Test
    public void irrigationAcrossMidnightAndExpansion() throws Exception {
        try (var f = new TownFixture()) {
            while (!weather(GardenWalletService.date(f.time).plusDays(1)).equals("rain")) f.time += DAY;
            f.time += 23 * 3_600_000;
            sql(f.db, "INSERT INTO wallet VALUES('1',5000)");
            f.act("open", new JSONObject());
            f.act("sow", plot(1).put("crop", "rice"));
            f.act("sow", plot(2).put("crop", "scallion"));
            var original = f.state().getJSONArray("beds").getJSONObject(0).getLong("readyAt");
            f.time += 3_600_001;
            var beds = f.state().getJSONArray("beds");
            Assert.assertTrue(beds.getJSONObject(0).getBoolean("watered"));
            Assert.assertEquals(beds.getJSONObject(0).getLong("readyAt"), original - 48 * 60_000);
            Assert.assertFalse(beds.getJSONObject(1).getBoolean("watered"));
            error(409, () -> f.act("water", plot(1)));
            error(409, () -> f.act("expand", new JSONObject().put("plots", 9).put("price", 60)));
            f.setData(f.stored().put("xp", threshold(50)));
            for (var t : TIERS.subList(1, TIERS.size())) {
                f.act("expand", new JSONObject().put("plots", t.plots()).put("price", t.price()));
                Assert.assertEquals(f.state().getJSONArray("beds").length(), t.plots());
            }
            f.time += DAY;
            f.act("harvest", plot(0));
            f.act("hens", new JSONObject().put("crop", "rice"));
            error(409, () -> f.act("hens", new JSONObject().put("crop", "rice")));
            f.act("buy", offer("goldrice", 1, 28));
            f.act("sow", plot(24).put("crop", "goldrice"));
            Assert.assertTrue(f.state().getJSONArray("beds").getJSONObject(23).getBoolean("watered"));
            Assert.assertTrue(f.state().isNull("nextXp"));
        }
    }

    @Test
    public void mutualConsentAndNoAccessToPrivateData() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            f.act("sow", plot(0).put("crop", "wheat"));
            sql(f.db, "INSERT INTO follow VALUES ('2','1',0)");
            f.act("visits", new JSONObject().put("allow", true));
            var request = new JSONObject().put("revision", 3).put("ownerId", "1");
            error(403, () -> f.farm.command(f.second(), "help", "first", request));
            sql(f.db, "INSERT INTO follow VALUES ('1','2',0)");
            var peer = f.farm.friends(f.second(), 1).getJSONArray("items").getJSONObject(0);
            Assert.assertEquals(peer.keySet(), java.util.Set.of("name", "id", "level", "count", "revision"));
            Assert.assertEquals(peer.getInt("count"), 6);
            f.farm.command(f.second(), "help", "first", request);
            Assert.assertEquals(f.state().getInt("helpCount"), 6);
            Assert.assertEquals(f.farm.friends(f.second(), 1).getJSONArray("items").getJSONObject(0).getInt("count"), 0);
            error(409, () -> f.farm.command(f.second(), "help", "again", request.put("revision", 4)));
            f.act("visits", new JSONObject().put("allow", false));
            Assert.assertTrue(f.farm.friends(f.second(), 1).getJSONArray("items").isEmpty());
            error(403, () -> f.farm.command(f.second(), "help", "closed", request));
        }
    }
}
