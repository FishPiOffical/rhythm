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
import java.util.Set;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.TownService.conflict;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 四段都能独自完成。只锁定选择当下的真实资格，续玩不需要原宠物、车辆或搭子仍在线。 */
final class TownFlowerFair {
    private TownFlowerFair() { }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("花市手记异常");
    }

    /** 存档不得夹带订单号、宠物 ID、玩家身份等额外字段。街坊帮忙时只记空来源。 */
    private static void checkRun(JSONObject run, boolean finished) {
        String id = run.getString("crop");
        check(guest(id).equals(run.getString("guest")) && run.get("fresh") instanceof Boolean
                && (!id.isEmpty() || !run.getBoolean("fresh"))
                && Set.of("walk", "exploration", "expression").contains(run.getString("route")));
        boolean sent = run.has("destination"), helped = run.has("decoration");
        check(run.length() == 4 + (sent ? 2 : 0) + (helped ? 2 : 0) + (finished ? 3 : 0));
        if (sent) check(Set.of("bridge", "market").contains(run.getString("destination"))
                && run.get("byCar") instanceof Boolean);
        if (helped) {
            check(sent && Set.of("stall", "box").contains(run.getString("decoration")) && run.has("source"));
            if (!run.isNull("source")) TownShift.source(run.getJSONObject("source"));
        }
        if (finished) {
            check(helped && Set.of("sample", "foot", "pet", "cart").contains(run.getString("motif"))
                    && run.get("dye") instanceof Boolean);
            LocalDate.parse(run.getString("day"));
        }
    }

    private static JSONObject read(JSONObject town) {
        if (!town.has("flowerFair")) return new JSONObject().put("pages", new JSONArray()).put("visits", new JSONArray());
        var book = town.getJSONObject("flowerFair");
        var pages = book.getJSONArray("pages");
        var visits = book.getJSONArray("visits");
        check(book.length() == (book.has("active") ? 3 : 2) && pages.length() <= 12 && visits.length() <= 12);
        if (book.has("active")) checkRun(book.getJSONObject("active"), false);
        for (int i = 0; i < pages.length(); i++) checkRun(pages.getJSONObject(i), true);
        String previous = "";
        for (int i = 0; i < visits.length(); i++) {
            var visit = visits.getJSONObject(i);
            String id = visit.getString("crop"), week = visit.getString("week");
            check(visit.length() == 5 && !id.isEmpty() && guest(id).equals(visit.getString("guest"))
                    && Set.of("carry", "display").contains(visit.getString("style"))
                    && week.equals(FarmBreeding.week(LocalDate.parse(visit.getString("day"))))
                    && previous.compareTo(week) < 0);
            previous = week;
        }
        return book;
    }

    static JSONObject view(JSONObject town, JSONObject farm, LocalDate today, JSONObject pet) {
        var book = read(town);
        var choices = new JSONArray();
        for (String id : FarmBreeding.stableIds(farm)) {
            var line = FarmCatalog.line(id);
            choices.put(new JSONObject().put("crop", id).put("variant", line.variant()).put("use", line.use())
                    .put("fresh", FarmBreeding.fresh(farm, id, today)));
        }
        var skills = new JSONArray();
        if (pet != null && !pet.getBoolean("busy")) {
            if (pet.getBoolean("exploration")) skills.put("exploration");
            if (pet.getBoolean("expression")) skills.put("expression");
        }
        return new JSONObject(book, new String[]{"pages", "visits"})
                .put("active", book.has("active") ? book.getJSONObject("active") : JSONObject.NULL)
                .put("choices", choices).put("skills", skills).put("week", FarmBreeding.week(today));
    }

    private static String choice(JSONObject input, String key, String... values) {
        String value = string(input, key, 16, false);
        if (!Set.of(values).contains(value)) throw invalid();
        return value;
    }

    /** 样本不访问农场。真实变种取当前账号，同步核对农场版本与收获周，不摘走收成。 */
    private record Selection(String id, boolean fresh) { }

    private static Selection select(JSONObject input, String actor, long now, FarmService farms, boolean visit)
            throws RepositoryException {
        if (!GardenWalletService.date(now).toString().equals(string(input, "day", 10, false)))
            throw conflict("已是新的一天，请重新选品种");
        String id = string(input, "crop", 16, false);
        int revision = integer(input, "farmRevision", -1, 0, Integer.MAX_VALUE);
        if (id.isEmpty()) {
            if (visit || revision != 0) throw invalid();
            return new Selection("", false);
        }
        var farm = farms.load(actor, now, true);
        if (!farm.opened() || revision != farm.revision()) throw conflict("农场已有变化，请重新查看种子册");
        FarmBreeding.requireStable(farm.data(), id);
        boolean fresh = FarmBreeding.fresh(farm.data(), id, GardenWalletService.date(now));
        if (visit && !fresh)
            throw conflict("先在本周收一次这个留种品种");
        return new Selection(id, fresh);
    }

    private static String guest(String id) {
        if (id.isEmpty()) return "gardener";
        return switch (FarmCatalog.line(id).family()) {
            case "叶菜", "根茎" -> "herb";
            case "花卉", "香草" -> "painter";
            case "水果", "瓜菜" -> "post";
            case "水生", "粮豆" -> "boat";
            default -> throw new IllegalStateException("未知种子类别");
        };
    }

    private static void keep(JSONArray pages, JSONObject item) {
        if (pages.length() >= 12) pages.remove(0);
        pages.put(item);
    }

    static String apply(String action, JSONObject input, JSONObject town, String actor, long now,
                        TownNeighbors neighbors, FarmService farms) throws RepositoryException {
        var book = read(town);
        var today = GardenWalletService.date(now);
        town.put("flowerFair", book);
        if (action.equals("fair-visit")) {
            shape(input, "revision", "farmRevision", "day", "crop", "style");
            String week = FarmBreeding.week(today);
            var visits = book.getJSONArray("visits");
            if (!visits.isEmpty() && week.compareTo(visits.getJSONObject(visits.length() - 1).getString("week")) <= 0)
                throw conflict("本周已经招待过回头客了");
            String style = choice(input, "style", "carry", "display");
            String id = select(input, actor, now, farms, true).id();
            keep(visits, new JSONObject().put("week", week).put("day", today.toString()).put("style", style)
                    .put("crop", id).put("guest", guest(id)));
            return "已记下这周的回访，招待没有扣除收成";
        }
        if (action.equals("fair-start")) {
            shape(input, "revision", "farmRevision", "day", "crop", "route", "petId");
            if (book.has("active")) throw conflict("还有一场花市在筹备中");
            var selection = select(input, actor, now, farms, false);
            String id = selection.id();
            String route = choice(input, "route", "walk", "exploration", "expression");
            String petId = string(input, "petId", 19, false);
            if (route.equals("walk")) {
                if (!petId.isEmpty()) throw invalid();
            } else {
                var pet = neighbors.trailPet(actor, now);
                if (pet == null || !pet.getString("id").equals(petId) || pet.getBoolean("busy") || !pet.getBoolean(route))
                    throw conflict("伙伴暂时不能帮忙，换一条路或步行看看告示吧");
            }
            book.put("active", new JSONObject().put("crop", id).put("guest", guest(id)).put("route", route)
                    .put("fresh", selection.fresh()));
            return "已接下花市的委托，选一个送达地点";
        }
        if (!book.has("active")) throw conflict("先为花市选一件招牌");
        var run = book.getJSONObject("active");
        if (action.equals("fair-cancel")) {
            shape(input, "revision");
            book.remove("active");
            return "已收起这一场花市，往期纪念还在";
        }
        if (action.equals("fair-send")) {
            shape(input, "revision", "destination", "car");
            if (run.has("destination")) throw conflict("这批物资已送达");
            String car = string(input, "car", 20, false);
            if (!car.isEmpty()) {
                var available = TownPost.idleCar(town, neighbors.garage(actor, true));
                if (available == null || !car.equals(available.getString("id")))
                    throw conflict("这辆车暂时不能用，可以改走石桥");
            }
            run.put("destination", choice(input, "destination", "bridge", "market")).put("byCar", !car.isEmpty());
            return "物资送到了，已收好花市邮戳";
        }
        if (action.equals("fair-help")) {
            shape(input, "revision", "ticket", "decoration");
            if (!run.has("destination") || run.has("decoration")) throw conflict("请按花市进度操作");
            var source = TownShift.claim(actor, string(input, "ticket", 19, false), neighbors);
            run.put("source", source).put("decoration", choice(input, "decoration", "box", "stall"));
            return "花饰已做好，去挑一面摊旗";
        }
        if (!action.equals("fair-finish")) throw invalid();
        shape(input, "revision", "motif", "dye");
        if (!run.has("decoration")) throw conflict("请先做好花饰");
        String motif = choice(input, "motif", "sample", "foot", "pet", "cart");
        boolean dye = bool(input, "dye", false);
        if (!"sample".equals(motif) || dye) {
            var mountain = neighbors.mountain(actor);
            if (mountain == null || dye && !mountain.getBoolean("dye")) throw conflict("请先获得青竹谷染方");
            boolean owned = motif.equals("sample");
            for (Object page : mountain.getJSONArray("pages"))
                if (motif.equals(((JSONObject) page).getString("route"))) owned = true;
            if (!owned) throw conflict("这幅画页还未收集，可以借用街坊的图样");
        }
        keep(book.getJSONArray("pages"), run.put("motif", motif).put("dye", dye).put("day", today.toString()));
        book.remove("active");
        return "花市开张了，纪念已收入小镇手记";
    }
}
