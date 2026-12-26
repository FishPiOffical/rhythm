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
public class TownSceneryRepository extends AbstractRepository {
    public TownSceneryRepository() {
        super("town_scenery");
    }

    /** 多人同时投出当月第一票时，也由同一条语句原子累加。 */
    public void vote(String month, boolean flowers) throws RepositoryException {
        if (!hasTransactionBegun()) throw new IllegalStateException("换景需要小镇事务");
        int left = flowers ? 1 : 0;
        int right = flowers ? 0 : 1;
        int rows = ApiV3TransactionStatements.execute("INSERT INTO `" + getName()
                + "` (oId,flowers,lanterns) VALUES (?,?,?) ON DUPLICATE KEY UPDATE flowers=flowers+?,lanterns=lanterns+?",
                month, left, right, left, right);
        if (rows < 1) throw new RepositoryException("换景计票失败");
    }
}
