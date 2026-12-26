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
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 灯纸、画样和灯笺只在手记内流转，不新增或转移可交易的材料。 */
final class PondStory {
    static final List<String> SPOTS = List.of("willow", "bridge", "lotus");
    static final Set<String> COLORS = Set.of("moon", "sun");
    static final Set<String> WISHES = Set.of("wind", "harvest", "dream");
    static final long DRY_MS = 60_000L;
    static final long MAIL_MS = 86_400_000L;

    private PondStory() { }

    static ApiV3Exception changed(String message) {
        return new ApiV3Exception(409, "pond_changed", message);
    }

    static JSONObject blank() {
        return new JSONObject().put("revision", 0).put("spots", new JSONArray()).put("lamps", new JSONArray())
                .put("memories", new JSONArray()).put("placed", "").put("bank", "willow").put("stall", "")
                .put("lastWeek", "").put("contributions", 0);
    }

    static void expect(JSONObject book, JSONObject input) {
        if (integer(input, "revision", -1, 0, Integer.MAX_VALUE) != book.getInt("revision"))
            throw changed("池塘手记有新变化，请重新读取");
    }

    static String collect(JSONObject book, JSONObject input, boolean pattern) {
        shape(input, "revision", "spot");
        String spot = string(input, "spot", 12, false);
        var spots = book.getJSONArray("spots");
        if (spots.length() == SPOTS.size()) throw changed("芦苇已经备齐了");
        if ("pattern".equals(spot)) {
            if (!pattern) throw changed("暂时没有芦苇或小舟，可以在岸边采集");
            book.put("spots", new JSONArray(SPOTS));
            return "照着家里的芦苇纹样描好了灯骨";
        }
        if (!SPOTS.contains(spot)) throw invalid();
        if (spots.toList().contains(spot)) throw changed("已经来过这里了，换个地方看看吧");
        spots.put(spot);
        return spots.length() == SPOTS.size() ? "灯骨备齐，可以挑颜色了" : "拾到一支芦苇";
    }

    static String fold(JSONObject book, JSONObject input, JSONObject garage, long now) {
        shape(input, "revision", "color", "car");
        String color = string(input, "color", 8, false);
        String car = string(input, "car", 20, false);
        if (!COLORS.contains(color)) throw invalid();
        if (book.has("draft") || book.getJSONArray("spots").length() != SPOTS.size())
            throw changed("先备好灯骨，或去看看手里的灯");
        if (!car.isEmpty() && (garage == null || !car.equals(garage.getString("id")) || garage.getLong("parkedUntil") != 0))
            throw changed("车库状态已变化，换步行也能带回灯纸");
        var draft = new JSONObject().put("color", color).put("car", car)
                .put("carName", car.isEmpty() ? "" : garage.getString("name")).put("readyAt", now + DRY_MS);
        book.put("draft", draft);
        return "灯纸已染好，晾干就能下水了";
    }

    static JSONObject ready(JSONObject book, long now) {
        var draft = book.optJSONObject("draft");
        if (draft == null || draft.getLong("readyAt") > now) throw changed("还没有可以放的灯");
        return draft;
    }

    // 每种颜色分别留一张步行路牌和一张驿车照片。重游更新同一页，手记不会无限增长。
    static void light(JSONObject book, long now) {
        var draft = ready(book, now);
        String color = draft.getString("color");
        var page = new JSONObject(draft, new String[]{"color", "car", "carName"}).put("at", now);
        var lamps = book.getJSONArray("lamps");
        int i = 0;
        for (; i < lamps.length(); i++) {
            var old = lamps.getJSONObject(i);
            if (color.equals(old.getString("color"))
                    && old.getString("car").isEmpty() == page.getString("car").isEmpty()) break;
        }
        lamps.put(i, page);
        book.put("placed", color);
        book.remove("draft");
    }

    // 双方各自收藏一页，记下当时的祝福，不把对方的名字和账号写入永久纪念。
    static void remember(JSONObject book, String color, String role, String wish, long now) {
        var pages = book.getJSONArray("memories");
        int i = 0;
        for (; i < pages.length(); i++) {
            var old = pages.getJSONObject(i);
            if (color.equals(old.getString("color")) && role.equals(old.getString("role"))) break;
        }
        pages.put(i, new JSONObject().put("role", role).put("color", color).put("wish", wish).put("at", now));
        if ("host".equals(role)) book.put("stall", color);
    }

    static String decorate(JSONObject book, JSONObject input) {
        shape(input, "revision", "slot", "color");
        String slot = string(input, "slot", 8, false);
        String color = string(input, "color", 8, false);
        if (!Set.of("willow", "lotus", "stall").contains(slot) || !color.isEmpty() && !COLORS.contains(color))
            throw invalid();
        boolean stall = "stall".equals(slot);
        var pages = book.getJSONArray(stall ? "memories" : "lamps");
        boolean owned = color.isEmpty();
        for (int i = 0; i < pages.length(); i++) {
            var entry = pages.getJSONObject(i);
            if (color.equals(entry.getString("color")) && (!stall || "host".equals(entry.getString("role"))))
                owned = true;
        }
        if (!owned) throw changed("手记里还没有这盏灯");
        if (!stall) book.put("bank", slot);
        book.put(stall ? "stall" : "placed", color);
        return color.isEmpty() ? "已收起，灯还在收藏里" : stall ? "祝福灯已挂到摊前" : "灯船已停靠";
    }
}
