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

import org.b3log.symphony.util.ApiV3PetRules;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;

/** 小院归账号；相框姿态只展示为当时的宠物。 */
final class ApiV3PetCourtyard {
    static final int RAIN_PRICE = 360;
    static final Set<String> OBJECTS = Set.of("reed-boat", "forest-chime", "shell-frame");

    private final JSONObject settings;
    ApiV3PetCourtyard(final JSONObject account) {
        final String saved = account.optString("courtyardJson", "");
        settings = saved.isEmpty() ? new JSONObject().put("revision", 0).put("scene", "yard")
                .put("rainOwned", false).put("placed", new JSONArray()) : new JSONObject(saved);
    }

    JSONObject state(final String petId) {
        return new JSONObject(settings, new String[]{"revision", "scene", "rainOwned", "placed"})
                .put("rainPrice", RAIN_PRICE).put("pose", petId.equals(settings.optString("photoPet"))
                        ? settings.getString("pose") : JSONObject.NULL);
    }

    private static boolean owns(final JSONArray collections, final String id) {
        for (Object item : collections) {
            if (id.equals(((JSONObject) item).getString("id"))) return true;
        }
        return false;
    }

    String save() { return settings.toString(); }

    int apply(final String petId, final String action, final String value, final int revision, final int price,
              final JSONArray collections, final boolean away) {
        if (settings.getInt("revision") != revision)
            throw ApiV3PetRules.conflict("courtyard_changed", "小院布置已更新，请重新选择");
        final JSONArray placed = settings.getJSONArray("placed");
        int cost = 0;
        switch (action) {
            case "place", "remove" -> {
                if (!OBJECTS.contains(value)) throw ApiV3WriteInputs.invalid();
                if (!owns(collections, value))
                    throw ApiV3PetRules.conflict("collection_required", "请先在手作坊制作这件收藏");
                int index = placed.toList().indexOf(value);
                if ("place".equals(action) && index == -1) placed.put(value);
                else if ("remove".equals(action) && index >= 0) placed.remove(index);
            }
            case "pose" -> {
                if (!Set.of("idle", "play", "sleep").contains(value)) throw ApiV3WriteInputs.invalid();
                if (!placed.toList().contains("shell-frame")) throw ApiV3PetRules.conflict("place_frame", "请先摆上贝壳相框");
                if (away) throw ApiV3PetRules.conflict("pet_away", "宠物回来后再拍照吧");
                settings.put("photoPet", petId).put("pose", value);
            }
            case "scene" -> {
                if (!Set.of("yard", "rain").contains(value)) throw ApiV3WriteInputs.invalid();
                if ("rain".equals(value) && !settings.getBoolean("rainOwned"))
                    throw ApiV3PetRules.conflict("scene_unowned", "请先解锁雨夜窗台");
                settings.put("scene", value);
            }
            case "buy" -> {
                if (!"rain".equals(value)) throw ApiV3WriteInputs.invalid();
                if (price != RAIN_PRICE) throw ApiV3PetRules.conflict("courtyard_changed", "布景价格已更新，请重新确认");
                if (settings.getBoolean("rainOwned")) throw ApiV3PetRules.conflict("scene_owned", "已经拥有这套布景");
                cost = RAIN_PRICE;
                settings.put("rainOwned", true).put("scene", value);
            }
            default -> throw ApiV3WriteInputs.invalid();
        }
        settings.put("revision", Math.incrementExact(revision));
        return cost;
    }
}
