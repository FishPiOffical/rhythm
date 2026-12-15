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
import org.b3log.latke.repository.Transaction;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.GrowthRewardRepository;
import org.b3log.symphony.repository.LivenessRepository;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.AccountPairLocks;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.b3log.symphony.service.ApiV3SecurityTest.inject;
import static org.b3log.symphony.service.ApiV3SecurityTest.rows;
import static org.b3log.symphony.service.ApiV3SecurityTest.sql;

/** 三天补领与原昨日奖励共用真实的幂等服务和流水读取，入账及索引用内存夹具。 */
public class PointRewardsServiceTest extends RewardTestSupport {
    private static final LocalDate TODAY = LocalDate.of(2028, 3, 2);
    private static final String ACTOR = "new";

    @Test
    public void threeCompletedNaturalDaysOnly() throws Exception {
        try (var f = new Fixture()) {
            final var days = f.service.days(ACTOR);
            Assert.assertEquals(days.length(), 3);
            Assert.assertEquals(days.getJSONObject(0).getString("date"), "20280301");
            Assert.assertEquals(days.getJSONObject(1).getString("date"), "20280229");
            Assert.assertEquals(days.getJSONObject(2).getString("date"), "20280228");
            Assert.assertFalse(days.getJSONObject(0).getBoolean("claimable"));
            Assert.assertTrue(days.getJSONObject(1).getBoolean("claimable"));
            Assert.assertEquals(f.count("ledger"), 0);
            Assert.assertEquals(f.count("receipts"), 0);
            f.expect("20280230", "invalid", "invalid_request");
            f.expect("2028-02-29", "format", "invalid_request");
            for (final String date : List.of("20280227", "20280302", "20280303")) {
                f.expect(date, "expired", "reward_date_changed");
            }
            sql(f.db, "DELETE FROM daily WHERE livenessDate='20280228'");
            f.expect("20280228", "empty", "reward_unavailable");
            Assert.assertEquals(f.count("receipts"), 0);
        }
    }

    @Test
    public void legacyAndNewReceiptsUseTheRightActivityDay() throws Exception {
        try (var f = new Fixture()) {
            // 2 月 29 日的零点属于 2 月 28 日的领取窗口，与相邻日不重叠。
            sql(f.db, "INSERT INTO ledger(oId,fromId,toId,type,dataId,time,`sum`) VALUES('original','sys','new',18,'new',?,5)", start(TODAY.minusDays(2)));
            sql(f.db, "INSERT INTO ledger(oId,fromId,toId,type,dataId,time,`sum`) VALUES('other','sys','other',63,'20280229',?,5)", start(TODAY));
            final var days = f.service.days(ACTOR);
            Assert.assertTrue(days.getJSONObject(2).getBoolean("claimed"));
            Assert.assertEquals(days.getJSONObject(2).getInt("amount"), 5);
            Assert.assertTrue(days.getJSONObject(1).getBoolean("claimable"));
            f.expect("20280228", "legacy", "reward_unavailable");
            final var result = f.service.claim(ACTOR, "20280229", "once");
            Assert.assertTrue(result.getBoolean("claimed"));
            Assert.assertFalse(result.has("transferId"));
            Assert.assertEquals(result.getInt("amount"), days.getJSONObject(1).getInt("amount"));
            Assert.assertTrue(f.service.days(ACTOR).getJSONObject(1).getBoolean("claimed"));
            f.expect("20280229", "different", "reward_unavailable");
            f.expect("20280228", "once", "idempotency_conflict");
            Assert.assertEquals(f.count("ledger WHERE type=63 AND toId='new' AND dataId='20280229'"), 1);
            f.assertCatchupIndexes();
            f.today = TODAY.plusDays(2);
            f.expect("20280229", "late", "reward_date_changed");
            Assert.assertEquals(f.service.claim(ACTOR, "20280229", "once").toString(), result.toString());
            Assert.assertEquals(f.count("receipts"), 1);
            f.assertCatchupIndexes();
        }
    }

    @Test
    public void yesterdayUsesExistingClaimRuleThenBecomesIneligibleForCatchup() throws Exception {
        try (var f = new Fixture()) {
            // 昨日原语读取服务器时钟，用真实自然日构造夹具，跨日补领使用可控时钟。
            f.today = LocalDate.now(LivenessExchangeService.ZONE);
            final String yesterday = f.today.minusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE);
            sql(f.db, "INSERT INTO daily VALUES('yesterday','new',?,1)", yesterday);
            final var receipt = f.service.claim(ACTOR, yesterday, "ordinary");
            Assert.assertEquals(receipt.getString("date"), yesterday);
            Assert.assertEquals(f.count("ledger WHERE type=18 AND dataId='new'"), 1);
            Assert.assertTrue(f.original.status(ACTOR).getBoolean("claimed"));
            f.today = f.today.plusDays(1);
            f.expect(yesterday, "catchup", "reward_unavailable");
            Assert.assertEquals(f.count("ledger"), 1);
            Assert.assertEquals(f.count("redc"), 0);
            Assert.assertEquals(f.asyncIndexes, 1);
        }
    }

    @Test
    public void rollbackAndRetryDoNotDuplicatePayment() throws Exception {
        try (var f = new Fixture()) {
            f.failPayment = true;
            try {
                f.service.claim(ACTOR, "20280228", "retry");
                Assert.fail("应拒绝未完成的入账");
            } catch (RepositoryException expected) {
                Assert.assertEquals(f.count("ledger"), 0);
                Assert.assertEquals(f.count("receipts"), 0);
            }
            f.failPayment = false;
            f.failSecondIndex = true;
            try {
                f.service.claim(ACTOR, "20280228", "retry");
                Assert.fail("缺少收款方索引应回滚整笔补领");
            } catch (RepositoryException expected) {
                Assert.assertEquals(f.count("redc"), 0);
                Assert.assertEquals(f.count("ledger"), 0);
                Assert.assertEquals(f.count("receipts"), 0);
            }
            f.failSecondIndex = false;
            f.loseCommitAck = true;
            try {
                f.service.claim(ACTOR, "20280228", "retry");
                Assert.fail("模拟提交回执丢失");
            } catch (IllegalStateException expected) {
                Assert.assertEquals(f.count("ledger"), 1);
                f.assertCatchupIndexes();
            }
            Assert.assertTrue(f.service.claim(ACTOR, "20280228", "retry").getBoolean("claimed"));
            Assert.assertEquals(f.count("ledger"), 1);
            Assert.assertEquals(f.count("receipts"), 1);
            f.assertCatchupIndexes();
        }
    }

    @Test
    public void exchangeBoundsFloorAndTinyPositiveReward() {
        final int[][] rates = {{-10,100}, {0,100}, {999,100}, {1000,90}, {4999,90}, {5000,75},
                {9999,75}, {10000,50}, {49999,50}, {50000,30}, {99999,30}, {100000,15}, {Integer.MAX_VALUE,15}};
        for (final int[] rate : rates) Assert.assertEquals(LivenessExchangeService.percent(rate[0]), rate[1]);
        Assert.assertEquals(new LivenessExchangeService.Quote(888, 15).amount(), 133);
        Assert.assertEquals(new LivenessExchangeService.Quote(1, 15).amount(), 1);
        Assert.assertEquals(new LivenessExchangeService.Quote(0, 15).amount(), 0);
    }

    @Test
    public void launchOldPendingAndNoLedgerOpeningBalance() throws Exception {
        try (var f = new Fixture()) {
            f.launch = start(TODAY.minusDays(2)) - 1;
            final var days = f.service.days(ACTOR);
            Assert.assertEquals(days.getJSONObject(2).getInt("percent"), 100);
            final var current = days.getJSONObject(1);
            Assert.assertEquals(current.getInt("percent"), 75);
            Assert.assertEquals(current.getInt("amount"), current.getInt("score") * 75 / 100);
            // 今日首次扣款，恢复以前的 5000，不能通过领取当天减少余额提高兑换比例。
            sql(f.db, "UPDATE owners SET userPoint=0");
            sql(f.db, "INSERT INTO ledger VALUES('a','new','sys',2,'',?,5000,0,0)", start(TODAY));
            Assert.assertEquals(f.service.claim(ACTOR, "20280229", "discount").getInt("amount"), current.getInt("amount"));
            f.launch = 0;
            Assert.assertEquals(f.service.claim(ACTOR, "20280229", "discount").getInt("amount"), current.getInt("amount"));
            Assert.expectThrows(RepositoryException.class, () -> f.service.claim(ACTOR, "20280228", "missing"));
        }
    }

    @Test
    public void closestBalanceByTimeAndIdUsesThirtyDaysOnly() throws Exception {
        try (var f = new Fixture()) {
            final LocalDate day = TODAY.minusDays(2);
            f.launch = start(day.minusDays(1));
            final long half = start(day.minusDays(14));
            // 前十五天沿用 20000，后十五天取同一时刻按 oId 较后的扣款结果 0。
            sql(f.db, "INSERT INTO ledger VALUES('a','sys','new',1,'',?,20000,0,20000)", start(day.minusDays(40)));
            sql(f.db, "INSERT INTO ledger VALUES('b','sys','new',1,'',?,1000000,0,1020000)", half);
            sql(f.db, "INSERT INTO ledger VALUES('c','new','sys',2,'',?,1020000,0,0)", half);
            sql(f.db, "INSERT INTO ledger VALUES('d','sys','new',1,'',?,3000000,0,3000000)", start(day.plusDays(1)));
            sql(f.db, "INSERT INTO ledger VALUES('e','sys','other',1,'',?,800000,0,800000)", start(day));
            Assert.assertEquals(f.exchange.window(ACTOR, day).quote(day, false).percent(), 50);
            sql(f.db, "UPDATE ledger SET time=time+86400000 WHERE oId IN ('b','c')");
            sql(f.db, "UPDATE ledger SET toBalance=19000 WHERE oId='a'");
            Assert.assertEquals(f.exchange.window(ACTOR, day).quote(day, false).percent(), 50);
            sql(f.db, "UPDATE ledger SET time=time-86400000 WHERE oId IN ('b','c')");
            Assert.assertEquals(f.exchange.window(ACTOR, day).quote(day, false).percent(), 75);
        }
    }

    @Test
    public void youngAccountUsesExistingDaysAndClaimedYesterdayUsesOriginalPayment() throws Exception {
        try (var f = new Fixture()) {
            f.today = LocalDate.now(LivenessExchangeService.ZONE);
            final LocalDate day = f.today.minusDays(1);
            final String compact = day.format(DateTimeFormatter.BASIC_ISO_DATE);
            final String actor = String.valueOf(start(day.minusDays(1)));
            f.launch = start(day.minusDays(2));
            sql(f.db, "INSERT INTO owners VALUES(?,10000)", actor);
            sql(f.db, "INSERT INTO daily VALUES('young',?,?,1)", actor, compact);
            sql(f.db, "INSERT INTO daily VALUES('yesterday','new',?,1)", compact);
            sql(f.db, "INSERT INTO ledger VALUES('a','sys',?,1,'',?,10000,0,10000)", actor, start(day.plusDays(1))-1);
            Assert.assertEquals(f.exchange.window(actor, day).quote(day, false).percent(), 75);
            final var quote = f.service.days(ACTOR).getJSONObject(0);
            Assert.assertEquals(quote.getInt("percent"), 75);
            Assert.assertEquals(f.original.status(ACTOR).getInt("amount"), quote.getInt("amount"));
            Assert.assertEquals(f.service.claim(ACTOR, compact, "yesterday").getInt("amount"), quote.getInt("amount"));
            sql(f.db, "DELETE FROM daily WHERE oId='yesterday'");
            Assert.assertEquals(f.original.status(ACTOR).getInt("amount"), quote.getInt("amount"));
            Assert.assertFalse(f.service.days(ACTOR).getJSONObject(0).has("score"));
        }
    }

    @Test
    public void dailyCheckinIncludesBothBounds() {
        final var service = new CheckinMgmtService();
        final int min = Pointtransfer.TRANSFER_SUM_C_ACTIVITY_CHECKIN_MIN;
        final int max = Pointtransfer.TRANSFER_SUM_C_ACTIVITY_CHECKIN_MAX;
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        for (int i = 0; i < 10000; i++) {
            final int amount = service.dailyAmount();
            low = Math.min(low, amount);
            high = Math.max(high, amount);
        }
        Assert.assertEquals(low, min);
        Assert.assertEquals(high, max);
    }

    private static long start(final LocalDate date) {
        return date.atStartOfDay(LivenessExchangeService.ZONE).toInstant().toEpochMilli();
    }

    private static final class Fixture extends Memory {
        LocalDate today = TODAY;
        boolean failPayment;
        boolean failSecondIndex;
        int asyncIndexes;
        final LivenessExchangeService exchange = new LivenessExchangeService();
        long launch = start(TODAY.plusDays(1));
        final LivenessRewardMgmtService original = new LivenessRewardMgmtService();
        final PointRewardsService service = new PointRewardsService() {
            @Override protected long now() { return start(today); }
        };

        Fixture() throws Exception {
            sql(db, "CREATE TABLE ledger(oId TEXT PRIMARY KEY,fromId TEXT,toId TEXT,type INT,dataId TEXT,time INT,`sum` INT,"
                    + "fromBalance INT DEFAULT 0,toBalance INT DEFAULT 0)");
            sql(db, "CREATE TABLE owners(oId TEXT PRIMARY KEY,userPoint INT)");
            sql(db, "INSERT INTO owners VALUES('new',5000)");
            sql(db, "CREATE TABLE redc(userId TEXT,rawId TEXT,PRIMARY KEY(userId,rawId))");
            sql(db, "CREATE TABLE daily(oId TEXT PRIMARY KEY,livenessUserId TEXT,livenessDate TEXT,livenessComment INT)");
            sql(db, "CREATE TABLE receipts(oId TEXT PRIMARY KEY,requestHash TEXT,responseJson TEXT)");
            sql(db, "INSERT INTO daily VALUES('one','new','20280229',1),('two','new','20280228',2)");
            final var users = new UserRepository() {
                @Override public String getName() { return "owners"; }
                @Override public JSONObject getForUpdate(final String id) {
                    Assert.assertTrue(active && ArticlePublicationCaches.active());
                    Assert.assertTrue(AccountPairLocks.lock("sys", id).isHeldByCurrentThread());
                    return new JSONObject().put("userStatus", 0);
                }
            };
            final var transfers = new PointtransferRepository() {
                @Override public String getName() { return "ledger"; }
                @Override public boolean hasTransactionBegun() { return active; }
                @Override public List<JSONObject> select(final String query, final Object... values) throws RepositoryException {
                    if (query.contains("AND type=?")) Assert.assertEquals(query.endsWith(" FOR UPDATE"), active);
                    return rows(db, query, values);
                }
            };
            final var daily = new LivenessRepository() {
                @Override public String getName() { return "daily"; }
                @Override public List<JSONObject> select(final String query, final Object... values) throws RepositoryException {
                    Assert.assertEquals(query.endsWith(" FOR UPDATE"), active);
                    return rows(db, query, values);
                }
            };
            final var points = new PointtransferMgmtService() {
                @Override public String transferInCurrentTransaction(final String from, final String to, final int type,
                        final int amount, final String data, final long time, final String memo,
                        final PointtransferSource source, final boolean async) {
                    Assert.assertTrue(active && AccountPairLocks.lock(from, to).isHeldByCurrentThread());
                    Assert.assertFalse(async);
                    try {
                        final String id = "payment" + count("ledger");
                        sql(db, "INSERT INTO ledger(oId,fromId,toId,type,dataId,time,`sum`) VALUES(?,?,?,?,?,?,?)", id, from, to, type, data, time, amount);
                        return failPayment ? null : id;
                    } catch (RepositoryException e) { throw new IllegalStateException(e); }
                }
                @Override public void indexTransferAsync(final String from, final String to, final String id) {
                    Assert.assertFalse(active);
                    asyncIndexes++;
                }
            };
            inject(service, "indexes", new PointtransferRedcRepository() {
                @Override public String add(final JSONObject row) throws RepositoryException {
                    Assert.assertTrue(active && ArticlePublicationCaches.active());
                    final String user = row.getString("userId");
                    if (failSecondIndex && ACTOR.equals(user)) throw new RepositoryException("模拟收款方索引失败");
                    sql(db, "INSERT INTO redc VALUES(?,?)", user, row.getString("rawId"));
                    return user;
                }
            });
            final var journal = new ApiV3IdempotencyMgmtService();
            inject(journal, "requestRepository", new ApiV3RequestRepository() {
                @Override public Transaction beginTransaction() { return begin(); }
                @Override public boolean hasTransactionBegun() { return active; }
                @Override public JSONObject getForUpdate(final String id) throws RepositoryException {
                    final var result = rows(db, "SELECT * FROM receipts WHERE oId=?", id);
                    return result.isEmpty() ? null : result.getFirst();
                }
                @Override public String add(final JSONObject row) throws RepositoryException {
                    sql(db, "INSERT INTO receipts VALUES(?,?,?)", row.getString("oId"),
                            row.getString("requestHash"), row.getString("responseJson"));
                    return row.getString("oId");
                }
                @Override public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                    sql(db, "UPDATE receipts SET responseJson=? WHERE oId=?", row.getString("responseJson"), id);
                }
            });
            inject(original, "userRepository", users);
            inject(original, "pointtransferRepository", transfers);
            inject(exchange, "growth", new GrowthRewardRepository() {
                @Override public JSONObject read(final String id, final boolean lock) {
                    Assert.assertEquals(id, "reward_limits_launch");
                    return launch == 0 ? null : new JSONObject().put("startedAt", launch);
                }
            });
            inject(exchange, "activity", daily);
            inject(exchange, "transfers", transfers);
            inject(exchange, "users", users);
            inject(original, "exchange", exchange);
            inject(original, "points", points);
            inject(service, "rewards", original);
            inject(service, "users", users);
            inject(service, "transfers", transfers);
            inject(service, "exchange", exchange);
            inject(service, "receipts", journal);
            inject(service, "points", points);
        }

        void expect(final String date, final String key, final String code) throws Exception {
            try {
                service.claim(ACTOR, date, key);
                Assert.fail("应拒绝 " + code);
            } catch (ApiV3Exception expected) {
                Assert.assertEquals(expected.code, code);
            }
        }

        int count(final String table) throws RepositoryException {
            return rows(db, "SELECT COUNT(*) AS n FROM " + table).getFirst().getInt("n");
        }

        void assertCatchupIndexes() throws RepositoryException {
            Assert.assertFalse(active || ArticlePublicationCaches.active());
            Assert.assertEquals(asyncIndexes, 0);
            Assert.assertEquals(count("redc"), 2);
            Assert.assertEquals(count("redc JOIN ledger ON rawId=oId WHERE type=63 AND toId='new' AND userId IN ('sys','new')"), 2);
        }
    }
}
