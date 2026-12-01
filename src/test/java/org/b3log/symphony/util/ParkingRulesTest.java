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

import org.testng.Assert;
import org.json.JSONObject;
import org.testng.annotations.Test;

import static org.b3log.symphony.util.ParkingRules.*;

public final class ParkingRulesTest {
    @Test
    public void paintIsOwnedPerCarAndOnlyPurchasedOnce() {
        var garage = new JSONObject();
        var shop = paintShop(garage);
        Assert.assertEquals(shop.getJSONArray("catalog").length(), 4);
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
    }

    @Test
    public void catalogAndOfflineIncome() {
        Assert.assertEquals(CARS.size(), 10);
        Assert.assertEquals(CARS.stream().map(Car::id).distinct().count(), 10L);
        Assert.assertEquals(CARS.stream().filter(Car::starter).count(), 3L);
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
