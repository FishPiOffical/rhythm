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

import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

import java.util.Set;

import static org.b3log.symphony.service.CultivationWorld.*;

/** 镜中奇遇只改变下一次本图有奖探索的结果，次数随真实事件记入北京时间自然日。 */
final class CultivationMirror {
    private CultivationMirror() { }

    static JSONObject view(JSONObject p, long now) {
        var pending = p.optJSONObject("mirrorPending");
        boolean available = CultivationArtifacts.owns(p, "mirror") && pending == null
                && !rewardDate(now).equals(p.optString("mirrorUsedOn"));
        return new JSONObject().put("available", available).put("pending", pending == null ? JSONObject.NULL
                : new JSONObject(pending, new String[]{"region", "event"}));
    }

    static JSONObject designate(JSONObject p, JSONObject input, long now) {
        if (!input.keySet().equals(Set.of("region", "event"))) throw ApiV3WriteInputs.invalid();
        int region = ApiV3WriteInputs.integer(input, "region", -1, 0, 8);
        String event = ApiV3WriteInputs.string(input, "event", 8, false);
        var target = outcome(event);
        if (!CultivationArtifacts.owns(p, "mirror")) throw denied("请先获得山海留影镜");
        if (region > p.getInt("realm")) throw denied("当前境界尚未解锁这张地图");
        if (p.has("mirrorPending")) throw denied("还有一次镜中奇遇等待兑现");
        if (rewardDate(now).equals(p.optString("mirrorUsedOn"))) throw denied("今天已经兑现过一次镜中奇遇");
        p.put("mirrorPending", new JSONObject().put("region", region).put("event", event).put("chosenAt", now));
        return new JSONObject().put("message", "山海留影镜已照见" + regionName(region) + "的下一次有奖奇遇：" + target.event);
    }

    static Exploration consume(JSONObject p, int region, long at, boolean rewarded) {
        var pending = p.optJSONObject("mirrorPending");
        if (!rewarded || pending == null || pending.getInt("region") != region || at < pending.getLong("chosenAt")
                || !CultivationArtifacts.owns(p, "mirror") || rewardDate(at).equals(p.optString("mirrorUsedOn"))) return null;
        var draw = outcome(pending.getString("event"));
        p.remove("mirrorPending");
        p.put("mirrorUsedOn", rewardDate(at));
        return draw;
    }

    private static Exploration outcome(String event) {
        return switch (event) {
            case "herbs" -> Exploration.HERBS;
            case "ore" -> Exploration.ORE;
            case "healer" -> Exploration.HEALER;
            default -> throw ApiV3WriteInputs.invalid();
        };
    }
}
