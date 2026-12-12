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
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3MutationStore;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;

/** 本人年报的 HTTP 授权与回执边界。读取和预约都不执行年度统计。 */
@Service
public class ApiV3YearbookService {
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private ApiV3RequestRepository requests;
    @Inject private YearbookQueueService queue;

    public JSONObject status(final JSONObject identity) throws RepositoryException {
        final String actor = proofs.read(identity).getString("oId");
        return queue.status(actor);
    }

    public JSONObject reserve(final JSONObject identity, final String key) throws Exception {
        final var owner = identity == null ? null : identity.optJSONObject("user");
        if (owner == null || !owner.optString("oId").matches("[1-9][0-9]{0,18}")) throw ApiV3Requests.forbidden();
        final String actor = owner.getString("oId");
        // 重放也要检查第一方令牌和账号。先锁用户再读回执，避免不同窗口用不同键重复预约。
        final var guarded = new ApiV3MutationStore() {
            public Transaction beginTransaction() { return ApiV3Transactions.strict(requests.beginTransaction()); }
            public boolean hasTransactionBegun() { return requests.hasTransactionBegun(); }
            public JSONObject getForUpdate(final String id) throws RepositoryException {
                proofs.authorizePartnerInCurrentTransaction(identity, "settings.write");
                return requests.getForUpdate(id);
            }
            public String add(final JSONObject row) throws RepositoryException { return requests.add(row); }
            public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                requests.update(id, row, fields);
            }
        };
        return ApiV3IdempotencyMgmtService.runAtomic(guarded, actor, "yearbook.reserve." + YearbookQueueService.YEAR,
                key, new JSONObject(), () -> {
                    final JSONObject status = queue.request(actor);
                    if ("upcoming".equals(status.getString("state"))) {
                        throw new ApiV3Exception(409, "yearbook_not_open", "年报预约尚未开放");
                    }
                    // 回执只有年份，服务器时间、排队状态和私有报告始终由 GET 重新获取。
                    return new JSONObject().put("year", YearbookQueueService.YEAR);
                });
    }
}
