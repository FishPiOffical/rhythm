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

import org.b3log.latke.repository.RepositoryException;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.TownService.conflict;
import static org.b3log.symphony.util.ApiV3WriteInputs.invalid;
import static org.b3log.symphony.util.ApiV3WriteInputs.string;

/** 换班只写本人的小镇。搭子摊负责双方的实际交接，这里只在开摊时读取已出餐的成果。 */
final class TownShift {
    static final List<String> GUESTS = List.of("boat", "post", "herb");
    static final List<String> MAINS = List.of("clear-cup", "pepper-skewer", "kelp-pot");
    static final List<String> SIDES = List.of("soup", "bread", "cake");
    private static final Set<String> LEADS = Set.of("listen", "cook");
    private static final Set<String> ROLES = Set.of("runner", "cook");

    private TownShift() { }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("换班手记异常");
    }

    // 旧摊位只有首次署名和最近一次结单。按菜去重，若有最近一次真正出餐，优先用它。
    private static JSONArray offers(String actor, JSONObject stall) {
        var recent = stall.optJSONObject("shiftOrders");
        var last = stall.optJSONObject("last");
        var recipes = stall.getJSONObject("recipes");
        var result = new JSONArray();
        for (String dish : MAINS) {
            var order = recent == null ? null : recent.optJSONObject(dish);
            if (order == null && last != null && dish.equals(last.opt("dish")) && "served".equals(last.opt("status")))
                order = last;
            if (order == null) order = recipes.optJSONObject(dish);
            if (order == null || !"served".equals(order.opt("status")) || !dish.equals(order.opt("dish"))) continue;
            boolean runner = actor.equals(order.opt("runner")), cook = actor.equals(order.opt("cook"));
            if (runner == cook || !(order.opt(runner ? "cook" : "runner") instanceof String partner)
                    || !partner.matches("[0-9]{1,19}") || !(order.opt("id") instanceof String ticket)
                    || !ticket.matches("[0-9]{1,19}") || !(order.opt("stars") instanceof Integer stars)
                    || stars < 1 || stars > 3) continue;
            result.put(new JSONObject().put("ticket", ticket).put("role", runner ? "runner" : "cook")
                    .put("dish", dish).put("stars", stars));
        }
        return result;
    }

    private static Object claim(String actor, String ticket, TownNeighbors neighbors) throws RepositoryException {
        if (ticket.isEmpty()) return JSONObject.NULL;
        if (!ticket.matches("[0-9]{1,19}")) throw invalid();
        for (var item : offers(actor, neighbors.stall(actor, true))) {
            var offer = (JSONObject) item;
            if (offer.getString("ticket").equals(ticket)) {
                // 只固化本人的分工和菜品，后续换搭子、再开一单均不改变这班的题目。
                return new JSONObject(offer, new String[]{"dish", "role", "stars"});
            }
        }
        throw conflict("这张出餐单已变化，请重新查看双人摊的成果");
    }

    private static void source(JSONObject item) {
        check(item.keySet().equals(Set.of("dish", "role", "stars")));
        check(MAINS.contains(item.getString("dish")) && ROLES.contains(item.getString("role"))
                && item.get("stars") instanceof Integer stars && stars >= 1 && stars <= 3);
    }

    private static String sealKey(JSONObject item) {
        return item.getString("dish") + "/" + item.getString("role");
    }

    private static String recipeKey(JSONObject page) {
        return page.getString("dish") + "/" + page.getString("side");
    }

    private static JSONObject read(JSONObject town) {
        if (!town.has("shift")) return new JSONObject().put("active", JSONObject.NULL)
                .put("pages", new JSONArray()).put("seals", new JSONArray());
        var book = town.getJSONObject("shift");
        check(book.keySet().equals(Set.of("active", "pages", "seals")));
        var seals = book.getJSONArray("seals");
        var pages = book.getJSONArray("pages");
        check(seals.length() <= 6 && pages.length() <= 9);
        var badges = new HashSet<String>();
        for (int i = 0; i < seals.length(); i++) {
            var item = seals.getJSONObject(i);
            source(item);
            check(badges.add(sealKey(item)));
        }
        var seen = new HashSet<String>();
        for (int i = 0; i < pages.length(); i++) {
            var page = pages.getJSONObject(i);
            check(page.keySet().equals(Set.of("dish", "side", "guest", "lead", "day", "source")));
            String day = page.getString("day");
            check(seen.add(recipeKey(page)) && MAINS.contains(page.getString("dish")) && SIDES.contains(page.getString("side"))
                    && LEADS.contains(page.getString("lead")) && GUESTS.contains(page.getString("guest"))
                    && day.length() == 10 && day.equals(LocalDate.parse(day).toString()));
            if (!page.isNull("source")) {
                var origin = page.getJSONObject("source");
                source(origin);
                check(page.getString("dish").equals(origin.getString("dish")) && badges.contains(sealKey(origin)));
            }
        }
        if (!book.isNull("active")) verify(book.getJSONObject("active"));
        return book;
    }

    private static void verify(JSONObject shift) {
        check(shift.keySet().equals(Set.of("lead", "pick", "source", "first", "second", "variant", "passed")));
        String lead = shift.getString("lead");
        check(LEADS.contains(lead) && (lead.equals("listen") ? GUESTS : MAINS).contains(shift.getString("pick")));
        check(ShiftBoard.ORDERS.contains(shift.getString("first")) && ShiftBoard.ORDERS.contains(shift.getString("second")));
        check(shift.get("variant") instanceof Integer n && n >= 0 && n < 6 && shift.get("passed") instanceof Boolean);
        if (!shift.isNull("source")) {
            source(shift.getJSONObject("source"));
            check(feature(shift).getString("dish").equals(shift.getJSONObject("source").getString("dish")));
        }
    }

    private static ShiftBoard board(JSONObject shift) {
        boolean passed = shift.getBoolean("passed");
        return ShiftBoard.draw(shift.getString(passed ? "second" : "first"), shift.getInt("variant"), passed);
    }

    // 沿用原存档校验，只在本人的小镇事务中读取完成记录。
    static JSONArray pages(JSONObject town) {
        return read(town).getJSONArray("pages");
    }

    static JSONObject view(JSONObject town, String actor, JSONObject stall) {
        var book = read(town);
        var result = new JSONObject(book, new String[]{"pages", "seals"}).put("offers", offers(actor, stall));
        if (book.isNull("active")) return result.put("active", JSONObject.NULL);
        var active = book.getJSONObject("active");
        return result.put("active", new JSONObject(active, new String[]{"lead", "pick", "source"})
                .put("first", active.getBoolean("passed") ? active.getString("first") : JSONObject.NULL)
                .put("board", board(active).view()));
    }

    // 第一位是玩家挑的客人或主菜。两种开局分别按「客人、主菜、小食」和「主菜、小食、客人」排三列。
    private static JSONObject feature(JSONObject shift) {
        boolean listen = shift.getString("lead").equals("listen");
        String pick = shift.getString("pick");
        int first = ShiftBoard.at(shift.getString("first"), 0), second = ShiftBoard.at(shift.getString("second"), 0);
        return new JSONObject().put("lead", shift.getString("lead")).put("source", shift.get("source"))
                .put("guest", listen ? pick : GUESTS.get(second)).put("dish", listen ? MAINS.get(first) : pick)
                .put("side", SIDES.get(listen ? second : first));
    }

    private static JSONObject start(JSONObject book, JSONObject input, String actor, TownNeighbors neighbors)
            throws RepositoryException {
        shape(input, "revision", "lead", "pick", "ticket");
        String lead = string(input, "lead", 6, false), pick = string(input, "pick", 16, false);
        boolean listen = lead.equals("listen");
        if (!LEADS.contains(lead) || !(listen ? GUESTS : MAINS).contains(pick)) throw invalid();
        if (!book.isNull("active")) throw conflict("还有一班没有收摊");
        Object proof = claim(actor, string(input, "ticket", 19, false), neighbors);
        String fixed = proof instanceof JSONObject order ? order.getString("dish") : "";
        if (!listen && !fixed.isEmpty() && !fixed.equals(pick)) throw invalid();

        // 在玩家选择的范围内优先补缺页。每次重玩都换一道题，不把进度绑在自然日或好友在线状态上。
        int seed = input.getInt("revision") % 216;
        // 通常一班恰好写三次。避免每次都模三得到同一道小食。
        int turn = seed / 3 + seed % 3;
        int main = listen ? MAINS.indexOf(fixed) : MAINS.indexOf(pick);
        var seen = new HashSet<String>();
        for (var entry : book.getJSONArray("pages")) seen.add(recipeKey((JSONObject) entry));
        int options = main < 0 ? 9 : 3;
        int chosen = turn % options;
        for (int i = 0; i < options; i++) {
            int candidate = (turn + i) % options;
            String dish = MAINS.get(main < 0 ? candidate / 3 : main);
            if (!seen.contains(dish + "/" + SIDES.get(candidate % 3))) {
                chosen = candidate;
                break;
            }
        }
        if (main < 0) main = chosen / 3;
        int side = chosen % 3;
        int variant = (turn + (listen ? 0 : 1)) % 6;
        return new JSONObject().put("lead", lead).put("pick", pick).put("source", proof)
                .put("first", ShiftBoard.startWith(listen ? main : side, seed % 2 == 0))
                .put("second", ShiftBoard.startWith(listen ? side : (seed / 3) % 3, seed % 4 < 2))
                .put("variant", variant).put("passed", false);
    }

    private static void complete(JSONObject book, JSONObject active, long now) {
        var page = feature(active).put("day", GardenWalletService.date(now).toString());
        var pages = book.getJSONArray("pages");
        for (int i = 0; i < pages.length(); i++) {
            if (recipeKey(page).equals(recipeKey(pages.getJSONObject(i)))) {
                pages.remove(i);
                break;
            }
        }
        pages.put(page);
        book.put("active", JSONObject.NULL);
        if (page.isNull("source")) return;
        var origin = page.getJSONObject("source");
        var seals = book.getJSONArray("seals");
        for (int i = 0; i < seals.length(); i++) {
            if (sealKey(origin).equals(sealKey(seals.getJSONObject(i)))) return;
        }
        seals.put(origin);
    }

    static String apply(String action, JSONObject input, JSONObject town, String actor, long now,
                        TownNeighbors neighbors) throws RepositoryException {
        var book = read(town);
        if (action.equals("shift-start")) {
            var active = start(book, input, actor, neighbors);
            town.put("shift", book.put("active", active));
            return "客人到齐了，接手菜单吧";
        }
        if (book.isNull("active")) throw conflict("这一班已经结束，请先开摊");
        if (action.equals("shift-cancel")) {
            shape(input, "revision");
            book.put("active", JSONObject.NULL);
            return "已收起这班菜单，原摊客单和收藏都还在";
        }
        shape(input, "revision", "slots");
        var active = book.getJSONObject("active");
        boolean serve = action.equals("shift-serve");
        if (!serve && !action.equals("shift-pass")) throw invalid();
        if (serve != active.getBoolean("passed")) throw conflict("换班进度已变化，请重新查看");
        if (!board(active).solved(string(input, "slots", 3, false))) throw invalid();
        if (!serve) {
            active.put("passed", true);
            return "菜单已收好，换个位置试试";
        }
        complete(book, active, now);
        return "出餐了，今晚的招牌已收进换班手记";
    }
}
