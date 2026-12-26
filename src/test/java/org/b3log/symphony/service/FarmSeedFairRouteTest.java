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

import static org.b3log.symphony.service.FarmPlantingRouteTest.*;
import static org.b3log.symphony.service.FarmSeedFairTest.*;
import static org.b3log.symphony.service.TownRouteTest.FARM;
import static org.testng.Assert.*;

public class FarmSeedFairRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            var initial = get(f, FARM).getJSONObject("seedFair");
            assertTrue(initial.isNull("active"));
            write(f, "open", new JSONObject());
            String path = FARM + "/seed-join";
            var join = village(1).put("revision", 1);
            f.call(path, null, join.toString(), "anon", Map.of("apiKey", "legacy"), 401);
            f.call(path, "wrong", join.toString(), "scope", Map.of(), 403);
            f.call(path, "owner", join.toString(), null, Map.of(), 422);
            f.call(path, "owner", village(1).put("revision", 1).put("ownerId", "1").toString(), "extra", Map.of(), 422);
            f.call(path, "owner", join.toString(), "join", Map.of(), 200);
            f.call(path, "owner", join.toString(), "join", Map.of(), 200);
            f.call(path, "owner", village(2).put("revision", 1).toString(), "join", Map.of(), 409);
            f.call(path, "owner", join.toString(), "other", Map.of(), 409);
            assertEquals(get(f, FARM).getInt("revision"), 2);
            write(f, "seed-rotate", gold());
            var stage = get(f, FARM).getJSONObject("seedFair").getJSONObject("active");
            assertEquals(stage.getInt("budget"), 5);
            String finish = keep(1, 5).put("revision", 3).toString();
            f.call(FARM + "/seed-finish", "owner", finish, "win", Map.of(), 200);
            write(f, "seed-join", village(2));
            f.call(FARM + "/seed-finish", "owner", finish, "win", Map.of(), 200);
            assertTrue(get(f, FARM).getJSONObject("seedFair").getJSONObject("active").isNull("rotated"));
            write(f, "seed-leave", new JSONObject());
            var after = get(f, FARM).getJSONObject("seedFair");
            assertTrue(after.isNull("active"));
            assertEquals(after.getJSONArray("pages").length(), 1);
            assertEquals(after.getInt("number"), 2);
            var summary = get(f, TownRouteTest.TOWN).getJSONObject("farm");
            assertEquals(summary.getInt("seedSeals"), 1);
            assertFalse(summary.has("seedFair"));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
        System.out.println("邻里种子会的权限、选种、轮作、留种、原键重试和退出已通过");
    }
}
