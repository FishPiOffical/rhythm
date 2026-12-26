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

import java.util.List;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 工坊只收已入仓的普通作物。每件只做一次，换下自动回收藏；无分解、返币或赠送。 */
final class FarmWorkshop {
    static final int COST = 3;
    static final List<String> PLACES = List.of("yard", "stall", "ferry");
    static final List<String> MATERIALS = List.of("lettuce", "berry", "sunflower");

    private FarmWorkshop() { }

    private static JSONObject read(JSONObject farm) {
        return farm.has("workshop") ? farm.getJSONObject("workshop")
                : new JSONObject().put("made", new JSONArray()).put("placed", new JSONObject()).put("windmill", "");
    }

    static JSONObject view(JSONObject farm) {
        return new JSONObject(read(farm), new String[]{"made", "placed", "windmill"});
    }

    static String display(JSONObject farm, String place) {
        return read(farm).getJSONObject("placed").optString(place);
    }

    static String apply(JSONObject farm, String action, JSONObject input) {
        var book = read(farm);
        String id = string(input, "crop", 16, false);
        var made = book.getJSONArray("made");
        String result = switch (action) {
            case "craft" -> {
                shape(input, "revision", "crop", "count");
                if (!MATERIALS.contains(id) || integer(input, "count", 0, COST, COST) != COST) throw invalid();
                FarmBreeding.requireStable(farm, id);
                if (made.toList().contains(id)) throw changed("这件纪念品已经做好了");
                changeStock(farm.getJSONObject("stock"), id, -COST);
                made.put(id);
                yield "已用 3 份" + crop(id).name() + "制成纪念品，选个地方摆放吧";
            }
            case "place-craft" -> {
                shape(input, "revision", "crop", "place");
                String place = string(input, "place", 8, false);
                if (!PLACES.contains(place) || !id.isEmpty() && !MATERIALS.contains(id)) throw invalid();
                if (!id.isEmpty() && !made.toList().contains(id)) throw changed("请先制作这件纪念品");
                var placed = book.getJSONObject("placed");
                if (id.equals(placed.optString(place))) throw changed("摆放没有变化");
                if (id.isEmpty()) placed.remove(place);
                else {
                    for (String old : PLACES) if (id.equals(placed.optString(old))) placed.remove(old);
                    placed.put(place, id);
                }
                yield id.isEmpty() ? "已收回收藏" : "纪念品摆好了";
            }
            case "windmill" -> {
                shape(input, "revision", "crop");
                if (tier(farm).plots() < 24) throw changed("扩到 24 块田后开放风车展架");
                if (!id.isEmpty()) FarmBreeding.requireStable(farm, id);
                if (id.equals(book.getString("windmill"))) throw changed("展架没有变化");
                book.put("windmill", id);
                yield id.isEmpty() ? "已收起展品" : "风车展架换成了" + FarmCatalog.line(id).variant();
            }
            default -> throw invalid();
        };
        farm.put("workshop", book);
        return result;
    }
}
