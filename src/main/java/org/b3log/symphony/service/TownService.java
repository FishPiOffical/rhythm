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

import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.repository.TownRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 小镇保存个人布置、散步印章、单人菜谱和在途订单。旧游戏仍由各自的服务推进。 */
@Service
public class TownService {
    @Inject private TownTransactions transactions;
    @Inject private TownRepository towns;
    @Inject private TownNeighbors neighbors;
    @Inject private TownPondService pond;
    @Inject private FarmService farms;
    @Inject private GameWalletService wallet;
    @Inject private ApiV3PetService pets;

    private static final int BOX = 3;
    private static final int RICE = 2;
    private static final int ON_FOOT = 20;
    private static final int BY_CAR = 5;
    private static final int SEEDS = 2;
    static final Set<String> ROUTES = Set.of("foot", "pet", "cart");
    static final Set<String> STOPS = Set.of("home", "farm", "valley", "pond", "delivery", "market");

    static ApiV3Exception conflict(String message) { return new ApiV3Exception(409, "town_changed", message); }

    private JSONObject load(String actor, boolean lock) throws RepositoryException {
        var rows = towns.select("SELECT stateJson FROM " + towns.getName() + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""), actor);
        if (rows.isEmpty()) return new JSONObject().put("revision", 0).put("pinwheel", false)
                .put("tune", "").put("souvenirs", new JSONArray()).put("recipes", new JSONArray())
                .put("stamps", new JSONArray());
        var data = new JSONObject(rows.getFirst().getString("stateJson"));
        if (data.getInt("revision") < 1) throw new IllegalStateException("小镇存档版本异常");
        // 旧存档只在内存中补空册。已有的印章损坏时不能静默清空或透传额外字段。
        if (!data.has("stamps")) data.put("stamps", new JSONArray());
        var seen = new HashSet<String>();
        var stamps = data.getJSONArray("stamps");
        for (int i = 0; i < stamps.length(); i++) {
            var stamp = stamps.getJSONObject(i);
            var stop = stamp.getString("stop");
            var day = stamp.getString("day");
            if (stamp.length() != 2 || !STOPS.contains(stop) || !seen.add(stop)
                    || day.length() != 10 || !LocalDate.parse(day).toString().equals(day))
                throw new IllegalStateException("小镇印章异常");
        }
        return data;
    }

    private void save(String actor, JSONObject data) throws RepositoryException {
        if (!towns.hasTransactionBegun()) throw new IllegalStateException("小镇写入需要账号事务");
        int version = data.getInt("revision");
        data.put("revision", Math.incrementExact(version));
        var row = new JSONObject().put("oId", actor).put("stateJson", data.toString());
        if (version == 0) towns.add(row);
        else towns.update(actor, row, "stateJson");
    }

    public JSONObject state(JSONObject identity) throws Exception {
        return transactions.read(identity, (actor, now) -> {
            var town = load(actor, false);
            var today = GardenWalletService.date(now);
            var farm = farms.load(actor, now, false);
            var mountain = neighbors.mountain(actor);
            var stall = neighbors.stall(actor, false);
            var market = neighbors.market(actor, now, stall);
            var pet = neighbors.pet(actor, now);
            var garage = neighbors.garage(actor, false);
            var parking = garage.current();
            var balance = wallet.balance(actor);
            if (farm.opened() && balance == null) throw new IllegalStateException("缺少农场钱包");
            var day = today.toString();
            return new JSONObject(town, new String[]{"revision", "pinwheel", "tune", "souvenirs", "recipes", "stamps"})
                    .put("serverNow", now).put("day", day).put("nextDay", GardenWalletService.start(today.plusDays(1)))
                    .put("season", season(today)).put("weather", weather(today))
                    .put("balance", balance == null ? JSONObject.NULL : balance)
                    .put("pet", pet == null ? JSONObject.NULL : pet)
                    .put("mountain", mountain == null ? JSONObject.NULL : mountain)
                    .put("parking", parking == null ? JSONObject.NULL : parking).put("market", market)
                    .put("harvest", new HarvestMarket(town).view().put("tables", HarvestTables.view(farm.data())))
                    .put("album", TownAlbum.view(town, now))
                    .put("window", TownWindow.view(town, farm.data()))
                    .put("post", TownPost.view(town, garage))
                    .put("shift", TownShift.view(town, actor, stall))
                    .put("guide", TownGuide.view(town))
                    .put("host", TownHost.view(town))
                    .put("exhibit", TownExhibit.view(town, farm.data(), now))
                    .put("fair", TownFlowerFair.view(town, farm.data(), today,
                            pet == null ? null : neighbors.trailPet(actor, now)))
                    .put("farm", farm.opened() ? farmSummary(farm, bonus(mountain, market)) : JSONObject.NULL)
                    .put("delivery", town.has("delivery") ? town.getJSONObject("delivery") : JSONObject.NULL)
                    .put("sentToday", day.equals(town.optString("sentDay")))
                    .put("exchangedToday", day.equals(town.optString("foodDay")))
                    .put("searchedToday", day.equals(town.optString("seedDay")))
                    .put("boxSize", BOX).put("riceCost", RICE).put("seeds", SEEDS)
                    .put("walkMinutes", ON_FOOT).put("carMinutes", BY_CAR);
        });
    }

    private static int bonus(JSONObject mountain, JSONObject market) {
        return (mountain != null && mountain.getBoolean("dye") ? 1 : 0)
                + (market.getJSONArray("recipes").isEmpty() ? 0 : 1);
    }

    private static int quote(Crop crop, int bonus) {
        int value = BOX * crop.sell();
        return value + Math.max(1, value / 10) + bonus;
    }

    private static JSONObject farmSummary(FarmService.Farm farm, int bonus) {
        var data = farm.data();
        var dates = new JSONArray();
        // 小院里的三只木箱对应农场原地号，空地也要保留位置。dates 仍汇总全场。
        var preview = new JSONArray();
        for (Object item : data.getJSONArray("beds")) {
            if (item instanceof JSONObject bed) dates.put(bed.getLong("readyAt"));
            if (preview.length() < 3) preview.put(item instanceof JSONObject bed
                    ? new JSONObject(bed, new String[]{"crop", "plantedAt", "readyAt", "watered", "strain"}) : JSONObject.NULL);
        }
        var goods = new JSONArray();
        var extra = new JSONArray();
        for (var crop : FarmCatalog.ALL) {
            if (!FarmCatalog.unlocked(data, crop)) continue;
            (CROPS.contains(crop) ? goods : extra).put(new JSONObject().put("id", crop.id()).put("name", crop.name())
                    .put("stock", data.getJSONObject("stock").getInt(crop.id())).put("total", quote(crop, bonus)));
        }
        return new JSONObject().put("revision", farm.revision()).put("level", level(data))
                .put("plots", tier(data).plots()).put("dates", dates).put("goods", goods).put("preview", preview)
                .put("extraGoods", extra).put("workshop", FarmWorkshop.view(data))
                .put("space", tier(data).capacity() - used(data)).put("remaining", DAILY_SALES - data.getInt("sales"))
                .put("bonus", bonus).put("trial", FarmTrial.view(data, false))
                .put("seedSeals", FarmSeedFair.sealCount(data)).put("shopOrders", FarmShop.summary(data));
    }

    public JSONObject command(JSONObject identity, String action, String key, JSONObject input) throws Exception {
        return transactions.write(identity, "town", action, key, input, (actor, now) -> {
            var town = load(actor, true);
            if (integer(input, "revision", -1, 0, Integer.MAX_VALUE) != town.getInt("revision"))
                throw conflict("小镇已有变化，请刷新后再操作");
            String message = switch (action) {
                case "pinwheel" -> {
                    shape(input, "revision", "place");
                    boolean place = bool(input, "place", false);
                    town.put("pinwheel", place);
                    yield place ? "纸风车在院门前转起来了" : "已收起纸风车";
                }
                case "stamp" -> stamp(town, now, input);
                case "guide-start", "guide-ring", "guide-find", "guide-cancel" ->
                        TownGuide.apply(action, input, town, actor, now, neighbors);
                case "host-start", "host-menu", "host-serve", "host-return", "host-cancel" ->
                        TownHost.apply(action, input, town, now);
                case "exhibit-start", "exhibit-revisit", "exhibit-bind", "exhibit-cancel" ->
                        TownExhibit.apply(action, input, town, actor, now, farms, pond);
                case "album-bind" -> TownAlbum.bind(input, town, actor, now, neighbors, pond);
                case "window-show", "window-step", "window-mail" ->
                        TownWindow.apply(action, input, town, actor, now, farms, pond);
                case "post-start", "post-stamp", "post-give", "post-cancel" ->
                        TownPost.apply(action, input, town, actor, now, neighbors);
                case "shift-start", "shift-pass", "shift-serve", "shift-cancel" ->
                        TownShift.apply(action, input, town, actor, now, neighbors);
                case "harvest-open", "harvest-serve", "harvest-banner" ->
                        new HarvestMarket(town).apply(action, input, town, actor, now, neighbors, farms);
                case "fair-start", "fair-send", "fair-help", "fair-finish", "fair-visit", "fair-cancel" ->
                        TownFlowerFair.apply(action, input, town, actor, now, neighbors, farms);
                case "cook" -> cook(town, input);
                case "chime" -> chime(actor, now, town, input);
                case "dispatch", "collect", "recall", "food", "search", "trial-serve",
                     "table-prepare", "table-open", "table-serve", "table-stop" -> farmAction(actor, now, town, action, input);
                default -> throw invalid();
            };
            save(actor, town);
            return new JSONObject().put("message", message);
        });
    }

    /** 印章是玩家自己选择的纪念，不证明玩家行程，也不用于奖励或结算。 */
    private static String stamp(JSONObject town, long now, JSONObject input) {
        shape(input, "revision", "stop");
        var stop = string(input, "stop", 8, false);
        if (!STOPS.contains(stop)) throw invalid();
        var stamps = town.getJSONArray("stamps");
        for (int i = 0; i < stamps.length(); i++) {
            if (stop.equals(stamps.getJSONObject(i).getString("stop"))) throw conflict("这枚纪念章已收入手记");
        }
        stamps.put(new JSONObject().put("stop", stop).put("day", GardenWalletService.date(now).toString()));
        return stamps.length() == STOPS.size() ? "集齐六枚纪念章，可以保存小镇明信片了" : "纪念章已收入手记";
    }

    /** 摊主的练习单只记在个人手记里，不改变任何真实的双人邀请和落款。 */
    private static String cook(JSONObject town, JSONObject input) {
        shape(input, "revision", "customer", "first", "second");
        var recipe = PartnerStallService.MENU.get(string(input, "customer", 12, false));
        String first = string(input, "first", 8, false), second = string(input, "second", 8, false);
        if (recipe == null || first.equals(second)) throw invalid();
        if (!List.of(first, second).containsAll(recipe.subList(0, 2)))
            throw new ApiV3Exception(422, "town_recipe", "还差点意思，再听听客人的要求吧");
        var recipes = town.getJSONArray("recipes");
        if (recipes.toList().contains(recipe.get(2))) throw conflict("这道菜已经收入手记了");
        recipes.put(recipe.get(2));
        return recipes.length() == 1 ? "摊主送你一根风铃线，菜谱也记下了" : "新菜谱已收入手记";
    }

    private String chime(String actor, long now, JSONObject town, JSONObject input) throws RepositoryException {
        shape(input, "revision", "route");
        String route = string(input, "route", 8, false);
        if (route.isEmpty()) {
            town.put("tune", "");
            return "已收起风铃，音色仍在手记中";
        }
        if (!ROUTES.contains(route)) throw invalid();
        var collected = town.getJSONArray("souvenirs");
        if (!collected.toList().contains(route)) {
            var mountain = neighbors.mountain(actor);
            if (mountain == null || !mountain.getBoolean("dye")) throw conflict("先在灵圃收取青竹霜染方");
            boolean traveled = false;
            for (var page : mountain.getJSONArray("pages")) {
                if (route.equals(((JSONObject) page).getString("route"))) traveled = true;
            }
            if (!traveled) throw conflict("先在青竹谷走完这条路线");
            if (town.getJSONArray("recipes").isEmpty() && neighbors.market(actor, now).getJSONArray("recipes").isEmpty())
                throw conflict("先去夜市做好一道菜，拿到风铃线");
            collected.put(route);
        }
        town.put("tune", route);
        return "风铃挂好了，点它听听山里的声音";
    }

    private String farmAction(String actor, long now, JSONObject town, String action, JSONObject input) throws Exception {
        String day = GardenWalletService.date(now).toString();
        if (!day.equals(string(input, "day", 10, false))) throw conflict("新的一天开始了，请重新确认");
        var farm = farms.load(actor, now, true);
        if (!farm.opened() || integer(input, "farmRevision", -1, 1, Integer.MAX_VALUE) != farm.revision())
            throw conflict("农场已有变化，请刷新后再操作");
        var data = farm.data();
        String result = switch (action) {
            case "trial-serve" -> FarmTrial.serve(data, input, day);
            case "table-prepare", "table-open", "table-serve", "table-stop" -> HarvestTables.apply(data, action, input, day);
            case "dispatch" -> dispatch(actor, now, day, data, town, input);
            case "collect", "recall" -> settle(actor, now, data, town, input, action.equals("recall"));
            case "food", "search" -> {
                shape(input, "revision", "farmRevision", "day", "petId");
                var pet = neighbors.pet(actor, now);
                if (pet == null || !pet.getString("id").equals(string(input, "petId", 19, false)))
                    throw conflict("院里的宠物变了，请重新查看");
                if (action.equals("food")) {
                    if (day.equals(town.optString("foodDay"))) throw conflict("今天已经换过口粮了");
                    changeStock(data.getJSONObject("stock"), "rice", -RICE);
                    pets.receiveFarmFood(actor, pet.getString("id"), now);
                    town.put("foodDay", day);
                    yield "口粮 +1，已放入宠物背包";
                }
                if (day.equals(town.optString("seedDay"))) throw conflict("今天已经找过种子了");
                if (!pet.getString("activity").isEmpty()) throw conflict("等宠物回到院里再找种子吧");
                changeStock(data.getJSONObject("seeds"), "radish", SEEDS);
                town.put("seedDay", day);
                yield "宠物找到 " + SEEDS + " 份萝卜种子，已收入种子袋";
            }
            default -> throw invalid();
        };
        farms.save(farm, now);
        return result;
    }

    private String dispatch(String actor, long now, String day, JSONObject data, JSONObject town, JSONObject input)
            throws RepositoryException {
        shape(input, "revision", "farmRevision", "day", "crop", "count", "total", "car");
        if (town.has("delivery")) throw conflict("还有一箱货在路上");
        if (day.equals(town.optString("sentDay"))) throw conflict("今天已经发过货了");
        var crop = crop(string(input, "crop", 16, false));
        if (!FarmCatalog.unlocked(data, crop) || integer(input, "count", 0, 1, MAX_STOCK) != BOX)
            throw conflict("装箱条件有变化，请重新查看");
        int amount = quote(crop, bonus(neighbors.mountain(actor), neighbors.market(actor, now)));
        if (integer(input, "total", 0, 1, DAILY_SALES) != amount) throw conflict("收购价变了，请重新确认");
        String car = string(input, "car", 20, false);
        if (!car.isEmpty()) {
            var garage = neighbors.parking(actor);
            if (garage == null || !car.equals(garage.getString("id")) || garage.getLong("parkedUntil") != 0)
                throw conflict("请先收车，或改用步行送货");
        }
        changeStock(data.getJSONObject("stock"), crop.id(), -BOX);
        long ready = now + (car.isEmpty() ? ON_FOOT : BY_CAR) * 60_000L;
        town.put("sentDay", day).put("delivery", new JSONObject().put("crop", crop.id()).put("name", crop.name())
                .put("count", BOX).put("total", amount).put("car", car).put("readyAt", ready));
        return "已装箱，送达后可回来收款";
    }

    private String settle(String actor, long now, JSONObject data, JSONObject town, JSONObject input, boolean recall)
            throws RepositoryException {
        shape(input, "revision", "farmRevision", "day");
        var delivery = town.optJSONObject("delivery");
        if (delivery == null) throw conflict("已经处理过这箱货了");
        town.remove("delivery");
        if (recall) {
            int count = delivery.getInt("count");
            if (used(data) + count > tier(data).capacity()) throw conflict("仓库空间不足，腾出位置再取回");
            changeStock(data.getJSONObject("stock"), delivery.getString("crop"), count);
            return "货物已原数放回仓库，发货次数明天恢复";
        }
        if (now < delivery.getLong("readyAt")) throw conflict("货物还在路上");
        int total = delivery.getInt("total");
        useSales(data, total);
        wallet.change(actor, total, "town-delivery", Ids.genTimeMillisId(), now);
        return "配送已结算，游园币 +" + total;
    }
}
