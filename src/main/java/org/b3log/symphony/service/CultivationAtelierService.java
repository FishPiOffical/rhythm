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
import org.b3log.symphony.repository.CultivationPrintRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 青竹谷行程原片与已装裱作品。所有写入均在本人修仙命令事务内执行。 */
@Service
public class CultivationAtelierService {
    static final Set<String> PURCHASES = Set.of("trip-print", "trip-frame-buy");
    static final Set<String> ACTIONS = Set.of("trip-print", "trip-frame-buy", "trip-print-hang", "trip-print-style", "trip-print-claim");
    private static final int SINGLE = 360, PAIR = 600, BAMBOO = 2400;
    private static final String WORK_COLUMNS = "oId,sourceId,pageJson,frameStyle,inscription,signedPrint,received";
    @Inject private GameWalletService wallet;
    @Inject private CultivationPrintRepository prints;

    /** 每条青竹谷路线只保存最近一次原片，首游与神器留影仍由原入口管理。 */
    static void remember(JSONObject player, JSONObject page) {
        if (page.getInt("region") != 0 || !page.has("printSource")) return;
        var latest = player.optJSONObject("atelierLatest");
        if (latest == null) player.put("atelierLatest", latest = new JSONObject());
        String route = page.getString("route");
        var previous = latest.optJSONObject(route);
        if (previous == null || page.getLong("completedAt") > previous.getLong("completedAt")) latest.put(route, page);
    }

    static JSONObject publicPage(JSONObject page) {
        return new JSONObject(page, new String[]{"region", "route", "pet", "mount", "story", "completedAt", "travelers", "vehicle", "petName", "authorName"})
                .put("sourceId", page.opt("printSource"));
    }

    record Source(String id, JSONObject page, String peer) { }

    static Map<String,Source> sources(String actor, JSONObject player) {
        Map<String,Source> found = new LinkedHashMap<>();
        for (String field : List.of("journeyPages", "journeyReflections", "atelierLatest")) {
            var group = player.optJSONObject(field);
            if (group == null) continue;
            for (String key : group.keySet()) {
                var page = group.getJSONObject(key);
                if (page.getInt("region") != 0) continue;
                String id = page.optString("printSource");
                if (id.isEmpty()) {
                    // 老存档没有永久行程编号。只使用已冻结的路线、时间和本人身份生成稳定的单幅标识。
                    String legacy = actor + "/0/" + page.getString("route") + "/" + page.optLong("completedAt");
                    id = UUID.nameUUIDFromBytes(legacy.getBytes(StandardCharsets.UTF_8)).toString();
                }
                String host = page.optString("printHost"), guest = page.optString("printGuest");
                String peer = host.equals(actor) ? guest : guest.equals(actor) ? host : "";
                found.putIfAbsent(id, new Source(id, publicPage(page), peer));
            }
        }
        return found;
    }

    JSONObject view(String actor, JSONObject player) throws RepositoryException {
        var works = new JSONArray();
        var gifts = new JSONArray();
        for (var row : prints.select("SELECT " + WORK_COLUMNS + " FROM " + prints.getName()
                + " WHERE ownerId=? ORDER BY madeAt DESC,oId", actor)) {
            (row.getInt("received") == 1 ? works : gifts).put(workView(row));
        }
        var sources = sources(actor, player);
        var reserved = new HashSet<String>();
        if (!sources.isEmpty()) {
            String ids = String.join(",", java.util.Collections.nCopies(sources.size(), "?"));
            for (var row : prints.select("SELECT sourceId FROM " + prints.getName()
                    + " WHERE sourceId IN (" + ids + ")", sources.keySet().toArray())) reserved.add(row.getString("sourceId"));
        }
        var originals = new JSONArray();
        sources.values().stream().sorted(Comparator.<Source>comparingLong(s -> s.page.optLong("completedAt")).reversed()
                .thenComparing(Source::id)).forEach(s -> originals.put(new JSONObject().put("id", s.id)
                .put("page", s.page).put("pairEligible", !s.peer.isEmpty() && !reserved.contains(s.id))));
        Long balance = wallet.balance(actor);
        return new JSONObject().put("coins", balance == null ? 0L : balance)
                .put("prices", new JSONObject().put("single", SINGLE).put("pair", PAIR).put("bamboo", BAMBOO))
                .put("bamboo", player.optBoolean("atelierBamboo")).put("sources", originals)
                .put("works", works).put("gifts", gifts).put("mounted", player.optString("mountedPrint"));
    }

    private static JSONObject workView(JSONObject row) {
        return new JSONObject().put("id", row.getString("oId")).put("source", row.getString("sourceId"))
                .put("page", new JSONObject(row.getString("pageJson"))).put("frame", row.getString("frameStyle"))
                .put("inscription", row.getString("inscription")).put("signature", row.getInt("signedPrint") == 1);
    }

    JSONObject command(String actor, JSONObject player, String action, JSONObject input, long now) throws RepositoryException {
        switch (action) {
            case "trip-print": return make(actor, player, input, now);
            case "trip-frame-buy": {
                keys(input, "price");
                price(input, BAMBOO);
                if (player.optBoolean("atelierBamboo")) throw conflict("已经拥有青竹溪石框");
                pay(actor, BAMBOO, action, "bamboo", now);
                player.put("atelierBamboo", true);
                return message("已永久解锁青竹溪石框").put("paidCoins", BAMBOO);
            }
            case "trip-print-style": keys(input, "work", "frame"); break;
            case "trip-print-hang", "trip-print-claim": keys(input, "work"); break;
            default: throw ApiV3WriteInputs.invalid();
        }
        String id = ApiV3WriteInputs.string(input, "work", 36, false);
        if (action.equals("trip-print-hang") && id.isEmpty()) {
            player.remove("mountedPrint");
            return message("已收起洞府装裱画");
        }
        var rows = prints.select("SELECT received,frameStyle FROM " + prints.getName() + " WHERE oId=? AND ownerId=? FOR UPDATE", id, actor);
        if (rows.isEmpty()) throw conflict("请先在自己的画册选择作品");
        var row = rows.getFirst();
        if (action.equals("trip-print-claim")) {
            if (row.getInt("received") == 0) prints.update(id, new JSONObject().put("received", 1), "received");
            return message("同行画已收入画册").put("work", id);
        }
        if (row.getInt("received") != 1) throw conflict("请先在驿站领取同行画");
        if (action.equals("trip-print-style")) {
            var frame = frame(input);
            if (!frame.equals(row.getString("frameStyle"))) {
                requireFrame(player, frame);
                prints.update(id, new JSONObject().put("frameStyle", frame), "frameStyle");
            }
            return message("已为作品换框").put("work", id);
        }
        player.put("mountedPrint", id).put("journeyFrame", "");
        return message("作品已挂入洞府").put("work", id);
    }

    private JSONObject make(String actor, JSONObject player, JSONObject input, long now) throws RepositoryException {
        keys(input, "source", "edition", "frame", "inscription", "signature", "price");
        String id = ApiV3WriteInputs.string(input, "source", 36, false);
        String edition = choice(input, "edition", "single", "pair");
        boolean pair = edition.equals("pair");
        int cost = pair ? PAIR : SINGLE;
        price(input, cost);
        String frame = frame(input);
        requireFrame(player, frame);
        String inscription = choice(input, "inscription", "story", "place");
        boolean signature = ApiV3WriteInputs.bool(input, "signature", false);
        Source source = sources(actor, player).get(id);
        if (source == null) throw conflict("原片已更新，请重新选择青竹谷行程");
        if (pair && source.peer.isEmpty()) throw conflict("只有可核实双方身份的同行记录才可做双份");
        // 双方同时购买也按同一顺序占用作品；已有单幅或待领作品都不能覆盖。
        var owners = pair ? List.of(actor, source.peer).stream().sorted().toList() : List.of(actor);
        String ownWork = "";
        for (String owner : owners) {
            String work = UUID.randomUUID().toString();
            String table = prints.getName();
            ApiV3TransactionStatements.execute("INSERT INTO " + table
                    + " (oId,sourceId,ownerId,pageJson,frameStyle,inscription,signedPrint,received,madeAt) VALUES (?,?,?,?,?,?,?,?,?)"
                    + " ON DUPLICATE KEY UPDATE oId=oId", work, id, owner, source.page.toString(), frame, inscription,
                    signature ? 1 : 0, owner.equals(actor) ? 1 : 0, now);
            var stored = prints.select("SELECT oId FROM " + table + " WHERE sourceId=? AND ownerId=? FOR UPDATE", id, owner);
            if (stored.size() != 1 || !work.equals(stored.getFirst().getString("oId"))) throw conflict("这次旅行已有作品，请查看画册或待领同行画");
            if (owner.equals(actor)) ownWork = work;
        }
        pay(actor, cost, "trip-print", ownWork, now);
        return message(pair ? "双份同行画已装裱，搭子可到驿站领取" : "旅行画已装裱").put("source", id)
                .put("edition", edition).put("frame", frame).put("inscription", inscription).put("signature", signature)
                .put("work", ownWork).put("paidCoins", cost);
    }

    private void pay(String actor, int amount, String operation, String ref, long now) throws RepositoryException {
        wallet.open(actor);
        wallet.change(actor, -amount, operation, ref, now);
    }

    private static void keys(JSONObject input, String... fields) {
        if (!input.keySet().equals(Set.of(fields))) throw ApiV3WriteInputs.invalid();
    }

    private static String choice(JSONObject input, String key, String first, String second) {
        String value = ApiV3WriteInputs.string(input, key, 8, false);
        if (!first.equals(value) && !second.equals(value)) throw ApiV3WriteInputs.invalid();
        return value;
    }
    private static String frame(JSONObject input) { return choice(input, "frame", "plain", "bamboo"); }
    private static void requireFrame(JSONObject player, String frame) {
        if (frame.equals("bamboo") && !player.optBoolean("atelierBamboo")) throw conflict("请先解锁青竹溪石框");
    }
    private static void price(JSONObject input, int expected) {
        if (ApiV3WriteInputs.integer(input, "price", -1, 1, Integer.MAX_VALUE) != expected)
            throw new ApiV3Exception(409, "quote_changed", "价格已更新，请重新确认");
    }
    private static JSONObject message(String text) { return new JSONObject().put("message", text); }
    private static ApiV3Exception conflict(String text) { return new ApiV3Exception(409, "cultivation_atelier_conflict", text); }
}
