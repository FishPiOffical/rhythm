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
import java.util.UUID;

import static org.b3log.symphony.service.ApiV3SecurityTest.sql;
import static org.b3log.symphony.service.FarmChallengeTest.*;
import static org.b3log.symphony.service.FarmPlantingRouteTest.*;
import static org.b3log.symphony.service.TownRouteTest.FARM;
import static org.testng.Assert.*;

/** 通过实际 Dispatcher、认证、幂等中间件和写入路径，验证私题、挂出、收回及跨账号作答。 */
public class FarmChallengeRouteTest {
    public static void main(String[] args) throws Exception {
        TownFixture.initialize();
        try (var f = new TownRouteTest()) {
            String list = FARM + "/challenges";
            f.call(list, null, null, null, Map.of("apiKey", "legacy"), 401);
            f.call(list, "wrong", null, null, Map.of(), 403);
            f.call(list, "owner", null, null, Map.of("p", "0"), 422);
            assertTrue(get(f, list).getJSONArray("items").isEmpty());
            assertTrue(get(f, FARM).getJSONObject("puzzles").isNull("post"));
            write(f, "open", new JSONObject());
            write(f, "puzzle-solve", input(2, 3, 1));
            write(f, "puzzle-next", new JSONObject().put("goal", "cost"));
            write(f, "mix", mix());
            f.time += TownFixture.DAY;
            write(f, "harvest", new JSONObject().put("plot", 0));
            write(f, "puzzle-create", draft());
            var share = new JSONObject().put("revision", f.state().getInt("revision"));
            String path = FARM + "/puzzle-share";
            f.call(path, null, share.toString(), "guest", Map.of(), 401);
            f.call(path, "wrong", share.toString(), "wrong", Map.of(), 403);
            f.call(path, "owner", share.toString(), null, Map.of(), 422);
            f.call(path, "owner", share.toString(), "share", Map.of(), 200);
            f.call(path, "owner", share.toString(), "share", Map.of(), 200);
            f.call(path, "owner", share.toString(), "stale", Map.of(), 409);
            assertTrue(get(f, FARM).getJSONObject("puzzles").getJSONObject("post").getBoolean("shared"));
            write(f, "puzzle-hide", new JSONObject());

            sql(f.db, "INSERT INTO follow(followerId,followingId,followingType) VALUES ('2','1',0),('1','2',0)");
            int revision = 0;
            for (String action : new String[]{"open","mix","harvest","puzzle-create","puzzle-share"}) {
                var input = switch (action) {
                    case "mix" -> mix();
                    case "harvest" -> new JSONObject().put("plot", 0);
                    case "puzzle-create" -> draft();
                    default -> new JSONObject();
                };
                f.farm.command(f.second(), action, UUID.randomUUID().toString(), input.put("revision", revision++));
                f.time += TownFixture.DAY;
            }
            var peer = get(f, list).getJSONArray("items").getJSONObject(0);
            assertTrue(peer.isNull("answer"));
            var submit = new JSONObject().put("ownerId", peer.getString("ownerId")).put("issue", peer.getString("issue"))
                    .put("counts", counts(2, 3, 1));
            write(f, "puzzle-answer", submit);
            assertTrue(get(f, list).getJSONArray("items").getJSONObject(0).getJSONObject("answer").similar(counts(2, 3, 1)));
            f.farm.command(f.second(), "puzzle-hide", "hide", new JSONObject().put("revision", revision));
            assertTrue(get(f, list).getJSONArray("items").isEmpty());
            submit.put("revision", f.state().getInt("revision"));
            f.call(FARM + "/puzzle-answer", "owner", submit.toString(), "revoked", Map.of(), 403);
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
        System.out.println("街坊出题、练习、显式挂出、收回和跨账号交卷验证通过");
    }
}
