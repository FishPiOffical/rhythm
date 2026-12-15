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
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.model.LimitedAppearance;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.AppearancePurchaseRepository;
import org.b3log.symphony.repository.LimitedAppearanceRepository;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3MutationStore;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.b3log.symphony.model.LimitedAppearance.LIGHTHOUSE;
import static org.b3log.symphony.model.LimitedAppearance.MOONRISE;

/** 限定外观不进入旧商城的短租目录，支付与普通外观共用积分流水和购买记录。 */
@Service
public class ApiV3LimitedShopService {
    private static final String BUY = "limited.buy";
    @Inject private LimitedAppearanceRepository rights;
    @Inject private AppearancePurchaseRepository purchases;
    @Inject private ApiV3RequestRepository requests;
    @Inject private UserRepository users;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private PointtransferRedcRepository transferIndex;
    @Inject private PointtransferMgmtService points;
    @Inject private CommunityFundService fund;

    protected long now() {
        return System.currentTimeMillis();
    }

    public JSONObject inventory(final JSONObject identity) throws RepositoryException {
        final String actor = actor(identity);
        if (requests.hasTransactionBegun()) throw new IllegalStateException("限定库存需要根事务");
        final Transaction tx = ApiV3Transactions.strict(requests.beginTransaction());
        try {
            authorize(identity, actor, "profile.read");
            final long balance = balance(actor);
            final long time = now();
            final JSONObject slot = sponsor(time);
            final Map<String, JSONObject> mine = new HashMap<>();
            for (final var row : rights.select("SELECT productId,expiresAt,equipped FROM `" + rights.getName()
                    + "` WHERE userId=? AND productId<>?", actor, LIGHTHOUSE.id)) {
                mine.put(row.getString("productId"), row);
            }
            if (slot != null && actor.equals(slot.getString("userId"))) {
                mine.put(LIGHTHOUSE.id, new JSONObject().put("expiresAt", slot.getLong("expiresAt")).put("equipped", 1));
            }
            final JSONArray list = new JSONArray();
            for (final var item : LimitedAppearance.values()) {
                final JSONObject right = mine.get(item.id);
                final long expiry = right == null ? 0 : right.getLong("expiresAt");
                final boolean owned = expiry > time;
                list.put(new JSONObject().put("productId", item.id).put("name", item.title)
                        .put("price", item.price).put("days", item.days).put("revision", item.revision)
                        .put("owned", owned).put("equipped", owned && right.getInt("equipped") == 1)
                        .put("expiresAt", item.displayExpiry(expiry)));
            }
            final var result = projection(time, slot).put("balance", balance).put("list", list);
            tx.commit();
            return result;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public JSONObject lighthouse() throws RepositoryException {
        final long time = now();
        return projection(time, sponsor(time));
    }

    private static JSONObject projection(final long time, final JSONObject slot) {
        return new JSONObject().put("serverNow", time).put("lighthouse", slot == null ? JSONObject.NULL : slot);
    }

    /** 账号停用后遮蔽身份，已付费的一期继续占位至到期。 */
    private JSONObject sponsor(final long time) throws RepositoryException {
        final var rows = rights.select("SELECT r.expiresAt,u.oId,u.userName,u.userNickname FROM `" + rights.getName()
                + "` r LEFT JOIN `" + users.getName() + "` u ON u.oId=r.userId AND u.userStatus=?"
                + " WHERE r.oId=? AND r.productId=?", UserExt.USER_STATUS_C_VALID, LIGHTHOUSE.id, LIGHTHOUSE.id);
        if (rows.size() != 1) throw unavailable();
        final JSONObject row = rows.getFirst();
        if (row.getLong("expiresAt") <= time) return null;
        return new JSONObject().put("userId", row.optString("oId")).put("userName", row.optString("userName"))
                .put("userNickname", row.optString("userNickname")).put("expiresAt", row.getLong("expiresAt"));
    }

    public JSONObject buy(final JSONObject identity, final JSONObject input, final String key) throws Exception {
        final String actor = actor(identity);
        if (input == null || !input.keySet().equals(Set.of("productId", "revision"))) throw ApiV3WriteInputs.invalid();
        final var item = LimitedAppearance.product(input.opt("productId"));
        final int revision = ApiV3WriteInputs.integer(input, "revision", 0, 1, Integer.MAX_VALUE);
        final var command = new JSONObject().put("productId", item.id).put("revision", revision);
        return points.executeWithTransferLocks(actor, List.of(Pointtransfer.ID_C_SYS), () -> {
            try (final var boundary = ArticlePublicationCaches.open(requests::hasTransactionBegun)) {
                return ApiV3IdempotencyMgmtService.runAtomic(store(identity, actor), actor, BUY, key, command,
                        () -> purchase(actor, item, revision));
            }
        });
    }

    private JSONObject purchase(final String actor, final LimitedAppearance item, final int revision)
            throws RepositoryException {
        if (revision != item.revision) throw new ApiV3Exception(409, "quote_changed", "报价已更新，请重新确认");
        final long balance = balance(actor);
        final JSONObject previous = rights.lock(actor, item);
        final long time = now();
        // 在取得全站位置锁后取时，跨进程竞争者会先看到上一笔已提交的到期时间。
        final long expiry = item.expiry(time, previous == null ? null : previous.getLong("expiresAt"));
        if (balance < item.price) throw new ApiV3Exception(409, "insufficient_points", "积分不足");
        final String purchaseId = Ids.genTimeMillisId();
        final boolean renewing = previous != null && previous.getLong("expiresAt") > time;
        final String transfer = points.transferInCurrentTransaction(actor, Pointtransfer.ID_C_SYS,
                Pointtransfer.TRANSFER_TYPE_C_APPEARANCE_PURCHASE, item.price, item.description(renewing), time, "",
                new PointtransferSource("", "", BUY, purchaseId), false);
        if (transfer == null || !transfer.matches("[1-9][0-9]{0,18}")) throw unavailable();
        if (ApiV3TransactionStatements.execute("INSERT INTO `" + transferIndex.getName()
                + "` (oId,userId,rawId) VALUES (?,?,?)", Ids.genTimeMillisId(), actor, transfer) != 1) {
            throw new RepositoryException("限定消费索引写入失败");
        }
        // 仅有效续期沿用佩戴选择。永久章初始可见，灯塔购买后即在当期展示。
        final boolean equipped = item == MOONRISE || item == LIGHTHOUSE || renewing && previous.getInt("equipped") == 1;
        rights.save(actor, item, expiry, equipped, time, previous == null);
        purchases.add(new JSONObject().put("oId", purchaseId).put("userId", actor).put("productId", item.id)
                .put("days", item.days).put("paidPoints", item.price).put("expiresAt", item.displayExpiry(expiry))
                .put("transferId", transfer).put("createdAt", time));
        if (item == LIGHTHOUSE) fund.sponsor(purchaseId, transfer, actor, time);
        return new JSONObject().put("id", purchaseId).put("productId", item.id)
                .put("paidPoints", item.price).put("expiresAt", item.displayExpiry(expiry));
    }

    public JSONObject equip(final JSONObject identity, final JSONObject input, final String key) throws Exception {
        final String actor = actor(identity);
        if (input == null || !input.keySet().equals(Set.of("productId", "equipped"))) throw ApiV3WriteInputs.invalid();
        final var item = LimitedAppearance.product(input.opt("productId"));
        if (item == LIGHTHOUSE) throw ApiV3WriteInputs.invalid();
        final boolean equipped = ApiV3WriteInputs.bool(input, "equipped", false);
        final var command = new JSONObject().put("productId", item.id).put("equipped", equipped);
        return ApiV3IdempotencyMgmtService.runAtomic(store(identity, actor), actor, "limited.equip", key, command, () -> {
            final JSONObject row = rights.lock(actor, item);
            final long time = now();
            if (row == null || row.getLong("expiresAt") <= time) {
                throw new ApiV3Exception(403, "appearance_required", "请先购买或续期该限定外观");
            }
            if (equipped != (row.getInt("equipped") == 1)) {
                rights.save(actor, item, row.getLong("expiresAt"), equipped, time, false);
            }
            return command;
        });
    }

    private ApiV3MutationStore store(final JSONObject identity, final String actor) {
        return new ApiV3MutationStore() {
            public Transaction beginTransaction() {
                return ApiV3Transactions.strict(requests.beginTransaction());
            }

            public boolean hasTransactionBegun() {
                return requests.hasTransactionBegun();
            }

            public JSONObject getForUpdate(final String id) throws RepositoryException {
                // 包括回执恢复在内，先核验当前令牌和账号，持有用户行锁直到本次根事务结束。
                authorize(identity, actor, "settings.write");
                return requests.getForUpdate(id);
            }

            public String add(final JSONObject row) throws RepositoryException {
                return requests.add(row);
            }

            public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                requests.update(id, row, fields);
            }
        };
    }

    private long balance(final String actor) throws RepositoryException {
        final var rows = users.select("SELECT userPoint FROM `" + users.getName()
                + "` WHERE oId=? AND userStatus=? FOR UPDATE", actor, UserExt.USER_STATUS_C_VALID);
        if (rows.size() != 1) throw ApiV3Requests.forbidden();
        return rows.getFirst().getLong("userPoint");
    }

    private void authorize(final JSONObject identity, final String actor, final String scope) throws RepositoryException {
        if (!actor.equals(proofs.authorizeFirstPartyInCurrentTransaction(identity, scope).optString("oId"))) {
            throw ApiV3Requests.forbidden();
        }
    }

    private static String actor(final JSONObject identity) {
        final var user = identity == null ? null : identity.optJSONObject("user");
        final String id = user == null ? "" : user.optString("oId");
        if (!id.matches("[1-9][0-9]{0,18}")) throw ApiV3Requests.forbidden();
        return id;
    }

    private static ApiV3Exception unavailable() {
        return new ApiV3Exception(503, "temporarily_unavailable", "限定外观暂不可用");
    }
}
