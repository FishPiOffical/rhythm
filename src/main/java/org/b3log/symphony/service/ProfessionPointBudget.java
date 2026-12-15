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
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.GrowthReward;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.repository.PointtransferRepository;
import org.json.JSONObject;

import java.time.YearMonth;
import java.time.ZoneId;

/** 只统计系统向同一账号实发的首次升级积分，跨职业合用。贡献周奖、勋章和经验各自独立。 */
@Service
public class ProfessionPointBudget {
    static final int LIMIT = 5_000;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    @Inject private PointtransferRepository transfers;

    public JSONObject progress(final String actor, final long now) throws RepositoryException {
        final YearMonth month = YearMonth.from(GrowthReward.date(now));
        return new JSONObject().put("month", month.toString()).put("limit", LIMIT)
                .put("earned", earned(actor, month, false));
    }

    /** 调用者先持有系统与账号的账户对锁、用户行锁。历史上可能已超过上限，不追回。 */
    int remaining(final String actor, final long now) throws RepositoryException {
        return (int) Math.max(0L, LIMIT - earned(actor, YearMonth.from(GrowthReward.date(now)), true));
    }

    private long earned(final String actor, final YearMonth month, final boolean lock) throws RepositoryException {
        final long start = month.atDay(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
        final long end = month.plusMonths(1).atDay(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
        final var rows = transfers.select("SELECT COALESCE(SUM(`sum`),0) AS earned FROM `" + transfers.getName()
                + "` WHERE toId=? AND type=? AND fromId=? AND `time`>=? AND `time`<? AND `sum`>0"
                + (lock ? " FOR UPDATE" : ""), actor, Pointtransfer.TRANSFER_TYPE_C_PROFESSION_LEVEL_REWARD,
                Pointtransfer.ID_C_SYS, start, end);
        return rows.getFirst().getLong("earned");
    }
}
