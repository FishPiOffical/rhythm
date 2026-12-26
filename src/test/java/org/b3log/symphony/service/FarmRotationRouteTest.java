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
import static org.b3log.symphony.service.FarmPlantingRouteTest.get;
import static org.b3log.symphony.service.FarmPlantingRouteTest.write;
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.testng.Assert.*;

/** 在独立进程用实际读写路由核对从水稻菜切到轮作菜及切回。 */
public class FarmRotationRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            String path = TOWN + "/trial-serve";
            write(f, "open", new JSONObject());
            write(f, "trial-mark", new JSONObject().put("plot", 6));
            for (String crop : new String[]{"rice", "tomato"}) {
                write(f, "sow", new JSONObject().put("plot", 6).put("crop", crop));
                f.time += TownFixture.DAY;
                write(f, "harvest", new JSONObject().put("plot", 6));
            }
            f.call(path, "owner", f.input(true).put("crop", "tomato").toString(), "first", Map.of(), 200);

            write(f, "sow", new JSONObject().put("plot", 6).put("crop", "wheat"));
            f.time += TownFixture.DAY;
            write(f, "harvest", new JSONObject().put("plot", 0));
            var input = f.input(true).put("rotationId", "tomato-wheat");
            String second = input.toString();
            f.call(path, null, second, "rotate", Map.of("apiKey", "legacy"), 401);
            f.call(path, "wrong", second, "rotate", Map.of(), 403);
            f.call(path, "owner", second, null, Map.of(), 422);
            f.call(path, "owner", new JSONObject(second).put("crop", "tomato").toString(), "both", Map.of(), 422);
            f.call(path, "owner", second, "rotate", Map.of(), 200);
            f.call(path, "owner", second, "rotate", Map.of(), 200);
            f.call(path, "owner", second, "outdated", Map.of(), 409);
            var full = get(f, FARM);
            var active = get(f, TOWN);
            var trial = active.getJSONObject("farm").getJSONObject("trial");
            assertEquals(active.getInt("revision"), input.getInt("revision") + 1);
            assertEquals(full.getInt("revision"), input.getInt("farmRevision") + 1);
            assertEquals(trial.getString("featured"), "tomato");
            assertEquals(trial.getJSONObject("rotation").getString("featured"), "tomato-wheat");
            assertTrue(trial.getJSONObject("rotation").similar(full.getJSONObject("trial").getJSONObject("rotation")));
            f.call(path, "owner", f.input(true).put("crop", "tomato").toString(), "back", Map.of(), 200);
            assertTrue(get(f, FARM).getJSONObject("trial").getJSONObject("rotation").isNull("featured"));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
        System.out.println("轮作菜谱、常客权限、主打菜切换与重放验证通过");
    }
}
