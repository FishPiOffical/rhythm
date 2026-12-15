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
import org.b3log.symphony.repository.GameTradeRepository;
import org.b3log.symphony.repository.GameWalletLedgerRepository;
import org.b3log.symphony.repository.GameWalletRepository;
import org.b3log.symphony.repository.PetAccountRepository;
import org.b3log.symphony.repository.PetActivityRepository;
import org.b3log.symphony.repository.PetInventoryRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.time.Instant;
import java.util.List;
import java.util.Properties;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 用独立的 SQLite 钱包、活动和背包测试同一事务中的扣款、交货、退款与回滚。 */
public class GardenTradeServiceTest {
    private static final long TIME = Instant.parse("2026-12-16T04:00:00Z").toEpochMilli();
    private static final String ORDER = "{\"itemId\":\"reed\",\"price\":100}";

    private static final class Fixture extends F {
        final GardenTradeService trade = new GardenTradeService();
        long time = TIME;
        boolean failFinalUpdate;

        Fixture() throws Exception {
            sql(db, "CREATE TABLE trade(oId TEXT PRIMARY KEY,kind TEXT,ownerId TEXT,peerId TEXT,itemId TEXT,quantity INT,price INT,state TEXT,createdAt BIGINT,acceptedAt BIGINT,closedAt BIGINT)");
            sql(db, "CREATE TABLE stock(oId TEXT PRIMARY KEY,userId TEXT,itemId TEXT,quantity INT,UNIQUE(userId,itemId))");
            sql(db, "CREATE TABLE pets(oId TEXT PRIMARY KEY)");
            sql(db, "INSERT INTO pets VALUES ('1'),('2')");
            sql(db, "CREATE TABLE activity(oId TEXT,userId TEXT,kind TEXT,entryId TEXT,startedAt BIGINT,endsAt BIGINT,claimedAt BIGINT)");
            sql(db, "CREATE TABLE wallet(oId TEXT PRIMARY KEY,coins BIGINT)");
            sql(db, "INSERT INTO wallet VALUES('1',1000),('2',300)");
            sql(db, "CREATE TABLE ledger(userId TEXT,coinDelta INT,operation TEXT,createdAt BIGINT)");
            inject(trade, "trades", new GameTradeRepository() {
                public String getName() { return "trade"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
                public String add(JSONObject r) throws RepositoryException {
                    sql(writer, "INSERT INTO trade VALUES (?,?,?,?,?,?,?,?,?,?,?)", r.getString("oId"),
                            r.getString("kind"), r.getString("ownerId"), r.getString("peerId"), r.getString("itemId"),
                            r.getInt("quantity"), r.getInt("price"), r.getString("state"), r.getLong("createdAt"),
                            r.getLong("acceptedAt"), r.getLong("closedAt"));
                    return r.getString("oId");
                }
                public void update(String id, JSONObject r, String... fields) throws RepositoryException {
                    if (failFinalUpdate) throw new RepositoryException("模拟末步写失败");
                    sql(writer, "UPDATE trade SET state=?,peerId=?,acceptedAt=?,closedAt=? WHERE oId=?",
                            r.getString("state"), r.getString("peerId"), r.getLong("acceptedAt"), r.getLong("closedAt"), id);
                }
            });
            inject(trade, "users", new UserRepository() {
                public String getName() { return "u"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
            });
            inject(trade, "accounts", new PetAccountRepository() {
                public String getName() { return "pets"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
            });
            inject(trade, "activities", new PetActivityRepository() {
                public String getName() { return "activity"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
            });
            inject(trade, "inventory", new PetInventoryRepository() {
                public String getName() { return "stock"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
                public String add(JSONObject row) throws RepositoryException {
                    sql(writer, "INSERT INTO stock VALUES(?,?,?,?)", row.getString("oId"), row.getString("userId"),
                            row.getString("itemId"), row.getInt("quantity"));
                    return row.getString("oId");
                }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE stock SET quantity=? WHERE oId=?", row.getInt("quantity"), id);
                }
            });
            final var ledger = new GameWalletLedgerRepository() {
                public String getName() { return "ledger"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
                public String add(JSONObject r) throws RepositoryException {
                    sql(writer, "INSERT INTO ledger VALUES(?,?,?,?)", r.getString("userId"), r.getInt("coinDelta"),
                            r.getString("operation"), r.getLong("createdAt"));
                    return r.getString("oId");
                }
            };
            final var wallet = new GameWalletService();
            inject(wallet, "wallets", new GameWalletRepository() {
                public String getName() { return "wallet"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return selectSQL(query, args);
                }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE wallet SET coins=? WHERE oId=?", row.getLong("coins"), id);
                }
            });
            inject(wallet, "ledger", ledger);
            inject(trade, "ledger", ledger);
            inject(trade, "wallet", wallet);
            GameActivitySettlementTest.observe(this, trade);
        }

        String act(String actor, String action, Object body) throws Exception {
            final var tx = ApiV3Transactions.strict(begin());
            try {
                final JSONObject input = body instanceof JSONObject data ? data : new JSONObject(body.toString());
                final String id = trade.apply(actor, action, input, time).getString("id");
                tx.commit();
                return id;
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        }

        int value(String query) throws Exception { return rows(db, query).getFirst().getInt("n"); }
        int balance(int user) throws Exception { return value("SELECT coins AS n FROM wallet WHERE oId='" + user + "'"); }
        int quantity(int user) throws Exception { return value("SELECT COALESCE(SUM(quantity),0) AS n FROM stock WHERE userId='" + user + "'"); }
        JSONObject board(String actor, String section) throws Exception { return trade.state(actor, section, 1, time); }
    }

    private static JSONObject target(final String id) { return new JSONObject().put("id", id); }

    @Test
    public void marketEscrowAndSettlement() throws Exception {
        try (final var f = new Fixture()) {
            sql(f.db, "INSERT INTO stock VALUES('1:reed','1','reed',3)");
            final String offer = "{\"itemId\":\"reed\",\"quantity\":3,\"unitPrice\":21}";
            error(422, () -> f.act("1", "market-post", offer.replace("21", "61")));
            error(422, () -> f.act("1", "market-post", offer.replace("reed", "food")));
            error(409, () -> f.act("3", "market-post", offer));
            final String cancelled = f.act("1", "market-post", offer);
            Assert.assertEquals(f.quantity(1), 0);
            error(403, () -> f.act("2", "market-cancel", target(cancelled)));
            f.act("1", "market-cancel", target(cancelled));
            Assert.assertEquals(f.quantity(1), 3);
            error(409, () -> f.act("1", "market-cancel", target(cancelled)));
            final String id = f.act("1", "market-post", offer);
            final var buy = target(id).put("price", 63);
            error(409, () -> f.act("1", "market-buy", buy));
            error(409, () -> f.act("2", "market-buy", target(id).put("price", 64)));
            error(422, () -> f.act("2", "market-buy", target(id).put("price", 63).put("quantity", 1)));
            f.failFinalUpdate = true;
            Assert.expectThrows(RepositoryException.class, () -> f.act("2", "market-buy", buy));
            Assert.assertEquals(f.balance(2), 300);
            Assert.assertEquals(f.balance(1), 1000);
            Assert.assertEquals(f.quantity(2), 0);
            Assert.assertEquals(f.value("SELECT COUNT(*) AS n FROM ledger"), 0);
            f.failFinalUpdate = false;
            Assert.assertEquals(f.board("2", "market").getJSONArray("orders").getJSONObject(0).getInt("payout"), 56);
            f.act("2", "market-buy", buy);
            error(409, () -> f.act("2", "market-buy", buy));
            error(409, () -> f.act("1", "market-cancel", target(id)));
            Assert.assertEquals(f.balance(1), 1056);
            Assert.assertEquals(f.balance(2), 237);
            Assert.assertEquals(f.quantity(2), 3);
            Assert.assertTrue(rows(f.db, "SELECT * FROM game_activity").isEmpty());
        }
    }

    @Test
    public void collectionRequiresNewOutingAndInventory() throws Exception {
        try (final var f = new Fixture()) {
            sql(f.db, "INSERT INTO ledger VALUES ('2',1200,'parking-income',?)", TIME - 86_400_000);
            final String id = f.act("1", "commission-post", ORDER);
            final var accept = target(id).put("price", 100);
            Assert.assertEquals(f.balance(1), 900);
            Assert.assertEquals(f.board("2", "commission").getJSONArray("orders").length(), 0);
            error(409, () -> f.act("2", "commission-accept", accept));
            f.time += 300_000;
            Assert.assertEquals(f.board("2", "commission").getJSONArray("orders").length(), 1);
            f.act("2", "commission-accept", accept);
            error(409, () -> f.act("1", "commission-cancel", target(id)));
            sql(f.db, "INSERT INTO activity VALUES('10','2','outing','lotus-pond',?,?,?)", TIME, f.time, f.time);
            error(409, () -> f.act("2", "commission-deliver", target(id)));
            sql(f.db, "INSERT INTO activity VALUES('11','2','outing','lotus-pond',?,?,?)", f.time, f.time + 1_200_000, 0);
            f.time += 1_200_000;
            error(409, () -> f.act("2", "commission-deliver", target(id)));
            sql(f.db, "UPDATE activity SET claimedAt=? WHERE oId='11'", f.time);
            error(409, () -> f.act("2", "commission-deliver", target(id)));
            sql(f.db, "INSERT INTO stock VALUES('2:reed','2','reed',2)");
            Assert.assertTrue(f.board("2", "commission").getJSONArray("mine").getJSONObject(0).getBoolean("ready"));
            Assert.assertTrue(rows(f.db, "SELECT * FROM game_activity").isEmpty());
            f.act("2", "commission-deliver", target(id));
            error(409, () -> f.act("2", "commission-deliver", target(id)));
            final var credits = rows(f.db, "SELECT * FROM game_activity");
            Assert.assertEquals(credits.size(), 1);
            Assert.assertEquals(credits.getFirst().getString("actor"), "2");
            Assert.assertEquals(credits.getFirst().getString("kind"), "COMMISSION");
            Assert.assertEquals(credits.getFirst().getLong("settledAt"), f.time);
            Assert.assertEquals(f.quantity(1), 2);
            Assert.assertEquals(f.quantity(2), 0);
            Assert.assertEquals(f.balance(2), 380);
            final var summary = f.board("2", "commission");
            Assert.assertEquals(summary.getInt("doneToday"), 1);
            Assert.assertEquals(summary.getInt("earnedWeek"), 80);
            final String repeat = f.act("1", "commission-post", ORDER);
            f.time += 300_000;
            error(409, () -> f.act("2", "commission-accept", target(repeat).put("price", 100)));
        }
    }

    @Test
    public void limitsAndRefunds() throws Exception {
        try (final var f = new Fixture()) {
            final String id = f.act("1", "commission-post", ORDER);
            f.act("2", "commission-accept", target(id).put("price", 100));
            f.time += 7_200_000;
            error(409, () -> f.act("2", "commission-deliver", target(id)));
            f.act("1", "commission-cancel", target(id));
            Assert.assertEquals(f.balance(1), 1000);
            error(409, () -> f.act("2", "commission-cancel", target(id)));
            final String another = f.act("1", "commission-post", ORDER);
            f.act("2", "commission-accept", target(another).put("price", 100));
            f.act("2", "commission-cancel", target(another));
            Assert.assertEquals(f.balance(1), 1000);
            final String limited = f.act("1", "commission-post", ORDER);
            for (int i = 0; i < 3; i++) {
                sql(f.db, "INSERT INTO trade VALUES(?,'commission',?,'2','forest-seed',2,200,'done',0,0,?)",
                        "d" + i, "other" + i, f.time);
            }
            error(409, () -> f.act("2", "commission-accept", target(limited).put("price", 100)));
            f.time += 86_400_000;
            for (int i = 0; i < 5; i++) {
                sql(f.db, "INSERT INTO trade VALUES(?,'commission',?,'2','forest-seed',2,200,'done',0,0,?)",
                        "w" + i, "other" + i, TIME - i % 2 * 86_400_000L);
            }
            error(409, () -> f.act("2", "commission-accept", target(limited).put("price", 100)));
            f.time += 7L * 86_400_000;
            f.act("2", "commission-accept", target(limited).put("price", 100));
        }
    }

    @BeforeClass
    public void initializeLatke() {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
    }
}
