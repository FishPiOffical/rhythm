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
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.symphony.model.Liveness;
import org.b3log.symphony.model.Liveness.GameKind;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.LivenessRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 复用真实事务和日计分逻辑。SQLite 只替代隔离存储，不用于证明 MySQL 锁行为。 */
public class DailyLivenessTest {
    @BeforeClass
    public void initializeLatke() {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
    }

    private static final class Fixture extends F {
        final LivenessMgmtService liveness = new LivenessMgmtService();
        final LivenessQueryService query = new LivenessQueryService();
        final GameLivenessService games = new GameLivenessService();
        final ApiV3ActivityMgmtService activity = new ApiV3ActivityMgmtService();
        final String today = Liveness.date(System.currentTimeMillis());
        boolean visible = true;

        private String insert(final String table, final JSONObject row) throws RepositoryException {
            final var columns = row.keySet().toArray(String[]::new);
            sql(writer, "INSERT INTO " + table + " (" + String.join(",", columns) + ") VALUES ("
                    + String.join(",", Collections.nCopies(columns.length, "?")) + ")",
                    Arrays.stream(columns).map(row::get).toArray());
            return row.getString("oId");
        }

        final LivenessRepository days = new LivenessRepository() {
            public String getName() { return "days"; }
            public Transaction beginTransaction() { return begin(); }
            public boolean hasTransactionBegun() { return active(); }
            public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q, a); }
            public String add(JSONObject row) throws RepositoryException {
                return insert("days", row.put("oId", UUID.randomUUID().toString()));
            }
            public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                sql(writer, "DELETE FROM days WHERE oId=?", id);
                insert("days", row);
            }
        };

        Fixture() throws Exception {
            sql(db, "CREATE TABLE days(oId TEXT PRIMARY KEY,livenessUserId TEXT,livenessDate TEXT,"
                    + "livenessActivity INT,livenessArticle INT,livenessComment INT,livenessPV INT,"
                    + "livenessReward INT,livenessThank INT,livenessVote INT,livenessAcceptAnswer INT,"
                    + "livenessGameMask INT,livenessViewHashes TEXT,livenessGiftSent INT,livenessPoint INT)");
            sql(db, "CREATE TABLE receipt(oId TEXT PRIMARY KEY,userId TEXT,operation TEXT,requestHash TEXT,responseJson TEXT,createdAt INT)");
            sql(db, "CREATE TABLE gifts(actor TEXT)");
            inject(days, "users", new UserRepository() {
                public String getName() { return "u"; }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q, a); }
            });
            inject(liveness, "livenessRepository", days);
            inject(query, "livenessRepository", days);
            inject(games, "days", days);
            inject(liveness, "bags", new BagMgmtService() {
                public int adjustInCurrentTransaction(String actor, String item, int count, int limit) throws RepositoryException {
                    Assert.assertEquals(item, "checkin1day");
                    Assert.assertEquals(count, 1);
                    sql(writer, "INSERT INTO gifts VALUES (?)", actor);
                    return 0;
                }
            });
            final var commands = new ApiV3IdempotencyMgmtService();
            inject(commands, "requestRepository", new ApiV3RequestRepository() {
                public Transaction beginTransaction() { return begin(); }
                public boolean hasTransactionBegun() { return active(); }
                public JSONObject getForUpdate(String key) throws RepositoryException {
                    final var found = selectSQL("SELECT * FROM receipt WHERE oId=? FOR UPDATE", key);
                    return found.isEmpty() ? null : found.getFirst();
                }
                public String add(JSONObject row) throws RepositoryException { return insert("receipt", row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE receipt SET responseJson=? WHERE oId=?", row.getString("responseJson"), id);
                }
            });
            inject(activity, "idempotency", commands);
            inject(activity, "liveness", liveness);
            inject(activity, "visibility", new ApiV3ContentQueryService() {
                public JSONObject viewableArticle(String id, JSONObject viewer) {
                    return visible ? new JSONObject().put("oId", id) : null;
                }
            });
        }

        void play(final String actor, final GameKind kind, final long time) throws Exception {
            final var tx = ApiV3Transactions.strict(begin());
            try {
                games.record(actor, kind, time);
                tx.commit();
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        }
    }

    @Test
    public void weightsAndThreshold() {
        final var row = new JSONObject().put(Liveness.LIVENESS_ARTICLE, 2).put(Liveness.LIVENESS_COMMENT, 9)
                .put(Liveness.LIVENESS_PV, 10).put(Liveness.LIVENESS_VOTE, 5).put(Liveness.LIVENESS_ACCEPT_ANSWER, 2);
        Assert.assertEquals(Liveness.calcPoint(row), 780);
        Assert.assertEquals(Liveness.percent(88), 9.91);
        Assert.assertEquals(Liveness.percent(89), 10.02);
        Assert.assertEquals(Liveness.calcPoint(row.put(Liveness.LIVENESS_ACTIVITY, 36)), 888);
        Assert.assertEquals(Liveness.calcPoint(row.put(Liveness.LIVENESS_THANK, 5)), 888);
        Assert.assertEquals(Liveness.calcPoint(new JSONObject().put(Liveness.LIVENESS_REWARD, 1)
                .put(Liveness.LIVENESS_THANK, 2)), 35);
    }

    @Test
    public void gameAndCommunityShareOneRowWithIndependentLimits() throws Exception {
        try (var f = new Fixture()) {
            final long time = System.currentTimeMillis();
            f.play("1", GameKind.CULTIVATION, time);
            f.play("1", GameKind.CULTIVATION, time);
            f.play("1", GameKind.COMMISSION, time);
            f.play("1", GameKind.PARKING, time);
            Assert.assertEquals(f.query.progress("1").getInt("points"), 55);
            for (GameKind kind : GameKind.values()) f.play("1", kind, time);
            f.liveness.incLiveness("1", Liveness.LIVENESS_COMMENT);
            final var progress = f.query.progress("1");
            Assert.assertEquals(progress.getInt("points"), 95);
            Assert.assertEquals(progress.getInt("gamePoints"), 60);
            Assert.assertEquals(progress.getDouble("liveness"), 10.70);
            Assert.assertEquals(f.query.progress("2").getInt("points"), 0);
            Assert.assertEquals(f.days.getByUserAndDate("1", f.today).getInt("livenessActivity"), 0);
            Assert.assertEquals(rows(f.db, "SELECT * FROM days").size(), 1);
            final long next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
            f.play("1", GameKind.PET, next);
            Assert.assertEquals(Liveness.calcPoint(f.days.getByUserAndDate("1", Liveness.date(next))), 15);
            Assert.assertEquals(f.locks.getFirst(), "user");
        }
    }

    @Test
    public void readsRespectVisibilityAndOneSharedQuota() throws Exception {
        try (var f = new Fixture()) {
            final var viewer = new JSONObject().put("oId", "1");
            f.visible = false;
            try {
                f.activity.articleView(viewer, "1", "hidden");
                Assert.fail("不可见文章不能计分");
            } catch (final ApiV3Exception expected) { Assert.assertEquals(expected.status, 404); }
            Assert.assertNull(f.days.getByUserAndDate("1", f.today));
            f.visible = true;
            f.liveness.articleViewed("1", "1");
            f.activity.articleView(viewer, "1", "first");
            f.activity.articleView(viewer, "1", "first");
            f.activity.articleView(viewer, "1", "second");
            Assert.assertEquals(f.query.progress("1").getInt("points"), 5);
            for (int i = 2; i <= 7; i++) f.activity.articleView(viewer, "" + i, "other-" + i);
            Assert.assertEquals(f.query.progress("1").getInt("points"), 25);
            final var day = f.days.getByUserAndDate("1", f.today);
            Assert.assertEquals(day.getString(Liveness.VIEW_HASHES).split(",").length, 5);
            Assert.assertEquals(day.getInt(Liveness.LIVENESS_PV), 5);
            f.liveness.articleViewed("2", "1");
            Assert.assertEquals(f.query.progress("2").getInt("points"), 5);
        }
    }

    @Test
    public void giftAndScoreCannotSurviveRollbackOrBeGrantedTwice() throws Exception {
        try (var f = new Fixture()) {
            final var tx = f.begin();
            f.games.record("1", GameKind.PARTNER, System.currentTimeMillis());
            tx.rollback();
            Assert.assertEquals(f.query.progress("1").getInt("points"), 0);
            f.liveness.incLiveness("1", Liveness.LIVENESS_ARTICLE);
            sql(f.db, "UPDATE days SET livenessActivity=296");
            f.fault = "commit";
            try {
                f.liveness.awardCard("1", f.today);
                Assert.fail("提交故障必须回滚");
            } catch (final IllegalStateException expected) { Assert.assertNotNull(expected.getCause()); }
            f.fault = "";
            Assert.assertTrue(rows(f.db, "SELECT * FROM gifts").isEmpty());
            f.liveness.awardCard("1", f.today);
            f.liveness.awardCard("1", f.today);
            Assert.assertEquals(rows(f.db, "SELECT * FROM gifts").size(), 1);
            Assert.assertEquals(f.days.getByUserAndDate("1", f.today).getInt(Liveness.GIFT_SENT), 1);
        }
    }
}
