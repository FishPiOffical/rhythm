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

import org.apache.logging.log4j.LogManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ArticlePublicationCaches;

/** 大小闯关沿用第三方成绩协议和积分，原始流水提供跨版本去重依据。 */
@Service
public class MofishScoreService {
    @Inject private UserRepository users;
    @Inject private PointtransferRepository history;
    @Inject private PointtransferMgmtService points;

    /** 返回是否新发放。相同成绩重复上报返回原成功状态，同一时间戳的冲突成绩拒绝写入。 */
    public boolean submit(final String actor, final String name, final boolean small, final int stage,
                          final long passTime) throws Exception {
        if (stage <= 0 || passTime <= 0) throw new IllegalArgumentException("闯关成绩无效");
        final int type = small ? Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_SMALLMOFISH : Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_MOFISH;
        final String transfer = points.executeWithTransferLock(Pointtransfer.ID_C_SYS, actor, () -> {
            try (final var caches = ArticlePublicationCaches.open(history::hasTransactionBegun)) {
                final Transaction tx = ApiV3Transactions.strict(history.beginTransaction());
                try {
                    final var user = users.getForUpdate(actor);
                    if (user == null || !actor.equals(user.optString("oId")) || !name.equalsIgnoreCase(user.optString("userName"))
                            || user.optInt("userStatus", -1) != UserExt.USER_STATUS_C_VALID)
                        throw new IllegalArgumentException("闯关账号无效");
                    final String time = Long.toString(passTime);
                    final var existing = history.select("SELECT sum FROM `" + history.getName()
                            + "` WHERE fromId=? AND toId=? AND type=? AND dataId=? LIMIT 1",
                            Pointtransfer.ID_C_SYS, actor, type, time);
                    if (!existing.isEmpty()) {
                        if (existing.getFirst().getInt("sum") != stage) throw new IllegalArgumentException("闯关成绩冲突");
                        tx.commit();
                        return null;
                    }
                    Math.addExact(user.getInt("userPoint"), stage);
                    final String id = points.transferInCurrentTransaction(Pointtransfer.ID_C_SYS, actor, type,
                            stage, time, System.currentTimeMillis(), "",
                            PointtransferSource.internal(small ? "games.smallmofish" : "games.mofish"), false);
                    if (id == null || id.isBlank()) throw new RepositoryException("闯关奖励未结算");
                    tx.commit();
                    return id;
                } finally {
                    if (tx.isActive()) tx.rollback();
                }
            }
        });
        if (transfer == null) return false;
        try {
            points.indexTransferAsync(Pointtransfer.ID_C_SYS, actor, transfer);
        } catch (final RuntimeException failure) {
            LogManager.getLogger(MofishScoreService.class).warn("闯关奖励已发放，索引暂未更新");
        }
        return true;
    }
}
