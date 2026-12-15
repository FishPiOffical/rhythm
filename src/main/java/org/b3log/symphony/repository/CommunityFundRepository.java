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

@Repository
public class CommunityFundRepository extends AbstractRepository {
    public CommunityFundRepository() {
        super("community_fund");
    }

    /** 由仓库结构创建的空库首次入账才有总账。重试只锁定现有行。 */
    public void ensureTotal() throws RepositoryException {
        ApiV3TransactionStatements.execute("INSERT INTO `" + getName()
                + "` (oId,received,taskPaid,rewardPaid) VALUES ('total',0,0,0) ON DUPLICATE KEY UPDATE oId=oId");
    }
}
