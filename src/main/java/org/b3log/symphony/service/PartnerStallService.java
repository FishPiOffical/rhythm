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
import org.b3log.symphony.model.Liveness;
import org.b3log.symphony.repository.PartnerMemberRepository;
import org.b3log.symphony.repository.PartnerStallRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 两位参与者各自保存同一客单。写入先按账号顺序锁搭班双方，同一事务保存两份结果。 */
@Service
public class PartnerStallService {
    @Inject private PartnerMemberRepository members;
    @Inject private PartnerStallRepository stalls;
    @Inject private UserRepository users;
    @Inject private GameWalletService wallet;
    @Inject private GameLivenessService gameLiveness;
    static final int LANTERN_PRICE = 360;
    static final long DAY = 86_400_000L;
    static final Set<String> ACTIONS = Set.of("stall-invite", "stall-accept", "stall-decline", "stall-serve",
            "stall-cancel", "stall-decor-buy", "stall-decor-equip");
    static final Map<String,List<String>> MENU = Map.of(
            "commuter", List.of("broth","cup","clear-cup"),
            "musician", List.of("chili","skewer","pepper-skewer"),
            "fisher", List.of("kelp","pot","kelp-pot"));
    private static final Set<String> CARDS = Set.of("broth","cup","chili","skewer","kelp","pot");
    private static final Set<String> DISHES = Set.of("clear-cup","pepper-skewer","kelp-pot");

    private static ApiV3Exception changed(String message) { return new ApiV3Exception(409, "partner_changed", message); }
    private static void shape(JSONObject input, String... keys) {
        if (!input.keySet().equals(Set.of(keys))) throw ApiV3WriteInputs.invalid();
    }
    private static String value(JSONObject input, String key, Set<String> options) {
        String text = ApiV3WriteInputs.string(input, key, 32, false);
        if (!options.contains(text)) throw ApiV3WriteInputs.invalid();
        return text;
    }
    private static String id(JSONObject input, String key) {
        String result = ApiV3WriteInputs.string(input,key,32,false);
        if (!result.matches("[1-9][0-9]{0,31}")) throw ApiV3WriteInputs.invalid();
        return result;
    }
    private JSONObject member(String id, boolean lock) throws RepositoryException {
        var rows = members.select("SELECT oId,holder,joined,meters FROM " + members.getName() + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""), id);
        return rows.isEmpty() ? null : rows.getFirst();
    }
    private static String relation(JSONObject hired, String holder) {
        if (hired == null || hired.optInt("joined") != 1 || !holder.equals(hired.optString("holder"))) return "";
        var seat = new JSONArray(hired.getString("meters")).optJSONObject(0);
        if (seat == null) return "";
        return hired.getString("oId") + "/" + seat.optString("holdingRef", "legacy");
    }
    private String name(String id) throws RepositoryException {
        var rows = users.select("SELECT userName,userNickname FROM " + users.getName() + " WHERE oId=?", id);
        if (rows.isEmpty()) return "已注销鱼友";
        String nickname = rows.getFirst().optString("userNickname");
        return nickname.isBlank() ? rows.getFirst().getString("userName") : nickname;
    }
    private JSONObject read(String id, boolean lock) throws RepositoryException {
        var rows = stalls.select("SELECT stateJson FROM " + stalls.getName() + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""), id);
        if (rows.isEmpty()) return new JSONObject().put("recipes", new JSONObject());
        return new JSONObject(rows.getFirst().getString("stateJson"));
    }
    private void save(String id, JSONObject state) throws RepositoryException {
        var row = new JSONObject().put("oId", id).put("stateJson", state.toString());
        if (stalls.select("SELECT oId FROM " + stalls.getName() + " WHERE oId=? FOR UPDATE", id).isEmpty()) stalls.add(row);
        else stalls.update(id, row, "stateJson");
    }
    // 首制署名照旧。每种菜还保留最近一次出餐，之后的婉拒或取消不会把换班成果冲掉。
    // 沿用双方原有的同笔事务，不复制名字、关系、备料和点评。
    private static void rememberServed(JSONObject state, JSONObject order) {
        if (order == null || !"served".equals(order.optString("status"))) return;
        String dish = order.optString("dish");
        if (!DISHES.contains(dish)) return;
        if (!state.has("shiftOrders")) state.put("shiftOrders", new JSONObject());
        state.getJSONObject("shiftOrders").put(dish, new JSONObject(order,
                new String[]{"id", "status", "runner", "cook", "dish", "stars"}));
    }

    static void finish(JSONObject state, JSONObject order) {
        // 旧存档可能还只在 last 中记着上一次重复出餐。
        if (!state.has("shiftOrders")) rememberServed(state, state.optJSONObject("last"));
        state.remove("active");
        state.put("last", order);
        if (order.getString("status").equals("served")) {
            var recipes = state.getJSONObject("recipes");
            String dish = order.getString("dish");
            if (!recipes.has(dish)) recipes.put(dish, order);
            rememberServed(state, order);
        }
    }
    private static JSONObject publicOrder(JSONObject order) {
        if (order == null) return null;
        var projected = new JSONObject(order.toString());
        projected.remove("relation");
        return projected;
    }
    private void expire(JSONObject state, long now) throws RepositoryException {
        var order = state.optJSONObject("active");
        if (order == null) return;
        boolean expired = now >= order.getLong("expiresAt");
        if (!expired && order.getString("status").equals("invited")) {
            String expected = order.getString("relation"), hired = expected.substring(0, expected.indexOf('/'));
            String holder = order.getString("runner").equals(hired) ? order.getString("cook") : order.getString("runner");
            expired = !expected.equals(relation(member(hired, false), holder));
        }
        if (expired) finish(state, order.put("status", "expired"));
    }
    public JSONObject view(String actor) throws RepositoryException {
        var own = member(actor, false);
        var peers = new JSONArray();
        boolean joined = own != null && own.getInt("joined") == 1;
        if (joined) {
            var links = new LinkedHashMap<String,String>();
            String holder = own.getString("holder");
            if (!holder.isBlank()) links.put(holder, relation(own, holder));
            for (var row : members.select("SELECT oId,holder,joined,meters FROM " + members.getName() + " WHERE holder=? AND joined=1 ORDER BY oId", actor)) {
                links.putIfAbsent(row.getString("oId"), relation(row, actor));
            }
            for (var link : links.entrySet()) {
                if (!link.getValue().isEmpty()) peers.put(new JSONObject().put("id",link.getKey()).put("name",name(link.getKey())).put("relation",link.getValue()));
            }
        }
        var state = read(actor,false);
        expire(state, System.currentTimeMillis());
        var book = state.getJSONObject("recipes");
        var recipes = new JSONArray();
        for (String dish : List.of("clear-cup","pepper-skewer","kelp-pot")) {
            if (book.has(dish)) recipes.put(publicOrder(book.getJSONObject(dish)));
        }
        Long coins = wallet.balance(actor);
        return new JSONObject().put("joined",joined).put("peers",peers).put("recipes",recipes)
                .put("active",state.has("active") ? publicOrder(state.getJSONObject("active")) : JSONObject.NULL)
                .put("last",state.has("last") ? publicOrder(state.getJSONObject("last")) : JSONObject.NULL)
                .put("coins",coins == null ? 0L : coins).put("lanternOwned",state.optBoolean("lanternOwned"))
                .put("theme",state.optString("theme","plain")).put("lanternPrice",LANTERN_PRICE);
    }
    static JSONObject invite(String actor, String peer, String runnerName, String cookName, String link, JSONObject input, long now) {
        String customer = value(input,"customer",MENU.keySet());
        JSONArray cards = input.optJSONArray("cards");
        if (cards == null || cards.length() != 2 || !(cards.opt(0) instanceof String a) || !(cards.opt(1) instanceof String b)
                || !CARDS.contains(a) || !CARDS.contains(b) || a.equals(b)) throw ApiV3WriteInputs.invalid();
        return new JSONObject().put("id",Ids.genTimeMillisId()).put("runner",actor).put("cook",peer)
                .put("runnerName",runnerName).put("cookName",cookName).put("relation",link)
                .put("customer",customer).put("cards",cards).put("status","invited").put("dish","").put("stars",0)
                .put("review","").put("at",now).put("expiresAt",now + DAY);
    }
    static void respond(JSONObject order, String actor, String action, JSONObject input, long now) {
        boolean cook = order.getString("cook").equals(actor);
        if (!cook && !order.getString("runner").equals(actor)) throw changed("这张客单不属于你");
        String status = order.getString("status");
        boolean invited = status.equals("invited");
        if (action.equals("stall-cancel") && (status.equals("accepted") || (invited && !cook))) {
            order.put("status","cancelled");
        } else if (action.equals("stall-decline") && invited && cook) {
            order.put("status","declined");
        } else if (action.equals("stall-accept") && invited && cook) {
            order.put("status","accepted").put("expiresAt", now + 2 * DAY);
        } else if (action.equals("stall-serve") && status.equals("accepted") && cook) {
            String dish = value(input,"dish",DISHES);
            List<String> request = MENU.get(order.getString("customer"));
            JSONArray cards = order.getJSONArray("cards");
            int matches = 0;
            for (var card : cards) if (request.subList(0,2).contains(card)) matches++;
            int stars = Math.max(1, Math.min(3, matches + (dish.equals(request.get(2)) ? 1 : 0)));
            String review = switch (order.getString("customer")) {
                case "commuter" -> stars == 3 ? "汤清，杯子拿着正好。末班车赶上啦！" : "鱼丸很好吃，下次帮我装一杯清汤，赶车方便。";
                case "musician" -> stars == 3 ? "一串麻辣鱼丸，吃完就有劲儿去唱安可！" : "散场后还想吃点辣，最好能举着竹签走。";
                default -> stars == 3 ? "海带熬得够鲜，这口砂锅把夜风都赶跑了。" : "船上的夜风真冷，还是惦记那口热海带砂锅。";
            };
            order.put("status","served").put("dish",dish).put("stars",stars).put("review",review);
        } else throw changed("这张客单已变化，请重新查看");
    }
    public JSONObject command(String actor, String action, JSONObject input) throws RepositoryException {
        if (action.startsWith("stall-decor-")) return decor(actor,action,input,System.currentTimeMillis());
        boolean inviting = action.equals("stall-invite");
        String peer;
        if (inviting) {
            shape(input,"peer","relation","customer","cards");
            peer = id(input,"peer");
        } else {
            if (action.equals("stall-serve")) shape(input,"order","dish"); else shape(input,"order");
            String orderId = id(input,"order");
            var hint = read(actor,false).optJSONObject("active");
            if (hint == null || !orderId.equals(hint.getString("id"))) throw changed("这张客单已结束，请重新查看");
            peer = actor.equals(hint.getString("runner")) ? hint.getString("cook") : hint.getString("runner");
        }
        if (actor.equals(peer) || peer.length() > 19) throw ApiV3WriteInputs.invalid();
        // 任何交接命令都按同一顺序锁两张搭班名片，再读取各自的夜市存档。
        var ids = new ArrayList<>(Arrays.asList(actor,peer));
        ids.sort(String::compareTo);
        Map<String,JSONObject> pair = new LinkedHashMap<>();
        for (String id : ids) pair.put(id,member(id,true));
        if (pair.get(actor) == null || pair.get(peer) == null) throw changed("搭班关系已变化");
        var own = read(actor,true);
        var other = read(peer,true);
        long now = System.currentTimeMillis();
        expire(own,now);
        expire(other,now);
        JSONObject order;
        if (inviting) {
            String link = ApiV3WriteInputs.string(input,"relation",80,false);
            if (link.isBlank() || pair.get(actor).getInt("joined") != 1 || pair.get(peer).getInt("joined") != 1
                    || !(link.equals(relation(pair.get(actor),peer)) || link.equals(relation(pair.get(peer),actor)))) throw changed("搭班关系已变化，无法交接");
            if (own.has("active") || other.has("active")) throw changed("一方还有未结束的夜市客单");
            order = invite(actor,peer,name(actor),name(peer),link,input,now).put("theme",own.optString("theme","plain"));
        } else {
            order = own.optJSONObject("active");
            var copy = other.optJSONObject("active");
            if (order == null || copy == null || !order.getString("id").equals(input.getString("order"))
                    || !order.getString("id").equals(copy.getString("id"))) throw changed("这张客单已失效，请重新查看");
            // 已锁定的名片代表本次事务的实际关系，不能使用等待锁前的数据库快照确认旧邀请。
            if (order.getString("status").equals("invited")) {
                String link = order.getString("relation");
                if (!(link.equals(relation(pair.get(actor),peer)) || link.equals(relation(pair.get(peer),actor)))) throw changed("原搭班已结束");
            }
            respond(order,actor,action,input,now);
        }
        if (Set.of("invited","accepted").contains(order.getString("status"))) {
            own.put("active",order); other.put("active",order);
        } else { finish(own,order); finish(other,order); }
        save(actor,own);
        save(peer,other);
        // 同一张客单会同时写入双方存档，只计本次真正出餐的掌勺人。
        if ("stall-serve".equals(action)) gameLiveness.record(actor, Liveness.GameKind.PARTNER, now);
        return new JSONObject().put("action",action).put("order",order.getString("id"));
    }
    private JSONObject decor(String actor, String action, JSONObject input, long now) throws RepositoryException {
        var owner = member(actor,true);
        if (owner == null || owner.getInt("joined") != 1) throw changed("请先加入搭子社");
        var state = read(actor,true);
        if (action.equals("stall-decor-buy")) {
            shape(input,"price");
            if (ApiV3WriteInputs.integer(input,"price",-1,1,Integer.MAX_VALUE) != LANTERN_PRICE) throw changed("摊饰价格已更新");
            if (state.optBoolean("lanternOwned")) throw changed("已经拥有鱼灯摊幌");
            wallet.change(actor,-LANTERN_PRICE,"partner-stall-lantern",Ids.genTimeMillisId(),now);
            state.put("lanternOwned",true).put("theme","lantern");
        } else {
            shape(input,"theme");
            String theme = value(input,"theme",Set.of("plain","lantern"));
            if (theme.equals("lantern") && !state.optBoolean("lanternOwned")) throw changed("尚未解锁鱼灯摊幌");
            state.put("theme",theme);
        }
        save(actor,state);
        var receipt = new JSONObject().put("action",action);
        if (action.equals("stall-decor-buy")) receipt.put("paidCoins",LANTERN_PRICE);
        return receipt;
    }
}
