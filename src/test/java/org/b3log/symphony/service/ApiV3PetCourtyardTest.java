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

import org.b3log.latke.Latkes;
import org.json.JSONObject;
import org.testng.Assert;

import java.util.Properties;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 旧账号、只读回执、换宠以及装饰与养成的事务边界。 */
public final class ApiV3PetCourtyardTest {
    private static JSONObject command(final String petId, final String action, final String value, final int revision) {
        return new JSONObject().put("petId", petId).put("action", action).put("value", value).put("revision", revision);
    }

    public static void main(final String[] args) throws Exception {
        final Properties props = new Properties();
        props.setProperty("runtimeDatabase", "NONE"); props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props); Latkes.setLocalProps(props);
        try (var f = new ApiV3PetTest.Fixture()) {
            sql(f.db, "ALTER TABLE pet_account ADD COLUMN courtyardJson TEXT");
            final String id = f.adopt();
            final var pet = f.state().getJSONObject("pet");
            final var initial = f.state().getJSONObject("courtyard");
            Assert.assertEquals(initial.getString("scene"), "yard");
            Assert.assertEquals(initial.getInt("revision"), 0);
            Assert.assertTrue(initial.isNull("pose"));
            error(409, () -> f.pets.courtyard(identity(), command(id, "place", "reed-boat", 0), "missing"));
            int revision = 0;
            for (String item : new String[]{"reed-boat", "forest-chime", "shell-frame"}) {
                sql(f.db, "INSERT INTO pet_collection VALUES(?,?,?,?)", item, "1", item, f.clock);
                f.pets.courtyard(identity(), command(id, "place", item, revision++), "place-" + item);
            }
            f.pets.courtyard(identity(), command(id, "pose", "sleep", revision++), "take-photo");
            Assert.assertEquals(f.state().getJSONObject("courtyard").getString("pose"), "sleep");
            final var buy = command(id, "buy", "rain", revision).put("price", 360);
            final int before = f.coins();
            Assert.assertEquals(f.pets.courtyardReceipt(identity(), "missing-key").getString("status"), "not_found");
            error(409, () -> f.pets.courtyard(identity(), new JSONObject(buy.toString()).put("price", 1), "wrong-price"));
            error(404, () -> f.pets.courtyard(identity(), new JSONObject(buy.toString()).put("petId", "999"), "other-pet"));
            sql(f.db, "UPDATE game_wallet SET coins=0 WHERE oId='1'");
            error(409, () -> f.pets.courtyard(identity(), buy, "empty-wallet"));
            sql(f.db, "UPDATE game_wallet SET coins=? WHERE oId='1'", before);
            Assert.assertEquals(f.pets.courtyardReceipt(identity(), "empty-wallet").getString("status"), "not_found");
            Assert.assertEquals(f.coins(), before);
            Assert.assertFalse(f.state().getJSONObject("courtyard").getBoolean("rainOwned"));
            final JSONObject receipt = f.pets.courtyard(identity(), buy, "order");
            Assert.assertEquals(receipt.getInt("paidCoins"), 360);
            Assert.assertTrue(f.pets.courtyardReceipt(identity(), "order").getJSONObject("receipt").similar(receipt));
            Assert.assertTrue(f.pets.courtyard(identity(), buy, "order").similar(receipt));
            error(409, () -> f.pets.courtyard(identity(), buy, "second-window"));
            error(409, () -> f.pets.courtyard(identity(), new JSONObject(buy.toString()).put("revision", 5), "owned"));
            Assert.assertEquals(f.coins(), before - 360);
            Assert.assertTrue(pet.similar(f.state().getJSONObject("pet")));
            final var row = rows(f.db, "SELECT courtyardJson FROM pet_account WHERE oId='1'").getFirst();
            final var oldPhoto = new ApiV3PetCourtyard(row);
            Assert.assertTrue(oldPhoto.state("different-pet").isNull("pose"));
            Assert.assertTrue(oldPhoto.state("different-pet").getBoolean("rainOwned"));
            error(409, () -> oldPhoto.apply(id, "pose", "play", 5, 0, f.state().getJSONArray("collections"), true));
            f.pets.courtyard(identity(), command(id, "remove", "shell-frame", 5), "put-away");
            f.pets.courtyard(identity(), command(id, "place", "shell-frame", 6), "put-back");
            Assert.assertEquals(f.state().getJSONObject("courtyard").getString("pose"), "sleep");
            f.pets.courtyard(identity(), command(id, "scene", "yard", 7), "sunny");
            f.pets.courtyard(identity(), command(id, "scene", "rain", 8), "rain-again");
            Assert.assertEquals(f.coins(), before - 360);
        }
        System.out.println("PASS 互动小院：摆收、留影、换宠、外出、永久布景、只读核单和防重复扣费");
    }
}
