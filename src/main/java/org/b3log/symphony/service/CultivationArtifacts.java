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
import java.time.Instant;
import java.time.ZoneId;
import java.util.function.IntSupplier;

final class CultivationArtifacts {
    static final int PRICE = 256, ODDS = 400, DAILY_LIMIT = 5;
    static final String DRAW_SCENE = "cultivation.artifact-draw";
    private static final String DRAW_PERIOD = "day";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final SecureRandom RNG = new SecureRandom();

    private CultivationArtifacts() {}

    enum Artifact {
        bottle("凝霞丹瓶", "以瓶中灵气将同境阶上品、极品丹药点化为神品。"),
        mirror("山海留影镜", "预定指定地图的下一次有奖奇遇，重游时可珍藏新的同行留影。"),
        bell(CultivationEquipment.Item.BELL),
        traveler(CultivationEquipment.Item.TRAVELER);

        final String id, title, description;
        final CultivationEquipment.Item gear;

        Artifact(String title, String description) {
            this.id = name();
            this.title = title;
            this.description = description;
            this.gear = null;
        }

        Artifact(CultivationEquipment.Item gear) {
            this.id = gear.id;
            this.title = gear.name;
            this.description = gear.description;
            this.gear = gear;
        }
    }

    static JSONObject catalog() {
        var items = new JSONArray();
        var gearTargets = new JSONArray();
        for (var target : Artifact.values()) {
            var row = new JSONObject().put("id", target.id).put("name", target.title).put("description", target.description);
            if (target.gear == null) items.put(row);
            else gearTargets.put(row.put("kind", target.gear.slot).put("minRealm", target.gear.minRealm));
        }
        return new JSONObject().put("items", items).put("gearTargets", gearTargets).put("drawPrice", PRICE).put("oddsDenominator", ODDS)
                .put("drawPeriod", DRAW_PERIOD).put("weeklyLimit", DAILY_LIMIT).put("bottleMaxCharges", CultivationBottle.MAX_CHARGES)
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

    static long dayStart(long now) {
        return Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate().atStartOfDay(ZONE).toInstant().toEpochMilli();
    }

    static boolean needsDrawMigration(JSONObject player) {
        JSONObject box = player.optJSONObject("artifacts");
        return box != null && !box.has("drawDayStart") && box.optInt("weeklyUsed") > 0;
    }

    static void restoreDrawsToday(JSONObject player, long start, long used) {
        box(player).put("drawDayStart", start).put("dailyUsed", Math.min(used, DAILY_LIMIT));
    }

    // 日期只向前推进，所有定向目标共用同一份额度。
    private static void settleDay(JSONObject box, long now) {
        long start = dayStart(now);
        if (!box.has("drawDayStart") || box.getLong("drawDayStart") < start) box.put("drawDayStart", start).put("dailyUsed", 0);
    }

    static JSONObject view(JSONObject player, long now) {
        JSONObject box = box(player);
        settleDay(box, now);
        var owned = new JSONArray();
        for (Artifact artifact : Artifact.values()) if (artifact.gear == null && owns(player, artifact.id)) owned.put(artifact.id);
        JSONObject bottle = CultivationBottle.view(player, now), mirror = CultivationMirror.view(player, now);
        long reset = Instant.ofEpochMilli(box.getLong("drawDayStart")).atZone(ZONE).toLocalDate().plusDays(1)
                .atStartOfDay(ZONE).toInstant().toEpochMilli();
        return new JSONObject().put("owned", owned).put("drawPeriod", DRAW_PERIOD).put("weeklyUsed", box.getInt("dailyUsed"))
                .put("weekResetsAt", reset)
                .put("bottleCharges", bottle.getInt("charges")).put("nextBottleChargeAt", bottle.getLong("nextChargeAt"))
                .put("mirrorAvailable", mirror.getBoolean("available")).put("mirrorPending", mirror.get("pending"));
    }

    static Artifact target(JSONObject input) {
        CultivationEquipment.inputs(input, "artifact", "price");
        String id = ApiV3WriteInputs.string(input, "artifact", 16, false);
        for (Artifact target : Artifact.values()) {
            if (target.id.equals(id)) {
                int confirmed = ApiV3WriteInputs.integer(input, "price", -1, 1, Integer.MAX_VALUE);
                if (confirmed != PRICE) throw new ApiV3Exception(409, "quote_changed", "请按当前单抽价格重新确认");
                return target;
            }
        }
        throw ApiV3WriteInputs.invalid();
    }

    static void requireDrawable(JSONObject player, Artifact target, long now) {
        if (target.gear != null && player.getInt("realm") < target.gear.minRealm)
            throw new IllegalArgumentException("境界不足，尚未解锁" + target.title);
        boolean owned = target.gear == null ? owns(player, target.id) : CultivationEquipment.owns(player, target.id);
        if (owned) throw new IllegalArgumentException("已永久持有" + target.title);
        JSONObject box = box(player);
        settleDay(box, now);
        if (box.getInt("dailyUsed") >= DAILY_LIMIT) throw new IllegalArgumentException("今日共用的五次抽取机会已用完");
    }

    static JSONObject draw(JSONObject player, Artifact target, long now) {
        return draw(player, target, now, () -> RNG.nextInt(ODDS));
    }

    static JSONObject draw(JSONObject player, Artifact target, long now, IntSupplier roll) {
        requireDrawable(player, target, now);
        boolean won = roll.getAsInt() == 0;
        JSONObject box = box(player);
        int used = box.getInt("dailyUsed") + 1;
        box.put("dailyUsed", used);
        if (won) {
            if (target.gear != null) {
                CultivationEquipment.grantDraw(player, target.gear);
            } else {
                box.getJSONObject("wins").put(target.id, now);
                if (target == Artifact.bottle) CultivationBottle.awaken(player, now);
            }
        }
        String outcome = won ? "，获得" + target.title : "，本次未抽中" + target.title;
        return new JSONObject().put("artifact", target.id).put("won", won).put("drawPeriod", DRAW_PERIOD).put("weeklyUsed", used)
                .put("paidPoints", PRICE).put("message", "花费 " + PRICE + " 社区积分" + outcome);
    }
}
