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


import org.json.JSONObject;

import java.util.Map;
import java.util.Set;

import static org.b3log.symphony.service.FarmPlantingRouteTest.*;
import static org.b3log.symphony.service.FarmShopTest.*;
import static org.b3log.symphony.service.TownRouteTest.*;
import static org.testng.Assert.*;

public class FarmShopRouteTest {
    private static JSONObject summary(TownRouteTest f) throws Exception {
        var farm = get(f, TOWN).getJSONObject("farm");
        assertFalse(farm.has("oldShop"));
        var result = farm.getJSONObject("shopOrders");
        assertEquals(result.keySet(), Set.of("completed", "total", "stage"));
        return result;
    }

    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            var initial = get(f, FARM);
            assertEquals(initial.getInt("revision"), 0);
            assertTrue(initial.getJSONObject("oldShop").isNull("active"));
            assertTrue(get(f, TOWN).isNull("farm"));
            write(f, "open", new JSONObject());
            String path = FARM + "/shop-start";
            String body = order().put("revision", 1).toString();
            f.call(path, null, body, "anon", Map.of("apiKey", "legacy"), 401);
            f.call(path, "wrong", body, "scope", Map.of(), 403);
            f.call(path, "owner", body, null, Map.of(), 422);
            f.call(path, "owner", order().put("revision", 1).put("first", answer(3, 1, 2)).toString(), "extra", Map.of(), 422);
            f.call(path, "owner", body, "start", Map.of(), 200);
            f.call(path, "owner", body, "start", Map.of(), 200);
            f.call(path, "owner", order().put("revision", 1).put("total", 12).toString(), "start", Map.of(), 409);
            f.call(path, "owner", body, "other", Map.of(), 409);
            assertEquals(get(f, FARM).getInt("revision"), 2);
            assertEquals(summary(f).getString("stage"), "first");
            write(f, "shop-first", answer(4, 1, 0, 1));
            assertEquals(summary(f).getString("stage"), "second");
            String finish = FARM + "/shop-finish";
            f.call(finish, "owner", answer(4, 1, 0, 1).put("revision", 3).toString(), "same", Map.of(), 422);
            String next = answer(3, 1, 2).put("revision", 3).toString();
            f.call(finish, "owner", next, "win", Map.of(), 200);
            assertEquals(summary(f).getInt("completed"), 1);
            assertEquals(summary(f).getInt("total"), 487);
            write(f, "shop-start", order().put("total", 12));
            f.call(finish, "owner", next, "win", Map.of(), 200);
            f.call(finish, "owner", next, "old", Map.of(), 409);
            var shop = get(f, FARM).getJSONObject("oldShop");
            assertEquals(shop.getJSONObject("active").getInt("total"), 12);
            assertTrue(shop.getJSONObject("active").isNull("first"));
            write(f, "shop-leave", new JSONObject());
            assertEquals(summary(f).getString("stage"), "choose");
            assertEquals(get(f, FARM).getJSONObject("oldShop").getJSONArray("pages").length(), 1);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
        System.out.println("老铺新传的权限、六格出题、两解、撤单、原键重试和小院摘要已通过");
    }
}
