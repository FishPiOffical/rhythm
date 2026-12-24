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

import org.json.JSONArray;
import org.json.JSONObject;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 种法只记录品种与数量，没有指定地块、库存或售价。复用时按本次存档重新核对。 */
final class FarmPlanting {
    private static final int PLAN_SLOTS = 3;

    private FarmPlanting() {}

    private static JSONArray plans(JSONObject farm) {
        if (farm.has("plans")) return farm.getJSONArray("plans");
        var result = new JSONArray();
        for (int i = 0; i < PLAN_SLOTS; i++) result.put(JSONObject.NULL);
        return result;
    }

    static JSONObject view(JSONObject farm) {
        return new JSONObject().put("plans", plans(farm)).put("supper", FerrySupper.read(farm));
    }

    static String plan(JSONObject farm, JSONObject input, boolean save) {
        if (save) shape(input, "revision", "slot", "counts");
        else shape(input, "revision", "slot");
        int slot = integer(input, "slot", 0, 1, PLAN_SLOTS);
        var plans = plans(farm);
        if (!save && plans.isNull(slot - 1)) throw changed("这里还没有保存种法");
        plans.put(slot - 1, save ? counts(farm, input) : JSONObject.NULL);
        farm.put("plans", plans);
        return save ? "已保存到种法 " + slot : "已删除种法 " + slot;
    }

    static JSONObject counts(JSONObject farm, JSONObject input) {
        var source = input.optJSONObject("counts");
        if (source == null || source.isEmpty() || source.length() > CROPS.size()) throw invalid();
        int plots = tier(farm).plots();
        int total = 0;
        var result = new JSONObject();
        for (String id : source.keySet()) {
            var seed = crop(id);
            if (seed.plots() > plots) throw changed("请先扩建农场，解锁" + seed.name());
            int quantity = integer(source, id, 0, 1, 24);
            total += quantity;
            result.put(id, quantity);
        }
        if (total > plots) throw changed("种法需要的地块超过已开垦的面积");
        return result;
    }

    static String mix(JSONObject farm, JSONObject input, long now) {
        shape(input, "revision", "counts");
        var plots = plant(farm, counts(farm, input), now);
        return "已按种法播种 " + plots.length() + " 块地";
    }

    /** 先核对整批资源。按目录顺序从小到大填空田，预览与实际落地不依赖 JSON 键顺序。 */
    static JSONArray plant(JSONObject farm, JSONObject counts, long now) {
        var beds = farm.getJSONArray("beds");
        var seeds = farm.getJSONObject("seeds");
        int needed = 0;
        for (Crop crop : CROPS) {
            int quantity = counts.optInt(crop.id(), 0);
            if (quantity > seeds.getInt(crop.id())) throw changed(crop.name() + "种子不够，请补充或调整种法");
            needed += quantity;
        }
        var plots = new JSONArray();
        for (int i = 0; i < beds.length() && plots.length() < needed; i++) {
            if (beds.isNull(i)) plots.put(i + 1);
        }
        if (plots.length() < needed) throw changed("空地不足，已有的作物会留在地里");
        int cursor = 0;
        for (Crop crop : CROPS) {
            int quantity = counts.optInt(crop.id(), 0);
            for (int j = 0; j < quantity; j++) sow(farm, plots.getInt(cursor++) - 1, crop, now);
        }
        FarmPuzzles.planted(farm, counts, plots, now);
        return plots;
    }
}
