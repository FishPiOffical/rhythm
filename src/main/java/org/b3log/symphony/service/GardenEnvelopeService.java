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
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.GardenClaimRepository;
import org.b3log.symphony.repository.GardenEnvelopeRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.Set;
import java.util.UUID;

/** 红包是可分享的托管单。聊天消息只带详情链接，不参与余额结算。 */
@Service
public class GardenEnvelopeService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> KINDS = Set.of("normal", "lucky", "festival", "sect");
    private static final long LIFETIME = 86_400_000L;
    @Inject private GardenEnvelopeRepository packets;
    @Inject private GardenClaimRepository claims;
    @Inject private CultivationPlayerRepository players;
    @Inject private GameWalletService wallet;

    private String guild(final String actor, final boolean lock) throws RepositoryException {
        final var rows = players.select("SELECT guildNo FROM `" + players.getName() + "` WHERE oId=?"
                + (lock ? " FOR UPDATE" : ""), actor);
        return rows.isEmpty() ? "" : rows.getFirst().optString("guildNo", "");
    }

    private int today(final String actor, final long now) throws RepositoryException {
        return claims.select("SELECT COUNT(*) AS n FROM `" + claims.getName() + "` WHERE userId=? AND createdAt>=?",
                actor, GardenWalletService.start(GardenWalletService.date(now))).getFirst().getInt("n");
    }

    private static String validId(final String id) {
        if (id == null || !id.matches("[a-f0-9]{32}")) throw ApiV3WriteInputs.invalid();
        return id;
    }

    private JSONObject find(final String id, final boolean lock) throws RepositoryException {
        final var rows = packets.select("SELECT * FROM `" + packets.getName() + "` WHERE oId=?"
                + (lock ? " FOR UPDATE" : ""), validId(id));
        if (rows.isEmpty()) throw ApiV3Requests.notFound();
        return rows.getFirst();
    }

    private static void checkGuild(final JSONObject packet, final String guild) {
        if ("sect".equals(packet.getString("kind")) && (guild.isEmpty() || !guild.equals(packet.getString("guildId"))))
            throw new ApiV3Exception(403, "guild_only", "仅发放时指定宗门的成员可领取");
    }

    private static JSONObject view(final JSONObject row, final String actor, final int received) {
        return new JSONObject().put("id", row.getString("oId")).put("kind", row.getString("kind"))
                .put("amount", row.getInt("amount")).put("fee", row.getInt("fee")).put("count", row.getInt("pieces"))
                .put("remainingAmount", row.getInt("remainingAmount")).put("remainingCount", row.getInt("remainingCount"))
                .put("mine", actor.equals(row.getString("ownerId"))).put("received", received)
                .put("expiresAt", row.getLong("expiresAt")).put("returned", row.getLong("returnedAt") > 0);
    }

    JSONObject state(final String actor, final String id, final long now) throws RepositoryException {
        final String guild = guild(actor, false);
        final String mine = "SELECT e.*,0 AS received FROM `" + packets.getName() + "` e WHERE e.ownerId=?";
        final String received = "SELECT e.*,c.amount AS received FROM `" + claims.getName() + "` c JOIN `"
                + packets.getName() + "` e ON e.oId=c.envelopeId WHERE c.userId=?";
        // 待退款单据优先保留，避免新领取记录把退回入口挤出列表。
        final var rows = packets.select("SELECT * FROM (" + mine + " UNION ALL " + received + ") r"
                + " ORDER BY CASE WHEN received=0 AND remainingCount>0 THEN 0 ELSE 1 END,createdAt DESC,oId DESC LIMIT 20",
                actor, actor);
        final JSONArray list = new JSONArray();
        for (final var row : rows) list.put(view(row, actor, row.getInt("received")));
        final JSONObject result = new JSONObject().put("serverNow", now).put("hasSect", !guild.isEmpty())
                .put("claimedToday", today(actor, now)).put("list", list).put("detail", JSONObject.NULL);
        if (id != null) result.put("detail", detail(actor, id, guild));
        return result;
    }

    // 经典聊天室只核对当前这一个红包，不读取收发列表，也不提前开户。
    JSONObject single(final String actor, final String id, final long now) throws RepositoryException {
        final var packet = detail(actor, id, null);
        return new JSONObject().put("serverNow", now).put("claimedToday", today(actor, now)).put("detail", packet);
    }

    private JSONObject detail(final String actor, final String id, final String knownGuild) throws RepositoryException {
        final var row = find(id, false);
        final var claim = claims.select("SELECT amount FROM `" + claims.getName() + "` WHERE userId=? AND envelopeId=?", actor, id);
        if ("sect".equals(row.getString("kind")) && !actor.equals(row.getString("ownerId")) && claim.isEmpty()) {
            checkGuild(row, knownGuild == null ? guild(actor, false) : knownGuild);
        }
        return view(row, actor, claim.isEmpty() ? 0 : claim.getFirst().getInt("amount"));
    }

    private String send(final String actor, final JSONObject input, final long now) throws RepositoryException {
        if (!input.keySet().equals(Set.of("kind", "amount", "count", "fee"))) throw ApiV3WriteInputs.invalid();
        final String kind = ApiV3WriteInputs.string(input, "kind", 12, false);
        final int amount = ApiV3WriteInputs.integer(input, "amount", 0, 10, 2000);
        final int count = ApiV3WriteInputs.integer(input, "count", 0, 1, 20);
        final int fee = ApiV3WriteInputs.integer(input, "fee", 0, 1, 200);
        if (!KINDS.contains(kind) || fee != (amount + 9) / 10 || count > amount
                || ("normal".equals(kind) && amount % count != 0)) throw ApiV3WriteInputs.invalid();
        final String guild = "sect".equals(kind) ? guild(actor, true) : "";
        if ("sect".equals(kind) && guild.isEmpty()) throw conflict("请先加入宗门");
        if (packets.select("SELECT oId FROM `" + packets.getName()
                + "` WHERE ownerId=? AND remainingCount>0 LIMIT 5", actor).size() >= 5)
            throw conflict("最多同时发出五个红包，请先退回已过期的余额");
        final String id = identifier();
        wallet.change(actor, -amount - fee, "envelope-send", id, now);
        packets.add(new JSONObject().put("oId", id).put("ownerId", actor).put("kind", kind).put("guildId", guild)
                .put("amount", amount).put("fee", fee).put("pieces", count).put("remainingAmount", amount)
                .put("remainingCount", count).put("createdAt", now).put("expiresAt", now + LIFETIME).put("returnedAt", 0L));
        return id;
    }

    private static String identifier() { return UUID.randomUUID().toString().replace("-", ""); }

    static int share(final String kind, final int amount, final int count) {
        if (count == 1) return amount;
        if ("normal".equals(kind)) return amount / count;
        return 1 + RANDOM.nextInt(Math.min(amount - count + 1, 2 * amount / count));
    }

    JSONObject apply(final String actor, final String action, final JSONObject input, final long now) throws RepositoryException {
        if (!packets.hasTransactionBegun()) throw new IllegalStateException("红包操作需要游园事务");
        if (!"envelope-claim".equals(action) && wallet.balance(actor) == null) throw conflict("请先领取初始车或参与其他游园玩法");
        if ("envelope-send".equals(action)) return new JSONObject().put("id", send(actor, input, now));
        if (!input.keySet().equals(Set.of("id"))) throw ApiV3WriteInputs.invalid();
        final String id = validId(ApiV3WriteInputs.string(input, "id", 32, false));
        final var row = find(id, true);
        final boolean mine = actor.equals(row.getString("ownerId"));
        final boolean expired = now >= row.getLong("expiresAt");
        final int amount = row.getInt("remainingAmount");
        final int count = row.getInt("remainingCount");
        if (count == 0 || amount < count) throw conflict("红包已领完或退回");
        final boolean refund = "envelope-refund".equals(action);
        final int value;
        if (refund) {
            if (!mine) throw ApiV3Requests.forbidden();
            if (!expired) throw conflict("红包尚未过期");
            value = amount;
        } else {
            if (!"envelope-claim".equals(action)) throw ApiV3WriteInputs.invalid();
            if (mine || expired) throw conflict(mine ? "不能领取自己发出的红包" : "红包已过期");
            if ("sect".equals(row.getString("kind"))) checkGuild(row, guild(actor, true));
            if (!claims.select("SELECT oId FROM `" + claims.getName()
                    + "` WHERE envelopeId=? AND userId=?", id, actor).isEmpty()) throw conflict("已领取过这个红包");
            if (today(actor, now) >= 3) throw conflict("今天已领取三个游园红包");
            // 两站首次领取都只创建空钱包。份额、开户、账本和回执由同一个事务提交。
            wallet.open(actor);
            value = share(row.getString("kind"), amount, count);
            claims.add(new JSONObject().put("oId", identifier()).put("envelopeId", id).put("userId", actor)
                    .put("amount", value).put("createdAt", now));
        }
        if (ApiV3TransactionStatements.execute("UPDATE `" + packets.getName()
                + "` SET remainingAmount=?,remainingCount=?,returnedAt=? WHERE oId=? AND remainingCount=? AND remainingAmount=?",
                amount - value, refund ? 0 : count - 1, refund ? now : 0L, id, count, amount) != 1)
            throw conflict("红包状态有变化，请刷新后再试");
        wallet.change(actor, value, action, id, now);
        return new JSONObject().put("id", id);
    }

    private static ApiV3Exception conflict(final String message) {
        return new ApiV3Exception(409, "envelope_unavailable", message);
    }
}
