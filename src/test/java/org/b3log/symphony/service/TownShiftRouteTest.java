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
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.b3log.symphony.service.TownShiftTest.*;
import static org.testng.Assert.*;

/** 临时库走小镇原始 HTTP 路由，核对两种开局、接力和原键重放。 */
public class TownShiftRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            assertTrue(get(f, TOWN).getJSONObject("shift").isNull("active"));
            String startRoute = TOWN + "/shift-start";
            String first = start(f, "listen", "post", "").toString();
            f.call(startRoute, null, first, "guest", Map.of("apiKey", "legacy"), 401);
            f.call(startRoute, "wrong", first, "wrong", Map.of(), 403);
            f.call(startRoute, "owner", first, null, Map.of(), 422);
            f.call(startRoute, "owner", start(f, "cook", "kelp-pot", "777").toString(), "other", Map.of(), 409);
            f.call(startRoute, "owner", first, "start", Map.of(), 200);
            f.call(startRoute, "owner", first, "start", Map.of(), 200);
            f.call(startRoute, "owner", first, "stale", Map.of(), 409);
            String pass = TOWN + "/shift-pass", serve = TOWN + "/shift-serve";
            String answer = answer(f).toString();
            f.call(serve, "owner", answer, "early", Map.of(), 409);
            f.call(pass, "owner", answer(f).put("slots", "222").toString(), "bad", Map.of(), 422);
            f.call(pass, "owner", answer, "pass", Map.of(), 200);
            f.call(pass, "owner", answer, "pass", Map.of(), 200);
            String done = answer(f).toString();
            f.call(serve, "owner", done, "serve", Map.of(), 200);
            f.call(serve, "owner", done, "serve", Map.of(), 200);
            var stall = f.partnerOrder();
            f.finishStall(stall);
            String order = shift(f).getJSONArray("offers").getJSONObject(0).getString("ticket");
            f.call(startRoute, "owner", start(f, "cook", "clear-cup", order).toString(), "duo", Map.of(), 200);
            f.call(TOWN + "/shift-cancel", "owner", f.input(false).toString(), "stop", Map.of(), 200);
            var book = get(f, TOWN).getJSONObject("shift");
            assertTrue(book.isNull("active"));
            assertEquals(book.getJSONArray("pages").length(), 1);
            assertTrue(book.getJSONArray("seals").isEmpty());
        }
        System.out.println("换班掌勺的授权、版本、接手、出餐、换位、原键重放与收摊通过");
    }
}
