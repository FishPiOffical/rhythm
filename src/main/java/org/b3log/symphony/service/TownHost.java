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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.TownService.conflict;
import static org.b3log.symphony.util.ApiV3WriteInputs.invalid;
import static org.b3log.symphony.util.ApiV3WriteInputs.string;

/** 一日东家只读本人旧席记录。三个位置始终是摆渡婆婆、小邮差、采药人，出餐顺序另存。 */
final class TownHost {
    private static final List<String> GUESTS = HarvestMarket.GUESTS;
    private static final String STREET = "street";

    private record Taste(String snack, String ball) {
        boolean accepts(Object dish) { return snack.equals(dish) || ball.equals(dish); }
    }

    private static final Taste HOT = new Taste("soup", "kelp-pot");
    private static final Taste DRY = new Taste("bread", "pepper-skewer");
    private static final Taste LIGHT = new Taste("cake", "clear-cup");

    private record Table(List<Taste> tastes, String before, String after) {
        boolean acceptsMenu(JSONArray menu) {
            if (menu == null || menu.length() != GUESTS.size()) return false;
            int snacks = 0;
            for (int i = 0; i < menu.length(); i++) {
                var taste = tastes.get(i);
                if (!taste.accepts(menu.get(i))) return false;
                if (taste.snack().equals(menu.get(i))) snacks++;
            }
            return snacks > 0 && snacks < menu.length();
        }

        boolean acceptsOrder(JSONArray order) {
            if (order == null || order.length() != GUESTS.size()) return false;
            for (Object item : order) if (!(item instanceof String)) return false;
            var queue = order.toList();
            return queue.containsAll(GUESTS) && queue.indexOf(before) < queue.indexOf(after);
        }

        // 一桌只约定两人的先后，三人都有机会排在中间。回访者要同口味的另一道菜。
        boolean acceptsReturn(JSONArray menu, JSONArray order, String guest, String dish) {
            if (!order.getString(1).equals(guest)) return false;
            int seat = GUESTS.indexOf(guest);
            return tastes.get(seat).accepts(dish) && !dish.equals(menu.getString(seat));
        }
    }

    private static final Map<String, Table> TABLES = Map.of(
            STREET, new Table(List.of(HOT, DRY, LIGHT), "boat", "post"),
            "boat", new Table(List.of(DRY, LIGHT, HOT), "boat", "herb"),
            "post", new Table(List.of(LIGHT, HOT, DRY), "post", "boat"),
            "herb", new Table(List.of(DRY, HOT, LIGHT), "herb", "post"));

    private TownHost() { }

    private static void check(boolean valid) {
        if (!valid) throw new IllegalStateException("一日东家手记异常");
    }

    private static void validate(JSONObject table, boolean finished) {
        var rules = TABLES.get(table.getString("group"));
        check(rules != null);
        if (finished) {
            check(table.keySet().equals(Set.of("group", "menu", "order", "guest", "dish", "day")));
            String day = table.getString("day");
            check(day.length() == 10 && LocalDate.parse(day).toString().equals(day));
        } else {
            check(table.keySet().equals(Set.of("group", "menu", "order")));
            if (table.isNull("menu")) {
                check(table.isNull("order"));
                return;
            }
        }
        var menu = table.getJSONArray("menu");
        check(rules.acceptsMenu(menu));
        if (!finished && table.isNull("order")) return;
        var order = table.getJSONArray("order");
        check(rules.acceptsOrder(order));
        if (finished) check(rules.acceptsReturn(menu, order, table.getString("guest"), table.getString("dish")));
    }

    private static String key(JSONObject page) {
        return page.getString("group") + "/" + page.getString("guest");
    }

    private static JSONObject read(JSONObject town) {
        if (!town.has("host")) return new JSONObject().put("active", JSONObject.NULL).put("pages", new JSONArray());
        var book = town.getJSONObject("host");
        check(book.keySet().equals(Set.of("active", "pages")));
        int steps = 0;
        if (!book.isNull("active")) {
            var active = book.getJSONObject("active");
            validate(active, false);
            steps = active.isNull("menu") ? 1 : active.isNull("order") ? 2 : 3;
        }
        var pages = book.getJSONArray("pages");
        check(pages.length() <= TABLES.size() * GUESTS.size());
        check(steps + 4 * pages.length() <= town.getInt("revision"));
        var seen = new HashSet<String>();
        String previous = "";
        for (int i = 0; i < pages.length(); i++) {
            var page = pages.getJSONObject(i);
            validate(page, true);
            String day = page.getString("day");
            check(day.compareTo(previous) >= 0 && seen.add(key(page)));
            previous = day;
        }
        return book;
    }

    // 换班手记按菜品更新，旧客可能从中消失。已经开席或写入手记的东家桌仍能继续和重摆。
    private static List<String> known(JSONObject town, JSONObject book) {
        var guests = new HashSet<String>();
        for (var pages : List.of(new HarvestMarket(town).view().getJSONArray("pages"), TownShift.pages(town))) {
            for (int i = 0; i < pages.length(); i++) guests.add(pages.getJSONObject(i).getString("guest"));
        }
        if (!book.isNull("active")) guests.add(book.getJSONObject("active").getString("group"));
        var pages = book.getJSONArray("pages");
        for (int i = 0; i < pages.length(); i++) guests.add(pages.getJSONObject(i).getString("group"));
        return GUESTS.stream().filter(guests::contains).toList();
    }

    static JSONObject view(JSONObject town) {
        var book = read(town);
        return new JSONObject(book, new String[]{"active", "pages"}).put("known", new JSONArray(known(town, book)));
    }

    static JSONArray pages(JSONObject town) {
        return read(town).getJSONArray("pages");
    }

    private static String finish(JSONObject input, JSONObject book, JSONObject active, Table table, long now) {
        shape(input, "revision", "guest", "dish");
        if (active.isNull("order")) throw conflict("先按顺序给三位客人出餐");
        String guest = string(input, "guest", 4, false);
        String dish = string(input, "dish", 16, false);
        if (!table.acceptsReturn(active.getJSONArray("menu"), active.getJSONArray("order"), guest, dish)) throw invalid();

        String day = GardenWalletService.date(now).toString();
        var pages = book.getJSONArray("pages");
        if (!pages.isEmpty() && day.compareTo(pages.getJSONObject(pages.length() - 1).getString("day")) < 0)
            throw conflict("手记日期还未同步，请稍后再试");
        var page = new JSONObject(active, new String[]{"group", "menu", "order"}).put("guest", guest)
                .put("dish", dish).put("day", day);
        String id = key(page);
        for (int i = 0; i < pages.length(); i++) {
            if (id.equals(key(pages.getJSONObject(i)))) {
                pages.remove(i);
                break;
            }
        }
        pages.put(page);
        book.put("active", JSONObject.NULL);
        return "回头客吃到了新花样，这一桌已记入东家手记";
    }

    static String apply(String action, JSONObject input, JSONObject town, long now) {
        var book = read(town);
        if ("host-start".equals(action)) {
            shape(input, "revision", "group");
            String group = string(input, "group", 6, false);
            if (!TABLES.containsKey(group)) throw invalid();
            if (!book.isNull("active")) throw conflict("还有一桌客人，请先招待完或取消");
            if (!STREET.equals(group) && !known(town, book).contains(group)) throw conflict("还没招待过这位老客，请重新选桌");
            var table = new JSONObject().put("group", group).put("menu", JSONObject.NULL).put("order", JSONObject.NULL);
            town.put("host", book.put("active", table));
            return "客人到齐了，为这桌拟份菜单吧";
        }
        if (book.isNull("active")) throw conflict("请先选一桌客人");
        var active = book.getJSONObject("active");
        var table = TABLES.get(active.getString("group"));
        return switch (action) {
            case "host-menu" -> {
                shape(input, "revision", "menu");
                if (!active.isNull("menu")) throw conflict("菜单已经定好了");
                var menu = input.optJSONArray("menu");
                if (!table.acceptsMenu(menu)) throw invalid();
                active.put("menu", new JSONArray(menu.toList()));
                yield "菜单已定，排一排上菜的顺序";
            }
            case "host-serve" -> {
                shape(input, "revision", "order");
                if (active.isNull("menu") || !active.isNull("order")) throw conflict("出餐进度已变化，请再看看这一桌");
                var order = input.optJSONArray("order");
                if (!table.acceptsOrder(order)) throw invalid();
                active.put("order", new JSONArray(order.toList()));
                yield "三份菜都已端出，有位客人又折回来了";
            }
            case "host-return" -> finish(input, book, active, table, now);
            case "host-cancel" -> {
                shape(input, "revision");
                book.put("active", JSONObject.NULL);
                yield "已撤下这一桌，之前的手记都还在";
            }
            default -> throw invalid();
        };
    }
}
