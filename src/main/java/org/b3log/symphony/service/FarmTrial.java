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

import java.util.Map;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 每种前茬对应两条路线。原来的两道水稻菜保留独立编号、存档和写入格式。 */
final class FarmTrial {
    private static final Map<String, String> RICE = Map.of("scallion", "葱香饭团", "tomato", "番茄米汤");
    private static final Map<String, String> ROTATIONS = Map.ofEntries(
            Map.entry("scallion-lettuce", "葱香菜卷"),
            Map.entry("scallion-wheat", "葱油烙饼"),
            Map.entry("lettuce-radish", "凉拌萝卜丝"),
            Map.entry("lettuce-tomato", "翡翠番茄盏"),
            Map.entry("radish-scallion", "萝卜丝饼"),
            Map.entry("radish-rice", "砂锅萝卜饭"),
            Map.entry("tomato-wheat", "番茄汤面"),
            Map.entry("tomato-berry", "双红冰沙"),
            Map.entry("wheat-radish", "萝卜酥角"),
            Map.entry("wheat-goldrice", "金穗蒸糕"),
            Map.entry("berry-lettuce", "莓香鲜蔬盏"),
            Map.entry("berry-apple", "莓心烤苹果"),
            Map.entry("apple-berry", "苹果草莓串"),
            Map.entry("apple-goldrice", "桂香苹果粥"),
            Map.entry("goldrice-rice", "双稻荷叶饭"),
            Map.entry("goldrice-apple", "金米苹果酥"));

    private FarmTrial() {}

    // 试排可以预习搭配，不解锁食谱。实际收获与预习共用同一份后茬目录。
    static String rotationDish(String before, String after) {
        return "rice".equals(before) ? RICE.get(after) : ROTATIONS.get(before + "-" + after);
    }

    private static JSONObject emptyMenu() {
        return new JSONObject().put("recipes", new JSONArray()).put("featured", JSONObject.NULL);
    }

    private static JSONObject read(JSONObject farm) {
        if (farm.has("trial")) return farm.getJSONObject("trial");
        return emptyMenu().put("plot", 0).put("previous", new JSONArray());
    }

    private static JSONObject rotation(JSONObject trial) {
        return trial.has("rotation") ? trial.getJSONObject("rotation") : emptyMenu();
    }

    // 旧页面只接受两条记录和已招待过的水稻主打菜。新增的记录和当前选菜放在 rotation 中。
    private static JSONObject menuView(JSONObject menu, String key) {
        var pages = new JSONArray();
        for (Object value : menu.getJSONArray("recipes")) {
            var page = (JSONObject) value;
            pages.put(new JSONObject().put(key, page.getString(key)).put("plot", page.getInt("plot"))
                    .put("day", page.getString("day"))
                    .put("servedDay", page.isNull("servedDay") ? JSONObject.NULL : page.getString("servedDay")));
        }
        return new JSONObject().put("recipes", pages)
                .put("featured", menu.isNull("featured") ? JSONObject.NULL : menu.getString("featured"));
    }

    /** 小镇无需各地前茬。旧存档只在确实收获新搭配时才写入扩展记录。 */
    static JSONObject view(JSONObject farm, boolean includeHistory) {
        var trial = read(farm);
        var result = menuView(trial, "crop").put("plot", trial.getInt("plot"))
                .put("rotation", menuView(rotation(trial), "id"));
        if (includeHistory) {
            var previous = trial.getJSONArray("previous");
            var history = new JSONArray();
            int plots = farm.getJSONArray("beds").length();
            for (int i = 0; i < plots; i++) {
                history.put(previous.isNull(i) ? JSONObject.NULL : previous.getString(i));
            }
            result.put("previous", history);
        }
        return result;
    }

    static String mark(JSONObject farm, JSONObject input) {
        shape(input, "revision", "plot");
        int plot = integer(input, "plot", -1, 0, farm.getJSONArray("beds").length());
        var trial = read(farm);
        if (trial.getInt("plot") == plot) throw changed("试种牌的位置没有变化，请重新查看");
        farm.put("trial", trial.put("plot", plot));
        return plot == 0 ? "已收起试种牌，种法和菜谱都留在手记里" : "试种牌已插在第 " + plot + " 块田";
    }

    private static JSONObject recipe(JSONObject menu, String key, String id) {
        for (Object value : menu.getJSONArray("recipes")) {
            var record = (JSONObject) value;
            if (id.equals(record.getString(key))) return record;
        }
        return null;
    }

    /** 按同一地块相邻两次真实收获匹配。移牌期间也更新前茬，只有第二次收获时挂牌才能发现。 */
    static String harvest(JSONObject farm, int plot, String crop, long now) {
        if (!farm.has("trial")) return "";
        var trial = farm.getJSONObject("trial");
        var previous = trial.getJSONArray("previous");
        var first = previous.opt(plot - 1);
        previous.put(plot - 1, crop);
        if (trial.getInt("plot") != plot || !(first instanceof String before)) return "";

        boolean rice = "rice".equals(before);
        String id = rice ? crop : before + "-" + crop;
        String dish = rotationDish(before, crop);
        if (dish == null) return "";
        String key = rice ? "crop" : "id";
        var menu = rice ? trial : rotation(trial);
        if (recipe(menu, key, id) != null) return "";
        menu.getJSONArray("recipes").put(new JSONObject().put(key, id).put("plot", plot)
                .put("day", GardenWalletService.date(now).toString()).put("servedDay", JSONObject.NULL));
        if (!rice) trial.put("rotation", menu);
        return "，新菜谱「" + dish + "」已记入试验田";
    }

    /** 原水稻菜用 crop，新菜用 rotationId。两个字段互斥，客户端不能提交发现记录或代填日期。 */
    static String serve(JSONObject farm, JSONObject input, String day) {
        boolean rice = input.has("crop");
        String field = rice ? "crop" : "rotationId";
        shape(input, "revision", "farmRevision", "day", field);
        String id = string(input, field, 16, false);
        String dish = (rice ? RICE : ROTATIONS).get(id);
        if (dish == null) throw invalid();

        var trial = read(farm);
        var extra = rotation(trial);
        var record = recipe(rice ? trial : extra, rice ? "crop" : "id", id);
        if (record == null) throw changed("请先在试验田解锁这道菜");
        var current = extra.isNull("featured") ? trial : extra;
        if (id.equals(current.optString("featured"))) throw changed("这道菜已经是主打菜了");
        boolean first = record.isNull("servedDay");
        if (first) record.put("servedDay", day);
        // 新菜优先。切回水稻时清掉新菜选择，保留全部首次记录。旧客户端仍能读上次的水稻菜。
        if (rice) trial.put("featured", id);
        extra.put("featured", rice ? JSONObject.NULL : id);
        return first ? "已端上" + dish + "，常客在摊前留了话" : "主打菜已换成" + dish;
    }
}
