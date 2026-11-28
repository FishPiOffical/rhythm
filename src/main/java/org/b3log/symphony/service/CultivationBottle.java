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

/** 瓶息按自然时钟恢复。只保存回满时刻，离线重读和跨天不会额外充能。 */
final class CultivationBottle {
    static final int MAX_CHARGES = 3;
    static final int FEE_UNITS = 2;
    static final int CHARGE_HOURS = 24;
    private static final long INTERVAL = CHARGE_HOURS * CultivationRules.HOUR;
    private static final String FULL_AT = "bottleFullAt";

    private CultivationBottle() { }

    static void awaken(JSONObject p, long now) {
        p.put(FULL_AT, now);
    }

    static int charges(JSONObject p, long now) {
        if (!CultivationArtifacts.owns(p, "bottle")) return 0;
        final long missingTime = Math.max(0, p.getLong(FULL_AT) - now);
        return MAX_CHARGES - (int) Math.min(MAX_CHARGES, Math.ceilDiv(missingTime, INTERVAL));
    }

    static JSONObject view(JSONObject p, long now) {
        int charges = charges(p, now);
        long next = charges == MAX_CHARGES || !CultivationArtifacts.owns(p, "bottle") ? 0
                : p.getLong(FULL_AT) - (MAX_CHARGES - charges - 1) * INTERVAL;
        return new JSONObject().put("charges", charges).put("nextChargeAt", next);
    }

    static void consume(JSONObject p, long now, int charges) {
        p.put(FULL_AT, Math.max(p.getLong(FULL_AT), now) + charges * INTERVAL);
    }
}
