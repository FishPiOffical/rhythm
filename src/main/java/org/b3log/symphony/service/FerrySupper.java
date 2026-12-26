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

/** 渡口开饭只记真实收获的种法。筹备、已开张的菜单和正在展示的布置彼此独立。 */
final class FerrySupper {
    private static final int PLOTS = 6;
    private static final int ROUNDS = 3;

    private FerrySupper() {}

    static JSONObject read(JSONObject farm) {
        if (farm.has("supper")) return farm.getJSONObject("supper");
        return new JSONObject().put("journey", JSONObject.NULL).put("opened", new JSONObject()).put("display", JSONObject.NULL);
    }

    /** 池塘只读本人正在展示的菜单，绝不带出其余存档。 */
    static Object display(JSONObject farm) {
        var supper = read(farm);
        if (supper.isNull("display")) return JSONObject.NULL;
        String route = supper.getString("display");
        var menu = supper.getJSONObject("opened").getJSONObject(route);
        return new JSONObject(menu, new String[]{"round", "counts"}).put("route", route);
    }

    private static String route(JSONObject input) {
        String route = string(input, "route", 8, false);
        if (!"takeout".equals(route) && !"table".equals(route)) throw invalid();
        return route;
    }

    private static String name(String route) { return "takeout".equals(route) ? "外带小摊" : "河边长桌"; }

    static String sow(JSONObject farm, JSONObject input, long now) {
        shape(input, "revision", "route", "round", "counts");
        String route = route(input);
        int round = integer(input, "round", 0, 1, ROUNDS);
        var counts = FarmPlanting.counts(farm, input);
        var supper = read(farm);
        var journey = supper.optJSONObject("journey");
        if (journey == null) {
            journey = new JSONObject().put("route", route).put("rounds", new JSONArray());
        } else if (!route.equals(journey.getString("route"))) {
            throw changed("请先完成或结束正在筹备的这一桌");
        }
        if (!journey.isNull("pending")) throw changed("请先收完这一茬再播种");
        var rounds = journey.getJSONArray("rounds");
        if (round != rounds.length() + 1) throw changed("筹备进度已变化，请重新查看菜单");
        if (!fits(route, round, counts, rounds.optJSONObject(1))) throw changed("种法不符合这一轮的客人口信，请调整后再试");

        var plots = FarmPlanting.plant(farm, counts, now);
        journey.put("pending", new JSONObject().put("counts", counts).put("plots", plots).put("plantedAt", now));
        farm.put("supper", supper.put("journey", journey));
        return name(route) + "第 " + round + " 茬已种下，收齐 6 块就能记入菜单";
    }

    // counts 已由 FarmPlanting 规范为正整数。每轮各有自己的条件，第二、三轮不限品种数。
    static boolean fits(String route, int round, JSONObject counts, JSONObject previous) {
        int total = 0;
        boolean fast = true;
        for (String id : counts.keySet()) {
            var crop = crop(id);
            if (!FarmCatalog.starter(id)) return false;
            if (crop.minutes() > 60) fast = false;
            total += counts.getInt(id);
        }
        if (total != PLOTS) return false;
        int onion = counts.optInt("scallion", 0), lettuce = counts.optInt("lettuce", 0);
        int radish = counts.optInt("radish", 0), tomato = counts.optInt("tomato", 0);
        int rice = counts.optInt("rice", 0), pastry = onion + counts.optInt("wheat", 0);
        int soup = lettuce + radish + tomato;
        boolean takeout = "takeout".equals(route);
        return switch (round) {
            case 1 -> counts.length() == 3 && pastry >= 2 && soup >= 2 && (takeout ? fast : rice >= 2);
            case 2 -> takeout ? onion == 2 && lettuce == 2 && radish + tomato == 2
                    : rice == 2 && pastry == 2 && soup == 2 && Math.max(lettuce, Math.max(radish, tomato)) == 1;
            case 3 -> previous != null && rice == previous.optInt("rice", 0) && onion == 0 && pastry == 2
                    && tomato > 0 && validChange(previous, counts);
            default -> false;
        };
    }

    // 总量相同，统计需要新换入的份数即可，不看地号或播种顺序。
    private static boolean validChange(JSONObject previous, JSONObject counts) {
        int changed = 0;
        for (String id : counts.keySet()) changed += Math.max(0, counts.getInt(id) - previous.optInt(id, 0));
        return changed >= 1 && changed <= 4;
    }

    /** 与入库和经验一起提交。已收地块立即移出名单，补种同种作物也不能再算一次。 */
    static void harvest(JSONObject farm, int plot, JSONObject bed) {
        var supper = farm.optJSONObject("supper");
        var journey = supper == null ? null : supper.optJSONObject("journey");
        var pending = journey == null ? null : journey.optJSONObject("pending");
        if (pending == null || pending.getLong("plantedAt") != bed.getLong("plantedAt")) return;
        var plots = pending.getJSONArray("plots");
        for (int i = 0; i < plots.length(); i++) {
            if (plots.getInt(i) != plot) continue;
            plots.remove(i);
            if (plots.isEmpty()) {
                journey.getJSONArray("rounds").put(pending.getJSONObject("counts"));
                journey.put("pending", JSONObject.NULL);
            }
            return;
        }
    }

    static String arrange(JSONObject farm, String action, JSONObject input) {
        if (action.equals("supper-open")) shape(input, "revision", "route", "round");
        else shape(input, "revision", "route");
        String route = route(input);
        var supper = read(farm);
        var opened = supper.getJSONObject("opened");
        if (action.equals("supper-show")) {
            if (!opened.has(route)) throw changed("请先开张，才能展示这处布置");
            if (route.equals(supper.optString("display"))) throw changed("渡口已经摆好了这处布置");
        } else {
            var journey = supper.optJSONObject("journey");
            if (journey == null || !route.equals(journey.getString("route"))) throw changed("没有这份筹备中的菜单");
            if (action.equals("supper-stop")) {
                supper.put("journey", JSONObject.NULL);
                return "已结束本次筹备，田里的作物和开张过的布置都保留";
            }
            var rounds = journey.getJSONArray("rounds");
            if (rounds.length() != ROUNDS || !journey.isNull("pending")) throw changed("请先收齐三茬作物");
            int round = integer(input, "round", 0, 1, ROUNDS);
            opened.put(route, new JSONObject().put("round", round).put("counts", rounds.getJSONObject(round - 1)));
            supper.put("journey", JSONObject.NULL);
        }
        supper.put("display", route);
        return action.equals("supper-open") ? name(route) + "开张了，渡口有一封回信" : "已在渡口摆好" + name(route);
    }
}
