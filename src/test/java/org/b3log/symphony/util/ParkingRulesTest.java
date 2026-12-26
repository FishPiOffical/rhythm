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
package org.b3log.symphony.util;

import org.json.JSONArray;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.b3log.symphony.util.ParkingRules.*;

public final class ParkingRulesTest {
    private static final Map<String, String> PREMIUM = Map.of(
            "nightray", "夜鳐 GT", "qingluan", "青鸾 S", "flamekoi", "焰鲤 RS", "cloudwhale", "云鲸 V");

    @Test
    public void paintIsOwnedPerCarAndOnlyPurchasedOnce() {
        var garage = new JSONObject();
        var shop = paintShop(garage);
        Assert.assertEquals(shop.getJSONArray("owned").length(), 0);
        Assert.assertEquals(equippedPaint(garage, "creek"), "");
        Assert.assertEquals(selectPaint(garage, "creek", "", null), 0);
        Assert.expectThrows(ApiV3Exception.class, () -> selectPaint(garage, "punch", "koi", 360));
        Assert.expectThrows(ApiV3Exception.class, () -> selectPaint(garage, "creek", "koi", 359));
        Assert.expectThrows(ApiV3Exception.class, () -> selectPaint(garage, "creek", "koi", null));
        Assert.assertEquals(selectPaint(garage, "creek", "koi", 360), 360);
        Assert.assertEquals(equippedPaint(garage, "creek"), "koi");
        Assert.assertEquals(selectPaint(garage, "creek", "celadon", 360), 360);
        Assert.expectThrows(ApiV3Exception.class, () -> selectPaint(garage, "creek", "koi", 360));
        Assert.assertEquals(equippedPaint(garage, "creek"), "celadon");
        Assert.assertEquals(selectPaint(garage, "creek", "", null), 0);
        Assert.assertEquals(selectPaint(garage, "creek", "koi", null), 0);
        shop = paintShop(new JSONObject(garage.toString()));
        Assert.assertEquals(shop.getJSONArray("owned").length(), 2);
        Assert.assertEquals(shop.getJSONArray("equipped").length(), 1);
        Assert.assertEquals(shop.getJSONArray("equipped").getJSONObject(0).getString("paint"), "koi");
        Assert.assertEquals(equippedPaint(garage, "punch"), "");
        Assert.assertEquals(selectPaint(garage, "waffle", "berry", 360), 360);
        Assert.expectThrows(ApiV3Exception.class, () -> selectPaint(garage, "pine", "berry", null));
        Assert.assertEquals(selectPaint(garage, "pine", "berry", 360), 360);
        Assert.assertEquals(selectPaint(garage, "waffle", "", null), 0);
        Assert.assertEquals(equippedPaint(garage, "pine"), "berry");
        Assert.assertEquals(selectPaint(garage, "scarlet", "glacier", 360), 360);
        Assert.expectThrows(ApiV3Exception.class, () -> selectPaint(garage, "nightray", "glacier", null));
        var stale = Assert.expectThrows(ApiV3Exception.class, () -> selectPaint(garage, "nightray", "glacier", 360));
        Assert.assertEquals(stale.code, "parking_price_changed");
        Assert.assertEquals(equippedPaint(garage, "nightray"), "");
        Assert.assertEquals(selectPaint(garage, "nightray", "glacier", 2_000), 2_000);
        var legacy = new JSONObject("{\"nightray\":{\"owned\":[\"ion\"],\"equipped\":\"\"}}");
        Assert.assertEquals(selectPaint(legacy, "nightray", "ion", null), 0);
        Assert.assertEquals(equippedPaint(legacy, "nightray"), "ion");
    }

    @Test
    public void completeFleetFitsExistingGarages() {
        final var garage = new JSONObject("{\"creek\":{\"owned\":[\"koi\"],\"equipped\":\"koi\"}}");
        final var catalog = paintShop(garage).getJSONArray("catalog");
        final Map<String, Set<String>> offers = new HashMap<>();
        final Map<String, String> longest = new HashMap<>();
        for (int i = 0; i < catalog.length(); i++) {
            final var item = catalog.getJSONObject(i);
            final String car = item.getString("car"), paint = item.getString("paint");
            Assert.assertTrue(offers.computeIfAbsent(car, key -> new HashSet<>()).add(paint));
            final int price = PREMIUM.containsKey(car) ? 2_000 : 360;
            Assert.assertEquals(item.getInt("price"), price);
            if (!car.equals("creek") || !paint.equals("koi")) {
                Assert.assertEquals(selectPaint(garage, car, paint, price), price);
            }
            longest.merge(car, paint, (a, b) -> a.length() >= b.length() ? a : b);
        }
        Assert.assertEquals(offers.size(), CARS.size());
        for (Car car : CARS) {
            Assert.assertEquals(offers.get(car.id()).size(), 4);
            Assert.assertEquals(selectPaint(garage, car.id(), longest.get(car.id()), null), 0);
        }
        // 所有车型和各自最长的配色 ID 同时入库，仍要适配旧库的两个字段。
        Assert.assertTrue(new JSONArray(CARS.stream().map(Car::id).toList()).toString().length() <= 256);
        Assert.assertTrue(garage.toString().length() <= 2048);
        final var saved = new JSONObject(garage.toString());
        final var shop = paintShop(saved);
        Assert.assertEquals(shop.getJSONArray("owned").length(), 56);
        Assert.assertEquals(shop.getJSONArray("equipped").length(), CARS.size());
        Assert.assertEquals(selectPaint(saved, "creek", "", null), 0);
        Assert.assertEquals(equippedPaint(saved, "punch"), longest.get("punch"));
        Assert.assertEquals(selectPaint(saved, "creek", "koi", null), 0);
    }

    @Test
    public void catalogAndOfflineIncome() {
        Assert.assertEquals(CARS.size(), 14);
        Assert.assertEquals(CARS.stream().map(Car::id).distinct().count(), (long) CARS.size());
        Assert.assertEquals(CARS.stream().filter(Car::starter).count(), 3L);
        PREMIUM.forEach((id, name) -> {
            Assert.assertEquals(car(id), new Car(id, name, 18_888, 105, false));
            Assert.assertEquals(payout(car(id).rate(), 0, HOUR), 105);
            Assert.assertEquals(payout(car(id).rate(), 0, MAX_DURATION), 840);
        });
        for (Car car : CARS) {
            Assert.assertTrue(car.rate() > 0 && car.price() > 0);
            final long firstCoin = (HOUR + car.rate() - 1) / car.rate();
            Assert.assertEquals(payout(car.rate(), 0, firstCoin - 1), 0);
            Assert.assertEquals(payout(car.rate(), 0, firstCoin), 1);
            Assert.assertEquals(payout(car.rate(), 0, MAX_DURATION), car.rate() * 8);
            Assert.assertEquals(payout(car.rate(), 0, 30 * 24 * HOUR), car.rate() * 8);
        }
        Assert.expectThrows(ApiV3Exception.class, () -> payout(24, 100, 99));
    }
}
