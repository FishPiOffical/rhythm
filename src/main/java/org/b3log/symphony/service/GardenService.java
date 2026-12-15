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
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.GardenShowcaseRepository;
import org.b3log.symphony.util.ApiV3MutationStore;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

/** 游园资产操作的统一事务边界。各玩法只负责自身校验与变更，不单独提交。 */
@Service
public class GardenService {
    @Inject private ApiV3RequestRepository requests;
    @Inject private GardenShowcaseRepository locks;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private GardenWalletService summary;
    @Inject private GardenEnvelopeService envelopes;
    @Inject private GardenTradeService trade;
    @Inject private GardenShowcaseService showcase;

    protected long now() { return System.currentTimeMillis(); }

    public JSONObject state(final JSONObject identity, final String section, final int page, final String id) throws Exception {
        if (page < 1 || page > 100000 || (id != null && !section.equals("envelope"))) throw ApiV3Requests.invalid();
        final Transaction tx = ApiV3Transactions.strict(requests.beginTransaction());
        try {
            final String actor = proofs.authorizeFirstPartyInCurrentTransaction(identity, "profile.read").getString("oId");
            final long now = now();
            final JSONObject data = switch (section) {
                case "wallet" -> summary.state(actor, page, now);
                case "commission", "market" -> trade.state(actor, section, page, now);
                case "envelope" -> envelopes.state(actor, id, now);
                case "garage", "sect" -> showcase.state(actor, section, now);
                default -> throw ApiV3Requests.notFound();
            };
            tx.commit();
            return data;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public JSONObject command(final JSONObject identity, final String action, final String key,
                              final JSONObject input) throws Exception {
        final String actor = identity.getJSONObject("user").getString("oId");
        if (!action.matches("[a-z]{3,12}-[a-z]{3,12}")) throw ApiV3WriteInputs.invalid();
        final var guarded = new ApiV3MutationStore() {
            public Transaction beginTransaction() { return ApiV3Transactions.strict(requests.beginTransaction()); }
            public boolean hasTransactionBegun() { return requests.hasTransactionBegun(); }
            public JSONObject getForUpdate(final String id) throws RepositoryException {
                // 跨玩家交易先锁同一行，再锁账号，防止双方同时互购时反向等待。
                if (locks.select("SELECT oId FROM `" + locks.getName()
                        + "` WHERE oId='write-lock' FOR UPDATE").size() != 1)
                    throw new IllegalStateException("缺少游园交易初始化记录");
                final var verified = proofs.authorizeFirstPartyInCurrentTransaction(identity, "settings.write");
                if (!actor.equals(verified.optString("oId"))) throw ApiV3Requests.forbidden();
                return requests.getForUpdate(id);
            }
            public String add(final JSONObject row) throws RepositoryException { return requests.add(row); }
            public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                requests.update(id, row, fields);
            }
        };
        return ApiV3IdempotencyMgmtService.runAtomic(guarded, actor, "garden." + action, key, input, () -> {
            final long now = now();
            final var receipt = switch (action) {
                case "wallet-claim" -> summary.claim(actor, input, now);
                case "commission-post", "commission-accept", "commission-deliver", "commission-cancel",
                     "market-post", "market-buy", "market-cancel" -> trade.apply(actor, action, input, now);
                case "envelope-send", "envelope-claim", "envelope-refund" -> envelopes.apply(actor, action, input, now);
                case "sect-donate", "garage-buy", "garage-equip" -> showcase.apply(actor, action, input, now);
                default -> throw ApiV3WriteInputs.invalid();
            };
            return new JSONObject().put("action", action).put("id", receipt.getString("id"));
        });
    }
}
