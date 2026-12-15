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

import org.b3log.latke.Latkes;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.ServiceException;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.repository.ExternalPointRequestRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Properties;

/** Exercise real transfer and order services against isolated, rollback-capable stores. */
public class PointEconomyTransferTest {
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
        int used;
        int indexes;
        int notifications;
        boolean rejectCommit;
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
                @Override public String add(final JSONObject record) { row = record; return "transfer-id"; }
            });
            inject(points, PointtransferMgmtService.class, "userRepository", new UserRepository() {
                @Override public JSONObject getForUpdate(final String actor) {
                    Assert.assertTrue(active);
                    return new JSONObject().put("userPoint", balance).put("userUsedPoint", used);
                }
                @Override public void update(final String id, final JSONObject user, final String... fields) {
                    Assert.assertTrue(active && ArticlePublicationCaches.active());
                    balance = user.getInt("userPoint");
                    used = user.getInt("userUsedPoint");
                }
            });
            final Class<?> owner = external.getClass();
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
                    return new JSONObject();
                }
            });
        }

        String adjust(final int amount, final String scene, final String orderId) throws ServiceException {
            return external.adjust(null, "123", "actor", amount, "test",
                    new PointtransferSource("app", "game", scene, orderId));
        }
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
        Assert.assertEquals(f.points.transferPenalty("123", 101, "reason", 1), "transfer-id");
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
        Assert.assertEquals(f.adjust(-10, "game_payment", "1"), "transfer-id");
        Assert.assertEquals(f.adjust(-10, "game_payment", "1"), "transfer-id");
        Assert.expectThrows(ServiceException.class, () -> f.adjust(-20, "game_payment", "1"));
        Assert.expectThrows(ServiceException.class, () -> f.adjust(10, "game_refund", "1"));
        Assert.assertEquals(f.balance, 90);
        Assert.assertEquals(f.used, 10);
        Assert.assertEquals(f.indexes, 1);
        Assert.assertEquals(f.notifications, 1);
        Assert.assertEquals(f.row.getString("sourceScene"), "game_payment");
        Assert.assertEquals(f.row.getString("sourceRequestId"), "1");
        Assert.assertEquals(f.adjust(10, "game_refund", "2"), "transfer-id");
        Assert.assertEquals(f.balance, 100);
    }
}
