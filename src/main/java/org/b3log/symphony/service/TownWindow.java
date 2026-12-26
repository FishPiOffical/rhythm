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
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.TownService.conflict;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 窗前小展。只抄录本人真实纪念的编号、日期。游戏街坊的回信保存在小镇内，不投递消息。 */
final class TownWindow {
    private static final Pattern PIECE = Pattern.compile(
            "stamp-(home|farm|valley|pond|delivery|market)|supper-(table|takeout)-[123]"
            + "|trail-(basket|letter|rain)-(track|ask)-(walk|pet)"
            + "|tables-(swap-(boat|post)|taste-(post|herb)|return-(herb|boat))");
    private static final Set<String> NOTES = Set.of("thanks", "invite");
    private static final Map<String, String> SOUNDS = Map.of(
            "farm", "wheel", "delivery", "hooves", "market", "wok", "pond", "oar", "valley", "leaves");

    // 先循同一股风到岔路，再从两种声音里选一股。最后一站决定谁收画。
    private record Fork(String start, String left, String leftEnd, String right, String rightEnd) {
        List<String> next(JSONArray steps) {
            return switch (steps.length()) {
                case 0 -> List.of(start);
                case 1 -> List.of(left, right);
                case 2 -> List.of(left.equals(steps.getString(1)) ? leftEnd : rightEnd);
                default -> List.of();
            };
        }
    }

    private static final Map<String, Fork> WINDS = Map.of(
            "wheat", new Fork("farm", "valley", "delivery", "market", "pond"),
            "wave", new Fork("pond", "farm", "valley", "market", "delivery"),
            "lantern", new Fork("market", "farm", "pond", "delivery", "valley"));

    private TownWindow() { }

    private static List<String> next(JSONObject run) {
        return WINDS.get(run.getString("ribbon")).next(run.getJSONArray("steps"));
    }

    private static void check(boolean valid) {
        if (!valid) throw new IllegalStateException("窗前小展存档异常");
    }

    private static boolean isDay(String day) {
        return day.length() == 10 && LocalDate.parse(day).toString().equals(day);
    }

    private static void validate(JSONObject exhibit, boolean finished) {
        var piece = exhibit.getString("piece");
        var from = exhibit.getString("fromDay");
        var fork = WINDS.get(exhibit.getString("ribbon"));
        check(PIECE.matcher(piece).matches() && fork != null
                && (piece.startsWith("supper-") ? from.isEmpty() : isDay(from)));
        var walked = new JSONArray();
        for (var step : exhibit.getJSONArray("steps")) {
            check(step instanceof String stop && fork.next(walked).contains(stop));
            walked.put(step);
        }
        if (finished) {
            check(exhibit.keySet().equals(Set.of("piece", "fromDay", "ribbon", "steps", "day", "note"))
                    && walked.length() == 3 && isDay(exhibit.getString("day"))
                    && NOTES.contains(exhibit.getString("note")));
        } else {
            var miss = exhibit.getString("miss");
            check(exhibit.keySet().equals(Set.of("piece", "fromDay", "ribbon", "steps", "miss"))
                    && (miss.isEmpty() || next(exhibit).stream().anyMatch(stop -> SOUNDS.get(stop).equals(miss))));
        }
    }

    private static String letterKey(JSONObject exhibit) {
        return exhibit.getJSONArray("steps").getString(2) + "/" + exhibit.getString("note");
    }

    // 旧存档不做写入。回信每位街坊、每种题字只保留最近一张。
    private static JSONObject read(JSONObject town) {
        if (!town.has("window")) return new JSONObject().put("active", JSONObject.NULL).put("letters", new JSONArray());
        var window = town.getJSONObject("window");
        check(window.keySet().equals(Set.of("active", "letters")));
        if (!window.isNull("active")) validate(window.getJSONObject("active"), false);
        var keys = new HashSet<String>();
        var letters = window.getJSONArray("letters");
        check(letters.length() <= 6 && (letters.length() > 0 || !window.isNull("active")));
        for (int i = 0; i < letters.length(); i++) {
            var letter = letters.getJSONObject(i);
            validate(letter, true);
            check(keys.add(letterKey(letter)));
        }
        return window;
    }

    private static JSONArray suppers(JSONObject farm) {
        var opened = FerrySupper.read(farm).getJSONObject("opened");
        var result = new JSONArray();
        for (String route : List.of("takeout", "table")) {
            if (!opened.has(route)) continue;
            var menu = opened.getJSONObject(route);
            check(menu.opt("round") instanceof Integer round && round >= 1 && round <= 3);
            result.put("supper-" + route + "-" + menu.getInt("round"));
        }
        return result;
    }

    // 沿用原存档校验，只在本人的小镇事务中读取完成记录。
    static JSONArray letters(JSONObject town) {
        return read(town).getJSONArray("letters");
    }

    static JSONObject view(JSONObject town, JSONObject farm) {
        var window = read(town);
        var result = new JSONObject(window, new String[]{"letters", "active"}).put("suppers", suppers(farm));
        if (!window.isNull("active")) {
            var active = window.getJSONObject("active");
            var sounds = next(active).stream().map(SOUNDS::get).toList();
            result.put("active", new JSONObject(active, new String[]{"piece", "fromDay", "ribbon", "steps", "miss"})
                    .put("sounds", new JSONArray(sounds)));
        }
        return result;
    }

    private static String sourceDay(JSONObject input, String id, JSONObject town, String actor, long now,
                                    FarmService farms, TownPondService pond) throws RepositoryException {
        if (id.startsWith("stamp-")) {
            shape(input, "revision", "piece", "ribbon");
            for (var record : town.getJSONArray("stamps")) {
                var stamp = (JSONObject) record;
                if (id.equals("stamp-" + stamp.getString("stop"))) return stamp.getString("day");
            }
        } else if (id.startsWith("trail-")) {
            shape(input, "revision", "piece", "ribbon", "pondRevision");
            int revision = integer(input, "pondRevision", -1, 1, Integer.MAX_VALUE);
            for (var record : pond.windowPages(actor, revision)) {
                var page = (JSONObject) record;
                String key = "trail-" + page.getString("story") + "-" + page.getString("route")
                        + (page.getString("petId").isEmpty() ? "-walk" : "-pet");
                if (id.equals(key)) {
                    check(page.getJSONArray("steps").length() == 3 && page.getLong("at") > 0 && page.getLong("at") <= now);
                    return GardenWalletService.date(page.getLong("at")).toString();
                }
            }
        } else {
            shape(input, "revision", "piece", "ribbon", "farmRevision");
            var farm = farms.load(actor, now, true);
            if (!farm.opened() || farm.revision() != integer(input, "farmRevision", -1, 1, Integer.MAX_VALUE))
                throw conflict("农场已有变化，请刷新后重新挑选");
            // 旧开张菜单只有第几茬，没有日期。不能用布展日充当开张日。
            if (id.startsWith("supper-")) {
                if (suppers(farm.data()).toList().contains(id)) return "";
            } else {
                for (var record : HarvestTables.view(farm.data()).getJSONArray("memories")) {
                    var seat = (JSONObject) record;
                    var orders = seat.getJSONArray("orders");
                    if (id.equals("tables-" + seat.getString("story") + "-" + orders.getJSONObject(0).getString("guest"))) {
                        check(orders.length() == 2 && orders.getJSONObject(0).getJSONArray("served").length() == 3
                                && orders.getJSONObject(1).getJSONArray("served").length() == 3);
                        return seat.getString("day");
                    }
                }
            }
        }
        throw conflict("还没有这份回忆，请刷新后选一件已收集的展品");
    }

    static String apply(String action, JSONObject input, JSONObject town, String actor, long now,
                        FarmService farms, TownPondService pond) throws RepositoryException {
        var window = read(town);
        if ("window-show".equals(action)) {
            var piece = string(input, "piece", 32, false);
            var ribbon = string(input, "ribbon", 8, false);
            if (!PIECE.matcher(piece).matches() || !WINDS.containsKey(ribbon)) throw invalid();
            var from = sourceDay(input, piece, town, actor, now, farms, pond);
            var exhibit = new JSONObject().put("piece", piece).put("fromDay", from).put("ribbon", ribbon)
                    .put("steps", new JSONArray()).put("miss", "");
            validate(exhibit, false);
            town.put("window", window.put("active", exhibit));
            return "展品摆好了，一阵风吹响了窗前的铃铛";
        }
        var active = window.optJSONObject("active");
        if (active == null) throw conflict("请先在窗前摆一件回忆");
        return switch (action) {
            case "window-step" -> step(active, input);
            case "window-mail" -> mail(window, active, input, now);
            default -> throw invalid();
        };
    }

    private static String step(JSONObject active, JSONObject input) {
        shape(input, "revision", "sound", "stop");
        var sound = string(input, "sound", 8, false);
        var stop = string(input, "stop", 8, false);
        if (!SOUNDS.containsKey(stop) || !SOUNDS.containsValue(sound)) throw invalid();
        var target = next(active).stream().filter(place -> sound.equals(SOUNDS.get(place))).findFirst()
                .orElseThrow(() -> conflict("风向已经变了，请重新听一听"));
        if (!stop.equals(target)) {
            active.put("miss", sound);
            return "声音还在别处，照着提示再找找";
        }
        active.put("miss", "");
        active.getJSONArray("steps").put(stop);
        return switch (active.getJSONArray("steps").length()) {
            case 1 -> "风分成了两股，选一股跟过去吧";
            case 2 -> "顺着最后一声，去见等画的人";
            default -> "找到收画人了，挑一句题字吧";
        };
    }

    private static String mail(JSONObject window, JSONObject active, JSONObject input, long now) {
        shape(input, "revision", "note");
        var note = string(input, "note", 8, false);
        if (!NOTES.contains(note)) throw invalid();
        if (active.getJSONArray("steps").length() != 3) throw conflict("先循着风声找到收画人");
        var letter = new JSONObject(active, new String[]{"piece", "fromDay", "ribbon", "steps"})
                .put("note", note).put("day", GardenWalletService.date(now).toString());
        var letters = window.getJSONArray("letters");
        String key = letterKey(letter);
        for (int i = 0; i < letters.length(); i++) {
            if (key.equals(letterKey(letters.getJSONObject(i)))) {
                letters.remove(i);
                break;
            }
        }
        letters.put(letter);
        window.put("active", JSONObject.NULL);
        return "画寄到了，窗台上留了一封回信";
    }
}
