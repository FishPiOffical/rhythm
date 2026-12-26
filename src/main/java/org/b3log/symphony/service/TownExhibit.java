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
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 三年小展只记本人的展品摘要、重访进度和一份定稿。对外题卡由玩家自行导出。 */
final class TownExhibit {
    private static final Set<String> FARM = Set.of("supper", "tables", "seeds", "shop");
    private static final Set<String> ITEMS = Set.of("pinwheel", "basket", "bamboo", "boat", "mail", "bowl");
    private static final Set<String> COVERS = Set.of("snow", "lamp", "pine");
    private static final String[] PIECE = {"piece", "day", "stop"};

    private TownExhibit() { }

    private record Scene(String stop, List<String> steps) { }

    private static Scene scene(String piece) {
        if (piece.startsWith("stamp-") && TownService.STOPS.contains(piece.substring(6)))
            return new Scene(piece.substring(6), List.of("walk", "arrive", "stamp"));
        return switch (piece) {
            case "supper" -> new Scene("pond", List.of("sow", "reap", "open"));
            case "trail" -> new Scene("pond", List.of("ask", "search", "return"));
            case "tables" -> new Scene("market", List.of("reap", "seat", "serve"));
            case "window" -> new Scene("home", List.of("show", "listen", "send"));
            case "seeds" -> new Scene("farm", List.of("pick", "rotate", "save"));
            case "post" -> new Scene("delivery", List.of("collect", "cross", "deliver"));
            case "shift" -> new Scene("market", List.of("choose", "pass", "serve"));
            case "lights" -> new Scene("pond", List.of("color", "arrange", "light"));
            case "shop" -> new Scene("farm", List.of("order", "solve", "change"));
            case "guide" -> new Scene(null, List.of("plan", "ring", "find"));
            case "host" -> new Scene("market", List.of("invite", "menu", "welcome"));
            case "album" -> new Scene("home", List.of("select", "decorate", "bind"));
            default -> null;
        };
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("三年小展存档异常");
    }

    private static boolean validQuestion(JSONArray question) {
        if (question == null || question.length() != 3) return false;
        var seen = new HashSet<String>();
        for (Object item : question)
            if (!(item instanceof String id) || !ITEMS.contains(id) || !seen.add(id)) return false;
        return true;
    }

    private static boolean day(String value, String latest) {
        return value.length() == 10 && LocalDate.parse(value).toString().equals(value) && value.compareTo(latest) <= 0;
    }

    private static void validate(JSONObject record, String latest) {
        var piece = record.getString("piece");
        var scene = scene(piece);
        var stop = record.getString("stop");
        check(scene != null && TownService.STOPS.contains(stop) && (scene.stop == null || scene.stop.equals(stop)));
        check("supper".equals(piece) ? record.isNull("day") : day(record.getString("day"), latest));
    }

    // 草稿和定稿在选件时即锁定。原手记之后换页、旧画册改版都不会回写已选展品。
    private static JSONObject read(JSONObject town, String today) {
        if (!town.has("exhibit")) return new JSONObject().put("active", JSONObject.NULL).put("edition", JSONObject.NULL);
        var book = town.getJSONObject("exhibit");
        check(book.keySet().equals(Set.of("active", "edition")));
        long actions = 0;
        if (!book.isNull("active")) {
            var active = book.getJSONObject("active");
            check(active.keySet().equals(Set.of("piece", "day", "stop", "revisited"))
                    && active.get("revisited") instanceof Boolean);
            validate(active, today);
            actions = active.getBoolean("revisited") ? 2 : 1;
        }
        if (!book.isNull("edition")) {
            var edition = book.getJSONObject("edition");
            check(edition.keySet().equals(Set.of("piece", "day", "stop", "question", "cover", "boundDay", "edition"))
                    && edition.get("edition") instanceof Integer n && n > 0
                    && day(edition.getString("boundDay"), today) && COVERS.contains(edition.getString("cover"))
                    && validQuestion(edition.getJSONArray("question")));
            validate(edition, edition.getString("boundDay"));
            actions += 3L * edition.getInt("edition");
        }
        check(actions <= town.getInt("revision"));
        return book;
    }

    private static JSONObject item(String piece, Object day) {
        return new JSONObject().put("piece", piece).put("day", day).put("stop", scene(piece).stop);
    }

    private static void latest(JSONArray choices, String piece, JSONArray pages) {
        if (pages.isEmpty()) return;
        var page = pages.getJSONObject(pages.length() - 1);
        var choice = item(piece, page.getString("day"));
        if ("guide".equals(piece)) choice.put("stop", page.getString("found"));
        if ("tables".equals(piece)) {
            var orders = page.getJSONArray("orders");
            check(page.getJSONArray("harvest").length() == 6 && orders.length() == 2
                    && orders.getJSONObject(0).getJSONArray("served").length() == 3
                    && orders.getJSONObject(1).getJSONArray("served").length() == 3);
        }
        choices.put(choice);
    }

    // 仅从本次已经读入的本人存档取完成页，不读取好友题、双人订单或伙伴资料。
    private static void townChoices(JSONArray choices, JSONObject town, long now) {
        if (town.has("stamps")) for (var value : town.getJSONArray("stamps")) {
            var stamp = (JSONObject) value;
            choices.put(item("stamp-" + stamp.getString("stop"), stamp.getString("day")));
        }
        latest(choices, "window", TownWindow.letters(town));
        latest(choices, "post", TownPost.letters(town));
        latest(choices, "shift", TownShift.pages(town));
        latest(choices, "guide", TownGuide.view(town).getJSONArray("pages"));
        latest(choices, "host", TownHost.pages(town));
        if (TownAlbum.view(town, now) instanceof JSONObject album) choices.put(item("album", album.getString("day")));
    }

    private static void farmChoices(JSONArray choices, JSONObject farm) {
        // 老菜单没有开张日期，不能填入今天或重访日。
        if (FerrySupper.display(farm) instanceof JSONObject supper) {
            check(supper.get("round") instanceof Integer n && n >= 1 && n <= 3
                    && Set.of("takeout", "table").contains(supper.getString("route")));
            choices.put(item("supper", JSONObject.NULL));
        }
        latest(choices, "tables", HarvestTables.view(farm).getJSONArray("memories"));
        latest(choices, "seeds", FarmSeedFair.pages(farm));
        latest(choices, "shop", FarmShop.pages(farm));
    }

    static JSONObject view(JSONObject town, JSONObject farm, long now) {
        var today = GardenWalletService.date(now).toString();
        var choices = new JSONArray();
        townChoices(choices, town, now);
        if (farm.optInt("revision") > 0) farmChoices(choices, farm);
        for (Object choice : choices) validate((JSONObject) choice, today);
        return new JSONObject(read(town, today), new String[]{"active", "edition"}).put("choices", choices);
    }

    private static JSONObject select(JSONObject input, JSONObject town, String actor, long now,
                                     FarmService farms, TownPondService pond) throws RepositoryException {
        var piece = string(input, "piece", 16, false);
        if (scene(piece) == null) throw invalid();
        var choices = new JSONArray();
        if (FARM.contains(piece)) {
            shape(input, "revision", "piece", "farmRevision");
            int revision = integer(input, "farmRevision", -1, 1, Integer.MAX_VALUE);
            var farm = farms.load(actor, now, true);
            if (!farm.opened() || farm.revision() != revision) throw conflict("农场已有变化，请刷新后重新挑选");
            farmChoices(choices, farm.data());
        } else if ("trail".equals(piece) || "lights".equals(piece)) {
            shape(input, "revision", "piece", "pondRevision");
            int revision = integer(input, "pondRevision", -1, 1, Integer.MAX_VALUE);
            long at = pond.exhibitAt(actor, revision, "lights".equals(piece), now);
            return item(piece, GardenWalletService.date(at).toString());
        } else {
            shape(input, "revision", "piece");
            townChoices(choices, town, now);
        }
        for (Object value : choices) {
            var choice = (JSONObject) value;
            if (piece.equals(choice.getString("piece"))) return choice;
        }
        throw conflict("还没有这份回忆，可以先去散步盖一枚章");
    }

    static String apply(String action, JSONObject input, JSONObject town, String actor, long now,
                        FarmService farms, TownPondService pond) throws RepositoryException {
        String today = GardenWalletService.date(now).toString();
        var book = read(town, today);
        var active = book.optJSONObject("active");
        if ("exhibit-start".equals(action)) {
            if (active != null) throw conflict("已有一份草稿，请先定稿或收起");
            var choice = select(input, town, actor, now, farms, pond);
            validate(choice, today);
            town.put("exhibit", book.put("active", choice.put("revisited", false)));
            return "展品已摆好，去重访那段往事吧";
        }
        if (active == null) throw conflict("请先为三年小展选一件回忆");
        return switch (action) {
            case "exhibit-revisit" -> {
                shape(input, "revision", "steps");
                if (active.getBoolean("revisited")) throw conflict("这段往事已经重温过了");
                var steps = input.optJSONArray("steps");
                if (steps == null || steps.length() != 3
                        || !scene(active.getString("piece")).steps.equals(steps.toList())) throw invalid();
                active.put("revisited", true);
                yield "旧事重现，把三件小物留给初来小镇的人吧";
            }
            case "exhibit-bind" -> bind(book, active, input, today);
            case "exhibit-cancel" -> {
                shape(input, "revision");
                book.put("active", JSONObject.NULL);
                yield "草稿已收起，原来的展览不变";
            }
            default -> throw invalid();
        };
    }

    private static String bind(JSONObject book, JSONObject active, JSONObject input, String today) {
        shape(input, "revision", "question", "cover");
        if (!active.getBoolean("revisited")) throw conflict("先去重温展品里的三段片刻");
        var question = input.optJSONArray("question");
        var cover = string(input, "cover", 4, false);
        if (!COVERS.contains(cover) || !validQuestion(question)) throw invalid();
        var next = new JSONObject(active, PIECE).put("question", new JSONArray(question.toList())).put("cover", cover);
        var previous = book.optJSONObject("edition");
        book.put("active", JSONObject.NULL);
        if (previous != null && new JSONObject(previous, JSONObject.getNames(next)).similar(next))
            return "这次重访沿用原版，手记已收好";
        int number = previous == null ? 1 : Math.incrementExact(previous.getInt("edition"));
        book.put("edition", next.put("boundDay", today).put("edition", number));
        return "三年小展第 " + number + " 版已定稿";
    }
}
