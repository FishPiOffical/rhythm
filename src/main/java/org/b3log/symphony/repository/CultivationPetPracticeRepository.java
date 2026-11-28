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

/** 修仙经历写回宠物家园的实发回执，一次事件在同一账号只结算一次。 */
@Repository
public class CultivationPetPracticeRepository extends AbstractRepository {
    public CultivationPetPracticeRepository() {
        super("cultivation_pet_practice");
    }

    /** 先锁实际唯一键。在两个账号同时获得第一条回执时也不争用空表的间隙锁。 */
    public String lockResult(String id, String actor, String petId, long earnedAt) throws RepositoryException {
        String table = "`" + getName() + "`";
        ApiV3TransactionStatements.execute("INSERT INTO " + table
                + " (oId,userId,petId,earnedAt,receiptJson) VALUES (?,?,?,?,'') ON DUPLICATE KEY UPDATE oId=oId",
                id, actor, petId, earnedAt);
        return select("SELECT receiptJson FROM " + table + " WHERE oId=? AND userId=? FOR UPDATE", id, actor)
                .getFirst().getString("receiptJson");
    }

    public JSONObject finish(String id, JSONObject receipt) throws RepositoryException {
        update(id, new JSONObject().put("receiptJson", receipt == null ? "null" : receipt.toString()), "receiptJson");
        return receipt;
    }
}
