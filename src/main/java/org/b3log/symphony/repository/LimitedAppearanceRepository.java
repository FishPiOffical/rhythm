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
import org.b3log.symphony.model.LimitedAppearance;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

import static org.b3log.symphony.model.LimitedAppearance.LIGHTHOUSE;

@Repository
public class LimitedAppearanceRepository extends AbstractRepository {
    public LimitedAppearanceRepository() {
        super("limited_appearance");
    }

    /** 调用方已锁当前用户。灯塔必须锁定迁移预置的全站唯一位置，缺少种子时不得接受付款。 */
    public JSONObject lock(final String actor, final LimitedAppearance item) throws RepositoryException {
        final var rows = select("SELECT userId,productId,expiresAt,equipped FROM `" + getName()
                + "` WHERE oId=? FOR UPDATE", item.rowId(actor));
        if (rows.isEmpty() && item != LIGHTHOUSE) return null;
        if (rows.size() != 1 || !item.id.equals(rows.getFirst().optString("productId"))
                || item != LIGHTHOUSE && !actor.equals(rows.getFirst().optString("userId"))) {
            throw new RepositoryException("限定权益记录异常");
        }
        return rows.getFirst();
    }

    public void save(final String actor, final LimitedAppearance item, final long expiry,
                     final boolean equipped, final long time, final boolean create) throws RepositoryException {
        final String query = create
                ? "INSERT INTO `" + getName() + "` (userId,productId,expiresAt,equipped,updatedAt,oId) VALUES (?,?,?,?,?,?)"
                : "UPDATE `" + getName() + "` SET userId=?,productId=?,expiresAt=?,equipped=?,updatedAt=? WHERE oId=?";
        if (ApiV3TransactionStatements.execute(query, actor, item.id, expiry, equipped ? 1 : 0, time, item.rowId(actor)) != 1) {
            throw new RepositoryException("限定权益写入失败");
        }
    }
}
