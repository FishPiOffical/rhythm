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
import org.b3log.latke.Keys;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.model.User;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.SettlementOrderRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** 一笔付款或原路退款的双方记账、通知、公开日志和订单回执共用一个严格根事务。 */
@Service
public class ApiV3SettlementService {
    private static final Logger LOGGER = LogManager.getLogger(ApiV3SettlementService.class);
    private static final String MEMO = "开放平台积分";
    private static final String SYS = Pointtransfer.ID_C_SYS;

    @Inject private SettlementOrderRepository orders;
    @Inject private UserRepository users;
    @Inject private PointtransferMgmtService points;
    @Inject private NotificationMgmtService notifications;
    @Inject private LogsService logs;

    private record Payment(String orderId, String appId, String appName, String payerId, String payeeId,
                           int amount, int payeeAmount) {
        boolean valid() {
            return validOrderId(orderId) && appId != null && appId.matches("[A-Za-z0-9_.-]{1,64}")
                    && appName != null && !appName.isBlank() && appName.codePointCount(0, appName.length()) <= 40
                    && appName.codePoints().noneMatch(Character::isISOControl)
                    && validId(payerId) && validId(payeeId) && !payerId.equals(payeeId)
                    && amount > 0 && amount <= 1_000_000 && payeeAmount >= 0 && payeeAmount <= amount;
        }

        JSONObject row() {
            return new JSONObject().put(Keys.OBJECT_ID, orderId).put("appId", appId).put("appName", appName)
                    .put("payerId", payerId).put("payeeId", payeeId).put("amount", amount).put("payeeAmount", payeeAmount)
                    .put("paymentDebitId", "").put("paymentCreditId", "").put("refundDebitId", "").put("refundCreditId", "");
        }
    }

    private record Entry(String userId, boolean credit, String transferId, JSONObject log) {}

    public JSONObject pay(final RequestContext context, final String orderId, final String appId,
                          final String appName, final String payerId, final String payeeId,
                          final int amount, final int payeeAmount) throws Exception {
        final var payment = new Payment(orderId, appId, appName, payerId, payeeId, amount, payeeAmount);
        if (!payment.valid()) throw ApiV3Requests.invalid();
        return settle(context, payment, false);
    }

    public JSONObject refund(final RequestContext context, final String orderId, final String appId) throws Exception {
        // 首次读取仅用于确定加锁对象。账户、金额、状态在事务内重新核对。
        final Payment payment = snapshot(orderId, find(orderId));
        if (!payment.appId.equals(appId)) throw notFound();
        return settle(context, payment, true);
    }

    public JSONObject order(final String orderId) throws Exception {
        final var row = find(orderId);
        return receipt(snapshot(orderId, row), row);
    }

    private JSONObject find(final String id) throws RepositoryException {
        if (!validOrderId(id)) throw ApiV3Requests.invalid();
        if (orders.hasTransactionBegun()) throw new IllegalStateException("查单需要读取已提交的订单");
        final var row = orders.find(id, false);
        if (row == null) throw notFound();
        return row;
    }

    private JSONObject settle(final RequestContext context, final Payment payment, final boolean refund) throws Exception {
        final var entries = new ArrayList<Entry>(2);
        final var ids = List.of(payment.payerId, payment.payeeId);
        final JSONObject result;
        try {
            result = points.executeWithTransferLocks(SYS, ids, () -> {
                try (var ignored = ArticlePublicationCaches.open(orders::hasTransactionBegun)) {
                    final var tx = ApiV3Transactions.strict(orders.beginTransaction());
                    try {
                        // 与已有转账保持相同锁序。跨节点的同一笔请求也必须等前一笔提交后再读取订单。
                        final var accounts = new HashMap<String, JSONObject>();
                        for (final var id : ids.stream().sorted().toList()) accounts.put(id, users.getForUpdate(id));
                        final var row = orders.find(payment.orderId, true);
                        final JSONObject response;
                        if (row == null && refund) throw notFound();
                        if (row != null) {
                            final var original = replay(payment, row);
                            if (!refund || "refunded".equals(original.getString("status"))) {
                                tx.commit();
                                return original;
                            }
                            if (!"paid".equals(original.getString("status")))
                                throw new ApiV3Exception(409, "order_not_paid", "订单未付款");
                        }
                        response = apply(context, payment, refund, row, accounts.get(payment.payerId),
                                accounts.get(payment.payeeId), entries);
                        tx.commit();
                        return response;
                    } finally {
                        if (tx.isActive()) tx.rollback();
                    }
                }
            });
        } catch (final RepositoryException e) {
            // 请求复用了订单号却提供不同账户时，不能依赖账户锁，主键冲突回滚后再比对。
            if (!refund && !orders.hasTransactionBegun()) {
                final var original = orders.find(payment.orderId, false);
                if (original != null) return replay(payment, original);
            }
            throw e;
        }
        for (final var entry : entries) publish(entry);
        return result;
    }

    private JSONObject apply(final RequestContext context, final Payment payment, final boolean refund,
                             final JSONObject original, final JSONObject payer, final JSONObject payee,
                             final List<Entry> entries) throws Exception {
        requireAccount(payer, payment.payerId);
        requireAccount(payee, payment.payeeId);
        final var sender = refund ? payee : payer;
        final var receiver = refund ? payer : payee;
        final int debit = refund ? payment.payeeAmount : payment.amount;
        final int credit = refund ? payment.amount : payment.payeeAmount;
        final long now = System.currentTimeMillis();
        final var row = refund ? original : payment.row().put("createdAt", now);
        row.put("updatedAt", now);

        if (debit > 0 && number(sender, UserExt.USER_POINT) < debit) {
            // 付款失败固定为终态，防止延迟重放在充值后扣款。退款失败不改变原付款，可再次申请。
            if (refund) return receipt(payment, row).put("reason", "insufficient_points");
            row.put("status", "failed");
        } else {
            if ((long) number(receiver, UserExt.USER_POINT) + credit > Integer.MAX_VALUE
                    || (long) number(sender, UserExt.USER_USED_POINT) + debit > Integer.MAX_VALUE)
                throw new ApiV3Exception(409, "points_overflow", "账户积分已达上限");
            final String scene = refund ? "refund" : "payment";
            final String debitId = transfer(context, payment, scene, sender, false, debit, now, entries);
            final String creditId = transfer(context, payment, scene, receiver, true, credit, now, entries);
            row.put("status", refund ? "refunded" : "paid").put(scene + "DebitId", debitId).put(scene + "CreditId", creditId);
        }
        final var result = receipt(payment, row);
        if (refund) {
            orders.markRefunded(payment.orderId, row.getString("refundDebitId"), row.getString("refundCreditId"), now);
        } else if (!payment.orderId.equals(orders.add(row))) {
            throw unavailable();
        }
        return result;
    }

    private String transfer(final RequestContext context, final Payment payment, final String scene,
                            final JSONObject account, final boolean credit, final int amount,
                            final long time, final List<Entry> entries) throws Exception {
        if (amount == 0) return "";
        final String id = account.getString(Keys.OBJECT_ID);
        final var source = new PointtransferSource(payment.appId, payment.appName, scene,
                payment.orderId + ":" + scene + (credit ? ":credit" : ":debit"));
        final String transferId = points.transferInCurrentTransaction(credit ? SYS : id, credit ? id : SYS,
                Pointtransfer.TRANSFER_TYPE_C_APP_ADJUST, amount, "", time, MEMO, source, false);
        if (!validId(transferId)) throw unavailable();
        notifications.addAppPointAdjustNotificationInCurrentTransaction(id, transferId);
        final var log = logs.addAppPointLogInCurrentTransaction(context, credit, payment.appName, scene,
                account.getString(User.USER_NAME), amount, MEMO);
        entries.add(new Entry(id, credit, transferId, log));
        return transferId;
    }

    private void publish(final Entry entry) {
        try {
            points.indexTransferAsync(entry.credit ? SYS : entry.userId, entry.credit ? entry.userId : SYS, entry.transferId);
        } catch (final RuntimeException e) {
            LOGGER.warn("订单流水索引待更新");
        }
        try {
            notifications.publishRefreshNotification(entry.userId);
        } catch (final RuntimeException e) {
            LOGGER.warn("订单通知刷新延迟");
        }
        LogsService.publishPublicLog(entry.log);
    }

    private static void requireAccount(final JSONObject account, final String id) {
        if (account == null || !id.equals(account.optString(Keys.OBJECT_ID))
                || number(account, UserExt.USER_STATUS) != UserExt.USER_STATUS_C_VALID
                || !(account.opt(User.USER_NAME) instanceof String name) || name.isBlank())
            throw new ApiV3Exception(409, "account_unavailable", "交易账户不可用");
    }

    private static JSONObject replay(final Payment payment, final JSONObject row) {
        final var saved = snapshot(payment.orderId, row);
        if (!saved.appId.equals(payment.appId)) throw notFound();
        if (!saved.equals(payment))
            throw new ApiV3Exception(409, "idempotency_conflict", "订单内容与原始请求不一致");
        return receipt(saved, row);
    }

    private static Payment snapshot(final String orderId, final JSONObject row) {
        final var payment = new Payment(row.getString(Keys.OBJECT_ID), row.getString("appId"), row.getString("appName"),
                row.getString("payerId"), row.getString("payeeId"), number(row, "amount"), number(row, "payeeAmount"));
        if (!orderId.equals(payment.orderId) || !payment.valid()) throw unavailable();
        return payment;
    }

    /** 只返回核对所需的快照和流水号。状态、方向或数量与已入账金额不符时禁止回放。 */
    private static JSONObject receipt(final Payment payment, final JSONObject row) {
        final String status = row.getString("status");
        final boolean refunded = "refunded".equals(status);
        final boolean posted = refunded || "paid".equals(status);
        if (!posted && !"failed".equals(status)) throw unavailable();
        final JSONObject response = payment.row().put("orderId", payment.orderId).put("status", status);
        response.remove(Keys.OBJECT_ID);
        final var ids = new HashSet<String>();
        for (final String key : List.of("paymentDebitId", "paymentCreditId", "refundDebitId", "refundCreditId")) {
            final String id = row.getString(key);
            final boolean required = switch (key) {
                case "paymentDebitId" -> posted;
                case "paymentCreditId" -> posted && payment.payeeAmount > 0;
                case "refundDebitId" -> refunded && payment.payeeAmount > 0;
                default -> refunded;
            };
            if (required ? !validId(id) || !ids.add(id) : !id.isEmpty()) throw unavailable();
            response.put(key, id);
        }
        if (!posted) response.put("reason", "insufficient_points");
        return response;
    }

    private static int number(final JSONObject row, final String key) {
        if (!(row.opt(key) instanceof Number number)) throw unavailable();
        try {
            return new BigDecimal(number.toString()).intValueExact();
        } catch (final ArithmeticException | NumberFormatException e) {
            throw unavailable();
        }
    }

    private static boolean validId(final String id) {
        return id != null && id.matches("[1-9][0-9]{0,18}");
    }

    private static boolean validOrderId(final String id) {
        if (id == null || id.length() != 36) return false;
        try {
            return UUID.fromString(id).toString().equals(id);
        } catch (final IllegalArgumentException e) {
            return false;
        }
    }

    private static ApiV3Exception notFound() {
        return new ApiV3Exception(404, "order_not_found", "订单不存在");
    }

    private static ApiV3Exception unavailable() {
        return new ApiV3Exception(503, "temporarily_unavailable", "订单结算暂不可用");
    }
}
