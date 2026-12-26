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

import static org.b3log.symphony.service.PondTrailTest.*;
import static org.b3log.symphony.service.TownRouteTest.POND;
import static org.testng.Assert.*;

/** 走实际池塘路由、第一方授权、请求校验和幂等回执。 */
public class PondTrailRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            String path = POND + "/trail-start";
            String step = POND + "/trail-step";
            var input = start("basket", "track", "1000").put("revision", 0);
            f.call(path, null, input.toString(), "guest", Map.of("apiKey", "legacy"), 401);
            f.call(path, "wrong", input.toString(), "wrong", Map.of(), 403);
            f.call(path, "owner", input.toString(), null, Map.of(), 422);
            f.call(path, "owner", input.toString(), "none", Map.of(), 409);
            learn(f);
            f.call(path, "owner", start("basket", "track", "1001").put("revision", 0).toString(), "other", Map.of(), 409);
            f.call(path, "owner", start("basket", "fake", "").put("revision", 0).toString(), "bad", Map.of(), 422);
            f.call(path, "owner", new JSONObject(input.toString()).put("exploration", true).toString(), "extra", Map.of(), 422);
            f.call(path, "owner", input.toString(), "begin", Map.of(), 200);
            f.call(path, "owner", input.toString(), "begin", Map.of(), 200);
            f.call(path, "owner", input.put("route", "ask").toString(), "begin", Map.of(), 409);
            f.call(step, "owner", stop("elsewhere").put("revision", 1).toString(), "spot", Map.of(), 422);
            f.call(step, "owner", stop("willow").put("revision", 1).toString(), "first", Map.of(), 200);
            f.call(POND + "/trail-walk", "owner", "{\"revision\":1}", "stale", Map.of(), 409);
            f.call(POND + "/trail-walk", "owner", "{\"revision\":2}", "walk", Map.of(), 200);
            f.call(step, "owner", stop("mill").put("revision", 3).toString(), "next", Map.of(), 200);
            f.call(step, "owner", stop("pier").put("revision", 4).toString(), "done", Map.of(), 200);
            var state = f.call(POND, "owner", null, null, Map.of(), 200).getJSONObject("json").getJSONObject("data");
            assertEquals(state.getJSONObject("trail").getJSONArray("pages").length(), 1);
            f.call(path, "owner", start("letter", "ask", "").put("revision", 5).toString(), "letter", Map.of(), 200);
            f.call(POND + "/trail-leave", "owner", "{\"revision\":6}", "leave", Map.of(), 200);
            assertTrue(f.pondState().getJSONObject("trail").isNull("active"));
        }
        System.out.println("荷塘小路授权、原键恢复、同行切换和手记验证通过");
    }
}
