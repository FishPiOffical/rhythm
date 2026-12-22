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
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.Set;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 一人一本。只保存能再现画面的编号、日期和固定文案选项，不复制昵称、签名、照片地址或原游戏存档。 */
final class TownAlbum {
    private static final Set<String> SNOW = Set.of("rabbit", "cat", "bird");
    private static final Set<String> SEATS = Set.of("pond", "yard", "window");
    private static final Set<String> NOTES = Set.of("home", "bloom", "friends");
    private static final Set<String> RIDES = Set.of("moon-foot", "moon-cart", "sun-foot", "sun-cart");
    private static final Set<String> LETTERS = Set.of("moon-host", "moon-guest", "sun-host", "sun-guest");

    private TownAlbum() { }

    private static ApiV3Exception changed(String text) {
        return new ApiV3Exception(409, "town_changed", text);
    }

    private static boolean validRecipe(String id) {
        int split = id.indexOf('-');
        if (id.startsWith("joint-") || id.startsWith("solo-")) {
            String name = id.substring(split + 1);
            return PartnerStallService.MENU.values().stream().anyMatch(dish -> dish.getLast().equals(name));
        }
        return split < 0 ? HarvestMarket.validDish(id, "") : split < id.length() - 1
                && HarvestMarket.validDish(id.substring(0, split), id.substring(split + 1));
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("冬日画册存档异常");
    }

    private static boolean day(String value) {
        return value.length() == 10 && LocalDate.parse(value).toString().equals(value);
    }

    // 老存档没有画册。只在装订时写入，读档不改变旧进度，也不重新向其他游戏索取旧页。
    static Object view(JSONObject town, long now) {
        if (!town.has("album")) return JSONObject.NULL;
        var a = town.getJSONObject("album");
        validate(a, town.getInt("revision"), now);
        return a;
    }

    private static void validate(JSONObject a, int revision, long now) {
        check(a.keySet().equals(Set.of("edition", "day", "snow", "seat", "note", "spring", "summer", "autumn", "stamp"))
                && a.opt("edition") instanceof Integer version && version > 0 && version <= revision
                && day(a.getString("day")) && SNOW.contains(a.getString("snow"))
                && SEATS.contains(a.getString("seat")) && NOTES.contains(a.getString("note")));
        if (!a.isNull("spring")) {
            var page = a.getJSONObject("spring");
            check(page.keySet().equals(Set.of("route", "day")) && TownService.ROUTES.contains(page.getString("route"))
                    && (page.isNull("day") || day(page.getString("day"))));
        }
        if (!a.isNull("summer")) {
            var page = a.getJSONObject("summer");
            var lamp = page.getString("lamp");
            var wish = page.getString("wish");
            check(page.keySet().equals(Set.of("lamp", "at", "wish"))
                    && (page.opt("at") instanceof Long || page.opt("at") instanceof Integer) && page.getLong("at") > 0 && page.getLong("at") <= now
                    && (RIDES.contains(lamp) && wish.isEmpty() || LETTERS.contains(lamp) && PondStory.WISHES.contains(wish)));
        }
        if (!a.isNull("autumn")) {
            var page = a.getJSONObject("autumn");
            var id = page.getString("recipe");
            var guest = page.getString("guest");
            check(page.keySet().equals(Set.of("recipe", "day", "guest", "stars")) && validRecipe(id)
                    && page.opt("stars") instanceof Integer stars
                    && (id.startsWith("joint-") ? stars >= 1 && stars <= 3 : stars == 0));
            if (id.startsWith("joint-") || id.startsWith("solo-")) check(page.isNull("day") && guest.isEmpty());
            else check(day(page.getString("day")) && HarvestMarket.GUESTS.contains(guest));
        }
        if (!a.isNull("stamp")) {
            var stamp = a.getJSONObject("stamp");
            check(stamp.keySet().equals(Set.of("stop", "day")) && TownService.STOPS.contains(stamp.getString("stop"))
                    && day(stamp.getString("day")));
        }
    }

    static String bind(JSONObject input, JSONObject town, String actor, long now,
                       TownNeighbors neighbors, TownPondService pond) throws RepositoryException {
        shape(input, "revision", "snow", "seat", "note", "route", "lamp", "lampAt", "recipe", "seal");
        var snow = string(input, "snow", 8, false);
        var seat = string(input, "seat", 8, false);
        var note = string(input, "note", 8, false);
        var route = string(input, "route", 8, false);
        var lamp = string(input, "lamp", 16, false);
        long at = longInteger(input, "lampAt", -1, 0, 9_007_199_254_740_991L);
        var recipe = string(input, "recipe", 24, false);
        var seal = string(input, "seal", 12, false);
        if (!SNOW.contains(snow) || !SEATS.contains(seat) || !NOTES.contains(note)
                || !route.isEmpty() && !TownService.ROUTES.contains(route)
                || !lamp.isEmpty() && !RIDES.contains(lamp) && !LETTERS.contains(lamp)
                || lamp.isEmpty() != (at == 0) || at > now || !recipe.isEmpty() && !validRecipe(recipe)
                || !seal.isEmpty() && !TownService.STOPS.contains(seal)) throw invalid();

        var old = view(town, now) instanceof JSONObject saved ? saved : null;
        var pages = new JSONObject().put("snow", snow).put("seat", seat).put("note", note)
                .put("spring", spring(route, actor, neighbors))
                .put("summer", summer(lamp, at, old, actor, pond))
                .put("autumn", autumn(recipe, town, actor, now, neighbors))
                .put("stamp", stamp(seal, town.getJSONArray("stamps")));
        if (old != null && new JSONObject(old, JSONObject.getNames(pages)).similar(pages))
            throw changed("画册已经是这一版了");
        int edition = old == null ? 1 : Math.incrementExact(old.getInt("edition"));
        pages.put("edition", edition).put("day", GardenWalletService.date(now).toString());
        // 来自其他游戏的记录也要通过同一套读档校验，避免写出下一次读不了的画册。
        validate(pages, Math.incrementExact(town.getInt("revision")), now);
        town.put("album", pages);
        return edition == 1 ? "冬日画册装订好了" : "画册已保存为第 " + edition + " 版";
    }

    private static Object spring(String route, String actor, TownNeighbors neighbors) throws RepositoryException {
        if (route.isEmpty()) return JSONObject.NULL;
        var mountain = neighbors.mountain(actor);
        if (mountain != null) {
            for (var item : mountain.getJSONArray("pages")) {
                var page = (JSONObject) item;
                if (!route.equals(page.getString("route"))) continue;
                return new JSONObject().put("route", route).put("day", page.isNull("completedAt")
                        ? JSONObject.NULL : GardenWalletService.date(page.getLong("completedAt")).toString());
            }
        }
        throw changed("还没有这张青竹谷画页");
    }

    private static Object summer(String lamp, long at, JSONObject old, String actor, TownPondService pond)
            throws RepositoryException {
        if (lamp.isEmpty()) return JSONObject.NULL;
        // 再次放同一盏灯会更新池塘手记。改版时可保留已装订的旧页，不能偷偷换成较新的一次。
        var saved = old == null ? null : old.optJSONObject("summer");
        if (saved != null && lamp.equals(saved.getString("lamp")) && at == saved.getLong("at")) return saved;
        boolean letter = LETTERS.contains(lamp);
        for (var item : pond.albumPages(actor, letter)) {
            var page = (JSONObject) item;
            var way = letter ? page.getString("role") : page.getString("car").isEmpty() ? "foot" : "cart";
            if (!lamp.equals(page.getString("color") + "-" + way) || page.getLong("at") != at) continue;
            var wish = letter ? page.getString("wish") : "";
            if (letter) check(PondStory.WISHES.contains(wish));
            return new JSONObject().put("lamp", lamp).put("at", at).put("wish", wish);
        }
        throw changed("池塘手记有变化，请重新选一盏灯");
    }

    private static Object autumn(String id, JSONObject town, String actor, long now, TownNeighbors neighbors)
            throws RepositoryException {
        if (id.isEmpty()) return JSONObject.NULL;
        var entry = new JSONObject().put("recipe", id).put("day", JSONObject.NULL).put("guest", "").put("stars", 0);
        if (id.startsWith("solo-")) {
            for (var dish : town.getJSONArray("recipes")) if (id.equals("solo-" + dish)) return entry;
        } else if (id.startsWith("joint-")) {
            for (var item : neighbors.market(actor, now).getJSONArray("recipes")) {
                var page = (JSONObject) item;
                if (id.equals("joint-" + page.getString("dish"))) return entry.put("stars", page.getInt("stars"));
            }
        } else {
            for (var item : new HarvestMarket(town).view().getJSONArray("pages")) {
                var page = (JSONObject) item;
                var crop = page.getString("crop");
                if (id.equals(page.getString("dish") + (crop.isEmpty() ? "" : "-" + crop)))
                    return entry.put("day", page.getString("day")).put("guest", page.getString("guest"));
            }
        }
        throw changed("请从已做过的菜里挑一道");
    }

    private static Object stamp(String seal, JSONArray stamps) {
        if (seal.isEmpty()) return JSONObject.NULL;
        for (var item : stamps) {
            var stamp = (JSONObject) item;
            if (seal.equals(stamp.getString("stop"))) return new JSONObject(stamp, new String[]{"stop", "day"});
        }
        throw changed("这枚章还没有收集到");
    }
}
