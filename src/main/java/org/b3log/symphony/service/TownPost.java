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
import org.b3log.symphony.util.ParkingRules;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.TownService.conflict;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 两岸通邮。口信与收信人均为游戏角色。只在本人的小镇存档里盖戳和收信。 */
final class TownPost {
    // 每位寄信人有三封口信，收信范围是该组的三位街坊。
    private record Letter(String id, String recipient) { }
    private static final List<Letter> NOTES = List.of(
            new Letter("lantern", "maker"), new Letter("reed", "sailor"), new Letter("swallow", "kite"),
            new Letter("patch", "tailor"), new Letter("color", "painter"), new Letter("sequel", "teller"),
            new Letter("spring", "picker"), new Letter("glaze", "potter"), new Letter("song", "musician"));
    private static final List<String> BANKS = List.of("west", "east");

    private TownPost() { }

    private static int index(String id) {
        for (int i = 0; i < NOTES.size(); i++) if (NOTES.get(i).id().equals(id)) return i;
        return -1;
    }

    private static boolean candidate(int index, String recipient) {
        int first = index - index % 3;
        return NOTES.subList(first, first + 3).stream().anyMatch(note -> note.recipient().equals(recipient));
    }

    private static void check(boolean valid) {
        if (!valid) throw new IllegalStateException("两岸通邮记录异常");
    }

    private static boolean byCar(JSONObject item) {
        String car = item.getString("car");
        check(car.isEmpty() || ParkingRules.CARS.stream().anyMatch(model -> model.id().equals(car)));
        return !car.isEmpty();
    }

    private static PostRoad road(JSONObject trip, int bank) {
        return PostRoad.draw(trip.getInt("number"), byCar(trip), bank == 1);
    }

    // 路图编号只在开局时产生。以后按该编号恢复，不能随其他小镇操作或车辆状态变化。
    private static JSONObject journey(JSONObject trip) {
        check(trip.keySet().equals(Set.of("letter", "car", "number", "stamps", "misses")));
        int index = index(trip.getString("letter"));
        check(index >= 0 && trip.get("number") instanceof Integer number && number >= 0 && number < 9000);
        var stamps = trip.getJSONArray("stamps");
        var misses = trip.getJSONArray("misses");
        check(stamps.length() <= 2 && (misses.isEmpty() || stamps.length() == 2) && misses.length() <= 2);
        var seen = new HashSet<String>();
        for (int i = 0; i < misses.length(); i++) {
            String id = misses.getString(i);
            check(candidate(index, id) && !NOTES.get(index).recipient().equals(id) && seen.add(id));
        }
        var banks = new JSONArray();
        for (int i = 0; i < 2; i++) {
            var board = road(trip, i);
            boolean sealed = i < stamps.length();
            var tiles = sealed ? stamps.getString(i) : board.tiles();
            if (sealed) check(board.connected(tiles));
            banks.put(board.view(tiles));
        }
        return new JSONObject(trip, new String[]{"letter", "car", "misses"})
                .put("banks", banks).put("stamps", stamps.length());
    }

    private static JSONObject read(JSONObject town) {
        if (!town.has("post")) return new JSONObject().put("active", JSONObject.NULL).put("letters", new JSONArray());
        var book = town.getJSONObject("post");
        check(book.keySet().equals(Set.of("active", "letters")));
        var letters = book.getJSONArray("letters");
        check(letters.length() <= NOTES.size() * 2);
        var seen = new HashSet<String>();
        for (int i = 0; i < letters.length(); i++) {
            var page = letters.getJSONObject(i);
            check(page.keySet().equals(Set.of("letter", "car", "day")));
            String id = page.getString("letter"), day = page.getString("day");
            check(index(id) >= 0 && seen.add(id + "/" + byCar(page))
                    && day.length() == 10 && day.equals(LocalDate.parse(day).toString()));
        }
        return book;
    }

    // 优先上次驾驶的车。它在停车或配送时，再找一辆空闲车，不改默认车型。
    private static JSONObject idleCar(JSONObject town, TownNeighbors.Garage garage) {
        String last = garage.lastId();
        if (last.isEmpty()) return null;
        var delivery = town.optJSONObject("delivery");
        String assigned = delivery == null ? "" : delivery.getString("car");
        if (garage.parkedUntil() == 0 && !last.equals(assigned)) return garage.vehicle(last);
        for (int i = 0; i < garage.cars().length(); i++) {
            String id = garage.cars().getString(i);
            if (!id.equals(last) && !id.equals(assigned)) return garage.vehicle(id);
        }
        return null;
    }

    // 沿用原存档校验，只在本人的小镇事务中读取完成记录。
    static JSONArray letters(JSONObject town) {
        return read(town).getJSONArray("letters");
    }

    static JSONObject view(JSONObject town, TownNeighbors.Garage garage) {
        var book = read(town);
        var car = idleCar(town, garage);
        return new JSONObject().put("idleCar", car == null ? JSONObject.NULL : car)
                .put("letters", book.getJSONArray("letters")).put("active",
                book.isNull("active") ? JSONObject.NULL : journey(book.getJSONObject("active")));
    }

    static String apply(String action, JSONObject input, JSONObject town, String actor, long now,
                        TownNeighbors neighbors) throws RepositoryException {
        var book = read(town);
        if (action.equals("post-start")) {
            shape(input, "revision", "letter", "car");
            if (!book.isNull("active")) throw conflict("还有一封口信在路上，请先送到或退回");
            String letter = string(input, "letter", 16, false), car = string(input, "car", 20, false);
            int index = index(letter);
            if (index < 0) throw invalid();
            if (!car.isEmpty()) {
                // 只有出发这一步需要确认本人当前用车，锁随本次事务释放，不建立停车或配送记录。
                var available = idleCar(town, neighbors.garage(actor, true));
                if (available == null || !car.equals(available.getString("id")))
                    throw conflict("驿车暂不可用，请刷新后改走石桥，或先去收车、处理配送");
            }
            int number = (int) ((town.getInt("revision") * 5L + index * 2) % 9000);
            var trip = new JSONObject().put("letter", letter).put("car", car).put("number", number)
                    .put("stamps", new JSONArray()).put("misses", new JSONArray());
            town.put("post", book.put("active", trip));
            return car.isEmpty() ? "收好口信，沿石桥去东岸" : "驿车出发了，车库仍可用";
        }
        if (book.isNull("active")) throw conflict("请先接一封口信");
        var trip = book.getJSONObject("active");
        journey(trip);
        if (action.equals("post-cancel")) {
            shape(input, "revision");
            book.put("active", JSONObject.NULL);
            return "口信已交还，收过的回信都还在";
        }
        var stamps = trip.getJSONArray("stamps");
        if (action.equals("post-stamp")) {
            shape(input, "revision", "bank", "tiles");
            int bank = BANKS.indexOf(string(input, "bank", 8, false));
            if (bank < 0) throw invalid();
            if (bank != stamps.length()) throw conflict("请按西岸、东岸的顺序盖戳");
            String tiles = string(input, "tiles", 6, false);
            if (!road(trip, bank).connected(tiles)) throw invalid();
            stamps.put(tiles);
            return bank == 0 ? "西岸戳已盖好，接着去东岸" : "两岸已通，找找收信人";
        }
        if (!action.equals("post-give")) throw invalid();
        shape(input, "revision", "recipient");
        if (stamps.length() != 2) throw conflict("两岸的邮戳还没盖齐");
        int index = index(trip.getString("letter"));
        String recipient = string(input, "recipient", 16, false);
        if (!candidate(index, recipient)) throw invalid();
        if (!NOTES.get(index).recipient().equals(recipient)) {
            var misses = trip.getJSONArray("misses");
            if (misses.toList().contains(recipient)) throw conflict("已经问过这位街坊了");
            misses.put(recipient);
            return "这位街坊给了你一条新线索";
        }
        // 同一口信的两条邮路分别留存最新回信。换车重送也不会增加上限。
        var letters = book.getJSONArray("letters");
        for (int i = 0; i < letters.length(); i++) {
            var previous = letters.getJSONObject(i);
            if (trip.getString("letter").equals(previous.getString("letter")) && byCar(trip) == byCar(previous)) {
                letters.remove(i);
                break;
            }
        }
        letters.put(new JSONObject(trip, new String[]{"letter", "car"}).put("day", GardenWalletService.date(now).toString()));
        book.put("active", JSONObject.NULL);
        return "口信送到了，拆开回信看看吧";
    }
}
