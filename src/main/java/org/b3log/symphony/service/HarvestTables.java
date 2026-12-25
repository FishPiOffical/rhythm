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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.b3log.symphony.service.FarmRules.changed;
import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 丰收换桌。收成只来自本人的农场入库事务。每席三道，端完两桌后仅留下私人纪念。 */
final class HarvestTables {
    private static final int PLOTS = 6;
    private static final List<String> STORIES = List.of("swap", "taste", "return");
    private static final Map<String, List<String>> GUESTS = Map.of(
            "swap", List.of("boat", "post"), "taste", List.of("post", "herb"), "return", List.of("herb", "boat"));
    private static final Map<String, Set<String>> FAVORITES = Map.of(
            "boat", Set.of("lettuce", "radish", "tomato"), "post", Set.of("scallion", "wheat", "goldrice"),
            "herb", Set.of("rice", "berry", "apple"));

    private HarvestTables() {}

    static JSONObject view(JSONObject farm) {
        if (farm.has("tables")) return farm.getJSONObject("tables");
        return new JSONObject().put("active", JSONObject.NULL).put("memories", new JSONArray());
    }

    /** 田边只显示仍在备菜的地号，不拉取已结束的菜单。 */
    static Object progress(JSONObject farm) {
        var active = view(farm).optJSONObject("active");
        if (active == null) return JSONObject.NULL;
        var plots = new JSONArray();
        for (var entry : active.getJSONArray("harvest")) plots.put(((JSONObject) entry).getInt("plot"));
        return new JSONObject().put("story", active.getString("story")).put("plots", plots);
    }

    /** 单收和整田收获都经过这里。收齐后冻结，补种、清仓、跨天都不能更换本席的食材。 */
    static void harvest(JSONObject farm, int plot, String crop) {
        var tables = farm.optJSONObject("tables");
        var active = tables == null ? null : tables.optJSONObject("active");
        if (active == null) return;
        var picked = active.getJSONArray("harvest");
        if (picked.length() >= PLOTS) return;
        for (var entry : picked) if (((JSONObject) entry).getInt("plot") == plot) return;
        picked.put(new JSONObject().put("plot", plot).put("crop", crop));
    }

    static String apply(JSONObject farm, String action, JSONObject input, String day) {
        switch (action) {
            case "table-prepare", "table-stop" -> shape(input, "revision", "farmRevision", "day", "story");
            case "table-open" -> shape(input, "revision", "farmRevision", "day", "story", "guest");
            case "table-serve" -> shape(input, "revision", "farmRevision", "day", "story", "guest", "starter", "main", "finish");
            default -> throw invalid();
        }
        var story = string(input, "story", 6, false);
        if (!STORIES.contains(story)) throw invalid();
        var tables = view(farm);
        var active = tables.optJSONObject("active");
        var memories = tables.getJSONArray("memories");
        if ("table-prepare".equals(action)) {
            if (active != null) throw changed("请先完成或结束正在准备的这一席");
            int index = STORIES.indexOf(story);
            if (index > 0 && !completed(memories, STORIES.get(index - 1))) throw changed("先招待完上一段的两桌客人吧");
            tables.put("active", new JSONObject().put("story", story).put("harvest", new JSONArray()).put("orders", new JSONArray()));
            farm.put("tables", tables);
            return "已接单，收获 6 块不同的田就能开席";
        }
        if (active == null || !story.equals(active.getString("story"))) throw changed("这一席已有变化，请重新查看");
        if ("table-stop".equals(action)) {
            tables.put("active", JSONObject.NULL);
            return "已结束这一席，作物、库存和纪念都保留";
        }
        var guest = string(input, "guest", 4, false);
        if (!GUESTS.get(story).contains(guest)) throw invalid();
        if (active.getJSONArray("harvest").length() != PLOTS) throw changed("还需要收齐 6 块不同的田才能开席");
        if ("table-open".equals(action)) return open(active, guest, memories);
        return serve(tables, active, guest, input, day);
    }

    private static boolean completed(JSONArray memories, String story) {
        for (var page : memories) if (story.equals(((JSONObject) page).getString("story"))) return true;
        return false;
    }

    /** 回头客会找上次吃到的头道菜。没种同一款时，按客人偏爱的菜系和实际收获顺序点菜。 */
    private static String remembered(JSONArray memories, String guest) {
        String previous = "boat".equals(guest) ? "swap" : "taste";
        for (int i = memories.length() - 1; i >= 0; i--) {
            var page = memories.getJSONObject(i);
            if (!previous.equals(page.getString("story"))) continue;
            for (var order : page.getJSONArray("orders")) {
                var table = (JSONObject) order;
                if (!guest.equals(table.getString("guest"))) continue;
                int starter = table.getJSONArray("served").getInt(0);
                for (var item : page.getJSONArray("harvest")) {
                    var dish = (JSONObject) item;
                    if (dish.getInt("plot") == starter) return dish.getString("crop");
                }
            }
        }
        return "";
    }

    private static int take(List<JSONObject> available, String guest, String familiar) {
        var chosen = available.stream().min(Comparator.comparingInt(dish -> {
            String crop = dish.getString("crop");
            return familiar.equals(crop) ? 0 : FAVORITES.get(guest).contains(crop) ? 1 : 2;
        })).orElseThrow();
        available.remove(chosen);
        return chosen.getInt("plot");
    }

    private static JSONArray either(int a, int b) {
        return new JSONArray().put(Math.min(a, b)).put(Math.max(a, b));
    }

    private static JSONObject order(String guest, JSONArray starter, JSONArray main, JSONArray finish) {
        return new JSONObject().put("guest", guest).put("served", new JSONArray())
                .put("courses", new JSONArray().put(starter).put(main).put(finish));
    }

    private static String open(JSONObject active, String first, JSONArray memories) {
        var orders = active.getJSONArray("orders");
        if (!orders.isEmpty()) {
            if (!orders.getJSONObject(0).getJSONArray("served").isEmpty()) throw changed("已经端菜，不能换先后了");
            if (first.equals(orders.getJSONObject(0).getString("guest"))) throw changed("已经选了这桌先吃");
        }
        String story = active.getString("story");
        var guests = GUESTS.get(story);
        String second = guests.get(1 - guests.indexOf(first));
        var food = new ArrayList<JSONObject>();
        for (var item : active.getJSONArray("harvest")) food.add((JSONObject) item);
        String favorite = "return".equals(story) ? remembered(memories, first) : "";
        String other = "return".equals(story) ? remembered(memories, second) : "";

        // 交替取菜，先造出一定可行的两份菜单 (a,c,e) 和 (b,d,f)，再加备选。
        // 入门留一份点名菜，试菜交叉两道，回头客三道首尾相接。同种作物也按地号区分。
        int a = take(food, first, favorite), b = take(food, second, other);
        int c = take(food, first, favorite), d = take(food, second, other);
        int e = take(food, first, favorite), f = take(food, second, other);
        var front = order(first, either(a, b), either(c, d), either(e, f));
        var back = switch (story) {
            case "swap" -> order(second, either(b, a), new JSONArray().put(d), either(f, e));
            case "taste" -> order(second, either(b, c), either(d, a), either(f, e));
            case "return" -> order(second, either(b, c), either(d, e), either(f, a));
            default -> throw invalid();
        };
        active.put("orders", new JSONArray().put(front).put(back));
        return orders.isEmpty() ? "开席了，两桌客人都点好了菜" : "先后已换，两桌重新点了菜";
    }

    private static boolean canFinish(JSONArray courses, int index, Set<Integer> used) {
        if (index == courses.length()) return true;
        var options = courses.getJSONArray(index);
        for (int i = 0; i < options.length(); i++) {
            int plot = options.getInt(i);
            if (!used.add(plot)) continue;
            if (canFinish(courses, index + 1, used)) return true;
            used.remove(plot);
        }
        return false;
    }

    private static String serve(JSONObject tables, JSONObject active, String guest, JSONObject input, String day) {
        var orders = active.getJSONArray("orders");
        if (orders.isEmpty()) throw changed("请先选一桌开席");
        var used = new HashSet<Integer>();
        var previous = orders.getJSONObject(0).getJSONArray("served");
        for (int i = 0; i < previous.length(); i++) used.add(previous.getInt(i));
        boolean first = used.isEmpty();
        var table = orders.getJSONObject(first ? 0 : 1);
        if (!guest.equals(table.getString("guest"))) throw changed("请按开席顺序端菜");
        var served = new JSONArray();
        for (var field : List.of("starter", "main", "finish")) {
            int plot = integer(input, field, 0, 1, 24);
            var options = table.getJSONArray("courses").getJSONArray(served.length());
            if (!used.add(plot) || !options.toList().contains(plot)) throw changed("这份菜已用过或不在客人的点单里");
            served.put(plot);
        }
        if (first && !canFinish(orders.getJSONObject(1).getJSONArray("courses"), 0, used))
            throw changed("下一桌的菜配不齐了，换一道试试");
        table.put("served", served);
        if (first) return "第一桌端好了，剩下三份留给下一桌";

        // 每段按首桌各留最近一席。回头客按完成顺序查找前两段的头菜。
        var memories = tables.getJSONArray("memories");
        for (int i = 0; i < memories.length(); i++) {
            var page = memories.getJSONObject(i);
            if (page.getString("story").equals(active.getString("story"))
                    && page.getJSONArray("orders").getJSONObject(0).getString("guest").equals(orders.getJSONObject(0).getString("guest"))) {
                memories.remove(i);
                break;
            }
        }
        memories.put(active.put("day", day));
        tables.put("active", JSONObject.NULL);
        return "两桌都吃好啦，这一席已记进夜市手记";
    }
}
