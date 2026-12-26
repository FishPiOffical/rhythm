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

import org.b3log.latke.http.RequestContext;
import org.b3log.latke.repository.Transaction;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.SettlementOrderRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** 运行真实转账及订单逻辑，只替换存储和提交后的发布。 */
public class ApiV3SettlementServiceTest extends RewardTestSupport {
    private static final String ORDER = "06796755-b396-4547-b224-82c6f5eec712";
    private static final String APP = "demo";

    private static void inject(final Object service, final Class<?> owner, final String field, final Object value)
            throws Exception {
        final var property = owner.getDeclaredField(field);
        property.setAccessible(true);
        property.set(service, value);
    }

    private static JSONObject user(final String id, final int balance) {
        return new JSONObject().put("oId", id).put("userName", "用户" + id).put("userStatus", 0)
                .put("userPoint", balance).put("userUsedPoint", 0);
    }

    private static class Fixture {
        final ApiV3SettlementService service = new ApiV3SettlementService();
        volatile JSONObject db = new JSONObject().put("21", user("21", 100)).put("15", user("15", 0))
                .put("ledger", new JSONObject()).put("notified", 0).put("logs", 0);
        final ThreadLocal<JSONObject> tx = new ThreadLocal<>();
        final AtomicInteger indexed = new AtomicInteger();
        final AtomicInteger published = new AtomicInteger();
        int breakAt;
        boolean rejectCommit;
        boolean loseCommitAck;

        Transaction begin() {
            Assert.assertNull(tx.get());
            Assert.assertTrue(ArticlePublicationCaches.active());
            tx.set(new JSONObject(db.toString()));
            return new Transaction() {
                public boolean isActive() { return tx.get() != null; }
                public void rollback() { tx.remove(); }
                public void commit() {
                    if (rejectCommit) throw new IllegalStateException("提交失败");
                    db = tx.get();
                    tx.remove();
                    if (loseCommitAck) {
                        loseCommitAck = false;
                        throw new IllegalStateException("回执丢失");
                    }
                }
            };
        }

        Fixture() throws Exception {
            final var points = new PointtransferMgmtService() {
                @Override public void indexTransferAsync(String from, String to, String id) {
                    Assert.assertNull(tx.get());
                    Assert.assertTrue(db.getJSONObject("ledger").has(id));
                    indexed.incrementAndGet();
                }
            };
            final var users = new UserRepository() {
                @Override public JSONObject getForUpdate(String id) { return tx.get().optJSONObject(id); }
                @Override public void update(String id, JSONObject user, String... fields) {
                    Assert.assertTrue(ArticlePublicationCaches.active());
                    tx.get().put(id, user);
                }
            };
            inject(points, PointtransferMgmtService.class, "userRepository", users);
            inject(points, PointtransferMgmtService.class, "pointtransferRepository", new PointtransferRepository() {
                @Override public boolean hasTransactionBegun() { return tx.get() != null; }
                @Override public String add(JSONObject row) {
                    final var ledger = tx.get().getJSONObject("ledger");
                    final String id = String.valueOf(ledger.length() + 1);
                    ledger.put(id, row);
                    return id;
                }
            });
            inject(service, service.getClass(), "points", points);
            inject(service, service.getClass(), "users", users);
            inject(service, service.getClass(), "orders", new SettlementOrderRepository() {
                @Override public boolean hasTransactionBegun() { return tx.get() != null; }
                @Override public Transaction beginTransaction() { return begin(); }
                @Override public JSONObject find(String id, boolean lock) {
                    Assert.assertEquals(lock, hasTransactionBegun());
                    return (lock ? tx.get() : db).optJSONObject(id);
                }
                @Override public String add(JSONObject row) {
                    final String id = row.getString("oId");
                    Assert.assertFalse(tx.get().has(id));
                    tx.get().put(id, row);
                    return id;
                }
                @Override public void markRefunded(String id, String debit, String credit, long time) {
                    tx.get().getJSONObject(id).put("status", "refunded").put("refundDebitId", debit)
                            .put("refundCreditId", credit).put("updatedAt", time);
                }
            });
            inject(service, service.getClass(), "notifications", new NotificationMgmtService() {
                @Override public void addAppPointAdjustNotificationInCurrentTransaction(String user, String id) {
                    Assert.assertTrue(tx.get().getJSONObject("ledger").has(id));
                    tx.get().increment("notified");
                }
                @Override public void publishRefreshNotification(String id) {
                    Assert.assertNull(tx.get());
                    published.incrementAndGet();
                }
            });
            inject(service, service.getClass(), "logs", new LogsService() {
                @Override public JSONObject addAppPointLogInCurrentTransaction(RequestContext context, boolean income,
                        String appName, String scene, String userName, int amount, String memo) {
                    tx.get().increment("logs");
                    if (breakAt == tx.get().getInt("logs")) throw new IllegalStateException("写日志失败");
                    return new JSONObject();
                }
            });
        }

        JSONObject pay() throws Exception { return service.pay(null, ORDER, APP, "应用", "21", "15", 100, 98); }
        JSONObject refund() throws Exception { return service.refund(null, ORDER, APP); }

        void check(final int payer, final int payee, final int entries) {
            Assert.assertEquals(db.getJSONObject("21").getInt("userPoint"), payer);
            Assert.assertEquals(db.getJSONObject("15").getInt("userPoint"), payee);
            Assert.assertEquals(db.getJSONObject("ledger").length(), entries);
            Assert.assertEquals(db.getInt("notified"), entries);
            Assert.assertEquals(db.getInt("logs"), entries);
        }
    }

    @Test public void concurrentPaymentAndRefundUseTheSameOrderAndNeverPostTwice() throws Exception {
        final var f = new Fixture();
        try (var pool = Executors.newFixedThreadPool(2)) {
            final var first = pool.submit(f::pay);
            final var second = pool.submit(f::pay);
            final var receipt = first.get();
            Assert.assertTrue(second.get().similar(receipt));
            Assert.assertEquals(receipt.getString("status"), "paid");
            Assert.assertEquals(receipt.getString("paymentDebitId"), "1");
            Assert.assertEquals(receipt.getString("paymentCreditId"), "2");
            Assert.assertTrue(f.service.order(ORDER).similar(receipt));
            f.check(0, 98, 2);
            f.db.getJSONObject("21").put("userName", "新名称");
            final var refund = pool.submit(f::refund);
            final var retry = pool.submit(f::refund);
            final var done = refund.get();
            Assert.assertTrue(retry.get().similar(done));
            Assert.assertEquals(done.getString("status"), "refunded");
            Assert.assertEquals(done.getString("refundDebitId"), "3");
            Assert.assertEquals(done.getString("refundCreditId"), "4");
            Assert.assertTrue(f.pay().similar(done));
            Assert.assertEquals(f.indexed.get(), 4);
            Assert.assertEquals(f.published.get(), 4);
            f.check(100, 0, 4);
        }
    }

    @Test public void failedCreditOrCommitRollsBackTheEntirePaymentOrRefund() throws Exception {
        final var f = new Fixture();
        f.breakAt = 2;
        Assert.expectThrows(IllegalStateException.class, f::pay);
        f.check(100, 0, 0);
        Assert.assertFalse(f.db.has(ORDER));
        Assert.assertEquals(f.indexed.get(), 0);
        Assert.assertEquals(f.published.get(), 0);
        f.breakAt = 0;
        f.rejectCommit = true;
        Assert.expectThrows(IllegalStateException.class, f::pay);
        f.check(100, 0, 0);
        Assert.assertFalse(f.db.has(ORDER));
        f.rejectCommit = false;
        final var paid = f.pay();
        f.breakAt = 4;
        Assert.expectThrows(IllegalStateException.class, f::refund);
        Assert.assertTrue(f.service.order(ORDER).similar(paid));
        f.check(0, 98, 2);
        Assert.assertEquals(f.indexed.get(), 2);
        Assert.assertEquals(f.published.get(), 2);
    }

    @Test public void uncertainCommitCanBeResolvedWithoutRepeatingAnyLeg() throws Exception {
        final var f = new Fixture();
        f.loseCommitAck = true;
        Assert.expectThrows(IllegalStateException.class, f::pay);
        Assert.assertTrue(f.service.order(ORDER).similar(f.pay()));
        f.check(0, 98, 2);
        f.loseCommitAck = true;
        Assert.expectThrows(IllegalStateException.class, f::refund);
        Assert.assertTrue(f.service.order(ORDER).similar(f.refund()));
        f.check(100, 0, 4);
    }

    @Test public void insufficientPayerBalanceIsFinalButRefundCanBeRetried() throws Exception {
        final var poor = new Fixture();
        poor.db.getJSONObject("21").put("userPoint", 99);
        final var failed = poor.pay();
        Assert.assertEquals(failed.getString("status"), "failed");
        Assert.assertEquals(failed.getString("reason"), "insufficient_points");
        poor.db.getJSONObject("21").put("userPoint", 100);
        Assert.assertTrue(poor.pay().similar(failed));
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class, poor::refund).code, "order_not_paid");
        poor.check(100, 0, 0);
        final var f = new Fixture();
        final var paid = f.pay();
        f.db.getJSONObject("15").put("userPoint", 97);
        final var blocked = f.refund();
        Assert.assertEquals(blocked.getString("status"), "paid");
        Assert.assertEquals(blocked.getString("reason"), "insufficient_points");
        Assert.assertTrue(f.service.order(ORDER).similar(paid));
        f.check(0, 97, 2);
        f.db.getJSONObject("15").put("userPoint", 98);
        f.refund();
        f.check(100, 0, 4);
    }

    @Test public void zeroShareOmitsMerchantTransfersAndSupportsFullRefund() throws Exception {
        final var f = new Fixture();
        final var paid = f.service.pay(null, ORDER, APP, "应用", "21", "15", 100, 0);
        f.check(0, 0, 1);
        Assert.assertEquals(paid.getString("paymentCreditId"), "");
        Assert.assertEquals(f.refund().getString("refundDebitId"), "");
        f.check(100, 0, 2);
    }

    @Test public void mismatchesInvalidUsersAndInvalidSharesNeverChangeBalances() throws Exception {
        final var f = new Fixture();
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class, f::refund).code, "order_not_found");
        Assert.expectThrows(ApiV3Exception.class, () -> f.service.pay(null, ORDER, APP, "应用", "21", "21", 100, 98));
        Assert.expectThrows(ApiV3Exception.class, () -> f.service.pay(null, ORDER, APP, "应用", "21", "15", 100, 101));
        f.db.getJSONObject("15").put("userStatus", 1);
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class, f::pay).code, "account_unavailable");
        f.db.getJSONObject("15").put("userStatus", 0).put("userPoint", Integer.MAX_VALUE);
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class, f::pay).code, "points_overflow");
        f.db.getJSONObject("15").put("userPoint", 0);
        f.check(100, 0, 0);
        f.pay();
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class, () -> f.service.refund(null, ORDER, "other")).status, 404);
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class,
                () -> f.service.pay(null, ORDER, APP, "应用", "21", "15", 100, 99)).code, "idempotency_conflict");
        f.db.getJSONObject(ORDER).put("paymentCreditId", "");
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class, f::refund).status, 503);
        f.check(0, 98, 2);
    }
}
