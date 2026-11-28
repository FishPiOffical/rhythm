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

import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONObject;

import java.time.Instant;

public class CultivationArtifactsTest {
    private static final CultivationArtifacts.Artifact BOTTLE = CultivationArtifacts.Artifact.bottle;
    private static final CultivationArtifacts.Artifact MIRROR = CultivationArtifacts.Artifact.mirror;

    public static void main(String[] args) {
        long monday = Instant.parse("2026-11-29T16:00:00Z").toEpochMilli();
        JSONObject player = new JSONObject();
        JSONObject old = CultivationArtifacts.view(player, monday - 1);
        assert old.getJSONArray("owned").length() == 0 && old.getInt("weeklyUsed") == 0 && old.getLong("weekResetsAt") == monday;
        for (int i = 0; i < 5; i++) {
            var loss = CultivationArtifacts.draw(player, i % 2 == 0 ? BOTTLE : MIRROR, monday - 1, () -> 399);
            assert !loss.getBoolean("won") && loss.getInt("weeklyUsed") == i + 1 && loss.getInt("paidPoints") == 256;
        }
        try {
            CultivationArtifacts.draw(player, MIRROR, monday - 1, () -> { throw new AssertionError("限额用完仍开奖"); });
            throw new AssertionError("超出周限额");
        } catch (IllegalArgumentException expected) { assert expected.getMessage().contains("五次"); }
        assert CultivationArtifacts.draw(player, MIRROR, monday, () -> 0).getBoolean("won");
        assert CultivationArtifacts.acquiredAt(player, "mirror") == monday;
        assert CultivationArtifacts.view(player, monday).getInt("weeklyUsed") == 1;
        assert CultivationArtifacts.view(player, monday - 1).getInt("weeklyUsed") == 1;
        try {
            CultivationArtifacts.draw(player, MIRROR, monday, () -> { throw new AssertionError("重复发放"); });
            throw new AssertionError("允许重复抽取已持有神器");
        } catch (IllegalArgumentException expected) { assert expected.getMessage().contains("已永久"); }
        assert CultivationArtifacts.draw(player, BOTTLE, monday, () -> 0).getBoolean("won");
        assert CultivationArtifacts.view(player, monday).getInt("bottleCharges") == 3;
        assert CultivationArtifacts.view(player, monday).getInt("weeklyUsed") == 2;
        assert CultivationArtifacts.view(player, monday + 7 * CultivationRules.DAY).getJSONArray("owned").length() == 2;
        for (int slot = 0; slot < CultivationArtifacts.ODDS; slot++) {
            final int roll = slot;
            assert CultivationArtifacts.draw(new JSONObject(), BOTTLE, monday, () -> roll).getBoolean("won") == (slot == 0);
        }
        var input = new JSONObject().put("artifact", "bottle").put("price", 256);
        assert CultivationArtifacts.target(input) == BOTTLE;
        try {
            CultivationArtifacts.target(input.put("price", 250));
            throw new AssertionError("过期价格");
        } catch (ApiV3Exception e) { assert e.code.equals("quote_changed"); }
        try {
            CultivationArtifacts.target(input.put("price", 256).put("won", true));
            throw new AssertionError("客户端指定中奖");
        } catch (ApiV3Exception e) { assert e.status == 422; }
        System.out.println("PASS 神器独立抽取、两件共用周额度、跨周保留、重复持有与报价保护");
    }
}
