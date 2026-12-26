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

import io.netty.handler.codec.http.DefaultFullHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpVersion;
import org.b3log.latke.Latkes;
import org.b3log.latke.http.Request;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.http.renderer.JsonRenderer;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.ServiceException;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.processor.UserProcessor;
import org.b3log.symphony.repository.ExternalPointRequestRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.b3log.symphony.util.Symphonys;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Executors;

/** Exercise real transfer and order services against isolated, rollback-capable stores. */
public class PointEconomyTransferTest {
    private static final String TRANSFER_ID = "1760000000001";

    static {
        final Properties properties = new Properties();
        properties.setProperty("runtimeDatabase", "NONE");
        Latkes.setLatkeProps(properties);
        Latkes.setLocalProps(properties);
        Latkes.setRuntimeMode(Latkes.RuntimeMode.PRODUCTION);
    }

    private static void inject(final Object service, final Class<?> owner, final String field, final Object value)
            throws Exception {
        final var target = owner.getDeclaredField(field);
        target.setAccessible(true);
        target.set(service, value);
    }

    private static final class Fixture {
        int balance = 100;
        int status;
        String currentName = "actor";
        String loggedName;
        int used;
        int indexes;
        int notifications;
        boolean rejectCommit;
        boolean loseAcknowledgement;
        boolean active;
        JSONObject order;
        JSONObject row;

        final PointtransferMgmtService points = new PointtransferMgmtService() {
            @Override public void indexTransferAsync(final String from, final String to, final String id) {
                Assert.assertFalse(active);
                indexes++;
            }
        };
        final ExternalPointAdjustMgmtService external = new ExternalPointAdjustMgmtService();

        private Transaction begin() {
            Assert.assertFalse(active);
            active = true;
            final int originalBalance = balance, originalUsed = used, originalNotifications = notifications;
            final JSONObject originalRow = row, originalOrder = order;
            return new Transaction() {
                public String getId() { return "test"; }
                public boolean isActive() { return active; }
                public void commit() {
                    if (rejectCommit) throw new IllegalStateException("commit failed");
                    active = false;
                    if (loseAcknowledgement) throw new IllegalStateException("connection lost after commit");
                }
                public void rollback() {
                    balance = originalBalance;
                    used = originalUsed;
                    notifications = originalNotifications;
                    row = originalRow;
                    order = originalOrder;
                    active = false;
                }
            };
        }

        Fixture() throws Exception {
            inject(points, PointtransferMgmtService.class, "pointtransferRepository", new PointtransferRepository() {
                @Override public boolean hasTransactionBegun() { return active; }
                @Override public Transaction beginTransaction() { return begin(); }
                @Override public String add(final JSONObject record) { row = record; return TRANSFER_ID; }
            });
            final UserRepository users = new UserRepository() {
                @Override public JSONObject getForUpdate(final String actor) {
                    Assert.assertTrue(active);
                    if (!"123".equals(actor)) return null;
                    return new JSONObject().put("oId", actor).put("userName", currentName).put("userStatus", status)
                            .put("userPoint", balance).put("userUsedPoint", used);
                }
                @Override public void update(final String id, final JSONObject user, final String... fields) {
                    Assert.assertTrue(active && ArticlePublicationCaches.active());
                    balance = user.getInt("userPoint");
                    used = user.getInt("userUsedPoint");
                }
            };
            inject(points, PointtransferMgmtService.class, "userRepository", users);
            final Class<?> owner = external.getClass();
            inject(external, owner, "userRepository", users);
            inject(external, owner, "pointtransferMgmtService", points);
            inject(external, owner, "externalPointRequestRepository", new ExternalPointRequestRepository() {
                @Override public boolean hasTransactionBegun() { return active; }
                @Override public Transaction beginTransaction() { return begin(); }
                @Override public JSONObject getBySourceAppIdAndRequestId(final String app, final String request) {
                    return order != null && order.getString("sourceAppId").equals(app)
                            && order.getString("requestId").equals(request) ? order : null;
                }
                @Override public String add(final JSONObject record) { order = record; return "order-id"; }
                @Override public void update(final String id, final JSONObject changes, final String... fields) {
                    order.put("transferId", changes.getString("transferId"));
                }
            });
            inject(external, owner, "notificationMgmtService", new NotificationMgmtService() {
                @Override public void addAppPointAdjustNotificationInCurrentTransaction(final String user, final String id) {
                    Assert.assertTrue(active);
                    notifications++;
                }
                @Override public void publishRefreshNotification(final String user) { Assert.assertFalse(active); }
            });
            inject(external, owner, "logsService", new LogsService() {
                @Override public JSONObject addAppPointLogInCurrentTransaction(final RequestContext context,
                        final boolean income, final String appName, final String scene, final String userName,
                        final int amount, final String memo) {
                    Assert.assertTrue(active);
                    loggedName = userName;
                    return new JSONObject();
                }
            });
        }

        JSONObject call(final JSONObject body) throws Exception {
            final var processor = new UserProcessor();
            inject(processor, UserProcessor.class, "externalPointAdjustMgmtService", external);
            inject(processor, UserProcessor.class, "userQueryService", new UserQueryService() {
                @Override public JSONObject getUserByName(final String name) {
                    Assert.assertFalse(body.has("userId"), "stable ids must never resolve by name");
                    return currentName.equals(name) ? new JSONObject().put("oId", "123") : null;
                }
            });
            final var raw = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.POST, "/user/edit/points");
            try {
                raw.headers().set("Content-Type", "application/json");
                final Request request = new Request(null, raw);
                request.setJSON(new JSONObject(body.toString()));
                final RequestContext context = new RequestContext(request, null);
                processor.adjustPoint(context);
                return ((JsonRenderer) context.getRenderer()).getJSONObject();
            } finally {
                raw.release();
            }
        }

        String adjust(final int amount, final String scene, final String orderId) throws ServiceException {
            return external.adjust(null, "123", "actor", amount, "test",
                    new PointtransferSource("app", "game", scene, orderId));
        }
    }

    @Test public void stableIdReceiptsRequireAuthenticationAndAllSourceFields() throws Exception {
        final var f = new Fixture();
        final var field = Symphonys.class.getDeclaredField("CFG");
        field.setAccessible(true);
        final var configuration = (Properties) field.get(null);
        final String key = UUID.randomUUID().toString();
        final Object original = configuration.put("gold.finger.point", key);
        try {
            final var request = new JSONObject().put("userId", "123").put("point", -100).put("memo", "测试结算")
                    .put("sourceAppId", "app").put("sourceAppName", "应用").put("sourceScene", "payment")
                    .put("requestId", "order-1");
            Assert.assertEquals(f.call(request).getInt("code"), -1);
            request.put("goldFingerKey", key);
            final var withoutSource = new JSONObject().put("userId", "123").put("point", 1)
                    .put("memo", "测试结算").put("goldFingerKey", key);
            Assert.assertEquals(f.call(withoutSource).getInt("code"), -1);
            for (final String name : new String[]{"sourceAppId", "sourceAppName", "sourceScene", "requestId"}) {
                final var invalid = new JSONObject(request.toString());
                invalid.remove(name);
                Assert.assertEquals(f.call(invalid).getInt("code"), -1);
                Assert.assertEquals(f.call(invalid.put(name, 1)).getInt("code"), -1);
            }
            for (final Object id : new Object[]{"", "0", "0123", "123 ", "sys", 123, JSONObject.NULL, "999"}) {
                Assert.assertEquals(f.call(request.put("userId", id)).getInt("code"), -1);
            }
            request.put("userId", "123").put("userName", "actor");
            Assert.assertEquals(f.call(request).getInt("code"), -1);
            request.remove("userName");
            f.status = 1;
            Assert.assertEquals(f.call(request).getInt("code"), -1);
            f.status = 0;
            f.rejectCommit = true;
            Assert.assertFalse(f.call(request).has("data"));
            f.rejectCommit = false;
            Assert.assertEquals(f.balance, 100);
            Assert.assertNull(f.order);

            f.currentName = "changed";
            final var success = f.call(request);
            Assert.assertEquals(success.getInt("code"), 0);
            final var receipt = success.getJSONObject("data");
            Assert.assertEquals(receipt.getString("userId"), "123");
            Assert.assertEquals(receipt.getInt("point"), -100);
            Assert.assertEquals(receipt.getString("requestId"), "order-1");
            Assert.assertTrue(receipt.getBoolean("applied"));
            Assert.assertEquals(receipt.getString("transferId"), TRANSFER_ID);
            Assert.assertEquals(f.loggedName, "changed");
            f.currentName = "changed-again";
            Assert.assertTrue(receipt.similar(f.call(request).getJSONObject("data")));
            Assert.assertEquals(f.call(request.put("point", -1)).getInt("code"), -1);
            Assert.assertEquals(f.call(request.put("point", -100).put("userId", "999")).getInt("code"), -1);
            Assert.assertEquals(f.balance, 0);
            Assert.assertEquals(f.notifications, 1);

            final var insufficient = f.call(request.put("userId", "123").put("requestId", "order-2"));
            Assert.assertEquals(insufficient.getInt("code"), -1);
            final var failure = insufficient.getJSONObject("data");
            Assert.assertEquals(failure.getString("userId"), "123");
            Assert.assertEquals(failure.getInt("point"), -100);
            Assert.assertEquals(failure.getString("requestId"), "order-2");
            Assert.assertFalse(failure.getBoolean("applied"));
            Assert.assertFalse(failure.has("transferId"));
            Assert.assertEquals(failure.getString("reason"), "insufficient_points");
            Assert.assertEquals(f.notifications, 1);
            Assert.assertEquals(f.balance, 0);
            Assert.assertEquals(f.call(request.put("requestId", "order-3").put("point", 80)).getInt("code"), 0);
            Assert.assertEquals(f.balance, 80);

            request.remove("userId");
            final var legacy = f.call(request.put("userName", f.currentName).put("requestId", "legacy"));
            Assert.assertEquals(legacy.getInt("code"), 0);
            Assert.assertTrue(legacy.getString("msg").contains(TRANSFER_ID));
            Assert.assertFalse(legacy.has("data"));
            Assert.assertEquals(f.balance, 160);
        } finally {
            if (original == null) configuration.remove("gold.finger.point");
            else configuration.put("gold.finger.point", original);
        }
    }

    @Test public void lostCommitAcknowledgementReturnsOriginalReceipt() throws Exception {
        final var f = new Fixture();
        f.loseAcknowledgement = true;
        final var source = new PointtransferSource("app", "应用", "payment", "order");
        Assert.assertEquals(f.external.adjustById(null, "123", -15, "支付", source).orElseThrow(), TRANSFER_ID);
        Assert.assertEquals(f.external.adjustById(null, "123", -15, "支付", source).orElseThrow(), TRANSFER_ID);
        Assert.assertEquals(f.balance, 85);
        Assert.assertEquals(f.notifications, 1);
    }

    @Test public void concurrentStableIdRequestsChargeOnce() throws Exception {
        final var f = new Fixture();
        final var source = new PointtransferSource("app", "应用", "payment", "order");
        try (var pool = Executors.newFixedThreadPool(2)) {
            final var first = pool.submit(() -> f.external.adjustById(null, "123", -15, "支付", source));
            final var second = pool.submit(() -> f.external.adjustById(null, "123", -15, "支付", source));
            Assert.assertEquals(first.get().orElseThrow(), TRANSFER_ID);
            Assert.assertEquals(second.get(), first.get());
        }
        Assert.assertEquals(f.balance, 85);
        Assert.assertEquals(f.notifications, 1);
        Assert.assertEquals(f.indexes, 1);
    }

    @Test public void ordinaryDebitsCannotBorrowPenaltyPrivileges() throws Exception {
        final var f = new Fixture();
        Assert.assertNull(f.points.transfer("123", "sys", 17, 101, "", 1, ""));
        Assert.assertNull(f.points.transfer("123", "sys", 17, 101, "", 1, "", PointtransferSource.internal("admin.penalty")));
        Assert.assertNull(f.points.transfer("sys", "123", 41, -101, "", 1, ""));
        Assert.assertNull(f.points.transfer("123", "sys", 17, -10, "", 1, ""));
        Assert.assertNull(f.points.transferPenalty("123", -1, "reason", 1));
        Assert.assertEquals(f.balance, 100);
        Assert.assertNull(f.row);
        Assert.assertEquals(f.points.transferPenalty("123", 101, "reason", 1), TRANSFER_ID);
        Assert.assertEquals(f.balance, -1);
        Assert.assertEquals(f.row.getString("sourceScene"), "admin.penalty");
        Assert.assertEquals(f.indexes, 1);
        Assert.assertFalse(f.active || ArticlePublicationCaches.active());
    }

    @Test public void overflowAndCommitFailureRollbackBeforeIndexing() throws Exception {
        final var f = new Fixture();
        Assert.assertNull(f.points.transfer("sys", "123", 9, Integer.MAX_VALUE, "", 1, ""));
        f.used = Integer.MAX_VALUE;
        Assert.assertNull(f.points.transfer("123", "sys", 55, 1, "", 1, ""));
        f.rejectCommit = true;
        Assert.assertNull(f.points.transfer("123", "sys", 17, 100, "", 1, ""));
        Assert.assertEquals(f.balance, 100);
        Assert.assertNull(f.row);
        Assert.assertEquals(f.indexes, 0);
        f.rejectCommit = false;
        Assert.assertNotNull(f.points.transfer("123", "sys", 17, 100, "", 1, ""));
        Assert.assertEquals(f.balance, 0);
    }

    @Test public void gameOrderHasOneCommitAndOneNotification() throws Exception {
        final var f = new Fixture();
        Assert.expectThrows(ServiceException.class, () -> f.adjust(-1, "game_payment", ""));
        Assert.expectThrows(ServiceException.class, () -> f.adjust(1, "game_payment", "1"));
        Assert.expectThrows(ServiceException.class, () -> f.adjust(-1, "game_reward", "1"));
        Assert.expectThrows(ServiceException.class, () -> f.adjust(-1, "game_refund", "1"));
        Assert.expectThrows(ServiceException.class, () -> f.adjust(Integer.MIN_VALUE, "game_payment", "1"));
        Assert.expectThrows(ServiceException.class, () -> f.adjust(-101, "game_payment", "1"));
        f.rejectCommit = true;
        Assert.expectThrows(ServiceException.class, () -> f.adjust(-10, "game_payment", "1"));
        Assert.assertNull(f.order);
        Assert.assertNull(f.row);
        Assert.assertEquals(f.balance, 100);
        f.rejectCommit = false;
        Assert.assertEquals(f.adjust(-10, "game_payment", "1"), TRANSFER_ID);
        Assert.assertEquals(f.adjust(-10, "game_payment", "1"), TRANSFER_ID);
        Assert.expectThrows(ServiceException.class, () -> f.adjust(-20, "game_payment", "1"));
        Assert.expectThrows(ServiceException.class, () -> f.adjust(10, "game_refund", "1"));
        Assert.assertEquals(f.balance, 90);
        Assert.assertEquals(f.used, 10);
        Assert.assertEquals(f.indexes, 1);
        Assert.assertEquals(f.notifications, 1);
        Assert.assertEquals(f.row.getString("sourceScene"), "game_payment");
        Assert.assertEquals(f.row.getString("sourceRequestId"), "1");
        Assert.assertEquals(f.adjust(10, "game_refund", "2"), TRANSFER_ID);
        Assert.assertEquals(f.balance, 100);
    }
}
