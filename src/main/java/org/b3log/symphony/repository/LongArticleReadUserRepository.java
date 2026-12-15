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
import org.b3log.symphony.model.LongArticleReadClaim;
import org.b3log.symphony.model.LongArticleRead;
import org.json.JSONObject;

import java.util.List;

/**
 * Long article read user repository.
 *
 * @author Zephyr
 * @since 3.7.0
 */
@Repository
public class LongArticleReadUserRepository extends AbstractRepository {

    public LongArticleReadUserRepository() {
        super(LongArticleRead.USER);
    }

    public List<JSONObject> recent(final String articleId, final String reader, final long firstWindow,
                                   final long lastWindow) throws RepositoryException {
        if (!hasTransactionBegun()) throw new IllegalStateException("reading transaction required");
        return select("SELECT oId,windowStart,firstReadAt,qualifiedAt FROM `" + getName()
                + "` WHERE articleId=? AND userId=? AND windowStart BETWEEN ? AND ? ORDER BY windowStart DESC FOR UPDATE",
                articleId, reader, firstWindow, lastWindow);
    }

    // 六小时 UTC 窗口可能横跨北京时间零点。旧奖励已汇总，重新打开时为新的一天单独计时。
    public boolean reopen(final String article, final String reader, final long window, final long midnight, final long time)
            throws RepositoryException {
        return AtomicRepositorySupport.executeUpdate("UPDATE `" + getName()
                + "` SET firstReadAt=?,qualifiedAt=0 WHERE articleId=? AND userId=? AND windowStart=?"
                + " AND qualifiedAt>0 AND qualifiedAt<?", time, article, reader, window, midnight) == 1;
    }

    public boolean qualify(final String id, final long now) throws RepositoryException {
        return AtomicRepositorySupport.executeUpdate("UPDATE `" + getName()
                + "` SET qualifiedAt=? WHERE oId=? AND qualifiedAt=0", now, id) == 1;
    }

    public boolean claim(final LongArticleReadClaim claim) throws RepositoryException {
        final String sql = "INSERT INTO `" + getName() + "` (`oId`,`articleId`,`userId`,`windowStart`,`firstReadAt`,`qualifiedAt`) "
                + "VALUES (?,?,?,?,?,0) ON DUPLICATE KEY UPDATE `oId`=`oId`";
        AtomicRepositorySupport.executeUpdate(sql, claim.id(), claim.articleId(), claim.subjectId(), claim.windowStart(),
                claim.occurredAt());
        final String selectSql = "SELECT `oId` FROM `" + getName() + "` WHERE `articleId`=? AND `userId`=? AND `windowStart`=? FOR UPDATE";
        final List<JSONObject> stored = select(selectSql, claim.articleId(), claim.subjectId(), claim.windowStart());
        return !stored.isEmpty() && claim.id().equals(stored.getFirst().getString("oId"));
    }
}
