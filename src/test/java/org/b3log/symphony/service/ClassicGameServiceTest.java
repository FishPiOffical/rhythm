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
import org.b3log.symphony.repository.ClassicGameRoundRepository;
import org.b3log.symphony.repository.GameWalletLedgerRepository;
import org.b3log.symphony.repository.GameWalletRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 真实结算、钱包和历史查询，隔离账号与 SQLite 事务。 */
public class ClassicGameServiceTest {
    private static final String KEY = "1".repeat(32);
    private static final String NEXT = "2".repeat(32);
    private static final long DAY = GardenWalletService.start(LocalDate.parse("2026-12-15"));

    @BeforeClass
    public void initializeLatke() {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
    }

    static class Fixture extends F {
        long time = DAY;
        boolean failReceipt;
        final MofishScoreService stages = new MofishScoreService();
        final ClassicGameScores scores = new ClassicGameScores();
        final ClassicGameService games = new ClassicGameService() {
            protected long now() { return time; }
        };

        String insert(final String table, final JSONObject row) throws RepositoryException {
            final String[] fields = row.keySet().toArray(String[]::new);
            sql(writer, "INSERT INTO " + table + " (" + String.join(",", fields) + ") VALUES ("
                    + String.join(",", Collections.nCopies(fields.length, "?")) + ")",
                    Arrays.stream(fields).map(row::get).toArray());
            return row.getString("oId");
        }

        Fixture() throws Exception {
            sql(db, "CREATE TABLE players(oId TEXT PRIMARY KEY, userName TEXT, userStatus INT, userPoint INT)");
            sql(db, "INSERT INTO players VALUES('1','one',0,0), ('2','two',0,0), ('3','three',1,0)");
            sql(db, "CREATE TABLE history(oId TEXT PRIMARY KEY,toId TEXT,type INT,sum INT,time BIGINT,dataId TEXT,fromId TEXT DEFAULT 'sys')");
            sql(db, "CREATE TABLE games(oId TEXT PRIMARY KEY,userId TEXT,opponentId TEXT,gameType INT,score INT,"
                    + "entryFee INT,award INT,outcome TEXT,passTime BIGINT,startedAt BIGINT,settledAt BIGINT)");
            sql(db, "CREATE TABLE wallet(oId TEXT PRIMARY KEY,coins BIGINT)");
            sql(db, "CREATE TABLE ledger(oId TEXT PRIMARY KEY,userId TEXT,operation TEXT,coinDelta INT,referenceId TEXT,createdAt BIGINT)");
            final var users = new UserRepository() {
                public String getName() { return "players"; }
                public void update(String id, JSONObject user, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE players SET userPoint=? WHERE oId=?", user.getInt("userPoint"), id);
                }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
            };
            final var rounds = new ClassicGameRoundRepository() {
                public String getName() { return "games"; }
                public Transaction beginTransaction() { return begin(); }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("games", row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    if (failReceipt) throw new RepositoryException("模拟回执写入失败");
                    for (String name : fields) sql(writer, "UPDATE games SET " + name + "=? WHERE oId=?", row.get(name), id);
                }
            };
            final var history = new PointtransferRepository() {
                public String getName() { return "history"; }
                public Transaction beginTransaction() { return begin(); }
                public boolean hasTransactionBegun() { return active(); }
                public String add(JSONObject row) throws RepositoryException {
                    final String id = Long.toString(1000L + roots);
                    sql(writer, "INSERT INTO history VALUES(?,?,?,?,?,?,?)", id, row.getString("toId"),
                            row.getInt("type"), row.getInt("sum"), row.getLong("time"), row.getString("dataId"), row.getString("fromId"));
                    return id;
                }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
            };
            final var points = new PointtransferMgmtService() {
                public void indexTransferAsync(String from, String to, String id) { Assert.assertFalse(active()); }
            };
            inject(points, "userRepository", users);
            inject(points, "pointtransferRepository", history);
            inject(stages, "history", history);
            inject(stages, "users", users);
            inject(stages, "points", points);
            inject(scores, "points", history);
            final var wallet = new GameWalletService();
            inject(wallet, "wallets", new GameWalletRepository() {
                public String getName() { return "wallet"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("wallet", row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE wallet SET coins=? WHERE oId=?", row.getLong("coins"), id);
                }
            });
            inject(wallet, "ledger", new GameWalletLedgerRepository() {
                public String add(JSONObject row) throws RepositoryException { return insert("ledger", row); }
            });
            inject(scores, "users", users);
            inject(scores, "rounds", rounds);
            inject(games, "users", users);
            inject(games, "rounds", rounds);
            inject(games, "scores", scores);
            inject(games, "wallet", wallet);
        }

        int number(final String query, final Object... args) throws RepositoryException {
            return rows(db, "SELECT " + query, args).getFirst().getInt("n");
        }

        int balance(final String actor) throws RepositoryException {
            return number("coins AS n FROM wallet WHERE oId=?", actor);
        }

        int ledgerCount() throws RepositoryException {
            return number("COUNT(*) AS n FROM ledger");
        }
    }

    @Test
    public void firstDailyRewardAndRanking() throws Exception {
        try (final var f = new Fixture()) {
            sql(f.db, "INSERT INTO history(oId,toId,type,sum,time,dataId) VALUES('1','2',43,60,?,''), ('2','2',44,7,?,'7')", DAY, DAY);
            Assert.assertEquals(f.games.handle("2"), 0);
            Assert.assertEquals(f.games.emoji("2", 31), 0);
            Assert.assertEquals(f.games.handle("1"), 60);
            Assert.assertEquals(f.games.handle("1"), 0);
            Assert.assertEquals(f.games.emoji("1", 42), 30);
            Assert.assertEquals(f.games.emoji("1", 42), 0);
            Assert.assertEquals(f.games.emoji("1", 55), 0);
            Assert.assertEquals(f.scores.top(44, false, 10).getFirst().getInt("point"), 55);
            Assert.assertEquals(f.balance("1"), 90);
            Assert.assertEquals(f.ledgerCount(), 2);
            error(403, () -> f.games.handle("3"));
            error(422, () -> f.games.emoji("2", -4));
            f.time += Duration.ofDays(1).toMillis();
            Assert.assertEquals(f.games.handle("1"), 60);
            Assert.assertEquals(f.games.emoji("2", 9), 9);
            Assert.assertEquals(f.number("COUNT(*) AS n FROM history"), 2);
        }
    }

    @Test
    public void adrAndStagesKeepOriginalScores() throws Exception {
        try (final var f = new Fixture()) {
            sql(f.db, "INSERT INTO history(oId,toId,type,sum,time,dataId) VALUES('3','1',38,100,?,'100000'), ('4','2',39,20,?,'100')", DAY, DAY);
            Assert.assertEquals(f.games.adr("1", 500000), 0);
            f.time += Duration.ofHours(48).toMillis();
            Assert.assertEquals(f.games.adr("1", 500000), 200);
            Assert.assertEquals(f.games.adr("1", 101000), 0);
            Assert.assertEquals(f.games.adr("2", 1001), 1);
            Assert.assertEquals(f.scores.top(38, false, 10).getFirst().getInt("point"), 500000);
            Assert.assertFalse(f.stages.submit("2", "two", false, 20, 100));
            Assert.assertTrue(f.stages.submit("1", "one", false, 12, 231));
            Assert.assertFalse(f.stages.submit("1", "one", false, 12, 231));
            Assert.assertTrue(f.stages.submit("1", "one", true, 12, 231));
            Assert.expectThrows(IllegalArgumentException.class, () -> f.stages.submit("1", "one", false, 13, 231));
            Assert.expectThrows(IllegalArgumentException.class, () -> f.stages.submit("1", "one", false, -1, 232));
            Assert.expectThrows(ArithmeticException.class, () -> f.stages.submit("1", "one", false, Integer.MAX_VALUE, 233));
            Assert.assertEquals(f.scores.top(39, false, 10).getFirst().getInt("point"), 20);
            Assert.assertEquals(f.scores.top(47, false, 10).getFirst().getInt("passTime"), 231);
            Assert.assertEquals(f.balance("1"), 200);
            Assert.assertEquals(f.number("userPoint AS n FROM players WHERE oId='1'"), 24);
            Assert.assertEquals(f.ledgerCount(), 2);
            Assert.expectThrows(IllegalArgumentException.class, () -> f.stages.submit("1", "two", false, 23, 1));
        }
    }

    @Test
    public void snakeFeeAndSettlement() throws Exception {
        try (final var f = new Fixture()) {
            Assert.assertEquals(f.scores.snakeFee("1"), 20);
            error(409, () -> f.games.startSnake("1", KEY, 20));
            Assert.assertEquals(f.number("COUNT(*) AS n FROM games"), 0);
            f.games.handle("1");
            sql(f.db, "INSERT INTO history(oId,toId,type,sum,time,dataId) VALUES('1','1',27,25,?,'')", DAY);
            error(409, () -> f.games.startSnake("1", KEY, 20));
            f.games.startSnake("1", KEY, 25);
            f.games.startSnake("1", KEY, 25);
            Assert.assertEquals(f.balance("1"), 35);
            error(422, () -> f.games.collectSnake("2", KEY, 2));
            error(422, () -> f.games.collectSnake("1", NEXT, 2));
            error(422, () -> f.games.collectSnake("1", KEY, 99));
            f.time += 11_000;
            Assert.assertEquals(f.games.collectSnake("1", KEY, 99), 50);
            Assert.assertEquals(f.games.collectSnake("1", KEY, 99), 50);
            error(422, () -> f.games.collectSnake("1", KEY, 100));
            Assert.assertEquals(f.scores.top(27, true, 10).getFirst().getInt("point"), 75);
            Assert.assertEquals(f.scores.snakeFee("1"), 37);
            Assert.assertEquals(f.balance("1"), 85);
            Assert.assertEquals(f.ledgerCount(), 3);
        }
    }

    @Test
    public void gobangPairRollbackAndReplay() throws Exception {
        try (final var f = new Fixture()) {
            f.games.handle("1");
            final String a = f.games.prepareGobang("1", 20), b = f.games.prepareGobang("2", 20);
            error(409, () -> f.games.startGobang("1", "2", KEY, a, b));
            Assert.assertEquals(f.balance("1"), 60);
            f.games.handle("2");
            f.games.startGobang("1", "2", KEY, a, b);
            f.games.startGobang("1", "2", KEY, a, b);
            error(409, () -> f.games.startGobang("1", "2", NEXT, a, b));
            f.failReceipt = true;
            Assert.expectThrows(RepositoryException.class,
                    () -> f.games.finishGobang("1", "2", KEY, ClassicGameService.Result.FIRST_WINS));
            Assert.assertEquals(f.balance("1"), 40);
            f.failReceipt = false;
            for (int i = 0; i < 2; i++)
                Assert.assertEquals(f.games.finishGobang("1", "2", KEY, ClassicGameService.Result.FIRST_WINS), 40);
            error(422, () -> f.games.finishGobang("1", "2", KEY, ClassicGameService.Result.DRAW));
            Assert.assertEquals(f.balance("1"), 80);
            Assert.assertEquals(f.balance("2"), 40);
            Assert.assertEquals(f.ledgerCount(), 5);
            error(422, () -> f.games.startGobang("1", "2", NEXT, a, b));
            f.games.startGobang("1", "2", NEXT, f.games.prepareGobang("1", 20), f.games.prepareGobang("2", 20));
            f.games.finishGobang("1", "2", NEXT, ClassicGameService.Result.DRAW);
            Assert.assertEquals(f.balance("1"), 80);
            Assert.assertEquals(f.balance("2"), 40);
        }
    }

    @Test
    public void gobangInterruptedCommitAndDisconnect() throws Exception {
        try (final var f = new Fixture()) {
            f.games.handle("1");
            f.games.handle("2");
            final var a = f.games.prepareGobang("1", 20);
            final var b = f.games.prepareGobang("2", 20);
            error(422, () -> f.games.validateMatch("2", a));
            f.games.validateMatch("1", a);
            f.fault = "ack";
            Assert.expectThrows(IllegalStateException.class, () -> f.games.startGobang("1", "2", KEY, a, b));
            f.fault = "";
            Assert.assertTrue(f.games.gobangStarted("1", "2", KEY));
            Assert.assertFalse(f.games.gobangStarted("1", "2", NEXT));
            f.games.finishGobang("1", "2", KEY, ClassicGameService.Result.FIRST_LEFT);
            Assert.assertEquals(f.balance("1"), 40);
            Assert.assertEquals(f.balance("2"), 60);
            Assert.assertFalse(f.games.gobangStarted("1", "2", KEY));
        }
    }

    @Test
    public void oldSnakeStartsCountAndUnknownResult() throws Exception {
        try (final var f = new Fixture()) {
            f.games.handle("1");
            for (int i = 0; i < 4; i++)
                sql(f.db, "INSERT INTO history VALUES(?,'sys',26,20,?,'','1')", String.valueOf(i), DAY);
            f.fault = "ack";
            Assert.expectThrows(IllegalStateException.class, () -> f.games.startSnake("1", KEY, 20));
            f.fault = "";
            f.games.startSnake("1", KEY, 20);
            Assert.assertEquals(f.balance("1"), 40);
            error(429, () -> f.games.startSnake("1", NEXT, 20));
            f.time += Duration.ofHours(12).toMillis();
            f.games.startSnake("1", NEXT, 20);
            Assert.assertEquals(f.balance("1"), 20);
        }
    }
}
