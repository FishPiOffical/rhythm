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
package org.b3log.symphony.util;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;

/** 经典站与未选档请求沿用原价。可选金额按目标区分，不能影响付费正文或问答采纳。 */
public enum ThankPoints {
    ARTICLE(Symphonys.POINT_THANK_ARTICLE, List.of(5, 10, 20, 50)),
    COMMENT(Symphonys.POINT_THANK_COMMENT, List.of(3, 5, 15));

    public static final Set<String> FIELDS = Set.of("thankPoint");
    private final int defaultPoint;
    private final List<Integer> options;

    ThankPoints(final int defaultPoint, final List<Integer> options) {
        this.defaultPoint = defaultPoint;
        this.options = options;
    }

    public JSONObject describe(final JSONObject state, final boolean anonymous) {
        return state.put("thankPoint", anonymous ? 0 : defaultPoint)
                .put("thankPointOptions", anonymous ? new JSONArray() : new JSONArray(options));
    }

    public Integer choice(final JSONObject body) {
        if (!body.has("thankPoint")) return null;
        final int point = ApiV3WriteInputs.integer(body, "thankPoint", 0, 1, Integer.MAX_VALUE);
        if (!options.contains(point)) throw ApiV3WriteInputs.invalid();
        return point;
    }

    /** 仅显式选择的档位参与摘要，未选档的旧请求仍按空对象回放。 */
    public static JSONObject command(final Integer choice) {
        return choice == null ? new JSONObject() : new JSONObject().put("thankPoint", choice);
    }

    public int amount(final Integer choice) {
        if (choice == null) return defaultPoint;
        if (!options.contains(choice)) throw new IllegalArgumentException("感谢积分档位无效");
        return choice;
    }
}
