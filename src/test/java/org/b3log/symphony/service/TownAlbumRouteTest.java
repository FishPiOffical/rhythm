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

import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.testng.Assert.*;

/** 用独立进程和真实写入限额跑装订路由，不与农场、夜市和池塘的一整套请求共享额度。 */
public class TownAlbumRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            f.send("stamp", f.input(false).put("stop", "farm"));
            f.send("harvest-open", f.input(false).put("car", ""));
            f.send("harvest-serve", f.input(false).put("guest", "boat").put("dish", "soup").put("crop", ""));
            var page = f.call(TOWN, "owner", null, null, Map.of(), 200).getJSONObject("json").getJSONObject("data");
            assertTrue(page.has("album") && page.isNull("album"));
            var bind = TOWN + "/album-bind";
            var draft = new JSONObject().put("revision", page.getInt("revision")).put("snow", "rabbit").put("seat", "pond")
                    .put("note", "home").put("route", "").put("lamp", "").put("lampAt", 0)
                    .put("recipe", "soup").put("seal", "farm").toString();
            f.call(bind, null, draft, "album", Map.of("apiKey", "legacy"), 401);
            f.call(bind, "wrong", draft, "album", Map.of(), 403);
            f.call(bind, "owner", draft, null, Map.of(), 422);
            f.call(bind, "owner", draft, "album", Map.of(), 200);
            f.call(bind, "owner", draft, "album", Map.of(), 200);
            f.call(bind, "owner", draft, "again", Map.of(), 409);
            var bound = f.call(TOWN, "owner", null, null, Map.of(), 200)
                    .getJSONObject("json").getJSONObject("data").getJSONObject("album");
            assertEquals(bound.getInt("edition"), 1);
            assertEquals(bound.getJSONObject("stamp").getString("stop"), "farm");
            assertEquals(bound.getJSONObject("autumn").getString("recipe"), "soup");
            assertEquals(f.home().getInt("revision"), 4);
        }
        System.out.println("冬日画册授权、装订、重放和读回验证通过");
    }
}
