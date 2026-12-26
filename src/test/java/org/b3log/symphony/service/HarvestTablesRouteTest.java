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

import static org.b3log.symphony.service.FarmPlantingRouteTest.get;
import static org.b3log.symphony.service.FarmPlantingRouteTest.write;
import static org.b3log.symphony.service.HarvestTablesTest.*;
import static org.b3log.symphony.service.TownRouteTest.FARM;
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.testng.Assert.*;

/** 通过现有小镇与农场处理器验证两边的版本、收获来源、权限和原键重放。 */
public class HarvestTablesRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            assertTrue(tables(get(f, TOWN)).isNull("active"));
            write(f, "open", new JSONObject());
            String path = TOWN + "/table-prepare";
            String body = f.input(true).put("story", "swap").toString();
            f.call(path, null, body, "guest", Map.of("apiKey", "legacy"), 401);
            f.call(path, "wrong", body, "wrong", Map.of(), 403);
            f.call(path, "owner", body, null, Map.of(), 422);
            f.call(path, "owner", new JSONObject(body).put("story", "late").toString(), "bad", Map.of(), 422);
            f.call(path, "owner", new JSONObject(body).put("plots", 6).toString(), "fake", Map.of(), 422);
            f.call(path, "owner", body, "prep", Map.of(), 200);
            f.call(path, "owner", body, "prep", Map.of(), 200);
            f.call(path, "owner", new JSONObject(body).put("story", "taste").toString(), "prep", Map.of(), 409);
            write(f, "sow", plot(0).put("crop", "scallion"));
            String open = TOWN + "/table-open";
            f.call(open, "owner", order(f, "swap", "boat").toString(), "early", Map.of(), 409);
            f.time += TownFixture.DAY;
            write(f, "harvest", plot(0));
            assertEquals(get(f, FARM).getJSONObject("tablePrep").getJSONArray("plots").length(), 6);
            f.call(open, "owner", order(f, "swap", "herb").toString(), "wrong", Map.of(), 422);
            f.call(open, "owner", order(f, "swap", "boat").toString(), "open", Map.of(), 200);
            String serve = TOWN + "/table-serve";
            var first = serve(order(f, "swap", "boat"), 1, 3, 5);
            f.call(serve, "owner", new JSONObject(first.toString()).put("starter", "1").toString(), "bad", Map.of(), 422);
            f.call(serve, "owner", first.toString(), "first", Map.of(), 200);
            f.call(serve, "owner", first.toString(), "stale", Map.of(), 409);
            assertEquals(tables(get(f, TOWN)).getJSONObject("active").getJSONArray("orders")
                    .getJSONObject(0).getJSONArray("served").length(), 3);
            String finish = serve(order(f, "swap", "post"), 2, 4, 6).toString();
            f.call(serve, "owner", finish, "last", Map.of(), 200);
            f.call(serve, "owner", finish, "last", Map.of(), 200);
            assertTrue(get(f, FARM).isNull("tablePrep"));
            assertEquals(tables(get(f, TOWN)).getJSONArray("memories").length(), 1);
            f.call(path, "owner", f.input(true).put("story", "taste").toString(), "next", Map.of(), 200);
            f.call(TOWN + "/table-stop", "owner", f.input(true).put("story", "taste").toString(), "stop", Map.of(), 200);
            assertTrue(tables(get(f, TOWN)).isNull("active"));
        }
        System.out.println("丰收换桌双版本、真实收获、授权、重放和收席通过");
    }
}
