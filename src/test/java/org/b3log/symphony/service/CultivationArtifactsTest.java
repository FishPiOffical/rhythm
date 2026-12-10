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
        // 北京时间周四零点，确保实际跨日而非跨周。
        long midnight = Instant.parse("2026-12-09T16:00:00Z").toEpochMilli();
        JSONObject player = new JSONObject();
        JSONObject old = CultivationArtifacts.view(player, midnight - 1);
        assert old.getString("drawPeriod").equals("day");
        assert old.getJSONArray("owned").length() == 0 && old.getInt("weeklyUsed") == 0 && old.getLong("weekResetsAt") == midnight;
        for (int i = 0; i < 5; i++) {
            var loss = CultivationArtifacts.draw(player, i % 2 == 0 ? BOTTLE : MIRROR, midnight - 1, () -> 399);
            assert !loss.getBoolean("won") && loss.getInt("weeklyUsed") == i + 1 && loss.getInt("paidPoints") == 256
                    && loss.getString("drawPeriod").equals("day");
        }
        try {
            CultivationArtifacts.draw(player, MIRROR, midnight - 1, () -> { throw new AssertionError("限额用完仍开奖"); });
            throw new AssertionError("超出日限额");
        } catch (IllegalArgumentException expected) { assert expected.getMessage().contains("今日"); }
        assert CultivationArtifacts.draw(player, MIRROR, midnight, () -> 0).getBoolean("won");
        assert CultivationArtifacts.acquiredAt(player, "mirror") == midnight;
        assert CultivationArtifacts.view(player, midnight).getInt("weeklyUsed") == 1;
        assert CultivationArtifacts.view(player, midnight).getLong("weekResetsAt") == midnight + CultivationRules.DAY;
        assert CultivationArtifacts.view(player, midnight - 1).getInt("weeklyUsed") == 1;
        try {
            CultivationArtifacts.draw(player, MIRROR, midnight, () -> { throw new AssertionError("重复发放"); });
            throw new AssertionError("允许重复抽取已持有神器");
        } catch (IllegalArgumentException expected) { assert expected.getMessage().contains("已永久"); }
        assert CultivationArtifacts.draw(player, BOTTLE, midnight, () -> 0).getBoolean("won");
        assert CultivationArtifacts.view(player, midnight).getInt("bottleCharges") == 3;
        assert CultivationArtifacts.view(player, midnight).getInt("weeklyUsed") == 2;
        assert CultivationArtifacts.view(player, midnight + CultivationRules.DAY).getJSONArray("owned").length() == 2;
        for (int slot = 0; slot < CultivationArtifacts.ODDS; slot++) {
            final int roll = slot;
            assert CultivationArtifacts.draw(new JSONObject(), BOTTLE, midnight, () -> roll).getBoolean("won") == (slot == 0);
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
        mixedPool(midnight);
        migrateDraws(midnight);
        System.out.println("PASS 四目标定向抽取、共用日额、境界和持有校验、北京零点及旧存档迁移");
    }

    private static void migrateDraws(long midnight) {
        JSONObject player = new JSONObject().put("artifacts", new JSONObject()
                .put("wins", new JSONObject().put("mirror", midnight - 1))
                .put("weekStart", midnight - 3 * CultivationRules.DAY).put("weeklyUsed", 5));
        assert CultivationArtifacts.needsDrawMigration(player);
        // 旧周总计五抽，其中今天两抽。今天只能再抽三次。
        CultivationArtifacts.restoreDrawsToday(player, midnight, 2);
        assert !CultivationArtifacts.needsDrawMigration(player);
        assert CultivationArtifacts.view(player, midnight).getInt("weeklyUsed") == 2;
        for (int i = 3; i <= 5; i++) {
            assert CultivationArtifacts.draw(player, BOTTLE, midnight, () -> 1).getInt("weeklyUsed") == i;
        }
        assert CultivationArtifacts.view(player, midnight + CultivationRules.DAY).getInt("weeklyUsed") == 0;
        assert CultivationArtifacts.owns(player, "mirror");
    }

    private static void mixedPool(long now) {
        JSONObject player = new JSONObject().put("realm", 0);
        var catalog = CultivationArtifacts.catalog();
        assert catalog.getJSONArray("items").length() == 2 && catalog.getJSONArray("gearTargets").length() == 2;
        assert catalog.getString("drawPeriod").equals("day") && catalog.getInt("weeklyLimit") == 5;
        var bell = CultivationArtifacts.target(new JSONObject().put("artifact", "mist-bell").put("price", 256));
        var outfit = CultivationArtifacts.target(new JSONObject().put("artifact", "bamboo-traveler").put("price", 256));
        try {
            CultivationArtifacts.draw(player, bell, now, () -> { throw new AssertionError("境界不足仍开奖"); });
            throw new AssertionError("未解锁听澜铃");
        } catch (IllegalArgumentException expected) { assert expected.getMessage().contains("境界"); }
        assert CultivationArtifacts.draw(player, outfit, now, () -> 0).getString("artifact").equals("bamboo-traveler");
        assert CultivationEquipment.owns(player, outfit.id) && !CultivationArtifacts.owns(player, outfit.id);
        assert CultivationArtifacts.view(player, now).getJSONArray("owned").isEmpty();
        try {
            CultivationArtifacts.draw(player, outfit, now, () -> { throw new AssertionError("重复抽中整套时装"); });
            throw new AssertionError("已拥有的整套时装仍可扣费");
        } catch (IllegalArgumentException expected) { assert expected.getMessage().contains("已永久"); }
        player.put("realm", 2);
        for (var target : new CultivationArtifacts.Artifact[]{BOTTLE, MIRROR, bell})
            assert !CultivationArtifacts.draw(player, target, now, () -> 1).getBoolean("won");
        assert !CultivationEquipment.owns(player, bell.id);
        var win = CultivationArtifacts.draw(player, bell, now, () -> 0);
        assert win.getBoolean("won") && win.getInt("weeklyUsed") == 5 && CultivationEquipment.owns(player, bell.id);
        assert CultivationArtifacts.view(player, now).getJSONArray("owned").isEmpty();
        try {
            CultivationArtifacts.draw(player, BOTTLE, now, () -> { throw new AssertionError("跨目标超过五抽"); });
            throw new AssertionError("装备和神器没有共享日限");
        } catch (IllegalArgumentException expected) { assert expected.getMessage().contains("五次"); }
        assert CultivationArtifacts.view(player, now + CultivationRules.DAY).getInt("weeklyUsed") == 0;
        assert CultivationEquipment.owns(player, bell.id);
    }
}
