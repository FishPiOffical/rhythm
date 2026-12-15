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

import org.apache.commons.lang.StringUtils;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.util.AccountPairLocks;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Pointtransfer management service.
 *
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @version 1.2.1.7, Jun 6, 2019
 * @since 1.3.0
 */
@Service
public class PointtransferMgmtService {

    /**
     * Logger.
     */
    private static final Logger LOGGER = LogManager.getLogger(PointtransferMgmtService.class);

    private static ReentrantLock getTransferLock(final String fromId, final String toId) {
        return AccountPairLocks.lock(fromId, toId);
    }

    /** Retain the same pair lock as direct legacy transfers until the outer operation completes. */
    public <T> T executeWithTransferLock(final String fromId, final String toId, final Callable<T> operation) throws Exception {
        return AccountPairLocks.execute(List.of(new AccountPairLocks.Pair(fromId, toId)), operation);
    }

    /** All pairs must be known before the caller opens its business transaction. */
    public <T> T executeWithTransferLocks(final String actor, final List<String> destinations, final Callable<T> operation) throws Exception {
        if (pointtransferRepository.hasTransactionBegun()) throw new IllegalStateException("account-pair locks before transaction required");
        return AccountPairLocks.execute(destinations.stream().map(destination -> new AccountPairLocks.Pair(actor, destination)).toList(), operation);
    }

    /**
     * Pointtransfer repository.
     */
    @Inject
    private PointtransferRepository pointtransferRepository;

    /**
     * User repository.
     */
    @Inject
    private UserRepository userRepository;

    /**
     * Transfers point from the specified from id to the specified to id with type, sum, data id and time.
     *
     * @param fromId the specified from id, may be system "sys"
     * @param toId   the specified to id, may be system "sys"
     * @param type   the specified type
     * @param sum    the specified sum
     * @param dataId the specified data id
     * @param time   the specified time
     * @param memo   the specified memo
     * @return transfer record id, returns {@code null} if transfer failed
     */
    public String transfer(final String fromId, final String toId, final int type, final int sum,
                           final String dataId, final long time, final String memo) {
        return transfer(fromId, toId, type, sum, dataId, time, memo, PointtransferSource.EMPTY);
    }

    /**
     * Transfers point with a source application snapshot.
     */
    public String transfer(final String fromId, final String toId, final int type, final int sum,
                           final String dataId, final long time, final String memo,
                           final PointtransferSource source) {
        return transferStandalone(fromId, toId, type, sum, dataId, time, memo, source, false);
    }

    /** Only the established moderation paths can impose a fine that creates a debt. */
    public String transferPenalty(final String userId, final int points, final String reason, final long time) {
        return transferStandalone(userId, Pointtransfer.ID_C_SYS, Pointtransfer.TRANSFER_TYPE_C_ABUSE_DEDUCT,
                points, reason, time, "", PointtransferSource.internal("admin.penalty"), true);
    }

    private String transferStandalone(final String fromId, final String toId, final int type, final int sum,
                                      final String dataId, final long time, final String memo,
                                      final PointtransferSource source, final boolean allowOverdraw) {
        if (StringUtils.equals(fromId, toId) || pointtransferRepository.hasTransactionBegun()) return null;
        final ReentrantLock lock = getTransferLock(fromId, toId);
        lock.lock();
        final String transferId;
        try (var caches = ArticlePublicationCaches.open(pointtransferRepository::hasTransactionBegun)) {
            final Transaction tx = ApiV3Transactions.strict(pointtransferRepository.beginTransaction());
            try {
                transferId = writeTransferInCurrentTransaction(fromId, toId, type, sum, dataId, time, memo,
                        source, false, false, allowOverdraw);
                if (StringUtils.isBlank(transferId)) throw new IllegalStateException("Missing transfer id");
                tx.commit();
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        } catch (final Exception e) {
            LOGGER.warn("Transfer failed, type={}, reason={}", type, e.getClass().getSimpleName());
            return null;
        } finally {
            lock.unlock();
        }
        try {
            indexTransferAsync(fromId, toId, transferId);
        } catch (final RuntimeException e) {
            LOGGER.error("Unable to index committed transfer, type={}", type, e);
        }
        return transferId;
    }

    /**
     * Transfers point without starting/committing a transaction, so it can be used within an outer transaction.
     *
     * @param fromId the specified from id, may be system "sys"
     * @param toId   the specified to id, may be system "sys"
     * @param type   the specified type
     * @param sum    the specified sum
     * @param dataId the specified data id
     * @param time   the specified time
     * @param memo   the specified memo
     * @return transfer record id, returns {@code null} if transfer failed
     */
    public String transferInCurrentTransaction(final String fromId, final String toId, final int type, final int sum,
                                               final String dataId, final long time, final String memo) {
        return transferInCurrentTransaction(fromId, toId, type, sum, dataId, time, memo,
                PointtransferSource.EMPTY, true);
    }

    /**
     * Transfers point in the current transaction with a source application snapshot.
     */
    public String transferInCurrentTransaction(final String fromId, final String toId, final int type, final int sum,
                                               final String dataId, final long time, final String memo,
                                               final PointtransferSource source, final boolean indexAsync) {
        try {
            return writeTransferInCurrentTransaction(fromId, toId, type, sum, dataId, time, memo, source, indexAsync, false, false);
        } catch (final Exception e) {
            LOGGER.error("积分事务失败，type={} reason={}", type, e.getClass().getSimpleName());
            return null;
        }
    }

    /** 后台结算由调用者持有账户对锁和事务，失败交给根事务处理。 */
    public String transferAdminInCurrentTransaction(final String fromId, final String toId, final int type,
                                                      final int sum, final String dataId, final long time,
                                                      final String memo) throws RepositoryException {
        return transferAdminInCurrentTransaction(fromId, toId, type, sum, dataId, time, memo, "");
    }

    public String transferAdminInCurrentTransaction(final String fromId, final String toId, final int type,
                                                     final int sum, final String dataId, final long time,
                                                     final String memo, final String scene) throws RepositoryException {
        return transferAdmin(fromId, toId, type, sum, dataId, time, memo, scene, false);
    }

    public String transferAdminPenaltyInCurrentTransaction(final String actor, final int points,
                                                             final String dataId, final long time) throws RepositoryException {
        return transferAdmin(actor, Pointtransfer.ID_C_SYS, Pointtransfer.TRANSFER_TYPE_C_ABUSE_DEDUCT,
                points, dataId, time, "", "admin.penalty", true);
    }

    private String transferAdmin(final String fromId, final String toId, final int type,
                                  final int sum, final String dataId, final long time, final String memo,
                                  final String scene, final boolean allowOverdraw) throws RepositoryException {
        if (!pointtransferRepository.hasTransactionBegun() || !getTransferLock(fromId, toId).isHeldByCurrentThread()) {
            throw new IllegalStateException("后台积分写入需要活动事务和账户对锁");
        }
        return writeTransferInCurrentTransaction(fromId, toId, type, sum, dataId, time, memo,
                PointtransferSource.internal(scene), false, true, allowOverdraw);
    }

    private String writeTransferInCurrentTransaction(final String fromId, final String toId, final int type,
                                                       final int sum, final String dataId, final long time,
                                                       final String memo, final PointtransferSource source,
                                                       final boolean indexAsync, final boolean adminSettlement,
                                                       final boolean allowOverdraw) throws RepositoryException {
        if (StringUtils.equals(fromId, toId)) {
            LOGGER.log(Level.WARN, "The from id is equal to the to id [" + fromId + "]");
            return null;
        }

        // The old RPS claim encodes a loss as a negative receipt. Other debits use the sender.
        if (sum < 0 && (sum == Integer.MIN_VALUE || !Pointtransfer.ID_C_SYS.equals(fromId)
                || type != Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_RECEIVE_RED_PACKET)) {
            throw new IllegalArgumentException("Invalid transfer sum");
        }
        if (allowOverdraw && (sum <= 0 || !Pointtransfer.ID_C_SYS.equals(toId)
                || type != Pointtransfer.TRANSFER_TYPE_C_ABUSE_DEDUCT)) {
            throw new IllegalArgumentException("Invalid penalty");
        }
        final ReentrantLock lock = getTransferLock(fromId, toId);
        lock.lock();
        try {
            final TransferUsers transferUsers = lockTransferUsers(fromId, toId);
            int fromBalance = 0;
            if (!Pointtransfer.ID_C_SYS.equals(fromId)) {
                final JSONObject fromUser = transferUsers.fromUser();
                fromBalance = Math.subtractExact(fromUser.optInt(UserExt.USER_POINT), sum);
                if (fromBalance < 0 && !allowOverdraw) {
                    if (adminSettlement) throw new org.b3log.symphony.util.ApiV3Exception(422, "point_transfer_failed", "用户积分余额不足");
                    throw new IllegalStateException("Insufficient balance");
                }

                List<Integer> canIncludeArray = new ArrayList<>();
                Collections.addAll(canIncludeArray, 1, 2, 3, 15, 19, 20, 22, 23, 24, 26, 30, 32, 34, 36, 37, 45, 48, 49, 50, 55, 57, Pointtransfer.TRANSFER_TYPE_C_PET_BRAWL_UPGRADE, Pointtransfer.TRANSFER_TYPE_C_PET_COFFEE, Pointtransfer.TRANSFER_TYPE_C_CULTIVATION_PURCHASE);
                if (canIncludeArray.contains(type)) {
                    fromUser.put(UserExt.USER_USED_POINT,
                            Math.addExact(fromUser.optInt(UserExt.USER_USED_POINT), sum));
                }
                fromUser.put(UserExt.USER_POINT, fromBalance);
                if (adminSettlement) {
                    userRepository.updateColumnsInCurrentTransaction(fromId, new JSONObject()
                            .put(UserExt.USER_POINT, fromBalance).put(UserExt.USER_USED_POINT, fromUser.optInt(UserExt.USER_USED_POINT)));
                } else {
                    userRepository.update(fromId, fromUser, UserExt.USER_POINT, UserExt.USER_USED_POINT);
                }
            }

            int toBalance = 0;
            if (!Pointtransfer.ID_C_SYS.equals(toId)) {
                final JSONObject toUser = transferUsers.toUser();
                toBalance = Math.addExact(toUser.optInt(UserExt.USER_POINT), sum);
                if (sum < 0 && toBalance < 0) throw new IllegalStateException("Insufficient balance");
                toUser.put(UserExt.USER_POINT, toBalance);
                if (adminSettlement) {
                    userRepository.updateColumnsInCurrentTransaction(toId, new JSONObject().put(UserExt.USER_POINT, toBalance));
                } else {
                    userRepository.update(toId, toUser, UserExt.USER_POINT);
                }
            }

            final JSONObject pointtransfer = new JSONObject();
            pointtransfer.put(Pointtransfer.FROM_ID, fromId);
            pointtransfer.put(Pointtransfer.TO_ID, toId);
            pointtransfer.put(Pointtransfer.SUM, sum);
            pointtransfer.put(Pointtransfer.FROM_BALANCE, fromBalance);
            pointtransfer.put(Pointtransfer.TO_BALANCE, toBalance);
            pointtransfer.put(Pointtransfer.TIME, time);
            pointtransfer.put(Pointtransfer.TYPE, type);
            pointtransfer.put(Pointtransfer.DATA_ID, dataId);
            pointtransfer.put(Pointtransfer.MEMO, memo);
            putSource(pointtransfer, source);

            final String ret = pointtransferRepository.add(pointtransfer);

            if (indexAsync) {
                indexTransferAsync(fromId, toId, ret);
            }

            return ret;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Adds a committed transfer to the per-user redundant index asynchronously.
     */
    public void indexTransferAsync(final String fromId, final String toId, final String transferId) {
        PointtransferRedcRepository.addRecordAsync(fromId, transferId);
        PointtransferRedcRepository.addRecordAsync(toId, transferId);
    }

    private TransferUsers lockTransferUsers(final String fromId, final String toId) throws RepositoryException {
        if (Pointtransfer.ID_C_SYS.equals(fromId)) {
            return new TransferUsers(null, requireUserForUpdate(toId));
        }
        if (Pointtransfer.ID_C_SYS.equals(toId)) {
            return new TransferUsers(requireUserForUpdate(fromId), null);
        }
        final boolean fromFirst = fromId.compareTo(toId) <= 0;
        final JSONObject first = requireUserForUpdate(fromFirst ? fromId : toId);
        final JSONObject second = requireUserForUpdate(fromFirst ? toId : fromId);
        return fromFirst ? new TransferUsers(first, second) : new TransferUsers(second, first);
    }

    private JSONObject requireUserForUpdate(final String userId) throws RepositoryException {
        final JSONObject user = userRepository.getForUpdate(userId);
        if (null == user) {
            throw new RepositoryException("积分转账用户不存在");
        }
        return user;
    }

    /**
     * Fills source application fields on every transfer record so new database columns always have values.
     */
    private void putSource(final JSONObject pointtransfer, final PointtransferSource source) {
        final PointtransferSource safeSource = null == source ? PointtransferSource.EMPTY : source;
        pointtransfer.put(Pointtransfer.SOURCE_APP_ID, safeSource.appId());
        pointtransfer.put(Pointtransfer.SOURCE_APP_NAME, safeSource.appName());
        pointtransfer.put(Pointtransfer.SOURCE_SCENE, safeSource.scene());
        pointtransfer.put(Pointtransfer.SOURCE_REQUEST_ID, safeSource.requestId());
    }

    private record TransferUsers(JSONObject fromUser, JSONObject toUser) {
    }
}
