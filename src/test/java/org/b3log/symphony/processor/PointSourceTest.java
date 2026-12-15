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
package org.b3log.symphony.processor;

import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

public class PointSourceTest {
    @Test public void onlyNewGameOrdersRequireFourStrings() {
        Assert.assertNull(UserProcessor.parsePointSource(new JSONObject()));
        final JSONObject source = new JSONObject().put("sourceAppId", "game-1").put("sourceAppName", "游戏")
                .put("sourceScene", "payment").put("requestId", 123);
        Assert.assertEquals(UserProcessor.parsePointSource(source).requestId(), "123");
        for (final String scene : new String[]{"game_reward", "game_payment", "game_refund"}) {
            source.put("sourceScene", scene).put("requestId", "round.123");
            Assert.assertEquals(UserProcessor.parsePointSource(source).scene(), scene);
            for (final String key : source.keySet()) {
                final JSONObject partial = new JSONObject(source.toString());
                partial.remove(key);
                Assert.expectThrows(IllegalArgumentException.class, () -> UserProcessor.parsePointSource(partial));
                partial.put(key, 123);
                Assert.expectThrows(IllegalArgumentException.class, () -> UserProcessor.parsePointSource(partial));
            }
        }
        source.put("sourceScene", "admin.salary");
        Assert.expectThrows(IllegalArgumentException.class, () -> UserProcessor.parsePointSource(source));
    }
}
