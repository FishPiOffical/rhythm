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

import static org.b3log.symphony.service.FarmPlantingRouteTest.get;
import static org.b3log.symphony.service.TownRouteTest.TOWN;
import static org.b3log.symphony.service.TownWindowTest.*;
import static org.testng.Assert.*;

public class TownWindowRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            assertTrue(get(f, TOWN).getJSONObject("window").isNull("active"));
            String path = TOWN + "/window-show";
            String empty = exhibit(f, "stamp-home").toString();
            f.call(path, null, empty, "no", Map.of("apiKey", "legacy"), 401);
            f.call(path, "wrong", empty, "wrong", Map.of(), 403);
            f.call(path, "owner", empty, null, Map.of(), 422);
            f.call(path, "owner", empty, "none", Map.of(), 409);
            f.call(TOWN + "/stamp", "owner", f.input(false).put("stop", "home").toString(), "stamp", Map.of(), 200);
            var show = exhibit(f, "stamp-home");
            f.call(path, "owner", show.toString(), "place", Map.of(), 200);
            f.call(path, "owner", show.toString(), "place", Map.of(), 200);
            f.call(path, "owner", show.put("ribbon", "wave").toString(), "place", Map.of(), 409);
            String step = TOWN + "/window-step";
            f.call(step, "owner", guess(f, "wheel", "farm").toString(), "one", Map.of(), 200);
            f.call(step, "owner", guess(f, "leaves", "valley").toString(), "two", Map.of(), 200);
            f.call(step, "owner", guess(f, "hooves", "delivery").toString(), "three", Map.of(), 200);
            var note = f.input(false).put("note", "invite");
            String mail = TOWN + "/window-mail";
            f.call(mail, "owner", new JSONObject(note.toString()).put("to", "2").toString(), "extra", Map.of(), 422);
            f.call(mail, "owner", note.toString(), "mail", Map.of(), 200);
            f.call(mail, "owner", note.toString(), "mail", Map.of(), 200);
            assertEquals(get(f, TOWN).getJSONObject("window").getJSONArray("letters").length(), 1);
        }
        System.out.println("窗前小展、听风辨路和雪夜寄画的认证、版本与原键重放通过");
    }
}
