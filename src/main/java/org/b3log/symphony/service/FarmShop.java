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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.b3log.symphony.service.FarmPuzzleRules.*;
import static org.b3log.symphony.service.FarmRules.changed;
import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 老铺新传。六格只用来称重，两个解都不读写真田、仓库或钱包。 */
final class FarmShop {
    private static final int HISTORY = 6;
    // 格重独立于农场的种价和收成，调整经济也不会让以前的订单失效。
    private static final Map<String, Integer> WEIGHTS = Map.of(
            "scallion", 1, "lettuce", 2, "radish", 3, "tomato", 5, "wheat", 8, "rice", 12);
    private static final List<String> IDS = SEEDS.stream().map(FarmRules.Crop::id).toList();
    private static final Map<Menu, List<Integer>> MENU = buildMenu();
    private static final int TOTAL = MENU.values().stream().mapToInt(List::size).sum();

    private FarmShop() { }

    private record Menu(int kinds, int a, int b) {
        boolean fits(Layout row) {
            return row.plots() == SIZE && row.kinds() == kinds && row.amounts().get(a) > 0 && row.amounts().get(b) > 0;
        }

        String key() { return kinds + ":" + IDS.get(a) + ":" + IDS.get(b); }

        JSONObject view() {
            return new JSONObject().put("kinds", kinds).put("pair", new JSONArray().put(IDS.get(a)).put(IDS.get(b)));
        }
    }

    private static int weigh(Layout row) {
        int total = 0;
        for (int i = 0; i < IDS.size(); i++) total += row.amounts().get(i) * WEIGHTS.get(IDS.get(i));
        return total;
    }

    // 每个配比只出现一次。只允许至少两种配比能凑出的重量，不把摆放顺序当成新解。
    private static Map<Menu, List<Integer>> buildMenu() {
        var rows = sixPlots();
        var result = new LinkedHashMap<Menu, List<Integer>>();
        for (int kinds = 3; kinds <= 5; kinds++) {
            for (int a = 0; a < IDS.size(); a++) {
                for (int b = a + 1; b < IDS.size(); b++) {
                    var menu = new Menu(kinds, a, b);
                    var ways = new TreeMap<Integer, Integer>();
                    for (var row : rows) if (menu.fits(row)) ways.merge(weigh(row), 1, Integer::sum);
                    var totals = ways.keySet().stream().filter(n -> ways.get(n) >= 2).toList();
                    if (!totals.isEmpty()) result.put(menu, totals);
                }
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private record Order(Menu menu, int total) {
        static Order read(JSONObject obj) {
            var pair = obj.optJSONArray("pair");
            if (pair == null || pair.length() != 2 || !(pair.opt(0) instanceof String x)
                    || !(pair.opt(1) instanceof String y)) throw invalid();
            int a = IDS.indexOf(x), b = IDS.indexOf(y);
            var menu = new Menu(integer(obj, "kinds", 0, 3, 5), Math.min(a, b), Math.max(a, b));
            int total = integer(obj, "total", 0, 1, 72);
            if (!MENU.getOrDefault(menu, List.of()).contains(total)) throw invalid();
            return new Order(menu, total);
        }

        Layout answer(JSONObject counts) {
            var row = layout(counts);
            if (!menu.fits(row) || weigh(row) != total) throw invalid();
            return row;
        }

        JSONObject view() { return menu.view().put("total", total); }
    }

    private static JSONObject book(JSONObject farm) {
        if (!farm.has("oldShop")) return new JSONObject().put("done", new JSONObject()).put("pages", new JSONArray());
        var book = farm.getJSONObject("oldShop");
        check(book.getJSONArray("pages").length() <= HISTORY);
        return book;
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("老铺订单记录异常");
    }

    // 每组只记称过的重量。全部收齐也只有 45 组，不随重玩次数增长。
    private static List<Integer> completed(JSONObject done, Menu menu) {
        String id = menu.key();
        if (!done.has(id)) return List.of();
        var list = done.getJSONArray(id);
        var allowed = MENU.get(menu);
        check(!list.isEmpty() && list.length() <= allowed.size());
        var values = new ArrayList<Integer>();
        for (Object item : list) {
            check(item instanceof Integer && allowed.contains(item) && !values.contains(item));
            values.add((Integer) item);
        }
        return values;
    }

    static JSONObject summary(JSONObject farm) {
        var book = book(farm);
        var done = book.getJSONObject("done");
        int count = 0, groups = 0;
        for (var menu : MENU.keySet()) {
            if (!done.has(menu.key())) continue;
            count += completed(done, menu).size();
            groups++;
        }
        check(groups == done.length());
        String stage = !book.has("active") ? "choose" : book.getJSONObject("active").has("first") ? "second" : "first";
        return new JSONObject().put("completed", count).put("total", TOTAL).put("stage", stage);
    }

    static JSONObject view(JSONObject farm) {
        var book = book(farm);
        var done = book.getJSONObject("done");
        var menu = new JSONArray();
        int groups = 0;
        for (var entry : MENU.entrySet()) {
            var key = entry.getKey();
            var solved = completed(done, key);
            if (!solved.isEmpty()) groups++;
            menu.put(key.view().put("totals", new JSONArray(entry.getValue())).put("done", new JSONArray(solved)));
        }
        check(groups == done.length());
        var result = new JSONObject().put("weights", new JSONObject(WEIGHTS)).put("menu", menu).put("pages", pages(farm));
        if (!book.has("active")) return result.put("active", JSONObject.NULL);
        var active = book.getJSONObject("active");
        var order = Order.read(active);
        return result.put("active", order.view().put("first", active.has("first")
                ? order.answer(active.getJSONObject("first")).counts() : JSONObject.NULL));
    }

    // 小展复用双解核验，不为取手记生成整本订单目录。
    static JSONArray pages(JSONObject farm) {
        var book = book(farm);
        var done = book.getJSONObject("done");
        var pages = new JSONArray();
        for (Object obj : book.getJSONArray("pages")) {
            var page = (JSONObject) obj;
            var order = Order.read(page);
            var first = order.answer(page.getJSONObject("first"));
            var second = order.answer(page.getJSONObject("second"));
            check(!first.equals(second) && completed(done, order.menu).contains(order.total));
            pages.put(order.view().put("first", first.counts()).put("second", second.counts())
                    .put("day", LocalDate.parse(page.getString("day")).toString()));
        }
        return pages;
    }

    static String apply(String action, JSONObject input, JSONObject farm, long now) {
        var book = book(farm);
        if ("shop-start".equals(action)) {
            shape(input, "revision", "kinds", "pair", "total");
            if (book.has("active")) throw changed("先完成或撤下手上的订单");
            var order = Order.read(input);
            farm.put("oldShop", book.put("active", order.view()));
            return "订单已挂好，试排第一种配比吧";
        }
        if (!book.has("active")) throw changed("请先给老铺出一道题");
        if ("shop-leave".equals(action)) {
            shape(input, "revision");
            book.remove("active");
            return "本单已撤下，完成的手记仍在";
        }
        shape(input, "revision", "counts");
        var active = book.getJSONObject("active");
        var order = Order.read(active);
        if ("shop-first".equals(action)) {
            if (active.has("first")) throw changed("第一解已经记下，请换一种配比");
            active.put("first", order.answer(input.optJSONObject("counts")).counts());
            return "第一解已记下，再配出一样的分量";
        }
        if (!"shop-finish".equals(action)) throw invalid();
        if (!active.has("first")) throw changed("请先交第一解");
        var first = order.answer(active.getJSONObject("first"));
        var second = order.answer(input.optJSONObject("counts"));
        if (first.equals(second)) throw invalid();
        var done = book.getJSONObject("done");
        var solved = completed(done, order.menu);
        if (!solved.contains(order.total)) done.put(order.menu.key(), new JSONArray(solved).put(order.total));
        var pages = book.getJSONArray("pages");
        for (int i = 0; i < pages.length(); i++) {
            if (Order.read(pages.getJSONObject(i)).equals(order)) {
                pages.remove(i);
                break;
            }
        }
        if (pages.length() == HISTORY) pages.remove(0);
        pages.put(order.view().put("first", first.counts()).put("second", second.counts())
                .put("day", GardenWalletService.date(now).toString()));
        book.remove("active");
        return "两种配比都称准了，已收入老铺手记";
    }
}
