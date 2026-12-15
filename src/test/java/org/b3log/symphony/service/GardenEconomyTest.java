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
import org.b3log.symphony.repository.*;
import org.b3log.symphony.util.AccountCredentialVersions;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 两名独立用户通过真实授权、事务与钱包服务操作隔离的 SQLite 数据库。 */
public class GardenEconomyTest {
    private static final long MONDAY = GardenWalletService.start(LocalDate.parse("2026-12-14"));

    @BeforeClass
    public void initializeLatke() {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
    }

    private static final class Fixture extends F {
        long time = MONDAY;
        boolean failReceipt;
        final GardenService garden = new GardenService() {
            protected long now() { return time; }
        };

        String insert(String table, JSONObject row) throws RepositoryException {
            final String[] fields = row.keySet().toArray(String[]::new);
            sql(writer, "INSERT INTO " + table + " (" + String.join(",", fields) + ") VALUES ("
                    + String.join(",", Collections.nCopies(fields.length, "?")) + ")",
                    Arrays.stream(fields).map(row::get).toArray());
            return row.getString("oId");
        }

        Fixture() throws Exception {
            sql(db, "UPDATE tokens SET scope='profile.read settings.write' WHERE oId='102'");
            sql(db, "CREATE TABLE receipt(oId TEXT PRIMARY KEY,userId TEXT,operation TEXT,requestHash TEXT,responseJson TEXT,createdAt BIGINT)");
            sql(db, "CREATE TABLE showcase(oId TEXT PRIMARY KEY)");
            sql(db, "INSERT INTO showcase VALUES('write-lock')");
            sql(db, "CREATE TABLE player(oId TEXT PRIMARY KEY,guildNo TEXT)");
            sql(db, "INSERT INTO player VALUES('1','a'),('2','b')");
            sql(db, "CREATE TABLE packet(oId TEXT PRIMARY KEY,ownerId TEXT,kind TEXT,guildId TEXT,amount INT,fee INT,pieces INT,remainingAmount INT,remainingCount INT,createdAt BIGINT,expiresAt BIGINT,returnedAt BIGINT)");
            sql(db, "CREATE TABLE claim(oId TEXT PRIMARY KEY,envelopeId TEXT,userId TEXT,amount INT,createdAt BIGINT,UNIQUE(envelopeId,userId))");
            sql(db, "CREATE TABLE wallet(oId TEXT PRIMARY KEY,coins BIGINT)");
            sql(db, "INSERT INTO wallet VALUES('1',1000),('2',0)");
            sql(db, "CREATE TABLE income(oId TEXT PRIMARY KEY)");
            sql(db, "CREATE TABLE ledger(oId TEXT PRIMARY KEY,userId TEXT,operation TEXT,coinDelta INT,referenceId TEXT,createdAt BIGINT)");
            inject(garden, "requests", new ApiV3RequestRepository() {
                public Transaction beginTransaction() { return begin(); }
                public boolean hasTransactionBegun() { return active(); }
                public JSONObject getForUpdate(String id) throws RepositoryException {
                    final var found = selectSQL("SELECT * FROM receipt WHERE oId=? FOR UPDATE", id);
                    return found.isEmpty() ? null : found.getFirst();
                }
                public String add(JSONObject row) throws RepositoryException { return insert("receipt", row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    if (failReceipt) throw new RepositoryException("模拟回执写入失败");
                    sql(writer, "UPDATE receipt SET responseJson=? WHERE oId=?", row.getString("responseJson"), id);
                }
            });
            inject(garden, "proofs", proof);
            // 复用同一个 SQLite 账号库，模拟 Cookie 与 Bearer 同时属于同一玩家。
            for (final String field : List.of("clients", "states")) {
                final var dependency = ApiV3SecurityProofService.class.getDeclaredField(field);
                dependency.setAccessible(true);
                inject(garden, field.equals("states") ? "credentials" : field, dependency.get(proof));
            }
            inject(garden, "tokens", new ApiV3TokenMgmtService() {
                public boolean websiteFamilyActive(String actor, String family) { return family.equals("a".repeat(32)); }
            });
            inject(garden, "locks", new GardenShowcaseRepository() {
                public String getName() { return "showcase"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return selectSQL(q, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("showcase", row); }
            });
            final var ledger = new GameWalletLedgerRepository() {
                public String getName() { return "ledger"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return selectSQL(q, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("ledger", row); }
            };
            final var wallet = new GameWalletService();
            inject(wallet, "wallets", new GameWalletRepository() {
                public String getName() { return "wallet"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return selectSQL(q, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("wallet", row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE wallet SET coins=? WHERE oId=?", row.getLong("coins"), id);
                }
            });
            inject(wallet, "income", new PetIncomeAccountRepository() {
                public String getName() { return "income"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return selectSQL(q, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("income", row); }
            });
            inject(wallet, "ledger", ledger);
            final var summary = new GardenWalletService();
            inject(summary, "ledger", ledger);
            inject(summary, "wallet", wallet);
            inject(garden, "summary", summary);
            final var envelopes = new GardenEnvelopeService();
            inject(envelopes, "wallet", wallet);
            inject(envelopes, "players", new CultivationPlayerRepository() {
                public String getName() { return "player"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return selectSQL(q, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("player", row); }
            });
            inject(envelopes, "packets", new GardenEnvelopeRepository() {
                public String getName() { return "packet"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return selectSQL(q, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("packet", row); }
            });
            inject(envelopes, "claims", new GardenClaimRepository() {
                public String getName() { return "claim"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return selectSQL(q, args);
                }
                public String add(JSONObject row) throws RepositoryException { return insert("claim", row); }
            });
            inject(garden, "envelopes", envelopes);
        }

        JSONObject actor(int user) {
            return user == 1 ? identity() : new JSONObject().put("tokenId", "102").put("user", new JSONObject().put("oId", "2"));
        }

        JSONObject wallet(int user) throws Exception { return garden.state(actor(user), "wallet", 1, null); }

        String act(int user, String action, JSONObject body) throws Exception {
            return garden.command(actor(user), action, UUID.randomUUID().toString(), body).getString("id");
        }

        void earn(String operation, int amount, long when) throws Exception {
            sql(db, "INSERT INTO ledger VALUES(?,'1',?,?,'',?)", UUID.randomUUID().toString(), operation, amount, when);
        }
    }

    private static JSONObject bonus(int amount) {
        return new JSONObject().put("weekStart", "2026-12-14").put("amount", amount);
    }

    @Test
    public void differentialWeeklyBonus() throws Exception {
        try (final var f = new Fixture()) {
            f.earn("pet-work", 10, MONDAY - 1);
            f.earn("parking-income", 500, MONDAY);
            f.earn("market-sell", 800, MONDAY);
            f.earn("envelope-refund", 200, MONDAY);
            final var state = f.wallet(1);
            Assert.assertEquals(state.getLong("weekIncome"), 500L);
            Assert.assertEquals(state.getJSONArray("days").getJSONObject(5).getInt("income"), 10);
            Assert.assertEquals(state.getJSONArray("days").getJSONObject(6).getInt("income"), 1500);
            Assert.assertEquals(state.getInt("bonusAvailable"), 150);
            final String key = UUID.randomUUID().toString();
            f.garden.command(identity(), "wallet-claim", key, bonus(150));
            f.garden.command(identity(), "wallet-claim", key, bonus(150));
            error(409, () -> f.garden.command(identity(), "wallet-claim", key, bonus(100)));
            error(409, () -> f.act(1, "wallet-claim", bonus(150)));
            f.earn("partner-income", 600, MONDAY);
            f.earn("pet-work", 700, MONDAY);
            Assert.assertEquals(f.wallet(1).getInt("bonusAvailable"), 100);
            f.act(1, "wallet-claim", bonus(100));
            Assert.assertEquals(f.wallet(1).getLong("balance"), 1250L);
            Assert.assertEquals(f.wallet(1).getInt("bonusPaid"), 250);
            f.time += 7 * 86400000L;
            Assert.assertEquals(f.wallet(1).getInt("bonusPaid"), 0);
            f.earn("pet-work", 500, f.time);
            error(409, () -> f.act(1, "wallet-claim", bonus(150)));
            sql(f.db, "UPDATE tokens SET scope='profile.read' WHERE oId='100'");
            error(403, () -> f.garden.command(identity(), "wallet-claim", key, bonus(150)));
        }
    }

    private static JSONObject send(String kind) {
        return new JSONObject().put("amount", 102).put("fee", 11).put("kind", kind).put("count", 2);
    }

    @Test
    public void escrowRollbackAndRefund() throws Exception {
        try (final var f = new Fixture()) {
            error(422, () -> f.act(1, "envelope-send", send("normal").put("fee", 10)));
            error(409, () -> f.act(2, "envelope-send", send("normal")));
            final var target = new JSONObject().put("id", f.act(1, "envelope-send", send("normal")));
            error(409, () -> f.act(1, "envelope-claim", target));
            error(409, () -> f.act(1, "envelope-refund", target));
            error(403, () -> f.act(2, "envelope-refund", target));
            final String key = UUID.randomUUID().toString();
            f.failReceipt = true;
            Assert.expectThrows(RepositoryException.class, () -> f.garden.command(f.actor(2), "envelope-claim", key, target));
            f.failReceipt = false;
            Assert.assertEquals(f.wallet(2).getLong("balance"), 0L);
            f.garden.command(f.actor(2), "envelope-claim", key, target);
            f.garden.command(f.actor(2), "envelope-claim", key, target);
            error(409, () -> f.act(2, "envelope-claim", target));
            final var received = f.garden.state(f.actor(2), "envelope", 1, target.getString("id"));
            Assert.assertEquals(received.getJSONObject("detail").getInt("received"), 51);
            Assert.assertEquals(received.getJSONArray("list").length(), 1);
            Assert.assertEquals(f.wallet(2).getLong("balance"), 51L);
            f.time += 86400000L;
            f.act(1, "envelope-refund", target);
            error(409, () -> f.act(1, "envelope-refund", target));
            Assert.assertEquals(f.wallet(1).getLong("balance"), 938L);
            Assert.assertEquals(f.wallet(1).getLong("weekIncome"), 0L);
        }
    }

    @Test
    public void classicClaimOpensEmptyWalletAndSharesV3Receipts() throws Exception {
        try (final var f = new Fixture()) {
            final String id = f.act(1, "envelope-send", send("normal"));
            final var target = new JSONObject().put("id", id);
            final var viewer = new GardenService.EnvelopeSession("2", "");
            final String key = UUID.randomUUID().toString();
            sql(f.db, "DELETE FROM wallet WHERE oId='2'");
            error(409, () -> f.act(2, "envelope-send", send("normal")));
            error(403, () -> f.garden.envelopeDetail(viewer, id));
            AccountCredentialVersions.remember(new AccountCredentialVersions.Proof("2", 0L, OLD));
            final var packet = f.garden.envelopeDetail(viewer, id);
            Assert.assertEquals(packet.keySet(), Set.of("detail", "serverNow", "claimedToday"));
            Assert.assertEquals(packet.getInt("claimedToday"), 0);
            Assert.assertEquals(packet.getJSONObject("detail").getInt("received"), 0);
            Assert.assertFalse(packet.getJSONObject("detail").has("ownerId"));
            f.failReceipt = true;
            Assert.expectThrows(RepositoryException.class, () -> f.garden.claimEnvelope(viewer, id, key));
            f.failReceipt = false;
            Assert.assertTrue(rows(f.db, "SELECT oId FROM wallet WHERE oId='2'").isEmpty());
            Assert.assertTrue(rows(f.db, "SELECT oId FROM claim").isEmpty());
            final var receipt = f.garden.claimEnvelope(viewer, id, key);
            Assert.assertTrue(receipt.similar(new JSONObject().put("id", id).put("action", "envelope-claim")));
            Assert.assertTrue(receipt.similar(f.garden.command(f.actor(2), "envelope-claim", key, target)));
            error(409, () -> f.act(2, "envelope-claim", target));
            Assert.assertEquals(f.wallet(2).getLong("balance"), 51L);
            Assert.assertEquals(rows(f.db, "SELECT oId FROM ledger WHERE userId='2'").size(), 1);
            final var claimed = f.garden.envelopeDetail(viewer, id);
            Assert.assertEquals(claimed.getInt("claimedToday"), 1);
            Assert.assertEquals(claimed.getJSONObject("detail").getInt("received"), 51);

            final var revoked = new GardenService.EnvelopeSession("2", "b".repeat(32));
            error(403, () -> f.garden.claimEnvelope(revoked, id, key));
            sql(f.db, "UPDATE u SET userStatus=1 WHERE oId='2'");
            error(403, () -> f.garden.claimEnvelope(viewer, id, key));
            sql(f.db, "UPDATE u SET userStatus=0 WHERE oId='2'");
            sql(f.db, "INSERT INTO states VALUES('2',1,0)");
            error(403, () -> f.garden.claimEnvelope(viewer, id, key));
        } finally {
            AccountCredentialVersions.clear();
        }
    }

    @Test
    public void v3FirstClaimRespectsSectAndClassicDailyLimit() throws Exception {
        try (final var f = new Fixture()) {
            sql(f.db, "DELETE FROM wallet WHERE oId='2'");
            final var viewer = new GardenService.EnvelopeSession("2", "a".repeat(32));
            AccountCredentialVersions.remember(new AccountCredentialVersions.Proof("2", 0L, OLD));
            final String sect = f.act(1, "envelope-send", send("sect"));
            error(403, () -> f.garden.envelopeDetail(viewer, sect));
            error(403, () -> f.garden.claimEnvelope(viewer, sect, "other-sect"));
            Assert.assertTrue(rows(f.db, "SELECT oId FROM wallet WHERE oId='2'").isEmpty());
            for (int i = 0; i < 3; i++) {
                final String id = f.act(1, "envelope-send", send("normal"));
                final String key = UUID.randomUUID().toString();
                final var receipt = f.garden.command(f.actor(2), "envelope-claim", key, new JSONObject().put("id", id));
                Assert.assertTrue(receipt.similar(f.garden.claimEnvelope(viewer, id, key)));
            }
            final String fourth = f.act(1, "envelope-send", send("normal"));
            error(409, () -> f.garden.claimEnvelope(viewer, fourth, "fourth"));
            Assert.assertEquals(f.wallet(2).getLong("balance"), 153L);
            Assert.assertEquals(f.garden.envelopeDetail(viewer, fourth).getInt("claimedToday"), 3);
        } finally {
            AccountCredentialVersions.clear();
        }
    }

    @Test
    public void sectAndDailyLimits() throws Exception {
        try (final var f = new Fixture()) {
            final String id = f.act(1, "envelope-send", send("sect"));
            final var target = new JSONObject().put("id", id);
            error(403, () -> f.garden.state(f.actor(2), "envelope", 1, id));
            error(403, () -> f.act(2, "envelope-claim", target));
            sql(f.db, "UPDATE player SET guildNo='a' WHERE oId='2'");
            f.act(2, "envelope-claim", target);
            final var detail = f.garden.state(f.actor(2), "envelope", 1, id).getJSONObject("detail");
            Assert.assertEquals(detail.getInt("received") + detail.getInt("remainingAmount"), 102);
            for (String kind : List.of("lucky", "festival")) {
                f.act(2, "envelope-claim", new JSONObject().put("id", f.act(1, "envelope-send", send(kind))));
            }
            final var extra = new JSONObject().put("id", f.act(1, "envelope-send", send("normal")));
            error(409, () -> f.act(2, "envelope-claim", extra));
            f.time += 86400000L;
            error(409, () -> f.act(2, "envelope-claim", extra));
            f.act(2, "envelope-claim", new JSONObject().put("id", f.act(1, "envelope-send", send("normal"))));
            error(409, () -> f.act(1, "envelope-send", send("normal")));
        }
    }
}
