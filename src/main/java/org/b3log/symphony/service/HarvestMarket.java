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
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ParkingRules;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 丰收夜市只占用个人小镇存档。保存最近一晚和每道菜首次端出的那一页。 */
final class HarvestMarket {
    private static final int CART_MS = 60_000;
    private static final int CAR_MS = 30_000;
    private static final List<String> GUESTS = List.of("boat", "post", "herb");
    private static final List<String> DISHES = List.of("soup", "bread", "cake");
    private static final Map<String, List<String>> FLAVORS = Map.of(
            "soup", List.of("", "lettuce", "radish", "tomato"),
            "bread", List.of("", "scallion", "wheat", "goldrice"),
            "cake", List.of("", "rice", "berry", "apple"));

    private int rounds;
    private long openedAt;
    private String car = "";
    private String banner = "";
    private JSONArray served = new JSONArray();
    private final JSONArray pages = new JSONArray();

    HarvestMarket(JSONObject town) {
        if (!town.has("harvest")) return;
        var data = town.getJSONObject("harvest");
        check(data.opt("rounds") instanceof Integer
                && (data.opt("openedAt") instanceof Long || data.opt("openedAt") instanceof Integer));
        rounds = data.getInt("rounds");
        openedAt = data.getLong("openedAt");
        car = data.getString("car");
        banner = data.getString("banner");
        served = data.getJSONArray("served");
        var book = data.getJSONArray("pages");
        check(rounds >= 0 && openedAt > 0 && openedAt <= Long.MAX_VALUE - 2L * CART_MS
                && (car.isEmpty() || ParkingRules.CARS.stream().anyMatch(c -> c.id().equals(car)))
                && served.length() <= GUESTS.size() && (!complete() || rounds > 0) && book.length() <= 12);

        // 第一晚的菜品和客人互不重复。每次上菜至多多出一页，记录损坏时不能凭空解锁。
        int firstNight = rounds == 0 ? served.length() : GUESTS.size();
        long meals = (long) rounds * GUESTS.size() + (complete() ? 0 : served.length());
        check(book.length() >= firstNight && book.length() <= meals);
        var seen = new HashSet<String>();
        for (int i = 0; i < book.length(); i++) {
            var page = book.getJSONObject(i);
            var guest = page.getString("guest");
            var dish = page.getString("dish");
            var crop = page.getString("crop");
            var day = page.getString("day");
            check(GUESTS.contains(guest) && validDish(dish, crop) && seen.add(dish + ":" + crop)
                    && day.length() == 10 && day.equals(LocalDate.parse(day).toString()));
            if (i < firstNight) check(GUESTS.get(i).equals(guest) && DISHES.get(i).equals(dish));
            pages.put(new JSONObject(page, new String[]{"guest", "dish", "crop", "day"}));
        }
        for (int i = 0; i < served.length(); i++) {
            check(seen.contains(dish(i) + ":" + served.getString(i)));
        }
        check(banner.isEmpty() || banners().contains(banner));
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("丰收夜市存档异常");
    }

    private static ApiV3Exception conflict(String message) {
        return new ApiV3Exception(409, "town_changed", message);
    }

    private static boolean validDish(String dish, String crop) {
        return FLAVORS.containsKey(dish) && FLAVORS.get(dish).contains(crop);
    }

    // 收摊后仍能回看当晚，重新出摊才轮换客人和菜单。三晚内每位客人都点过三种菜。
    private boolean complete() { return served.length() == GUESTS.size(); }
    private int rotation() { return (complete() ? rounds - 1 : rounds) % GUESTS.size(); }
    private String guest(int i) { return GUESTS.get((rotation() + i) % GUESTS.size()); }
    private String dish(int i) { return DISHES.get((2 * rotation() + i) % DISHES.size()); }
    private long readyAt(int i) { return openedAt + (long) i * (car.isEmpty() ? CART_MS : CAR_MS); }

    private List<String> banners() {
        var result = new ArrayList<>(GUESTS.subList(0, rounds > 0 ? GUESTS.size() : served.length()));
        var special = new HashSet<String>();
        for (int i = 0; i < pages.length(); i++) {
            var page = pages.getJSONObject(i);
            if (!page.getString("crop").isEmpty()) special.add(page.getString("dish"));
        }
        if (special.size() == DISHES.size()) result.add("koi");
        return result;
    }

    JSONObject view() {
        var result = new JSONObject().put("rounds", rounds).put("pages", pages)
                .put("banner", banner).put("banners", new JSONArray(banners()))
                .put("cartMs", CART_MS).put("carMs", CAR_MS);
        if (openedAt == 0) return result.put("shift", JSONObject.NULL);
        var orders = new JSONArray();
        for (int i = 0; i < GUESTS.size(); i++) {
            // null 表示还没上菜，空字符串表示已端出摊主免费备好的家常菜。
            orders.put(new JSONObject().put("guest", guest(i)).put("dish", dish(i)).put("readyAt", readyAt(i))
                    .put("crop", i < served.length() ? served.getString(i) : JSONObject.NULL));
        }
        return result.put("shift", new JSONObject().put("openedAt", openedAt).put("car", car).put("orders", orders));
    }

    String apply(String action, JSONObject input, JSONObject town, String actor, long now,
                 TownNeighbors neighbors, FarmService farms) throws RepositoryException {
        var message = switch (action) {
            case "harvest-open" -> open(input, town, actor, now, neighbors);
            case "harvest-serve" -> serve(input, actor, now, farms);
            case "harvest-banner" -> hang(input);
            default -> throw invalid();
        };
        town.put("harvest", new JSONObject().put("rounds", rounds).put("openedAt", openedAt)
                .put("car", car).put("served", served).put("pages", pages).put("banner", banner));
        return message;
    }

    private String open(JSONObject input, JSONObject town, String actor, long now, TownNeighbors neighbors)
            throws RepositoryException {
        shape(input, "revision", "car");
        if (openedAt != 0 && !complete()) throw conflict("还有客人没吃上，先忙完这一摊吧");
        car = string(input, "car", 20, false);
        if (!car.isEmpty()) {
            var garage = neighbors.parking(actor);
            var delivery = town.optJSONObject("delivery");
            if (garage == null || !car.equals(garage.getString("id")) || garage.getLong("parkedUntil") != 0
                    || (delivery != null && car.equals(delivery.getString("car"))))
                throw conflict("车还没空，收车后再来或选免费手推车");
        }
        openedAt = now;
        served = new JSONArray();
        return "炉火生好了，第一位客人已到摊前";
    }

    private boolean recorded(String dish, String crop) {
        for (int i = 0; i < pages.length(); i++) {
            var page = pages.getJSONObject(i);
            if (dish.equals(page.getString("dish")) && crop.equals(page.getString("crop"))) return true;
        }
        return false;
    }

    private String serve(JSONObject input, String actor, long now, FarmService farms) throws RepositoryException {
        shape(input, "revision", "guest", "dish", "crop");
        String guest = string(input, "guest", 8, false);
        String dish = string(input, "dish", 8, false);
        String crop = string(input, "crop", 16, false);
        if (!GUESTS.contains(guest) || !validDish(dish, crop)) throw invalid();
        int i = served.length();
        if (openedAt == 0 || complete() || !guest(i).equals(guest)) throw conflict("客人变了，请再看看摊前");
        if (now < readyAt(i)) throw conflict("客人还在路上，请稍等");
        if (!dish(i).equals(dish)) throw new ApiV3Exception(422, "town_recipe", "再听听客人想吃什么吧");
        boolean learned = recorded(dish, crop);
        if (!learned && !crop.isEmpty()) {
            // 首制才核对本人的收成。学会后可照食谱重做，始终由摊主备料，不写回农场。
            var farm = farms.load(actor, now, true);
            if (!farm.opened() || FarmRules.crop(crop).plots() > tier(farm.data()).plots()
                    || farm.data().getJSONObject("stock").getInt(crop) <= 0)
                throw conflict("仓库里没这份收成了，刷新后可改用摊主备料");
        }
        served.put(crop);
        if (complete()) rounds = Math.incrementExact(rounds);
        if (learned) return complete() ? "三位客人都吃好了，今夜收摊" : "熟悉的味道，客人吃得很满意";
        pages.put(new JSONObject().put("guest", guest).put("dish", dish).put("crop", crop)
                .put("day", GardenWalletService.date(now).toString()));
        return complete() ? "今夜收摊，食谱又添一页" : "新口味已记进食谱";
    }

    private String hang(JSONObject input) {
        shape(input, "revision", "banner");
        var next = string(input, "banner", 8, false);
        if (!next.isEmpty() && !GUESTS.contains(next) && !"koi".equals(next)) throw invalid();
        if (banner.equals(next)) throw conflict("摊旗已经是这个样子了");
        if (!next.isEmpty() && !banners().contains(next)) throw conflict("还没收到这面摊旗");
        banner = next;
        return next.isEmpty() ? "摊旗收好了" : "餐车和小院都挂上了新旗";
    }
}
