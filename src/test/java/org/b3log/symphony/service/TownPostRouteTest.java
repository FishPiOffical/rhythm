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
import static org.b3log.symphony.service.TownPostTest.*;
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.testng.Assert.*;

/** 复用小镇真实路由，检查私有读取、明确命令和原键重试。 */
public class TownPostRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            assertTrue(get(f, TOWN).getJSONObject("post").isNull("active"));
            String route = TOWN + "/post-start";
            String first = start(f, "lantern", "").toString();
            f.call(route, null, first, "guest", Map.of("apiKey", "legacy"), 401);
            f.call(route, "wrong", first, "wrong", Map.of(), 403);
            f.call(route, "owner", first, null, Map.of(), 422);
            f.call(route, "owner", start(f, "lantern", "creek").toString(), "none", Map.of(), 409);
            f.call(route, "owner", first, "start", Map.of(), 200);
            f.call(route, "owner", first, "start", Map.of(), 200);
            f.call(route, "owner", first, "stale", Map.of(), 409);
            f.call(TOWN + "/post-give", "owner", give(f, "maker").toString(), "early", Map.of(), 409);
            String stamp = TOWN + "/post-stamp";
            f.call(stamp, "owner", stamp(f, 0).put("tiles", "x").toString(), "bad", Map.of(), 422);
            String west = stamp(f, 0).toString();
            f.call(stamp, "owner", west, "west", Map.of(), 200);
            f.call(stamp, "owner", west, "west", Map.of(), 200);
            f.call(stamp, "owner", stamp(f, 1).toString(), "east", Map.of(), 200);
            String give = TOWN + "/post-give";
            f.call(give, "owner", give(f, "kite").put("to", "2").toString(), "real", Map.of(), 422);
            f.call(give, "owner", give(f, "kite").toString(), "ask", Map.of(), 200);
            String answer = give(f, "maker").toString();
            f.call(give, "owner", answer, "give", Map.of(), 200);
            f.call(give, "owner", answer, "give", Map.of(), 200);
            f.car();
            f.call(route, "owner", start(f, "song", "creek").toString(), "car", Map.of(), 200);
            f.call(TOWN + "/post-cancel", "owner", f.input(false).toString(), "cancel", Map.of(), 200);
            var book = get(f, TOWN).getJSONObject("post");
            assertTrue(book.isNull("active"));
            assertEquals(book.getJSONArray("letters").length(), 1);
        }
        System.out.println("两岸通邮的授权、版本、拼路、投信、重放与退回通过");
    }
}
