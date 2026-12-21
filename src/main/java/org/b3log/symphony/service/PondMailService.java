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
import org.b3log.symphony.repository.FollowRepository;
import org.b3log.symphony.repository.TownPondMailRepository;
import org.b3log.symphony.repository.TownPondRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import static org.b3log.symphony.service.PondStory.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 互关且双方单独开启池塘来访后，才可以交换预设短笺和灯。好友只看摆设。 */
@Service
public class PondMailService {
    private static final int PAGE = 6;
    @Inject private TownPondRepository ponds;
    @Inject private TownPondMailRepository letters;
    @Inject private FollowRepository follows;
    @Inject private UserRepository users;

    // 许可版本与两条关注记录都要相符。重新开门、取关再互关，都不会让上次的邀请复活。
    private record Contact(String id, String name, int gate, String mine, String theirs) {
        String stamp(int myGate, boolean outgoing) {
            return outgoing ? myGate + ":" + gate + ":" + mine + ":" + theirs
                    : gate + ":" + myGate + ":" + theirs + ":" + mine;
        }
    }

    private static Contact contact(JSONObject row) {
        String name = row.optString("userNickname");
        return new Contact(row.getString("oId"), name.isBlank() ? row.getString("userName") : name,
                row.getInt("visitGate"), row.getString("myLink"), row.getString("peerLink"));
    }

    private String links(boolean list) {
        // 列表先按本人两侧的关注记录去重，避免为每座开放的池塘逐次查找关注关系。
        String f = follows.getName();
        String base = " FROM " + ponds.getName() + " p JOIN " + users.getName()
                + " u ON u.oId COLLATE utf8mb4_0900_ai_ci=p.oId AND u.userStatus=0";
        if (list) return base
                + " JOIN (SELECT followingId, MAX(oId) AS oId FROM " + f
                + " WHERE followerId=? AND followingType=0 GROUP BY followingId) a"
                + " ON a.followingId COLLATE utf8mb4_0900_ai_ci=p.oId"
                + " JOIN (SELECT followerId, MAX(oId) AS oId FROM " + f
                + " WHERE followingId=? AND followingType=0 GROUP BY followerId) b"
                + " ON b.followerId COLLATE utf8mb4_0900_ai_ci=p.oId";
        // 单个好友按目标定位。写入时由外层 FOR UPDATE 锁住实际的两条关注记录。
        return base
                + " JOIN " + f + " a ON a.oId=(SELECT MAX(x.oId) FROM " + f + " x WHERE x.followerId=?"
                + " AND x.followingId COLLATE utf8mb4_0900_ai_ci=p.oId AND x.followingType=0)"
                + " JOIN " + f + " b ON b.oId=(SELECT MAX(y.oId) FROM " + f + " y WHERE y.followingId=?"
                + " AND y.followerId COLLATE utf8mb4_0900_ai_ci=p.oId AND y.followingType=0)";
    }

    private static final String CONTACT = "SELECT p.oId,p.visitGate,u.userName,u.userNickname,a.oId AS myLink,b.oId AS peerLink";

    private Contact find(String actor, String target, boolean lock) throws RepositoryException {
        var rows = ponds.select(CONTACT + links(false) + " WHERE p.visitGate>0 AND p.oId=? AND p.oId<>?"
                + (lock ? " FOR UPDATE" : ""), actor, actor, target, actor);
        return rows.isEmpty() ? null : contact(rows.getFirst());
    }

    private static JSONObject visible(JSONObject mail, String key, String stamp, long now) {
        if (mail == null) return null;
        var item = mail.optJSONObject(key);
        if (item == null || item.has("closed") || !stamp.equals(item.getString("stamp"))
                || item.getLong("expiresAt") <= now) return null;
        return new JSONObject(item, new String[]{"wish", "expiresAt", "ticket", "color"});
    }

    private static boolean canSend(JSONObject mail, String key, long now) {
        var previous = mail == null ? null : mail.optJSONObject(key);
        return previous == null || previous.getLong("expiresAt") <= now;
    }

    private static JSONObject json(JSONObject row, String field) {
        return row.isNull(field) ? null : new JSONObject(row.getString(field));
    }

    public JSONObject friends(String actor, int gate, int page, String target, long now) throws RepositoryException {
        if (page < 1 || page > 100_000) throw invalid();
        if (gate <= 0) throw ApiV3Requests.forbidden();
        String table = letters.getName();
        String sql = CONTACT + ",p.stateJson,i.stateJson AS incoming,o.stateJson AS outgoing" + links(target == null)
                + " LEFT JOIN " + table + " i ON i.senderId=p.oId AND i.receiverId=?"
                + " LEFT JOIN " + table + " o ON o.senderId=? AND o.receiverId=p.oId"
                + " WHERE p.visitGate>0 AND p.oId<>?";
        var args = new ArrayList<Object>(List.of(actor, actor, actor, actor, actor));
        if (target != null) {
            if (page != 1 || !target.matches("[1-9][0-9]{0,18}") || target.equals(actor)) throw invalid();
            sql += " AND p.oId=?";
            args.add(target);
        }
        args.add(PAGE + 1);
        args.add((page - 1) * PAGE);
        var rows = ponds.select(sql + " ORDER BY i.lastAt DESC,p.oId LIMIT ? OFFSET ?", args.toArray());
        if (target != null && rows.isEmpty()) throw ApiV3Requests.forbidden();
        var items = new JSONArray();
        for (var row : rows) {
            if (items.length() == PAGE) break;
            var peer = contact(row);
            var in = json(row, "incoming");
            var out = json(row, "outgoing");
            var wave = visible(in, "wave", peer.stamp(gate, false), now);
            var invite = visible(in, "invite", peer.stamp(gate, false), now);
            var decor = new JSONObject(new JSONObject(row.getString("stateJson")), new String[]{"placed", "bank", "stall"});
            items.put(decor.put("id", peer.id).put("name", peer.name)
                    .put("wave", wave == null ? JSONObject.NULL : wave).put("invite", invite == null ? JSONObject.NULL : invite)
                    .put("canWave", canSend(out, "wave", now)).put("canInvite", canSend(out, "invite", now)));
        }
        return new JSONObject().put("page", page).put("more", rows.size() > PAGE).put("items", items);
    }

    private JSONObject load(String sender, String receiver, boolean lock) throws RepositoryException {
        var rows = letters.select("SELECT stateJson FROM " + letters.getName() + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""),
                sender + ":" + receiver);
        return rows.isEmpty() ? null : new JSONObject(rows.getFirst().getString("stateJson"));
    }

    private void save(String sender, String receiver, JSONObject mail, boolean create) throws RepositoryException {
        if (!letters.hasTransactionBegun()) throw new IllegalStateException("放船需要小镇事务");
        String id = sender + ":" + receiver;
        var row = new JSONObject().put("oId", id).put("stateJson", mail.toString()).put("lastAt", mail.getLong("lastAt"));
        if (create) letters.add(row.put("senderId", sender).put("receiverId", receiver));
        else letters.update(id, row, "stateJson", "lastAt");
    }

    public JSONObject outgoing(String actor, int gate, JSONObject draft, long now) throws RepositoryException {
        if (!draft.has("to")) return null;
        var peer = gate > 0 ? find(actor, draft.getString("to"), false) : null;
        var offer = peer == null ? null : visible(load(actor, peer.id, false), "invite", peer.stamp(gate, true), now);
        if (offer == null || offer.getInt("ticket") != draft.getInt("ticket")) return new JSONObject().put("active", false);
        return new JSONObject().put("active", true).put("name", peer.name).put("expiresAt", offer.getLong("expiresAt"));
    }

    public String send(String actor, int gate, JSONObject book, String target, JSONObject input, boolean lamp, long now)
            throws RepositoryException {
        String wish = string(input, "wish", 12, false);
        if (!WISHES.contains(wish)) throw invalid();
        var peer = gate > 0 ? find(actor, target, true) : null;
        if (peer == null) throw ApiV3Requests.forbidden();
        var mail = load(actor, target, true);
        String kind = lamp ? "invite" : "wave";
        if (!canSend(mail, kind, now)) throw changed("这位好友已经收到过了，24 小时后再来吧");
        var card = new JSONObject().put("stamp", peer.stamp(gate, true)).put("wish", wish).put("expiresAt", now + MAIL_MS);
        if (lamp) {
            var draft = ready(book, now);
            if (draft.has("to")) throw changed("请先收回上一封灯笺");
            int ticket = Math.incrementExact(book.getInt("revision"));
            card.put("ticket", ticket).put("color", draft.getString("color"));
            draft.put("to", target).put("ticket", ticket).remove("returned");
        }
        boolean create = mail == null;
        if (create) mail = new JSONObject();
        save(actor, target, mail.put(kind, card).put("lastAt", now), create);
        return lamp ? "灯笺已送到，随时可以收回" : "纸船顺水漂到了好友的池塘";
    }

    /** 收回只处理本人的灯笺。对方关门、取关或过期，都不能阻止把灯留在家里。 */
    public void withdraw(String actor, JSONObject draft) throws RepositoryException {
        if (draft == null || !draft.has("to")) return;
        String target = draft.getString("to");
        var mail = load(actor, target, true);
        var invite = mail == null ? null : mail.optJSONObject("invite");
        if (invite != null && invite.getInt("ticket") == draft.getInt("ticket")) {
            invite.put("closed", true);
            save(actor, target, mail, false);
        }
        draft.remove("to");
        draft.remove("ticket");
    }

    public void answer(String actor, int gate, JSONObject host, String sender, JSONObject guest, int ticket,
                       boolean accept, long now) throws RepositoryException {
        var peer = gate > 0 ? find(actor, sender, true) : null;
        if (peer == null) throw ApiV3Requests.forbidden();
        var mail = load(sender, actor, true);
        var card = visible(mail, "invite", peer.stamp(gate, false), now);
        var draft = guest.optJSONObject("draft");
        if (card == null || card.getInt("ticket") != ticket || draft == null || draft.optInt("ticket") != ticket
                || !actor.equals(draft.optString("to")) || !card.getString("color").equals(draft.getString("color")))
            throw changed("这封灯笺已经失效，请重新查看");
        withdraw(sender, draft);
        if (!accept) {
            draft.put("returned", true);
            return;
        }
        String color = card.getString("color"), wish = card.getString("wish");
        light(guest, now);
        remember(guest, color, "guest", wish, now);
        remember(host, color, "host", wish, now);
    }
}
