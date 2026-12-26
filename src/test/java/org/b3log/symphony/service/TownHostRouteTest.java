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
import static org.b3log.symphony.service.TownHostTest.*;
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.testng.Assert.*;

/** 通过实际小镇路由验证授权、版本和断线重试，收到回执后重读本人状态。 */
public class TownHostRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            assertTrue(get(f, TOWN).getJSONObject("host").isNull("active"));
            String begin = TOWN + "/host-start", plan = TOWN + "/host-menu", serve = TOWN + "/host-serve";
            String finish = TOWN + "/host-return", cancel = TOWN + "/host-cancel";
            String first = start(f, "street").toString();
            f.call(begin, null, first, "guest", Map.of("apiKey", "legacy"), 401);
            f.call(begin, "wrong", first, "denied", Map.of(), 403);
            f.call(begin, "owner", first, null, Map.of(), 422);
            f.call(begin, "owner", start(f, "boat").toString(), "unmet", Map.of(), 409);
            f.call(begin, "owner", first, "start", Map.of(), 200);
            f.call(begin, "owner", first, "start", Map.of(), 200);
            f.call(begin, "owner", first, "stale", Map.of(), 409);
            f.call(serve, "owner", order(f).toString(), "early", Map.of(), 409);
            String choices = menu(f).toString();
            f.call(plan, "owner", choices.replace("pepper-skewer", "bread"), "snacks", Map.of(), 422);
            f.call(plan, "owner", choices, "menu", Map.of(), 200);
            f.call(plan, "owner", choices, "menu", Map.of(), 200);
            String queue = order(f).toString();
            f.call(serve, "owner", queue.replace("post", "boat"), "twice", Map.of(), 422);
            f.call(serve, "owner", queue, "serve", Map.of(), 200);
            f.call(serve, "owner", queue, "serve", Map.of(), 200);
            String visit = visit(f).toString();
            f.call(finish, "owner", visit.replace("herb", "boat"), "wrongGuest", Map.of(), 422);
            f.call(finish, "owner", visit, "visit", Map.of(), 200);
            f.call(finish, "owner", visit, "visit", Map.of(), 200);
            var home = get(f, TOWN);
            assertEquals(home.getInt("revision"), 4);
            var book = home.getJSONObject("host");
            assertTrue(book.isNull("active") && book.getJSONArray("known").isEmpty());
            assertEquals(book.getJSONArray("pages").length(), 1);
            f.call(begin, "owner", start(f, "street").toString(), "again", Map.of(), 200);
            String stop = f.input(false).toString();
            f.call(cancel, "owner", stop, "cancel", Map.of(), 200);
            f.call(cancel, "owner", stop, "cancel", Map.of(), 200);
            assertTrue(get(f, TOWN).getJSONObject("host").similar(book));
        }
        System.out.println("一日东家的本人授权、老客、菜单、出餐顺序、回访、取消和原键重放通过");
    }
}
