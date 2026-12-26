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
import java.util.concurrent.ThreadLocalRandom;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.TownService.conflict;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 三站导游只存本人选的行程、风铃进度和画页编号。不代盖章，不记录坐标或同行者。 */
final class TownGuide {
    private static final int HISTORY = 6;
    private static final List<String> NOTES = List.of("WLB", "WBL", "LWB", "LBW", "BWL", "BLW");
    private static final List<String> CUTS = List.of("012", "021", "102", "120", "201", "210");

    private TownGuide() { }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("小镇导游手记异常");
    }

    private static boolean threeStops(JSONArray stops) {
        if (stops == null || stops.length() != 3) return false;
        var seen = new HashSet<String>();
        for (var stop : stops) {
            if (!(stop instanceof String id) || !TownService.STOPS.contains(id) || !seen.add(id)) return false;
        }
        return true;
    }

    private static String key(JSONArray stops) {
        return stops.getString(0) + "/" + stops.getString(1) + "/" + stops.getString(2);
    }

    private static void validatePage(JSONObject row) {
        check(threeStops(row.getJSONArray("stops")) && TownService.ROUTES.contains(row.getString("page"))
                && row.get("borrowed") instanceof Boolean && row.get("detail") instanceof Integer n && n >= 0 && n < 3);
    }

    // 旧小镇没有导游字段，仅读取时不落库。只接受当初写入的白名单字段，防止坏档被当作新玩家。
    private static JSONObject read(JSONObject town) {
        if (!town.has("guide")) return new JSONObject().put("active", JSONObject.NULL)
                .put("done", new JSONArray()).put("pages", new JSONArray());
        var book = town.getJSONObject("guide");
        check(book.keySet().equals(Set.of("active", "done", "pages")));
        var done = book.getJSONArray("done");
        var pages = book.getJSONArray("pages");
        check(done.length() <= 120 && pages.length() == Math.min(done.length(), HISTORY));
        var paths = new HashSet<String>();
        for (int i = 0; i < done.length(); i++) {
            var stops = done.getJSONArray(i);
            check(threeStops(stops) && paths.add(key(stops)));
        }
        for (int i = 0; i < pages.length(); i++) {
            var page = pages.getJSONObject(i);
            check(page.keySet().equals(Set.of("stops", "page", "borrowed", "detail", "found", "day")));
            validatePage(page);
            var stops = page.getJSONArray("stops");
            String day = page.getString("day");
            check(paths.remove(key(stops)) && stops.toList().contains(page.getString("found"))
                    && day.length() == 10 && LocalDate.parse(day).toString().equals(day));
        }
        if (!book.isNull("active")) {
            var trip = book.getJSONObject("active");
            check(trip.keySet().equals(Set.of("stops", "page", "borrowed", "detail", "cuts", "signals", "heard")));
            validatePage(trip);
            check(CUTS.contains(trip.getString("cuts")) && trip.get("heard") instanceof Integer n && n >= 0 && n <= 3);
            var signals = trip.getJSONArray("signals");
            check(signals.length() == 3);
            for (int i = 0; i < 3; i++) {
                String signal = signals.getString(i);
                check(signal.length() == (i < 2 ? 2 : 3) && NOTES.stream().anyMatch(notes -> notes.startsWith(signal)));
            }
        }
        return book;
    }

    static JSONObject view(JSONObject town) {
        var book = read(town);
        var result = new JSONObject(book, new String[]{"done", "pages"});
        if (book.isNull("active")) return result.put("active", JSONObject.NULL);
        var trip = book.getJSONObject("active");
        int heard = trip.getInt("heard");
        var marks = new JSONArray();
        for (int i = 0; i < heard; i++) marks.put(trip.getString("cuts").charAt(i) - '0');
        return result.put("active", new JSONObject(trip, new String[]{"stops", "page", "borrowed"})
                .put("marks", marks)
                .put("signal", heard < 3 ? trip.getJSONArray("signals").get(heard) : JSONObject.NULL)
                .put("detail", heard == 3 ? trip.get("detail") : JSONObject.NULL));
    }

    private static JSONObject start(JSONObject input, String actor, TownNeighbors neighbors) throws RepositoryException {
        shape(input, "revision", "stops", "page", "borrowed");
        var stops = input.optJSONArray("stops");
        String page = string(input, "page", 4, false);
        boolean borrowed = bool(input, "borrowed", false);
        if (!threeStops(stops) || !TownService.ROUTES.contains(page)) throw invalid();

        // 出发时只认本人青竹谷的真实首游画页。中途收齐新画页不会把本次借阅变成个人收藏。
        var mountain = neighbors.mountain(actor);
        var pages = mountain == null ? new JSONArray() : mountain.getJSONArray("pages");
        boolean owns = false;
        for (var item : pages) if (page.equals(((JSONObject) item).getString("route"))) owns = true;
        if (borrowed ? !pages.isEmpty() : !owns) throw conflict("可用的画页有变化，请重新选一张");

        // 开局便排好三串风铃和三处画面。把题面保存在本局里，刷新、重试时不会重抽。
        var random = ThreadLocalRandom.current();
        var signals = new JSONArray();
        for (int i = 0; i < 3; i++) {
            String notes = NOTES.get(random.nextInt(NOTES.size()));
            signals.put(i < 2 ? notes.substring(0, 2) : notes);
        }
        return new JSONObject().put("stops", new JSONArray(stops.toList())).put("page", page).put("borrowed", borrowed)
                .put("cuts", CUTS.get(random.nextInt(CUTS.size()))).put("detail", random.nextInt(3))
                .put("signals", signals).put("heard", 0);
    }

    private static String ring(JSONObject input, JSONObject trip) {
        shape(input, "revision", "stop", "tones");
        int heard = trip.getInt("heard");
        if (heard == 3) throw conflict("三站风铃已齐，可以看画寻访了");
        String stop = string(input, "stop", 8, false);
        String signal = trip.getJSONArray("signals").getString(heard);
        // 第一站顺着敲，第二站倒着敲，第三站从中间起、最后补第一声。
        String expected = switch (heard) {
            case 0 -> signal;
            case 1 -> new StringBuilder(signal).reverse().toString();
            default -> signal.substring(1) + signal.charAt(0);
        };
        if (!trip.getJSONArray("stops").getString(heard).equals(stop)
                || !expected.equals(string(input, "tones", 3, false))) throw invalid();
        trip.put("heard", heard + 1);
        return heard == 2 ? "画签齐了，找找画中那一处" : "风铃响了，收好这张画签";
    }

    private static String finish(JSONObject input, JSONObject book, JSONObject trip, long now) {
        shape(input, "revision", "stop");
        if (trip.getInt("heard") != 3) throw conflict("请先收齐三张画签");
        String stop = string(input, "stop", 8, false);
        var stops = trip.getJSONArray("stops");
        int index = trip.getString("cuts").indexOf('0' + trip.getInt("detail"));
        if (!stops.getString(index).equals(stop)) throw invalid();

        var done = book.getJSONArray("done");
        var pages = book.getJSONArray("pages");
        String id = key(stops);
        boolean first = true;
        for (int i = 0; i < done.length(); i++) {
            if (id.equals(key(done.getJSONArray(i)))) {
                first = false;
                break;
            }
        }
        if (first) done.put(stops);
        for (int i = 0; i < pages.length(); i++) {
            if (id.equals(key(pages.getJSONObject(i).getJSONArray("stops")))) {
                pages.remove(i);
                break;
            }
        }
        if (pages.length() == HISTORY) pages.remove(0);
        pages.put(new JSONObject(trip, new String[]{"stops", "page", "borrowed", "detail"})
                .put("found", stop).put("day", GardenWalletService.date(now).toString()));
        book.put("active", JSONObject.NULL);
        return first ? "又带街坊走通了一条路" : "重游的风景已记在这条路上";
    }

    static String apply(String action, JSONObject input, JSONObject town, String actor, long now,
                        TownNeighbors neighbors) throws RepositoryException {
        var book = read(town);
        if ("guide-start".equals(action)) {
            if (!book.isNull("active")) throw conflict("请先走完或取消当前行程");
            book.put("active", start(input, actor, neighbors));
            town.put("guide", book);
            return "路线选好了，带街坊去第一站吧";
        }
        if (book.isNull("active")) throw conflict("请先选好三站出发");
        var trip = book.getJSONObject("active");
        return switch (action) {
            case "guide-ring" -> ring(input, trip);
            case "guide-find" -> finish(input, book, trip, now);
            case "guide-cancel" -> {
                shape(input, "revision");
                book.put("active", JSONObject.NULL);
                yield "本次带路已取消，走过的路线还在";
            }
            default -> throw invalid();
        };
    }
}
