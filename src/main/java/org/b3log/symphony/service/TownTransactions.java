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
import org.b3log.symphony.util.ApiV3MutationStore;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

/** 农场和小镇共用的第一方事务。先验证账号，再读旧回执，最后一次性提交存档、钱包及回执。 */
@Service
public class TownTransactions {
    @Inject private ApiV3RequestRepository requests;
    @Inject private ApiV3SecurityProofService proofs;

    @FunctionalInterface
    public interface Operation {
        JSONObject apply(String actor, long now) throws Exception;
    }

    protected long now() { return System.currentTimeMillis(); }

    public JSONObject read(final JSONObject identity, final Operation operation) throws Exception {
        final Transaction tx = ApiV3Transactions.strict(requests.beginTransaction());
        try {
            final String actor = proofs.authorizeFirstPartyInCurrentTransaction(identity, "profile.read").getString("oId");
            final JSONObject result = operation.apply(actor, now());
            tx.commit();
            return result;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public JSONObject write(final JSONObject identity, final String area, final String action, final String key,
                            final JSONObject input, final Operation operation) throws Exception {
        if (action == null || !action.matches("[a-z][a-z-]{1,23}")) throw ApiV3WriteInputs.invalid();
        final String actor = identity.getJSONObject("user").getString("oId");
        final var guarded = new ApiV3MutationStore() {
            public Transaction beginTransaction() { return ApiV3Transactions.strict(requests.beginTransaction()); }
            public boolean hasTransactionBegun() { return requests.hasTransactionBegun(); }
            public JSONObject getForUpdate(final String id) throws RepositoryException {
                final var user = proofs.authorizeFirstPartyInCurrentTransaction(identity, "settings.write");
                if (!actor.equals(user.optString("oId"))) throw ApiV3Requests.forbidden();
                return requests.getForUpdate(id);
            }
            public String add(final JSONObject row) throws RepositoryException { return requests.add(row); }
            public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                requests.update(id, row, fields);
            }
        };
        return ApiV3IdempotencyMgmtService.runAtomic(guarded, actor, area + "." + action, key, input,
                () -> operation.apply(actor, now()).put("action", action));
    }
}
