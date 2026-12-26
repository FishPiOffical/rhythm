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

import static org.b3log.symphony.service.PondLightsTest.*;
import static org.b3log.symphony.service.TownRouteTest.POND;
import static org.testng.Assert.*;

public class PondLightsRouteTest {
    private static void write(TownRouteTest f, String action, JSONObject input, String key) throws Exception {
        String path = POND + "/" + action;
        String body = input.toString();
        f.call(path, null, body, key, Map.of("apiKey", "legacy"), 401);
        f.call(path, "wrong", body, key, Map.of(), 403);
        f.call(path, "owner", body, null, Map.of(), 422);
        f.call(path, "owner", new JSONObject(body).put("actor", "2").toString(), key, Map.of(), 422);
        f.call(path, "owner", body, key, Map.of(), 200);
        f.call(path, "owner", body, key, Map.of(), 200);
        f.call(path, "owner", new JSONObject(body).put("revision", 77).toString(), key, Map.of(), 409);
        f.call(path, "owner", body, "stale-" + key, Map.of(), 409);
    }

    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            write(f, "light-start", choice("sun", "snake").put("revision", 0), "begin");
            var active = f.call(POND, "owner", null, null, Map.of(), 200).getJSONObject("json").getJSONObject("data");
            var unlit = new JSONObject().put("revision", 1).put("switches", "00000000");
            f.call(POND + "/light-finish", "owner", unlit.toString(), "unlit", Map.of(), 409);
            f.call(POND + "/light-finish", "owner", unlit.put("switches", "10").toString(), "short", Map.of(), 422);
            write(f, "light-finish", solution(active), "done");
            write(f, "light-start", choice("mix", "grid").put("revision", 2), "again");
            write(f, "light-cancel", new JSONObject().put("revision", 3), "leave");
            var done = f.call(POND, "owner", null, null, Map.of(), 200).getJSONObject("json").getJSONObject("data");
            assertEquals(done.getInt("revision"), 4);
            assertEquals(done.getJSONObject("lights").getJSONArray("pages").length(), 1);
            assertTrue(done.getJSONObject("lights").isNull("active"));
            assertEquals(done.getJSONObject("ferry").getInt("thisWeek"), 1);
        }
        System.out.println("渡口点灯授权、命令、原键恢复和灯册验证通过");
    }
}
