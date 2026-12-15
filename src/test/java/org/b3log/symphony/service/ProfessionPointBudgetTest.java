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

import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.ProfessionRewardGrantRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.AccountPairLocks;
import org.json.JSONArray;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.time.Instant;
import java.util.List;

import static org.b3log.symphony.service.ApiV3SecurityTest.inject;
import static org.b3log.symphony.service.ApiV3SecurityTest.rows;
import static org.b3log.symphony.service.ApiV3SecurityTest.sql;

/** 实际调用发奖和通知投影，用内存库替代 MySQL 行锁、插入方言及积分写入。 */
public class ProfessionPointBudgetTest extends RewardTestSupport {
    private static final long JANUARY = Instant.parse("2026-12-31T16:00:00Z").toEpochMilli();

    private static JSONObject level(final String code, final int amount) {
        final var reward = new JSONObject().put("rewardType", "POINT").put("rewardCode", "level." + code)
                .put("grantPolicy", "FIRST_REACH").put("rewardConfigJson", new JSONObject().put("amount", amount).toString());
        return new JSONObject().put("levelCode", code).put("rewards", new JSONArray().put(reward));
    }

    private static JSONObject effect(final String id, final String profession) {
        return new JSONObject().put("oId", id).put("userId", "owner").put("professionId", profession)
                .put("levelSchemeId", "scheme");
    }

    @Test
    public void partialThenHonorAndReplayAcrossMonth() throws Exception {
        try (var f = new Fixture()) {
            final long now = JANUARY - 1;
            sql(f.db, "INSERT INTO ledger VALUES('weekly','sys','owner',62,?,100,'week')", now);
            sql(f.db, "INSERT INTO ledger VALUES('other','sys','other',56,?,5000,'previous')", now);
            final var first = effect("1", "reader");
            f.grant(first, List.of(level("L1", 4800)), now);
            final var second = effect("2", "writer");
            final var levels = List.of(level("L2", 800), level("L3", 900));
            f.grant(second, levels, now);
            f.grant(first, List.of(level("L1", 4800)), now);
            final var progress = f.budget.progress("owner", now);
            Assert.assertEquals(progress.getString("month"), "2026-12");
            Assert.assertEquals(progress.getLong("earned"), 5000);
            Assert.assertEquals(progress.getLong("limit"), 5000);
            Assert.assertEquals(f.count("grants WHERE status='HONOR' AND externalReferenceId=''"), 1);
            Assert.assertEquals(f.count("ledger WHERE `sum`=200 AND toId='owner'"), 1);
            Assert.assertEquals(f.count("ledger WHERE `sum`=0"), 0);
            Assert.assertEquals(f.count("redc"), 4);
            final String notice = f.notifications.rewards(List.of("2"), second);
            Assert.assertTrue(notice.contains("+200积分") && notice.contains("荣誉") && !notice.contains("800"));
            second.put("sourceEventId", "level-migration-notification").put("afterLevelCode", "L2");
            Assert.assertEquals(f.notifications.rewards(List.of("2"), second), "+200积分");
            f.grant(second, levels, JANUARY);
            Assert.assertEquals(f.budget.progress("owner", JANUARY).getLong("earned"), 0);
            f.grant(effect("3", "writer"), List.of(level("L4", 6500)), JANUARY);
            Assert.assertEquals(f.budget.progress("owner", JANUARY).getLong("earned"), 5000);
            Assert.assertEquals(f.count("redc"), 6);
        }
    }

    @Test
    public void legacyAboveCapAndFailedIndexRollBack() throws Exception {
        try (var f = new Fixture()) {
            sql(f.db, "INSERT INTO ledger VALUES('old','sys','owner',56,?,6000,'old')", JANUARY - 1);
            final var old = effect("1", "reader");
            f.grant(old, List.of(level("L1", 100)), JANUARY - 1);
            Assert.assertEquals(f.budget.progress("owner", JANUARY - 1).getLong("earned"), 6000);
            Assert.assertEquals(f.count("grants WHERE status='HONOR'"), 1);
            f.failIndex = true;
            final var request = effect("2", "reader");
            Assert.expectThrows(RepositoryException.class, () -> f.grant(request, List.of(level("L2", 300)), JANUARY));
            Assert.assertEquals(f.count("redc"), 0);
            Assert.assertEquals(f.count("grants"), 1);
            Assert.assertEquals(f.count("ledger"), 1);
            f.failIndex = false;
            f.grant(request, List.of(level("L2", 300)), JANUARY);
            Assert.assertEquals(f.budget.progress("owner", JANUARY).getLong("earned"), 300);
        }
    }

    private static final class Fixture extends Memory {
        final ProfessionPointBudget budget = new ProfessionPointBudget();
        final ProfessionRewardGrantService service = new ProfessionRewardGrantService();
        final ProfessionAutomationNotificationService notifications = new ProfessionAutomationNotificationService();
        boolean failIndex;
        boolean userLocked;

        Fixture() throws Exception {
            sql(db, "CREATE TABLE ledger(oId TEXT PRIMARY KEY,fromId TEXT,toId TEXT,type INT,time INT,`sum` INT,dataId TEXT)");
            sql(db, "CREATE TABLE grants(oId TEXT PRIMARY KEY,userId TEXT,professionId TEXT,levelCode TEXT,rewardCode TEXT,"
                    + "grantCycle TEXT,sourceEffectId TEXT,status TEXT,rewardType TEXT,externalReferenceId TEXT,"
                    + "UNIQUE(userId,professionId,levelCode,rewardCode,grantCycle))");
            sql(db, "CREATE TABLE redc(userId TEXT,rawId TEXT,PRIMARY KEY(userId,rawId))");
            final var transfers = new PointtransferRepository() {
                @Override public String getName() { return "ledger"; }
                @Override public List<JSONObject> select(final String query, final Object... values) throws RepositoryException {
                    Assert.assertEquals(query.endsWith(" FOR UPDATE"), active);
                    if (active) Assert.assertTrue(userLocked);
                    return rows(db, query, values);
                }
            };
            final var grants = new ProfessionRewardGrantRepository() {
                @Override public String getName() { return "grants"; }
                @Override public boolean hasTransactionBegun() { return active; }
                @Override public List<JSONObject> select(final String query, final Object... values) throws RepositoryException {
                    return rows(db, query, values);
                }
                @Override public boolean addIfAbsent(final JSONObject grant) throws RepositoryException {
                    if (getByIdentity(grant) != null) return false;
                    sql(db, "INSERT INTO grants VALUES(?,?,?,?,?,?,?,?,?,?)", grant.getString("oId"), grant.getString("userId"),
                            grant.getString("professionId"), grant.getString("levelCode"), grant.getString("rewardCode"),
                            grant.getString("grantCycle"), grant.getString("sourceEffectId"), grant.getString("status"),
                            grant.getString("rewardType"), "");
                    return true;
                }
                @Override public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                    sql(db, "UPDATE grants SET status=?,externalReferenceId=? WHERE oId=?",
                            row.getString("status"), row.getString("externalReferenceId"), id);
                }
            };
            inject(notifications, "transfers", transfers);
            inject(notifications, "grants", grants);
            inject(budget, "transfers", transfers);
            inject(service, "grantRepository", grants);
            inject(service, "budget", budget);
            inject(service, "userRepository", new UserRepository() {
                @Override public JSONObject getForUpdate(final String id) {
                    Assert.assertTrue(active && AccountPairLocks.lock("sys", id).isHeldByCurrentThread());
                    userLocked = true;
                    return new JSONObject().put("oId", id);
                }
            });
            inject(service, "pointtransferMgmtService", new PointtransferMgmtService() {
                @Override public String transferInCurrentTransaction(final String from, final String to, final int type,
                        final int amount, final String data, final long time, final String memo,
                        final PointtransferSource source, final boolean async) {
                    Assert.assertTrue(active && userLocked && AccountPairLocks.lock(from, to).isHeldByCurrentThread());
                    Assert.assertFalse(async);
                    try {
                        final String id = "payment" + count("ledger");
                        sql(db, "INSERT INTO ledger VALUES(?,?,?,?,?,?,?)", id, from, to, type, time, amount, data);
                        return id;
                    } catch (RepositoryException e) { throw new IllegalStateException(e); }
                }
            });
            inject(service, "indexes", new PointtransferRedcRepository() {
                @Override public String add(final JSONObject row) throws RepositoryException {
                    final String user = row.getString("userId");
                    if (failIndex && "owner".equals(user)) throw new RepositoryException("模拟收款方索引失败");
                    sql(db, "INSERT INTO redc VALUES(?,?)", user, row.getString("rawId"));
                    return user;
                }
            });
        }

        void grant(final JSONObject effect, final List<JSONObject> levels, final long now) throws Exception {
            AccountPairLocks.execute(List.of(new AccountPairLocks.Pair("sys", "owner")), () -> {
                userLocked = false;
                final var tx = begin();
                try {
                    service.grantCrossed(effect, levels, now);
                    tx.commit();
                } finally {
                    if (tx.isActive()) tx.rollback();
                }
                return null;
            });
        }

        int count(final String table) throws RepositoryException {
            return rows(db, "SELECT COUNT(*) AS n FROM " + table).getFirst().getInt("n");
        }
    }
}
