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
package org.b3log.symphony.repository;

import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

/** 以 Credit 全局订单编号为主键，同一订单只能付款一次、全额退款一次。 */
@Repository
public class SettlementOrderRepository extends AbstractRepository {
    public SettlementOrderRepository() {
        super("settlement_order");
    }

    public JSONObject find(final String id, final boolean lock) throws RepositoryException {
        if (lock && !hasTransactionBegun()) throw new IllegalStateException("结算订单行锁需要事务");
        final var rows = select("SELECT * FROM `" + getName() + "` WHERE oId=?" + (lock ? " FOR UPDATE" : ""), id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public void markRefunded(final String id, final String debitId, final String creditId, final long time)
            throws RepositoryException {
        final int changed = ApiV3TransactionStatements.execute("UPDATE `" + getName()
                + "` SET status='refunded',refundDebitId=?,refundCreditId=?,updatedAt=? WHERE oId=? AND status='paid'",
                debitId, creditId, time, id);
        if (changed != 1) throw new RepositoryException("未能保存退款回执");
    }
}
