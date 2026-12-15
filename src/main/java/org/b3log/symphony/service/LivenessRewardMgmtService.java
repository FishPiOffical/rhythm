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
import org.apache.logging.log4j.Logger;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.b3log.symphony.util.LivenessRewardClaim;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Callable;

/** Atomic yesterday-reward primitive shared by legacy and Bearer clients. */
@Service
public class LivenessRewardMgmtService {
    private static final Logger LOGGER = LogManager.getLogger(LivenessRewardMgmtService.class);
    @Inject private UserRepository userRepository;
    @Inject private PointtransferRepository pointtransferRepository;
    @Inject private LivenessExchangeService exchange;
    @Inject private PointtransferMgmtService points;

    public <T> T withTransferLock(final String actor, final Callable<T> operation) throws Exception {
        return points.executeWithTransferLock(Pointtransfer.ID_C_SYS, actor, () -> {
            // 三个入口都在根事务结束后统一失效用户缓存，失败不发布中间余额。
            try (var cache = ArticlePublicationCaches.open(pointtransferRepository::hasTransactionBegun)) {
                return operation.call();
            }
        });
    }
    public JSONObject status(final String actor) throws RepositoryException {
        final var period = LivenessRewardClaim.Period.at(System.currentTimeMillis(), LivenessExchangeService.ZONE);
        final Integer paid = paidAmount(actor, period, false);
        final boolean claimed = paid != null;
        final int amount = claimed ? paid : amount(actor, period, false);
        return new JSONObject().put("date", period.date()).put("amount", amount)
                .put("claimed", claimed).put("claimable", !claimed && amount > 0);
    }
    public LivenessRewardClaim.Result claimInCurrentTransaction(final String actor) throws Exception {
        return claimInCurrentTransaction(actor, null);
    }
    public LivenessRewardClaim.Result claimInCurrentTransaction(final String actor, final String expectedDate) throws Exception {
        if (!pointtransferRepository.hasTransactionBegun()) throw new IllegalStateException("liveness reward transaction required");
        return LivenessRewardClaim.claim(new LivenessRewardClaim.Store() {
            public void lockOwner() throws RepositoryException {
                if (null == userRepository.getForUpdate(actor)) throw new LivenessRewardClaim.Unavailable();
            }
            public boolean alreadyClaimed(final LivenessRewardClaim.Period period) throws RepositoryException { return paidAmount(actor, period, true) != null; }
            public int amount(final LivenessRewardClaim.Period period) throws RepositoryException { return LivenessRewardMgmtService.this.amount(actor, period, true); }
            public String transfer(final int amount, final long now) {
                return points.transferInCurrentTransaction(Pointtransfer.ID_C_SYS, actor,
                        Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_YESTERDAY_LIVENESS_REWARD, amount, actor, now, "", PointtransferSource.EMPTY, false);
            }
        }, System::currentTimeMillis, LivenessExchangeService.ZONE, expectedDate);
    }
    public int claimLegacy(final String actor) {
        try {
            return withTransferLock(actor, () -> {
                final LivenessRewardClaim.Result result;
                final Transaction tx = ApiV3Transactions.strict(pointtransferRepository.beginTransaction());
                try {
                    result = claimInCurrentTransaction(actor);
                    tx.commit();
                } catch (final Exception e) {
                    if (tx.isActive()) tx.rollback();
                    throw e;
                }
                afterCommit(actor, result);
                return result.amount();
            });
        } catch (final LivenessRewardClaim.Unavailable e) { return -1; }
        catch (final Exception e) { LOGGER.error("Liveness reward claim failed", e); return -1; }
    }
    public void afterCommit(final String actor, final LivenessRewardClaim.Result result) {
        if (null == result) return;
        try { points.indexTransferAsync(Pointtransfer.ID_C_SYS, actor, result.transferId()); }
        catch (final Exception e) { LOGGER.error("Index committed liveness reward failed", e); }
    }
    private Integer paidAmount(final String actor, final LivenessRewardClaim.Period period, final boolean lock) throws RepositoryException {
        final var rows = pointtransferRepository.select(LivenessRewardClaim.claimedSql(pointtransferRepository.getName(), lock),
                Pointtransfer.ID_C_SYS, actor, Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_YESTERDAY_LIVENESS_REWARD, period.start(), period.end());
        return rows.isEmpty() ? null : rows.getFirst().getInt(Pointtransfer.SUM);
    }
    private int amount(final String actor, final LivenessRewardClaim.Period period, final boolean lock) throws RepositoryException {
        final LocalDate day = LocalDate.parse(period.date(), DateTimeFormatter.BASIC_ISO_DATE);
        return exchange.window(actor, day).quote(day, lock).amount();
    }
}
