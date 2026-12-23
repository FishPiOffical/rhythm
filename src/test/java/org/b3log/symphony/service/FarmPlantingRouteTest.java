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

import static org.b3log.symphony.service.TownRouteTest.FARM;
import static org.b3log.symphony.service.TownRouteTest.POND;
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.testng.Assert.*;

/** 单独进程核对实际处理器、第一方权限、幂等重放与池塘投影。 */
public class FarmPlantingRouteTest {
    private static JSONObject get(TownRouteTest f, String path) throws Exception {
        return f.call(path, "owner", null, null, Map.of(), 200).getJSONObject("json").getJSONObject("data");
    }

    private static void write(TownRouteTest f, String action, JSONObject input) throws Exception {
        int revision = f.state().getInt("revision");
        String body = input.put("revision", revision).toString();
        String path = FARM + "/" + action;
        String key = "plant-" + revision;
        var result = f.call(path, "owner", body, key, Map.of(), 200);
        assertEquals(result.getJSONObject("json").getJSONObject("data").getString("action"), action);
        assertEquals(f.state().getInt("revision"), revision + 1);
    }

    private static void trial(TownRouteTest f) throws Exception {
        String mark = FARM + "/trial-mark";
        var input = new JSONObject().put("plot", 6).put("revision", f.state().getInt("revision"));
        f.call(mark, null, input.toString(), "mark", Map.of("apiKey", "legacy"), 401);
        f.call(mark, "wrong", input.toString(), "mark", Map.of(), 403);
        f.call(mark, "owner", input.toString(), null, Map.of(), 422);
        write(f, "trial-mark", input);
        f.call(mark, "owner", input.toString(), "plant-" + input.getInt("revision"), Map.of(), 200);
        for (String crop : new String[]{"rice", "tomato"}) {
            write(f, "sow", new JSONObject().put("plot", 6).put("crop", crop));
            f.time += TownFixture.DAY;
            write(f, "harvest", new JSONObject().put("plot", 6));
        }
        var state = get(f, TOWN);
        var farm = state.getJSONObject("farm");
        assertEquals(farm.getJSONObject("trial").getInt("plot"), 6);
        assertFalse(farm.getJSONObject("trial").has("previous"));
        String path = TOWN + "/trial-serve";
        String body = f.input(true).put("crop", "tomato").toString();
        f.call(path, null, body, "guest", Map.of(), 401);
        f.call(path, "wrong", body, "guest", Map.of(), 403);
        f.call(path, "owner", body, null, Map.of(), 422);
        f.call(path, "owner", body, "guest", Map.of(), 200);
        f.call(path, "owner", body, "guest", Map.of(), 200);
        f.call(path, "owner", body, "old", Map.of(), 409);
        assertEquals(get(f, FARM).getJSONObject("trial").getString("featured"), "tomato");
        assertEquals(get(f, TOWN).getInt("revision"), state.getInt("revision") + 1);
    }

    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            assertTrue(get(f, POND).isNull("supper"));
            assertTrue(get(f, FARM).getJSONObject("mix").getJSONArray("plans").isNull(0));
            write(f, "open", new JSONObject());
            var first = new JSONObject().put("scallion", 2).put("lettuce", 2).put("radish", 2);
            var save = new JSONObject().put("counts", first).put("slot", 1).put("revision", 1);
            var path = FARM + "/plan-save";
            f.call(path, null, save.toString(), "plant-1", Map.of("apiKey", "legacy"), 401);
            f.call(path, "wrong", save.toString(), "plant-1", Map.of(), 403);
            f.call(path, "owner", save.toString(), null, Map.of(), 422);
            write(f, "plan-save", save);
            f.call(path, "owner", save.toString(), "plant-1", Map.of(), 200);
            f.call(path, "owner", save.toString(), "different", Map.of(), 409);
            assertTrue(get(f, FARM).getJSONObject("mix").getJSONArray("plans").getJSONObject(0).similar(first));
            write(f, "plan-remove", new JSONObject().put("slot", 1));
            write(f, "mix", new JSONObject().put("counts", new JSONObject().put("scallion", 1)));
            f.time += TownFixture.DAY;
            write(f, "harvest", new JSONObject().put("plot", 0));
            var menus = new JSONObject[]{first,
                    new JSONObject().put("scallion", 2).put("lettuce", 2).put("radish", 1).put("tomato", 1),
                    new JSONObject().put("wheat", 2).put("lettuce", 2).put("radish", 1).put("tomato", 1)};
            for (int i = 0; i < menus.length; i++) {
                write(f, "supper-sow", new JSONObject().put("route", "takeout").put("round", i + 1).put("counts", menus[i]));
                f.time += TownFixture.DAY;
                write(f, "harvest", new JSONObject().put("plot", 0));
            }
            write(f, "supper-open", new JSONObject().put("route", "takeout").put("round", 2));
            assertTrue(get(f, POND).getJSONObject("supper").similar(
                    new JSONObject().put("route", "takeout").put("round", 2).put("counts", menus[1])));
            trial(f);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
        System.out.println("混种、私人种法、渡口开饭、试验田和夜市常客路由与回读验证通过");
    }
}
