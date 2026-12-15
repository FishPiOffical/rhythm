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
import org.b3log.symphony.model.GrowthReward;
import org.b3log.symphony.model.GrowthReward.Step;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.repository.GrowthRewardRepository;
import org.b3log.symphony.repository.LivenessRepository;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.AccountPairLocks;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.json.JSONObject;
import org.sqlite.Function;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Callable;

import static org.b3log.symphony.service.ApiV3SecurityTest.inject;
import static org.b3log.symphony.service.ApiV3SecurityTest.rows;
import static org.b3log.symphony.service.ApiV3SecurityTest.sql;

/** 内存数据库执行实际达标写入、任务复核和事务回滚。只替换 MySQL 方言与外围账本服务。 */
public class GrowthRewardServiceTest extends RewardTestSupport {
    @Test
    public void milestonesRequireEligibleContent() {
        final var profile = new JSONObject().put("userNickname", "昵称").put("userIntro", " ");
        Assert.assertFalse(GrowthReward.profileComplete(profile));
        Assert.assertTrue(GrowthReward.profileComplete(profile.put("userIntro", "介绍")));
        final var article = new JSONObject().put("articleStatus", 0).put("articleAnonymous", 0)
                .put("articleShowInList", 1).put("articleType", 0).put("isGoodArticle", "yes");
        final var comment = new JSONObject().put("commentStatus", 0).put("commentAnonymous", 0)
                .put("commentVisible", 0).put("commentContent", "这段说明对我很有帮助");
        Assert.assertTrue(GrowthReward.goodArticle(article));
        Assert.assertTrue(GrowthReward.validComment(comment, article));
        Assert.assertFalse(GrowthReward.validComment(comment.put("commentVisible", 1), article));
        Assert.assertFalse(GrowthReward.validComment(comment.put("commentVisible", 0).put("commentContent", "顶"), article));
        Assert.assertFalse(GrowthReward.goodArticle(article.put("articleTags", "新人报道")));
        Assert.assertFalse(GrowthReward.goodArticle(article.put("articleTags", "讨论").put("articleAnonymous", 1)));
        Assert.assertFalse(GrowthReward.validComment(comment.put("commentContent", "有意义的评论"), article));
        Assert.assertFalse(GrowthReward.goodArticle(article.put("articleAnonymous", 0).put("articleStatus", 1)));
    }

    @Test
    public void firstCompletionInvitationsAndLostAcknowledgement() throws Exception {
        try (final var f = new Fixture()) {
            final long activation = System.currentTimeMillis() - 8 * 86400000L;
            f.tasks.complete("old", Step.PROFILE);
            Assert.assertFalse(f.service.progress("old").getJSONObject("newcomer").getBoolean("eligible"));
            f.tasks.register("new", "inviter", "inviter", activation);
            f.tasks.complete("new", Step.PROFILE);
            f.tasks.complete("new", Step.PROFILE);
            f.tasks.complete("new", Step.COMMENT);
            f.tasks.complete("new", Step.ARTICLE);
            f.day(activation, -1);
            f.day(activation, 0);
            f.day(activation, 0);
            f.day(activation, 1);
            final var progress = f.service.progress("new").getJSONObject("newcomer");
            Assert.assertEquals(progress.getInt("activeDays"), 2);
            Assert.assertEquals(progress.getInt("earned"), 100);
            Assert.assertEquals(f.count("ledger"), 0);
            f.service.tick();
            Assert.assertEquals(f.count("ledger"), 3);
            Assert.assertEquals(f.service.progress("new").getJSONObject("newcomer").getInt("earned"), 300);
            f.day(activation, 2);
            f.wake();
            final var stale = f.tasks.read("N:new", false);
            f.failNotice = true;
            f.service.tick();
            Assert.assertEquals(f.count("ledger"), 3);
            Assert.assertEquals(f.count("indexes"), 6);
            Assert.assertEquals(f.count("notice"), 3);
            f.failNotice = false;
            f.wake();
            f.loseCommitAck = true;
            f.service.tick();
            f.service.settle(stale);
            Assert.assertEquals(f.count("ledger"), 6);
            Assert.assertEquals(f.count("ledger WHERE kind=6 AND recipient='inviter' AND data='new'"), 1);
            Assert.assertEquals(f.count("ledger WHERE kind=25 AND recipient='inviter' AND data='new'"), 1);
            for (int day = 3; day <= 6; day++) f.day(activation, day);
            f.wake();
            f.service.tick();
            f.service.settle(stale);
            Assert.assertEquals(f.count("ledger"), 7);
            Assert.assertEquals(f.count("indexes"), 14);
            Assert.assertEquals(f.count("notice"), 7);
            final JSONObject done = f.service.progress("new").getJSONObject("newcomer");
            Assert.assertEquals(done.getInt("earned"), 500);
            Assert.assertEquals(done.getInt("activeDays"), 7);
            Assert.assertEquals(f.count("growth_reward WHERE nextCheckAt>0"), 0);
        }
    }

    @Test
    public void weeklyDaysUseActualDeltaAndShanghaiWeek() throws Exception {
        try (final var f = new Fixture()) {
            final long monday = Instant.parse("2026-12-13T16:00:00Z").toEpochMilli();
            final long now = monday + 10 * 86400000L;
            final String key = GrowthReward.weekKey("one", LocalDate.of(2026, 12, 14));
            sql(f.db, "INSERT INTO growth_reward(oId,startedAt) VALUES('launch',?)", monday);
            final JSONObject effect = new JSONObject().put("status", "APPLIED").put("userId", "one")
                    .put("actualExperienceDelta", 1).put("occurredAt", monday - 1);
            f.tasks.contribution(effect, now);
            f.tasks.contribution(effect.put("occurredAt", monday).put("actualExperienceDelta", 0), now);
            f.tasks.contribution(effect.put("actualExperienceDelta", -1), now);
            f.tasks.contribution(effect.put("actualExperienceDelta", 5).put("reversesEffectId", "x"), now);
            f.tasks.contribution(effect.put("reversesEffectId", "").put("status", "PENDING"), now);
            Assert.assertNull(f.tasks.read(key, false));
            effect.put("status", "APPLIED");
            f.tasks.contribution(effect.put("professionId", "p1"), now);
            f.tasks.contribution(effect.put("professionId", "p2"), now);
            f.tasks.contribution(effect.put("occurredAt", monday + 86400000L), now);
            Assert.assertEquals(f.tasks.read(key, false).getLong("nextCheckAt"), 0L);
            f.tasks.contribution(effect.put("occurredAt", monday + 7 * 86400000L - 1), now);
            final JSONObject stale = f.tasks.read(key, false);
            Assert.assertEquals(Integer.bitCount(stale.getInt("readyMask")), 3);
            Assert.assertEquals(stale.getLong("nextCheckAt"), now);
            f.wake();
            f.service.tick();
            f.tasks.contribution(effect, now);
            f.service.settle(stale);
            f.tasks.contribution(effect.put("occurredAt", monday + 7 * 86400000L), now);
            Assert.assertEquals(f.count("ledger WHERE kind=62 AND amount=100 AND data='2026-12-14'"), 1);
            Assert.assertEquals(f.tasks.read("W:2026-12-21:one", false).getInt("readyMask"), 1);
            Assert.assertEquals(f.count("growth_reward WHERE nextCheckAt>0"), 0);
        }
    }

    private static final class Fixture extends Memory {
        final GrowthRewardService service = new GrowthRewardService();
        boolean failNotice;
        final GrowthRewardRepository tasks = new GrowthRewardRepository() {
            @Override public String getName() { return "growth_reward"; }
            @Override public boolean hasTransactionBegun() { return active; }
            @Override public List<JSONObject> select(final String query, final Object... values) throws RepositoryException {
                if (query.contains("FOR UPDATE")) Assert.assertTrue(active);
                return rows(db, query, values);
            }
            @Override protected int updateTask(final String query, final Object... values) throws RepositoryException {
                final String sqlite = query.replace("ON DUPLICATE KEY UPDATE", "ON CONFLICT(oId) DO UPDATE SET")
                        .replace("=IF(", "=IIF(");
                sql(db, sqlite, values);
                return rows(db, "SELECT changes() AS n").getFirst().getInt("n");
            }
            @Override public Transaction beginTransaction() { return begin(); }
        };

        Fixture() throws Exception {
            Function.create(db, "BIT_COUNT", new Function() {
                @Override protected void xFunc() throws SQLException { result(Integer.bitCount(value_int(0))); }
            });
            sql(db, "CREATE TABLE growth_reward(oId TEXT PRIMARY KEY,userId TEXT,startedAt INT,referralId TEXT,"
                    + "generatorId TEXT,weekStart TEXT,readyMask INT,grantedMask INT,nextCheckAt INT DEFAULT 0)");
            sql(db, "CREATE TABLE liveness(oId INTEGER PRIMARY KEY,livenessUserId TEXT,livenessDate TEXT,livenessComment INT)");
            sql(db, "CREATE TABLE ledger(recipient TEXT,kind INT,amount INT,data TEXT)");
            sql(db, "CREATE TABLE indexes(rawId TEXT,userId TEXT)");
            sql(db, "CREATE TABLE notice(recipient TEXT,rawId TEXT)");
            inject(service, "rewards", tasks);
            inject(service, "liveness", new LivenessRepository() {
                @Override public String getName() { return "liveness"; }
                @Override public List<JSONObject> select(final String query, final Object... values) throws RepositoryException {
                    return rows(db, query, values);
                }
            });
            inject(service, "users", new UserRepository() {
                @Override public JSONObject getForUpdate(final String id) {
                    Assert.assertTrue(active);
                    Assert.assertTrue(AccountPairLocks.lock("sys", id).isHeldByCurrentThread());
                    return new JSONObject().put("userStatus", 0);
                }
            });
            inject(service, "points", new PointtransferMgmtService() {
                @Override public <T> T executeWithTransferLocks(final String from, final List<String> recipients,
                                                                final Callable<T> operation) throws Exception {
                    Assert.assertFalse(active);
                    return AccountPairLocks.execute(recipients.stream().map(id -> new AccountPairLocks.Pair(from, id)).toList(), operation);
                }
                @Override public String transferInCurrentTransaction(final String from, final String to, final int type,
                        final int sum, final String data, final long time, final String memo, final PointtransferSource source,
                        final boolean async) {
                    Assert.assertTrue(active && ArticlePublicationCaches.active());
                    Assert.assertFalse(async);
                    Assert.assertTrue(AccountPairLocks.lock(from, to).isHeldByCurrentThread());
                    try {
                        sql(db, "INSERT INTO ledger VALUES(?,?,?,?)", to, type, sum, data);
                        return "pay" + count("ledger");
                    } catch (RepositoryException e) { throw new IllegalStateException(e); }
                }
            });
            inject(service, "indexes", new PointtransferRedcRepository() {
                @Override public String add(final JSONObject row) throws RepositoryException {
                    sql(db, "INSERT INTO indexes VALUES(?,?)", row.getString("rawId"), row.getString("userId"));
                    return "ok";
                }
            });
            inject(service, "notifications", new NotificationMgmtService() {
                @Override public void addPointTransferNotificationInCurrentTransaction(final String to, final String id)
                        throws RepositoryException {
                    Assert.assertTrue(active);
                    sql(db, "INSERT INTO notice VALUES(?,?)", to, id);
                    if (failNotice) throw new RepositoryException("模拟通知写入失败");
                }
                @Override public void publishRefreshNotification(final String actor) {
                    Assert.assertFalse(active || ArticlePublicationCaches.active());
                }
            });
        }

        void wake() throws RepositoryException {
            sql(db, "UPDATE growth_reward SET nextCheckAt=1 WHERE nextCheckAt>0");
        }

        void day(final long start, final int offset) throws RepositoryException {
            final LocalDate day = GrowthReward.date(start).plusDays(offset);
            sql(db, "INSERT INTO liveness VALUES(NULL,'new',?,1)", day.format(DateTimeFormatter.BASIC_ISO_DATE));
        }

        int count(final String query) throws RepositoryException {
            return rows(db, "SELECT COUNT(*) AS n FROM " + query).getFirst().getInt("n");
        }

    }
}
