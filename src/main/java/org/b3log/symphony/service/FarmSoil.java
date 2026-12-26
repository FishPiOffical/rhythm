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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 地号与农场全景一一对应；局部翻页只改变显示，不会多出邻居。 */
final class FarmSoil {
    private static final List<Integer> MAP = List.of(
            17, 13, 14, 15, 16, 21,
            18,  1,  2,  3, 10, 22,
            19,  4,  5,  6, 11, 23,
            20,  7,  8,  9, 12, 24);
    private static final List<String> NAMES = List.of("普通土", "沃土", "红土", "黑土");

    private FarmSoil() { }

    static List<Integer> neighbors(int plot, int plots) {
        int pos = MAP.indexOf(plot);
        var result = new ArrayList<Integer>(4);
        for (int i = 0; i < MAP.size(); i++) {
            if (MAP.get(i) <= plots && Math.abs(i / 6 - pos / 6) + Math.abs(i % 6 - pos % 6) == 1)
                result.add(MAP.get(i));
        }
        return result;
    }

    private static JSONObject soil(JSONObject farm, int plot) {
        var book = farm.optJSONObject("soil");
        if (book != null && book.has(String.valueOf(plot))) return book.getJSONObject(String.valueOf(plot));
        var result = new JSONObject().put("rank", 0).put("days", 0).put("types", new JSONArray());
        // 试验田的前茬是真实的上次入库记录。旧档没有日期，不推断天数，也不提前发放改良。
        if (farm.has("trial")) {
            var previous = farm.getJSONObject("trial").getJSONArray("previous");
            if (!previous.isNull(plot - 1)) {
                String id = previous.getString(plot - 1);
                result.put("previous", id);
                result.getJSONArray("types").put(id);
            }
        }
        return result;
    }

    private static void save(JSONObject farm, int plot, JSONObject soil) {
        if (!farm.has("soil")) farm.put("soil", new JSONObject());
        farm.getJSONObject("soil").put(String.valueOf(plot), soil);
    }

    /** 仅在真实入库时调用。种类和天数都是升级凭证，达到黑土要求后不再增长。 */
    static void harvest(JSONObject farm, int plot, String id, LocalDate day) {
        var soil = soil(farm, plot);
        var types = soil.getJSONArray("types");
        if (types.length() < 6 && !types.toList().contains(id)) types.put(id);
        if (day.toString().compareTo(soil.optString("last")) > 0 && soil.getInt("days") < 18)
            soil.put("days", soil.getInt("days") + 1).put("last", day.toString());
        save(farm, plot, soil.put("previous", id));
    }

    static int rank(JSONObject farm, int plot) {
        return soil(farm, plot).getInt("rank");
    }

    static boolean matches(JSONObject farm, int plot, FarmCatalog.Line line) {
        if (!line.adjacent()) return line.partner().equals(soil(farm, plot).optString("previous"));
        var beds = farm.getJSONArray("beds");
        for (int other : neighbors(plot, beds.length())) {
            var bed = beds.optJSONObject(other - 1);
            if (bed != null && line.partner().equals(bed.getString("crop"))) return true;
        }
        return false;
    }

    private record Step(int cost, String need) { }

    private static Step step(JSONObject farm, JSONObject soil) {
        int days = soil.getInt("days");
        int kinds = soil.getJSONArray("types").length();
        return switch (soil.getInt("rank")) {
            case 0 -> !farm.optBoolean("firstSoil")
                    ? new Step(0, days > 0 ? "" : "先在这块地收获一次，首块免费")
                    : new Step(2, kinds < 2 ? "在这块地收过 2 种作物" : "");
            case 1 -> new Step(6, level(farm) < 10 ? "农场达到 10 级"
                    : kinds < 4 || days < 7 ? "在这块地收过 4 种作物，累计 7 个收获日" : "");
            case 2 -> new Step(12, level(farm) < 20 ? "农场达到 20 级"
                    : kinds < 6 || days < 18 ? "在这块地收过 6 种作物，累计 18 个收获日"
                    : FarmBreeding.stableIds(farm).isEmpty() ? "在农场留下一种变种" : "");
            case 3 -> new Step(0, "已是黑土");
            default -> throw new IllegalStateException("未知土质");
        };
    }

    static JSONArray view(JSONObject farm) {
        var result = new JSONArray();
        int plots = tier(farm).plots();
        for (int plot = 1; plot <= plots; plot++) {
            var soil = soil(farm, plot);
            var step = step(farm, soil);
            result.put(new JSONObject().put("rank", soil.getInt("rank")).put("days", soil.getInt("days"))
                    .put("kinds", soil.getJSONArray("types").length())
                    .put("previous", soil.optString("previous")).put("sign", soil.optString("sign"))
                    .put("cost", step.cost()).put("need", step.need()).put("neighbors", new JSONArray(neighbors(plot, plots))));
        }
        return result;
    }

    static String improve(JSONObject farm, JSONObject input) {
        shape(input, "revision", "plot", "rank", "cost");
        var beds = farm.getJSONArray("beds");
        int plot = integer(input, "plot", 0, 1, beds.length());
        if (!beds.isNull(plot - 1)) throw changed("请先收获，再改良空地");
        var soil = soil(farm, plot);
        int rank = soil.getInt("rank");
        var step = step(farm, soil);
        if (!step.need().isEmpty()) throw changed(step.need());
        if (integer(input, "rank", -1, 0, 2) != rank || integer(input, "cost", -1, 0, 12) != step.cost())
            throw changed("改良条件已变化，请重新查看");
        if (step.cost() > farm.getInt("fertilizer")) throw changed("肥料不够，可以用收成堆肥");
        changeStock(farm, "fertilizer", -step.cost());
        if (rank == 0) farm.put("firstSoil", true);
        save(farm, plot, soil.put("rank", rank + 1));
        return "第 " + plot + " 块田已改良为" + NAMES.get(rank + 1);
    }

    static String sign(JSONObject farm, JSONObject input) {
        shape(input, "revision", "plot", "crop");
        int plot = integer(input, "plot", 0, 1, tier(farm).plots());
        var soil = soil(farm, plot);
        if (soil.getInt("rank") != 3) throw changed("黑土才能立地牌");
        String id = string(input, "crop", 16, false);
        if (id.equals(soil.optString("sign"))) throw changed("地牌没有变化");
        if (id.isEmpty()) soil.remove("sign");
        else {
            FarmBreeding.requireStable(farm, id);
            soil.put("sign", id);
        }
        save(farm, plot, soil);
        return id.isEmpty() ? "已收起地牌" : "已立起" + FarmCatalog.line(id).variant() + "地牌";
    }
}
