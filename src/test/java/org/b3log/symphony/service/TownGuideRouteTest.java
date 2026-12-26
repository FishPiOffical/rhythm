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


import java.util.Map;

import static org.b3log.symphony.service.FarmPlantingRouteTest.get;
import static org.b3log.symphony.service.TownGuideTest.*;
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.testng.Assert.*;

/** 验证原小镇 HTTP 路由下的四个导游动作、权限和断线恢复。 */
public class TownGuideRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            assertTrue(get(f, TOWN).getJSONObject("guide").isNull("active"));
            String begin = TOWN + "/guide-start", ring = TOWN + "/guide-ring", find = TOWN + "/guide-find";
            String sample = start(f, "foot", true).toString();
            f.call(begin, null, sample, "guest", Map.of("apiKey", "legacy"), 401);
            f.call(begin, "wrong", sample, "wrong", Map.of(), 403);
            f.call(begin, "owner", sample, null, Map.of(), 422);
            f.call(begin, "owner", start(f, "foot", false).toString(), "other", Map.of(), 409);
            f.call(begin, "owner", sample, "start", Map.of(), 200);
            f.call(begin, "owner", sample, "start", Map.of(), 200);
            f.call(begin, "owner", sample, "stale", Map.of(), 409);
            var trip = get(f, TOWN).getJSONObject("guide").getJSONObject("active");
            assertTrue(trip.getBoolean("borrowed"));
            assertFalse(trip.has("cuts") || trip.has("signals"));
            f.call(find, "owner", f.input(false).put("stop", "farm").toString(), "early", Map.of(), 409);
            f.call(ring, "owner", next(f, 0).put("stop", "valley").toString(), "late", Map.of(), 422);
            for (int i = 0; i < 3; i++) {
                String answer = next(f, i).toString();
                f.call(ring, "owner", answer, "ring" + i, Map.of(), 200);
                f.call(ring, "owner", answer, "ring" + i, Map.of(), 200);
            }
            String last = next(f, 3).toString();
            f.call(find, "owner", last, "find", Map.of(), 200);
            f.call(find, "owner", last, "find", Map.of(), 200);
            f.journey(true);
            f.call(begin, "owner", start(f, "foot", true).toString(), "borrow", Map.of(), 409);
            f.call(begin, "owner", start(f, "foot", false).toString(), "owned", Map.of(), 200);
            f.call(TOWN + "/guide-cancel", "owner", f.input(false).toString(), "stop", Map.of(), 200);
            var home = get(f, TOWN);
            var book = home.getJSONObject("guide");
            assertTrue(book.isNull("active"));
            assertEquals(book.getJSONArray("pages").length(), 1);
            assertEquals(book.getJSONArray("done").length(), 1);
            assertTrue(home.getJSONArray("stamps").isEmpty());
        }
        System.out.println("小镇导游的本人授权、版本、样本与自有画页、风铃、寻访、取消及原键重放通过");
    }
}
