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
import org.b3log.symphony.repository.CultivationTripInviteRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.b3log.symphony.repository.ParkingPassengerRepository;
import org.b3log.symphony.repository.ParkingSessionRepository;
import org.b3log.symphony.repository.ParkingVisitRepository;
import org.b3log.symphony.repository.PartnerMemberRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;
import java.util.UUID;

/** 驿站与灵圃只产生画页和染方，随修仙命令的原子事务保存。 */
@Service
public class CultivationJourneyService {
    private static final int GROW_HOURS = 8;
    private static final long HOUR = 3_600_000L;
    @Inject private CultivationTripInviteRepository invites;
    @Inject private PartnerMemberRepository members;
    @Inject private UserRepository users;
    @Inject private UserPetRepository pets;
    @Inject private ParkingGarageRepository garages;
    @Inject private ParkingSessionRepository drives;
    @Inject private ParkingVisitRepository visits;
    @Inject private ParkingPassengerRepository passengers;

    private enum Route {
        foot("古道步行", "沿古道步行，在溪边歇脚，把山色画进手记。"),
        pet("灵宠引路", "灵宠循着足印钻进小径，你跟过山坳，看见一片藏在林后的浅滩。"),
        cart("驿车巡游", "驿车沿山路盘旋而上，在最后一站停下，你从车窗记下沿途景色。");
        final String title, story;
        Route(String title, String story) { this.title = title; this.story = story; }
    }

    public JSONObject catalog() {
        var routes = new JSONArray();
        for (var r : Route.values()) routes.put(new JSONObject().put("id", r.name()).put("name", r.title).put("description", r.story));
        return new JSONObject().put("routes", routes).put("growHours", GROW_HOURS).put("seeds", new JSONArray()
                .put(seed(0, "青竹谷霜竹", "mist-dye")).put(seed(2, "赤霞岭金蕊", "ember-dye")));
    }

    private static JSONObject seed(int region, String name, String dye) {
        return new JSONObject().put("region", region).put("name", name).put("dye", dye);
    }

    static void collect(JSONObject p, JSONObject page) {
        JSONObject pages = p.optJSONObject("journeyPages");
        if (pages == null) p.put("journeyPages", pages = new JSONObject());
        String key = page.getInt("region") + "/" + page.getString("route");
        if (!pages.has(key)) pages.put(key, page);
    }

    public void settle(String actor, JSONObject p) throws RepositoryException {
        // 发起人下一次事务领取。回执保留到本人换发邀请，双方同时应邀也只锁各自处理的那一封。
        var rows = invites.select("SELECT pageJson FROM " + invites.getName() + " WHERE oId=? AND accepted=1", actor);
        if (!rows.isEmpty()) {
            collect(p, new JSONObject(rows.getFirst().getString("pageJson")));
        }
    }

    private JSONArray partners(String actor) throws RepositoryException {
        return new JSONArray(members.select("SELECT m.oId AS id,COALESCE(NULLIF(u.userNickname,''),u.userName) AS name FROM "
                + members.getName()+" m JOIN "+users.getName()+" u ON u.oId COLLATE utf8mb4_0900_ai_ci=m.oId"
                + " WHERE m.holder=? AND m.joined=1 AND u.userStatus=0 ORDER BY m.oId", actor));
    }

    public JSONObject view(String actor, JSONObject p, long now) throws RepositoryException {
        var incoming = new JSONArray();
        Object outgoing = JSONObject.NULL;
        String query = "SELECT i.oId,i.ticket,i.expiresAt,i.pageJson,"
                + "COALESCE(NULLIF(sender.userNickname,''),sender.userName,'道友') AS fromName,"
                + "COALESCE(NULLIF(recipient.userNickname,''),recipient.userName,'道友') AS toName FROM "
                + invites.getName() + " i LEFT JOIN " + users.getName() + " sender ON sender.oId COLLATE utf8mb4_0900_ai_ci=i.oId"
                + " LEFT JOIN " + users.getName() + " recipient ON recipient.oId COLLATE utf8mb4_0900_ai_ci=i.peer"
                + " WHERE (i.oId=? OR i.peer=?) AND i.accepted=0 AND i.expiresAt>? ORDER BY i.expiresAt";
        for (var row : invites.select(query, actor, actor, now)) {
            var page = new JSONObject(row.getString("pageJson"));
            var invite = new JSONObject().put("fromName", row.getString("fromName")).put("toName", row.getString("toName"))
                    .put("ticket", row.getString("ticket")).put("expiresAt", row.getLong("expiresAt"))
                    .put("region", page.getInt("region")).put("route", page.getString("route"));
            if (actor.equals(row.getString("oId"))) outgoing = invite; else incoming.put(invite);
        }
        var pages = new JSONArray();
        var saved = p.optJSONObject("journeyPages");
        if (saved != null) saved.keySet().stream().sorted().forEach(key -> pages.put(saved.getJSONObject(key)));
        return new JSONObject().put("partners", partners(actor)).put("incoming", incoming).put("outgoing", outgoing)
                .put("pages", pages).put("framed", p.optString("journeyFrame"))
                .put("seeds", p.optJSONArray("gardenSeeds") == null ? new JSONArray() : p.getJSONArray("gardenSeeds"))
                .put("plot", p.has("gardenPlot") ? p.getJSONObject("gardenPlot") : JSONObject.NULL);
    }

    public boolean supports(String action) {
        return switch (action) {
            case "trip-go", "trip-invite", "trip-accept", "trip-cancel", "trip-frame", "garden-gather", "garden-plant", "garden-harvest" -> true;
            default -> false;
        };
    }

    public JSONObject command(String actor, JSONObject p, String action, JSONObject input, long now) throws RepositoryException {
        Set<String> required = switch (action) {
            case "trip-go" -> Set.of("region","route");
            case "trip-invite" -> Set.of("region","route","peer");
            case "trip-accept","trip-cancel" -> Set.of("ticket");
            case "trip-frame" -> Set.of("page");
            case "garden-gather","garden-plant" -> Set.of("region");
            case "garden-harvest" -> Set.of();
            default -> throw ApiV3WriteInputs.invalid();
        };
        if (!input.keySet().equals(required)) throw ApiV3WriteInputs.invalid();
        if (action.startsWith("garden-")) return garden(p, action, input, now);
        if (action.equals("trip-frame")) {
            String key = ApiV3WriteInputs.string(input,"page",20,false);
            var pages = p.optJSONObject("journeyPages");
            if (!key.isEmpty() && (pages == null || !pages.has(key))) throw conflict("请先走完这条路线");
            p.put("journeyFrame", key);
            return message(key.isEmpty() ? "已收起画页" : "画页已挂入洞府");
        }
        if (action.equals("trip-accept") || action.equals("trip-cancel")) {
            String ticket = ApiV3WriteInputs.string(input, "ticket", 36, false);
            return answer(actor, p, ticket, action.equals("trip-accept"));
        }
        int region = ApiV3WriteInputs.integer(input,"region",-1,0,8);
        if (region > p.getInt("realm")) throw conflict("当前境界尚未解锁目的地");
        Route route = switch (ApiV3WriteInputs.string(input, "route", 8, false)) {
            case "foot" -> Route.foot;
            case "pet" -> Route.pet;
            case "cart" -> Route.cart;
            default -> throw ApiV3WriteInputs.invalid();
        };
        var page = page(actor, region, route);
        if (action.equals("trip-go")) {
            collect(p, page);
            return message(page.getString("story"));
        }
        String peer = ApiV3WriteInputs.string(input,"peer",19,false);
        return invite(actor, p, peer, page, now);
    }

    private JSONObject invite(String actor, JSONObject p, String peer, JSONObject page, long now) throws RepositoryException {
        String ticket = UUID.randomUUID().toString();
        long expiresAt = now + 24 * HOUR;
        // 创建和替换都先锁发起人的邀请行，空表时也不用为不同发起人锁同一片索引空隙。
        ApiV3TransactionStatements.execute("INSERT INTO " + invites.getName()
                + " (oId,peer,ticket,accepted,expiresAt,pageJson) VALUES (?,?,?,0,?,?) ON DUPLICATE KEY UPDATE oId=oId",
                actor, peer, ticket, expiresAt, page.toString());
        var row = invites.select("SELECT oId,ticket,expiresAt,accepted,pageJson FROM "
                + invites.getName() + " WHERE oId=? FOR UPDATE", actor).getFirst();
        if (!ticket.equals(row.getString("ticket"))) {
            if (row.getInt("accepted") == 1) {
                collect(p, new JSONObject(row.getString("pageJson")));
            } else if (row.getLong("expiresAt") > now) {
                throw conflict("请先处理上一封同行邀请");
            }
            invites.update(actor, row.put("peer", peer).put("ticket", ticket).put("accepted", 0)
                    .put("expiresAt", expiresAt).put("pageJson", page.toString()), "peer", "ticket", "accepted", "expiresAt", "pageJson");
        }
        requirePartner(actor, peer);
        return message("已留下同行邀请，搭子可在驿站应邀");
    }

    private JSONObject answer(String actor, JSONObject p, String ticket, boolean accept) throws RepositoryException {
        String select = "SELECT oId,expiresAt,pageJson,accepted FROM " + invites.getName();
        var rows = accept
                ? invites.select(select + " WHERE peer=? AND ticket=? FOR UPDATE", actor, ticket)
                : invites.select(select + " WHERE (peer=? OR oId=?) AND ticket=? FOR UPDATE", actor, actor, ticket);
        if (rows.isEmpty()) throw conflict("这封同行邀请已结束");
        var row = rows.getFirst();
        if (row.getInt("accepted") != 0 || row.getLong("expiresAt") <= System.currentTimeMillis())
            throw conflict("这封同行邀请已结束");
        String sender = row.getString("oId");
        if (!accept) {
            invites.remove(sender);
            return message("已结束本次邀请");
        }
        requirePartner(sender, actor);
        var page = new JSONObject(row.getString("pageJson"));
        if (p.getInt("realm") < page.getInt("region")) throw conflict("当前境界尚未解锁目的地");
        page.put("story", page.getString("story") + " 你与搭子在终点会合，一同记下沿途见闻。");
        collect(p, page);
        invites.update(sender, row.put("accepted", 1).put("pageJson", page.toString()), "accepted", "pageJson");
        return message("你们结伴走完了这条路线，画页已收入手记");
    }

    private void requirePartner(String actor, String peer) throws RepositoryException {
        if (actor.equals(peer) || members.select("SELECT oId FROM " + members.getName()
                + " WHERE oId=? AND holder=? AND joined=1 FOR SHARE", peer, actor).isEmpty()) {
            throw conflict("请选择仍在经营中的搭子");
        }
    }

    private JSONObject page(String actor, int region, Route route) throws RepositoryException {
        String pet = "", mount = "";
        if (route == Route.pet) {
            var found = pets.select("SELECT speciesId FROM "+pets.getName()+" WHERE userId=? LIMIT 1",actor);
            if (found.isEmpty()) throw conflict("灵宠引路需要本人灵宠");
            pet = found.getFirst().getString("speciesId");
        } else if (route == Route.cart) {
            if (garages.select("SELECT oId FROM "+garages.getName()+" WHERE oId=?",actor).isEmpty()) throw conflict("驿车巡游需要本人车库");
            var found = drives.select("SELECT v.mountStyle,p.speciesId FROM "+drives.getName()+" s LEFT JOIN "+visits.getName()
                    +" v ON v.oId=s.oId LEFT JOIN "+passengers.getName()+" p ON p.oId=s.oId WHERE s.driverId=? ORDER BY s.startedAt DESC,s.oId DESC LIMIT 1",actor);
            if (!found.isEmpty()) {
                mount = found.getFirst().optString("mountStyle","");
                pet = found.getFirst().optString("speciesId","");
            }
        }
        return new JSONObject().put("region",region).put("route",route.name()).put("pet",pet).put("mount",mount)
                .put("story",CultivationRules.mapName(region)+" · "+route.story);
    }

    static JSONObject garden(JSONObject p, String action, JSONObject input, long now) {
        var seeds = p.optJSONArray("gardenSeeds");
        if (seeds == null) p.put("gardenSeeds", seeds = new JSONArray());
        var plot = p.optJSONObject("gardenPlot");
        if (action.equals("garden-harvest")) {
            if (plot == null || now < plot.getLong("readyAt")) throw conflict("花色还未成熟");
            int region = plot.getInt("region");
            CultivationEquipment.grantGardenDye(p,region == 0 ? "mist-dye" : "ember-dye");
            p.remove("gardenPlot");
            return message("染方已收入衣橱，可以反复使用");
        }
        int region = ApiV3WriteInputs.integer(input,"region",-1,0,8);
        if ((region != 0 && region != 2) || region > p.getInt("realm")) throw conflict("此处没有可采的染种");
        if (CultivationEquipment.owns(p,region == 0 ? "mist-dye" : "ember-dye")) throw conflict("已经掌握这张染方");
        int index = -1;
        for (int i = 0; i < seeds.length(); i++) if (seeds.getInt(i) == region) index = i;
        if (action.equals("garden-gather")) {
            if (p.optInt("worldRegion",0) != region || index >= 0 || (plot != null && plot.getInt("region") == region))
                throw conflict("请在种源所在地图采集，每种可保留一份");
            seeds.put(region);
            return message("采得染种，可带回洞府培育");
        }
        if (plot != null || index < 0) throw conflict("需要空闲灵圃和对应染种");
        seeds.remove(index);
        p.put("gardenPlot",new JSONObject().put("region",region).put("readyAt",now+GROW_HOURS*HOUR));
        return message("已种下染种，八小时后可收取染方");
    }

    private static JSONObject message(String text) { return new JSONObject().put("message",text); }
    private static ApiV3Exception conflict(String text) { return new ApiV3Exception(409,"cultivation_journey_conflict",text); }
}
