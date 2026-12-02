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
import org.b3log.symphony.service.CultivationEquipment.Item;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ParkingRules;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 驿站出游、补给和灵圃随修仙命令的原子事务保存。 */
@Service
public class CultivationJourneyService {
    private static final int GROW_HOURS = 8;
    private static final long HOUR = 3_600_000L;
    private static final int PENDING = 0, ACCEPTED = 1, DECLINED = 2;
    @Inject private CultivationAtelierService atelier;
    @Inject private GameWalletService wallet;
    @Inject private CultivationTripInviteRepository invites;
    @Inject private PartnerMemberRepository members;
    @Inject private UserRepository users;
    @Inject private UserPetRepository pets;
    @Inject private ParkingGarageRepository garages;
    @Inject private ParkingSessionRepository drives;
    @Inject private ParkingVisitRepository visits;
    @Inject private ParkingPassengerRepository passengers;

    enum Route {
        foot("古道步行", "徒步走访目的地，沿途见闻可收入手记。"),
        pet("灵宠引路", "由自己的灵宠领路，探访步行古道之外的去处。"),
        cart("驿车巡游", "拥有车库后可乘驿车出游，记录沿途见闻。");
        final String title, description;
        Route(String title, String description) { this.title = title; this.description = description; }

        String story(int region) {
            Trail itinerary = trail(region);
            return CultivationRules.mapName(region) + " · " + itinerary.story(this);
        }
    }

    private record Trail(Item dye, String seed, String swatch, String footStory, String petStory, String cartStory) {
        JSONObject seedView() {
            int region = dye.minRealm;
            return new JSONObject().put("region", region).put("name", CultivationRules.mapName(region) + seed)
                    .put("dye", dye.id).put("swatch", swatch);
        }

        String story(Route route) {
            return switch (route) {
                case foot -> footStory;
                case pet -> petStory;
                case cart -> cartStory;
            };
        }
    }

    private static final List<Trail> TRAILS = List.of(
            new Trail(Item.MIST, "霜竹", "#87A9A2",
                    "雨水从竹梢落进废弃的竹筒，一节一节敲响。你在泉边坐下，听完了这一场雨。",
                    "灵宠钻过低垂的竹枝，回头叫你跟上。浅溪对岸，一只竹影狼正把两只幼崽叼回窝里。",
                    "驿车驶过晾竹场，车夫用竹哨给守桥人报信。你记下桥闸抬起时，翠竹铺满水面的倒影。"),
            new Trail(Item.CLOUD, "雾绒", "#D7D9CD",
                    "白雾没过了栈道的扶手。你摸着旧绳登上最后一级石阶，脚下的云海正托起三座山尖。",
                    "灵宠嗅出雾里一条羊肠小路。你跟它停在老松下，看松针上的水珠一滴滴落进山泉。",
                    "驿车沿云栖山腰盘了三道弯，同一棵歪松在窗外出现了三次，每次都比上一次低。"),
            new Trail(Item.EMBER, "金蕊", "#BB873E",
                    "赤色岩壁被落日照得透亮。你沿晒暖的石阶上岭，在背阴处找到一枚凉得像水的石子。",
                    "灵宠避开热气冒出的石缝，领你走到岭背。岩燕贴着赭红山壁飞过，羽尖掠下一片丹霞花瓣。",
                    "驿车在岭口换下热烫的车轴。你趁歇脚走近赤岩关，将关墙上层层褪色的朱漆画进手记。"),
            new Trail(Item.MARSH, "浮萍", "#437C68",
                    "湖面淹了旧石道，只有几块青石还露着头。你踏石走到泽心，惊起一圈贴水飞的白鹭。",
                    "灵宠伸爪拨开浮萍，水下露出排成一线的木桩。你跟过浅滩，看见芦苇间藏着一湾碧水。",
                    "驿车在泽边驶上宽木渡船。船工撑篙时，车轮也跟着轻轻晃动，苇岸从两边缓缓倒退。"),
            new Trail(Item.SUNSET, "晚穗", "#DD8845",
                    "日影掠过长草，整片原野亮起一条金线。你追着光走到界碑，晚穗刚好擦过衣袖。",
                    "灵宠在草海里追逐自己的长影，忽然从另一端探出头来，一身绒毛都沾着橙色的花粉。",
                    "驿车沿两道古车辙穿过流光原。夕阳贴着辙痕一路滑到地平线，你在手记上留了两条亮边。"),
            new Trail(Item.VEIL, "影兰", "#8B79AE",
                    "石拱门有三道影子。你沿着唯一沾露的一道踏进雾谷，回头看时，门外已是另一片天空。",
                    "雾中同时出现三条灵宠的尾影。你听脚爪落地的轻响跟上真身，在空心石后找到了影兰。",
                    "车灯照亮太虚境的悬石，轮声却从头顶传来。车夫敲响车铃，借回声把驿车领出了雾环。"),
            new Trail(Item.TIDE, "潮藻", "#426D99",
                    "退潮露出一道黑礁堤。你数着礁池一路走去，每处积水都盛着一颗刚刚亮起的星。",
                    "灵宠趴在礁石上侧耳听潮，忽然拍了拍水面。一串蓝光沿潮藻散开，指向遍布贝壳的沙洲。",
                    "海岸驿道要等退潮才通车。你坐在车头，看潮标一格格露出水面，远岛的航灯也依次亮起。"),
            new Trail(Item.STORM, "雷蓟", "#535581",
                    "九霄台上的铜铃在雷响后才颤动。你沿避风的石廊登顶，听完一声雷怎样滚过九级台阶。",
                    "雷光亮起时，灵宠停在背风的石柱旁。你顺着它的目光看去，一簇雷蓟正迎着细雨舒开花瓣。",
                    "驿车在悬桥前收起铜饰。你数着雷声间的空隙，陪车夫穿过湿亮的桥板，云下群峰一闪而过。"),
            new Trail(Item.GATE, "朱槿", "#AB504A",
                    "断裂的门轴上还挂着一截朱绳。你穿过天门墟的空门框，把远处山河画在了门原本所在的地方。",
                    "灵宠从倒塌的匾额下钻出，额头蹭了点朱砂。你俯身望去，一朵朱槿正从旧门槛的裂缝里长出来。",
                    "石道尽头只余半座驿亭。你下车扶正最后一块里程碑，车辙印到天门旧址便停了下来。"));

    static String dyeSwatch(String id) {
        if (Item.LEAF.id.equals(id)) return "#588260";
        if (Item.ROSE.id.equals(id)) return "#AA5156";
        for (Trail trail : TRAILS) if (trail.dye.id.equals(id)) return trail.swatch;
        return null;
    }

    private static Trail trail(int region) {
        for (Trail trail : TRAILS) if (trail.dye.minRealm == region) return trail;
        throw ApiV3WriteInputs.invalid();
    }

    public JSONObject catalog() {
        var routes = new JSONArray();
        for (var r : Route.values()) routes.put(new JSONObject().put("id", r.name()).put("name", r.title).put("description", r.description));
        var seeds = new JSONArray();
        for (Trail trail : TRAILS) seeds.put(trail.seedView());
        return new JSONObject().put("routes", routes).put("growHours", GROW_HOURS).put("seeds", seeds);
    }

    static void collect(JSONObject p, JSONObject page) {
        JSONObject pages = p.optJSONObject("journeyPages");
        if (pages == null) p.put("journeyPages", pages = new JSONObject());
        String key = page.getInt("region") + "/" + page.getString("route");
        CultivationAtelierService.remember(p, page);
        if (!pages.has(key)) {
            pages.put(key, page);
            return;
        }
        long at = page.optLong("completedAt");
        long acquired = CultivationArtifacts.acquiredAt(p, "mirror");
        // 旧邀请的回执可以在多次登录时再次结算。只为持镜后的真实重游更新最近一张。
        if (acquired <= 0 || at < acquired || at <= pages.getJSONObject(key).optLong("completedAt")) return;
        var reflections = p.optJSONObject("journeyReflections");
        if (reflections == null) p.put("journeyReflections", reflections = new JSONObject());
        var last = reflections.optJSONObject(key);
        if (last == null || at > last.getLong("completedAt")) reflections.put(key, page);
    }

    public void settle(String actor, JSONObject p) throws RepositoryException {
        // 发起人下一次事务领取。回执保留到本人换发邀请，双方同时应邀也只锁各自处理的那一封。
        var rows = invites.select("SELECT pageJson FROM " + invites.getName() + " WHERE oId=? AND accepted=?", actor, ACCEPTED);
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
        String query = "SELECT i.oId,i.ticket,i.expiresAt,i.accepted,i.pageJson,"
                + "IF(m.oId IS NULL,NULL,COALESCE(JSON_UNQUOTE(JSON_EXTRACT(m.meters,'$[0].holdingRef')),'')) AS holdingRef,"
                + "COALESCE(NULLIF(sender.userNickname,''),sender.userName,'道友') AS fromName,"
                + "COALESCE(NULLIF(recipient.userNickname,''),recipient.userName,'道友') AS toName FROM "
                + invites.getName() + " i LEFT JOIN " + users.getName() + " sender ON sender.oId COLLATE utf8mb4_0900_ai_ci=i.oId"
                + " LEFT JOIN " + users.getName() + " recipient ON recipient.oId COLLATE utf8mb4_0900_ai_ci=i.peer"
                + " LEFT JOIN " + members.getName() + " m ON m.oId=i.peer AND m.holder=i.oId AND m.joined=1 AND i.accepted=0"
                + " WHERE ((i.oId=? OR i.peer=?) AND i.accepted=? AND i.expiresAt>?)"
                + " OR (i.oId=? AND i.accepted IN (?,?)) ORDER BY i.expiresAt";
        var invitations = invitationState(actor, invites.select(query, actor, actor, PENDING, now, actor, ACCEPTED, DECLINED));
        Long balance = wallet.balance(actor);
        long coins = balance == null ? 0L : balance;
        return invitations.put("atelier", atelier.view(actor, p, coins)).put("supplies", CultivationSupplies.view(p, coins, now))
                .put("partners", partners(actor))
                .put("pages", pages(p, "journeyPages")).put("reflections", pages(p, "journeyReflections"))
                .put("framed", p.optString("journeyFrame"))
                .put("seeds", p.optJSONArray("gardenSeeds") == null ? new JSONArray() : p.getJSONArray("gardenSeeds"))
                .put("plot", p.has("gardenPlot") ? p.getJSONObject("gardenPlot") : JSONObject.NULL);
    }

    static JSONObject invitationState(String actor, List<JSONObject> rows) {
        var incoming = new JSONArray();
        var state = new JSONObject().put("incoming", incoming).put("outgoing", JSONObject.NULL).put("outgoingResult", JSONObject.NULL);
        for (var row : rows) {
            var page = new JSONObject(row.getString("pageJson"));
            var invite = new JSONObject().put("ticket", row.getString("ticket")).put("toName", row.getString("toName"))
                    .put("region", page.getInt("region")).put("route", page.getString("route"));
            boolean sender = actor.equals(row.getString("oId"));
            int decision = row.getInt("accepted");
            if (decision == PENDING) {
                if (!matchesHolding(page, row.optString("holdingRef", null))) continue;
                invite.put("fromName", row.getString("fromName")).put("expiresAt", row.getLong("expiresAt"));
                if (sender) state.put("outgoing", invite);
                else incoming.put(invite);
            } else if (sender && (decision == ACCEPTED || decision == DECLINED)) {
                state.put("outgoingResult", invite.put("status", decision == ACCEPTED ? "accepted" : "declined"));
            }
        }
        return state;
    }

    private static JSONArray pages(JSONObject p, String field) {
        var result = new JSONArray();
        var saved = p.optJSONObject(field);
        if (saved != null) saved.keySet().stream().sorted().forEach(key -> result.put(CultivationAtelierService.publicPage(saved.getJSONObject(key))));
        return result;
    }

    public boolean supports(String action) {
        return CultivationSupplies.PURCHASE.equals(action) || CultivationAtelierService.ACTIONS.contains(action) || switch (action) {
            case "trip-go", "trip-invite", "trip-accept", "trip-cancel", "trip-frame", "garden-gather", "garden-plant", "garden-harvest" -> true;
            default -> false;
        };
    }

    public JSONObject command(String actor, JSONObject p, String action, JSONObject input, long now) throws RepositoryException {
        if (CultivationSupplies.PURCHASE.equals(action)) return CultivationSupplies.buy(wallet, actor, p, input, now);
        if (CultivationAtelierService.ACTIONS.contains(action)) return atelier.command(actor, p, action, input, now);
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
            boolean reflection = key.startsWith("mirror:");
            var pages = p.optJSONObject(reflection ? "journeyReflections" : "journeyPages");
            String route = reflection ? key.substring("mirror:".length()) : key;
            if (!key.isEmpty() && (pages == null || !pages.has(route))) throw conflict("请先走完这条路线并收录画页");
            p.remove("mountedPrint");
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
            if (region == 0) {
                page.put("printSource", UUID.randomUUID().toString()).put("authorName", authorName(actor));
            }
            collect(p, page.put("completedAt", now));
            return message(page.getString("story"));
        }
        String peer = ApiV3WriteInputs.string(input,"peer",19,false);
        return invite(actor, p, peer, page, now);
    }

    private JSONObject invite(String actor, JSONObject p, String peer, JSONObject page, long now) throws RepositoryException {
        String holding = partnerHolding(actor, peer);
        if (holding == null) throw conflict("请选择仍在经营中的搭子");
        if (!holding.isEmpty()) page.put("holdingRef", holding);
        String ticket = UUID.randomUUID().toString();
        long expiresAt = now + 24 * HOUR;
        // 创建和替换按发起人串行，空表时也不用为不同发起人锁同一片索引空隙。
        ApiV3TransactionStatements.execute("INSERT INTO " + invites.getName()
                + " (oId,peer,ticket,accepted,expiresAt,pageJson) VALUES (?,?,?,0,?,?) ON DUPLICATE KEY UPDATE oId=oId",
                actor, peer, ticket, expiresAt, page.toString());
        var row = invites.select("SELECT oId,peer,ticket,expiresAt,accepted,pageJson FROM "
                + invites.getName() + " WHERE oId=? FOR UPDATE", actor).getFirst();
        if (!ticket.equals(row.getString("ticket"))) {
            if (row.getInt("accepted") == ACCEPTED) {
                collect(p, new JSONObject(row.getString("pageJson")));
            } else if (row.getInt("accepted") == PENDING && row.getLong("expiresAt") > now
                    && matchesHolding(new JSONObject(row.getString("pageJson")), partnerHolding(actor, row.getString("peer")))) {
                throw conflict("请先处理上一封同行邀请");
            }
            invites.update(actor, row.put("peer", peer).put("ticket", ticket).put("accepted", PENDING)
                    .put("expiresAt", expiresAt).put("pageJson", page.toString()), "peer", "ticket", "accepted", "expiresAt", "pageJson");
        }
        return message("已留下同行邀请，搭子可在驿站应邀");
    }

    private JSONObject answer(String actor, JSONObject p, String ticket, boolean accept) throws RepositoryException {
        String select = "SELECT oId,peer,expiresAt,pageJson,accepted FROM " + invites.getName();
        var rows = accept
                ? invites.select(select + " WHERE peer=? AND ticket=? FOR UPDATE", actor, ticket)
                : invites.select(select + " WHERE (peer=? OR oId=?) AND ticket=? FOR UPDATE", actor, actor, ticket);
        if (rows.isEmpty()) throw conflict("这封同行邀请已结束");
        var row = rows.getFirst();
        String sender = row.getString("oId");
        var page = new JSONObject(row.getString("pageJson"));
        if (row.getInt("accepted") != PENDING || !matchesHolding(page, partnerHolding(sender, row.getString("peer"))))
            throw conflict("这封同行邀请已结束");
        long answeredAt = System.currentTimeMillis();
        if (row.getLong("expiresAt") <= answeredAt) throw conflict("这封同行邀请已结束");
        if (!accept) {
            if (sender.equals(actor)) {
                invites.remove(sender);
            } else {
                // 婉拒留给发起人查阅，同时结束有效期，让旧版节点也能立即换发邀请。
                invites.update(sender, row.put("accepted", DECLINED).put("expiresAt", 0L), "accepted", "expiresAt");
            }
            return message("已结束本次邀请");
        }
        page.remove("holdingRef");
        if (p.getInt("realm") < page.getInt("region")) throw conflict("当前境界尚未解锁目的地");
        var travelers = travelerNames(sender, actor);
        if (page.getInt("region") == 0) {
            page.put("printSource", ticket).put("printHost", sender).put("printGuest", actor);
        }
        page.put("completedAt", answeredAt).put("travelers", travelers)
                .put("story", page.getString("story") + " 你与搭子在终点会合，一同记下沿途见闻。");
        collect(p, page);
        invites.update(sender, row.put("accepted", ACCEPTED).put("pageJson", page.toString()), "accepted", "pageJson");
        return message("你们结伴走完了这条路线，画页已收入手记");
    }

    private static boolean matchesHolding(JSONObject page, String current) {
        return page.optString("holdingRef").equals(current);
    }

    /** null 表示关系已结束，空字符串兼容升级前持有的搭子和待答邀请。 */
    private String partnerHolding(String actor, String peer) throws RepositoryException {
        if (actor.equals(peer)) return null;
        var rows = members.select("SELECT JSON_UNQUOTE(JSON_EXTRACT(meters,'$[0].holdingRef')) holdingRef FROM "
                + members.getName() + " WHERE oId=? AND holder=? AND joined=1 FOR SHARE", peer, actor);
        return rows.isEmpty() ? null : rows.getFirst().optString("holdingRef", "");
    }

    String authorName(String actor) throws RepositoryException {
        var rows = users.select("SELECT COALESCE(NULLIF(userNickname,''),userName) AS name FROM " + users.getName() + " WHERE oId=?", actor);
        return rows.getFirst().getString("name");
    }

    private JSONObject travelerNames(String host, String guest) throws RepositoryException {
        // 单次快照只读两人的展示名，不为对方账号额外加锁。
        var rows = users.select("SELECT oId,userNickname,userName FROM " + users.getName()
                + " WHERE userStatus=0 AND oId IN (?,?)", host, guest);
        var names = new JSONObject();
        for (var row : rows) {
            String nickname = row.optString("userNickname", "");
            String name = nickname.isBlank() ? row.optString("userName", "") : nickname;
            if (!name.isBlank()) names.put(host.equals(row.getString("oId")) ? "hostName" : "guestName", name);
        }
        return names.length() == 2 ? names : null;
    }

    private JSONObject page(String actor, int region, Route route) throws RepositoryException {
        var page = new JSONObject().put("region", region).put("route", route.name()).put("pet", "").put("mount", "")
                .put("story", route.story(region));
        if (route == Route.pet) {
            var found = pets.select("SELECT speciesId,name FROM " + pets.getName() + " WHERE userId=? LIMIT 1", actor);
            if (found.isEmpty()) throw conflict("灵宠引路需要本人灵宠");
            var pet = found.getFirst();
            page.put("pet", pet.getString("speciesId"));
            if (!pet.optString("name", "").isBlank()) page.put("petName", pet.getString("name"));
        } else if (route == Route.cart) {
            if (garages.select("SELECT oId FROM " + garages.getName() + " WHERE oId=?", actor).isEmpty()) throw conflict("驿车巡游需要本人车库");
            var found = drives.select("SELECT s.car,v.mountStyle,p.speciesId FROM " + drives.getName() + " s LEFT JOIN " + visits.getName()
                    + " v ON v.oId=s.oId LEFT JOIN " + passengers.getName() + " p ON p.oId=s.oId"
                    + " WHERE s.driverId=? ORDER BY s.startedAt DESC,s.oId DESC LIMIT 1", actor);
            if (!found.isEmpty()) rememberDrive(page, found.getFirst());
        }
        return page;
    }

    static void rememberDrive(JSONObject page, JSONObject drive) {
        page.put("mount", drive.optString("mountStyle", "")).put("pet", drive.optString("speciesId", ""));
        String id = drive.optString("car", "");
        for (var car : ParkingRules.CARS) {
            if (car.id().equals(id)) {
                page.put("vehicle", new JSONObject().put("id", car.id()).put("name", car.name()));
                break;
            }
        }
    }

    static JSONObject garden(JSONObject p, String action, JSONObject input, long now) {
        var seeds = p.optJSONArray("gardenSeeds");
        if (seeds == null) p.put("gardenSeeds", seeds = new JSONArray());
        var plot = p.optJSONObject("gardenPlot");
        if (action.equals("garden-harvest")) {
            if (plot == null || now < plot.getLong("readyAt")) throw conflict("花色还未成熟");
            int region = plot.getInt("region");
            CultivationEquipment.grantGardenDye(p, trail(region).dye.id);
            p.remove("gardenPlot");
            return message("染方已收入衣橱，可以反复使用");
        }
        int region = ApiV3WriteInputs.integer(input,"region",-1,0,8);
        Trail trail = trail(region);
        if (region > p.getInt("realm")) throw conflict("当前境界尚未解锁此处染种");
        if (CultivationEquipment.owns(p, trail.dye.id)) throw conflict("已经掌握这张染方");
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
