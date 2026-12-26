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
import static org.b3log.symphony.service.TownExhibitTest.*;
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.testng.Assert.*;

/** 在临时账号库走原有本人小镇路由，题卡不增加匿名读取或发布接口。 */
public class TownExhibitRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            String begin = TOWN + "/exhibit-start", replay = TOWN + "/exhibit-revisit";
            String finish = TOWN + "/exhibit-bind", cancel = TOWN + "/exhibit-cancel";
            assertTrue(get(f, TOWN).getJSONObject("exhibit").getJSONArray("choices").isEmpty());
            String missing = start(f, "stamp-home").toString();
            f.call(begin, null, missing, "guest", Map.of("apiKey", "legacy"), 401);
            f.call(begin, "wrong", missing, "scope", Map.of(), 403);
            f.call(begin, "owner", missing, null, Map.of(), 422);
            f.call(begin, "owner", missing, "missing", Map.of(), 409);
            f.call(TOWN + "/stamp", "owner", f.input(false).put("stop", "home").toString(), "stamp", Map.of(), 200);
            String pick = start(f, "stamp-home").toString();
            f.call(begin, "owner", pick, "start", Map.of(), 200);
            f.call(begin, "owner", pick, "start", Map.of(), 200);
            f.call(begin, "owner", pick, "stale", Map.of(), 409);
            f.call(finish, "owner", bind(f).toString(), "early", Map.of(), 409);
            f.call(replay, "owner", steps(f, "arrive", "walk", "stamp").toString(), "order", Map.of(), 422);
            String order = steps(f, "walk", "arrive", "stamp").toString();
            f.call(replay, "owner", order, "steps", Map.of(), 200);
            f.call(replay, "owner", order, "steps", Map.of(), 200);
            var draft = get(f, TOWN).getJSONObject("exhibit").getJSONObject("active");
            assertTrue(draft.getBoolean("revisited"));
            f.call(finish, "owner", bind(f).put("publish", true).toString(), "publish", Map.of(), 422);
            String body = bind(f).toString();
            f.call(finish, "owner", body.replace("mail", "bowl"), "duplicate", Map.of(), 422);
            f.call(finish, "owner", body, "bind", Map.of(), 200);
            f.call(finish, "owner", body, "bind", Map.of(), 200);
            var home = get(f, TOWN);
            assertEquals(home.getInt("revision"), 4);
            var book = home.getJSONObject("exhibit");
            assertTrue(book.isNull("active"));
            assertEquals(book.getJSONObject("edition").getInt("edition"), 1);
            f.call(begin, "owner", start(f, "stamp-home").toString(), "again", Map.of(), 200);
            String stop = f.input(false).toString();
            f.call(cancel, "owner", stop, "cancel", Map.of(), 200);
            f.call(cancel, "owner", stop, "cancel", Map.of(), 200);
            assertTrue(get(f, TOWN).getJSONObject("exhibit").similar(book));
        }
        System.out.println("三年小展的本人授权、选件、重访、留题、取消、旧版保留和原键重放通过");
    }
}
