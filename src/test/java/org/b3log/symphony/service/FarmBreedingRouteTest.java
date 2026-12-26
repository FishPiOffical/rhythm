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
import static org.b3log.symphony.service.TownRouteTest.*;
import static org.testng.Assert.*;

/** 用真实路由、中间件和原始 JSON 请求确认权限、请求体及重放。 */
public class FarmBreedingRouteTest {
    private static void retry(TownRouteTest f, String path, JSONObject input, String key) throws Exception {
        String body = input.toString();
        if (!key.equals("breed") && !key.equals("craft")) {
            f.call(path, null, body, key, Map.of("apiKey", "legacy"), 401);
            f.call(path, "wrong", body, key, Map.of(), 403);
            f.call(path, "owner", body, null, Map.of(), 422);
        }
        f.call(path, "owner", new JSONObject(body).put("ownerId", "2").toString(), key + "-extra", Map.of(), 422);
        f.call(path, "owner", body, key, Map.of(), 200);
        f.call(path, "owner", body, key, Map.of(), 200);
        f.call(path, "owner", body, key + "-stale", Map.of(), 409);
    }

    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            f.act("open", new JSONObject());
            f.act("sow", new JSONObject().put("plot", 1).put("crop", "scallion"));
            f.time += TownFixture.DAY;
            f.act("harvest", new JSONObject().put("plot", 1));
            retry(f, FARM + "/soil-upgrade", new JSONObject().put("plot", 1).put("revision", 3).put("rank", 0).put("cost", 0), "soil");
            for (int i = 0; i < 3; i++) {
                var body = new JSONObject().put("plot", 1).put("crop", "lettuce").put("mode", i == 0 ? "trial" : "grow");
                if (i == 0) retry(f, FARM + "/breed", body.put("revision", f.state().getInt("revision")), "breed");
                else f.act("breed", body);
                f.time += TownFixture.DAY;
                f.act("harvest", new JSONObject().put("plot", 0).put("nurseryVersion", 1));
            }
            var state = get(f, FARM);
            assertEquals(state.getJSONObject("nursery").getJSONArray("lines").length(), 48);
            assertEquals(state.getJSONArray("crops").getJSONObject(1).getInt("stock"), 3);
            retry(f, TOWN + "/fair-visit", f.input(true).put("crop", "lettuce").put("style", "display"), "guest");
            retry(f, FARM + "/craft", new JSONObject().put("revision", state.getInt("revision")).put("crop", "lettuce")
                    .put("count", 3), "craft");
            f.act("place-craft", new JSONObject().put("crop", "lettuce").put("place", "ferry"));
            assertEquals(get(f, POND).getString("craft"), "lettuce");
            assertEquals(get(f, TOWN).getJSONObject("fair").getJSONArray("visits").length(), 1);
            f.gather();
            f.dry("sun");
            f.write(ApiV3SecurityTest.identity(), "home", new JSONObject());
            var pond = get(f, POND);
            var scene = pond.getJSONObject("ferry").getJSONObject("scenery");
            retry(f, POND + "/scenery", new JSONObject(scene, new String[]{"week", "month"})
                    .put("choice", "flowers").put("revision", pond.getInt("revision")), "vote");
            assertEquals(get(f, POND).getJSONObject("ferry").getJSONObject("scenery")
                    .getJSONArray("months").getJSONObject(0).getInt("flowers"), 1);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
        System.out.println("改良、试育、工坊、回访和渡口换景路由验证通过");
    }
}
