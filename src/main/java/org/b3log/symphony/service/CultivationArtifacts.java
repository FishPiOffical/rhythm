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
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.function.IntSupplier;

final class CultivationArtifacts {
    static final int PRICE = 256, ODDS = 400, WEEKLY_LIMIT = 5;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final SecureRandom RNG = new SecureRandom();

    private CultivationArtifacts() {}

    enum Artifact {
        bottle("凝霞丹瓶", "以瓶中灵气将同境阶上品、极品丹药点化为神品。"),
        mirror("山海留影镜", "预定指定地图的下一次有奖奇遇，重游时可珍藏新的同行留影。");

        final String title, description;
        Artifact(String title, String description) { this.title = title; this.description = description; }
    }

    static JSONObject catalog() {
        var items = new JSONArray();
        for (var artifact : Artifact.values()) {
            items.put(new JSONObject().put("id", artifact.name()).put("name", artifact.title).put("description", artifact.description));
        }
        return new JSONObject().put("items", items).put("drawPrice", PRICE).put("oddsDenominator", ODDS)
                .put("weeklyLimit", WEEKLY_LIMIT).put("bottleMaxCharges", CultivationBottle.MAX_CHARGES)
                .put("bottleChargeHours", CultivationBottle.CHARGE_HOURS).put("bottleFeeUnits", CultivationBottle.FEE_UNITS);
    }

    private static JSONObject box(JSONObject player) {
        if (!player.has("artifacts")) player.put("artifacts", new JSONObject().put("wins", new JSONObject()));
        return player.getJSONObject("artifacts");
    }

    static long acquiredAt(JSONObject player, String artifact) {
        if (!player.has("artifacts")) return 0;
        return player.getJSONObject("artifacts").getJSONObject("wins").optLong(artifact, 0);
    }

    static boolean owns(JSONObject player, String artifact) { return acquiredAt(player, artifact) > 0; }

    private static long weekStart(long now) {
        return Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(ZONE).toInstant().toEpochMilli();
    }

    // 周起点在存档里单调递增，同周的两件神器共用一个计数。
    private static void settleWeek(JSONObject box, long now) {
        long start = weekStart(now);
        if (!box.has("weekStart") || box.getLong("weekStart") < start) box.put("weekStart", start).put("weeklyUsed", 0);
    }

    static JSONObject view(JSONObject player, long now) {
        JSONObject box = box(player);
        settleWeek(box, now);
        var owned = new JSONArray();
        for (Artifact artifact : Artifact.values()) if (owns(player, artifact.name())) owned.put(artifact.name());
        JSONObject bottle = CultivationBottle.view(player, now), mirror = CultivationMirror.view(player, now);
        return new JSONObject().put("owned", owned).put("weeklyUsed", box.getInt("weeklyUsed"))
                .put("weekResetsAt", box.getLong("weekStart") + 7 * CultivationRules.DAY)
                .put("bottleCharges", bottle.getInt("charges")).put("nextBottleChargeAt", bottle.getLong("nextChargeAt"))
                .put("mirrorAvailable", mirror.getBoolean("available")).put("mirrorPending", mirror.get("pending"));
    }

    static Artifact target(JSONObject input) {
        CultivationEquipment.inputs(input, "artifact", "price");
        String id = ApiV3WriteInputs.string(input, "artifact", 16, false);
        if (!List.of("bottle", "mirror").contains(id)) throw ApiV3WriteInputs.invalid();
        int confirmed = ApiV3WriteInputs.integer(input, "price", -1, 1, Integer.MAX_VALUE);
        if (confirmed != PRICE) throw new ApiV3Exception(409, "quote_changed", "请按当前单抽价格重新确认");
        return Artifact.valueOf(id);
    }

    static void requireDrawable(JSONObject player, Artifact target, long now) {
        if (owns(player, target.name())) throw new IllegalArgumentException("已永久持有" + target.title);
        JSONObject box = box(player);
        settleWeek(box, now);
        if (box.getInt("weeklyUsed") >= WEEKLY_LIMIT) throw new IllegalArgumentException("本周两件神器的五次抽取机会已用完");
    }

    static JSONObject draw(JSONObject player, Artifact target, long now) {
        return draw(player, target, now, () -> RNG.nextInt(ODDS));
    }

    static JSONObject draw(JSONObject player, Artifact target, long now, IntSupplier roll) {
        requireDrawable(player, target, now);
        boolean won = roll.getAsInt() == 0;
        JSONObject box = box(player);
        int used = box.getInt("weeklyUsed") + 1;
        box.put("weeklyUsed", used);
        if (won) {
            box.getJSONObject("wins").put(target.name(), now);
            if (target == Artifact.bottle) CultivationBottle.awaken(player, now);
        }
        String outcome = won ? "，获得" + target.title : "，本次未抽中" + target.title;
        return new JSONObject().put("artifact", target.name()).put("won", won).put("weeklyUsed", used)
                .put("paidPoints", PRICE).put("message", "花费 " + PRICE + " 社区积分" + outcome);
    }
}
