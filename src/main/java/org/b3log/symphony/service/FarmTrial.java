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

/** 一块试验田，两种水稻后茬。传承独立于作物的售价、基础库存和夜市原来的十二道菜。 */
final class FarmTrial {
    private static final Map<String, String> DISHES = Map.of("scallion", "葱香饭团", "tomato", "番茄米汤");

    private FarmTrial() {}

    private static JSONObject read(JSONObject farm) {
        if (farm.has("trial")) return farm.getJSONObject("trial");
        return new JSONObject().put("plot", 0).put("previous", new JSONArray())
                .put("recipes", new JSONArray()).put("featured", JSONObject.NULL);
    }

    /** 小镇只需要标牌位置和可招待的菜谱。旧农场只读展示空白手记，扩建不改变原地号。 */
    static JSONObject view(JSONObject farm, boolean includeHistory) {
        var trial = read(farm);
        var pages = new JSONArray();
        for (Object value : trial.getJSONArray("recipes")) {
            var recipe = (JSONObject) value;
            pages.put(new JSONObject().put("crop", recipe.getString("crop")).put("plot", recipe.getInt("plot"))
                    .put("day", recipe.getString("day"))
                    .put("servedDay", recipe.isNull("servedDay") ? JSONObject.NULL : recipe.getString("servedDay")));
        }
        var result = new JSONObject().put("plot", trial.getInt("plot")).put("recipes", pages)
                .put("featured", trial.isNull("featured") ? JSONObject.NULL : trial.getString("featured"));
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

    private static JSONObject recipe(JSONObject trial, String crop) {
        for (Object value : trial.getJSONArray("recipes")) {
            var record = (JSONObject) value;
            if (crop.equals(record.getString("crop"))) return record;
        }
        return null;
    }

    /**
     * 只有成功入库的真实收获能更新轮作记录。开始试种后各地独立记最近一茬，
     * 移牌期间收了别的作物也会更新前茬，只有收获当时挂牌的那块田可以解锁。
     */
    static String harvest(JSONObject farm, int plot, String crop, long now) {
        if (!farm.has("trial")) return "";
        var trial = farm.getJSONObject("trial");
        var previous = trial.getJSONArray("previous");
        boolean afterRice = "rice".equals(previous.opt(plot - 1));
        previous.put(plot - 1, crop);
        if (trial.getInt("plot") != plot || !afterRice || !DISHES.containsKey(crop) || recipe(trial, crop) != null)
            return "";
        trial.getJSONArray("recipes").put(new JSONObject().put("crop", crop).put("plot", plot)
                .put("day", GardenWalletService.date(now).toString()).put("servedDay", JSONObject.NULL));
        return "，新菜谱「" + DISHES.get(crop) + "」已记入试验田";
    }

    /** 复用小镇跨农场事务的日期、账号、两份版本和回执。只记首次招待和当前主打。 */
    static String serve(JSONObject farm, JSONObject input, String day) {
        shape(input, "revision", "farmRevision", "day", "crop");
        String crop = string(input, "crop", 16, false);
        String dish = DISHES.get(crop);
        if (dish == null) throw invalid();
        var trial = read(farm);
        var record = recipe(trial, crop);
        if (record == null) throw changed("请先在试验田解锁这道菜");
        if (crop.equals(trial.optString("featured"))) throw changed("这道菜已经是主打菜了");
        boolean first = record.isNull("servedDay");
        if (first) record.put("servedDay", day);
        trial.put("featured", crop);
        return first ? "已端上" + dish + "，常客在摊前留了话" : "主打菜已换成" + dish;
    }
}
