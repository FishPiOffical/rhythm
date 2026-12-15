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
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.CultivationWorldGuildRepository;
import org.b3log.symphony.repository.GameWalletLedgerRepository;
import org.b3log.symphony.repository.GameWalletRepository;
import org.b3log.symphony.repository.GardenShowcaseRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Properties;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 用独立 SQLite 覆盖现有宗门和车库、钱包流水及展示进度的事务边界。 */
public class GardenShowcaseTest {
    private static Fixture setup() throws Exception {
        final var properties = new Properties();
        properties.setProperty("runtimeDatabase", "NONE");
        properties.setProperty("contextPath", "");
        Latkes.setLatkeProps(properties);
        Latkes.setLocalProps(properties);
        return new Fixture();
    }

    private static class Fixture extends F {
        private final GardenShowcaseService service = new GardenShowcaseService();
        private boolean failContribution;

        Fixture() throws Exception {
            sql(db, "CREATE TABLE player(oId TEXT PRIMARY KEY,guildNo TEXT)");
            sql(db, "INSERT INTO player VALUES('1','90'),('2','90')");
            sql(db, "CREATE TABLE guild(oId TEXT PRIMARY KEY,name TEXT,theme INT,members INT)");
            sql(db, "INSERT INTO guild VALUES('90','青竹',1,2)");
            sql(db, "CREATE TABLE garage(oId TEXT PRIMARY KEY,cars TEXT)");
            sql(db, "INSERT INTO garage VALUES('1','[\"punch\"]')");
            sql(db, "CREATE TABLE wallet(oId TEXT PRIMARY KEY,coins INT)");
            sql(db, "INSERT INTO wallet VALUES('1',15000),('2',9000)");
            sql(db, "CREATE TABLE ledger(actor TEXT,amount INT)");
            sql(db, "CREATE TABLE display(oId TEXT PRIMARY KEY,stateJson TEXT)");
            final GameWalletService wallet = new GameWalletService();
            inject(wallet, "wallets", new GameWalletRepository() {
                public boolean hasTransactionBegun() { return active(); }
                public String getName() { return "wallet"; }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q, a); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE wallet SET coins=? WHERE oId=?", row.getLong("coins"), id);
                }
            });
            inject(wallet, "ledger", new GameWalletLedgerRepository() {
                public String add(JSONObject row) throws RepositoryException {
                    sql(writer, "INSERT INTO ledger VALUES(?,?)", row.getString("userId"), row.getLong("coinDelta"));
                    return row.getString("oId");
                }
            });
            inject(service, "wallet", wallet);
            inject(service, "players", new CultivationPlayerRepository() {
                public String getName() { return "player"; }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q, a); }
            });
            inject(service, "guilds", new CultivationWorldGuildRepository() {
                public String getName() { return "guild"; }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q, a); }
            });
            inject(service, "garages", new ParkingGarageRepository() {
                public String getName() { return "garage"; }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q, a); }
            });
            inject(service, "showcase", new GardenShowcaseRepository() {
                public String getName() { return "display"; }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q, a); }
                public String add(JSONObject row) throws RepositoryException {
                    final String key = row.getString("oId");
                    if (failContribution && key.startsWith("contribution:")) throw new RepositoryException("test");
                    sql(writer, "INSERT INTO display VALUES(?,?)", key, row.getString("stateJson"));
                    return key;
                }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE display SET stateJson=? WHERE oId=?", row.getString("stateJson"), id);
                }
            });
        }

        void write(String actor, String action, JSONObject input) throws Exception {
            final var transaction = begin();
            try {
                service.apply(actor, action, input, NOW);
                transaction.commit();
            } finally {
                if (active()) transaction.rollback();
            }
        }

        void checkBalance(int balance, int entries) throws Exception {
            Assert.assertEquals(rows(db, "SELECT coins FROM wallet WHERE oId='1'").getFirst().getInt("coins"), balance);
            final var totals = rows(db, "SELECT COUNT(*) n,COALESCE(SUM(amount),0) delta FROM ledger WHERE actor='1'").getFirst();
            Assert.assertEquals(totals.getInt("n"), entries);
            Assert.assertEquals(totals.getInt("delta"), balance - 15000);
        }
    }

    @Test
    public void sectDonation() throws Exception {
        try (var f = setup()) {
            final var input = new JSONObject().put("guildId", "90").put("project", "gate").put("amount", 8000);
            f.failContribution = true;
            Assert.expectThrows(RepositoryException.class, () -> f.write("1", "sect-donate", input));
            Assert.assertEquals(f.service.state("1", "sect", NOW).getInt("total"), 0);
            f.checkBalance(15000, 0);
            f.failContribution = false;
            f.write("1", "sect-donate", input);
            error(409, () -> f.write("2", "sect-donate", input));
            f.write("2", "sect-donate", input.put("amount", 2000));
            error(409, () -> f.write("1", "sect-donate", input));
            final var state = f.service.state("1", "sect", NOW);
            Assert.assertEquals(state.getInt("total"), 10000);
            Assert.assertEquals(state.getInt("mine"), 8000);
            Assert.assertEquals(f.service.state("2", "sect", NOW).getInt("mine"), 2000);
            sql(f.db, "UPDATE player SET guildNo=NULL WHERE oId='1'");
            error(409, () -> f.write("1", "sect-donate", input.put("project", "hall")));
            Assert.assertTrue(f.service.state("1", "sect", NOW).isNull("guild"));
            f.checkBalance(7000, 1);
        }
    }

    @Test
    public void garagePurchase() throws Exception {
        try (var f = setup()) {
            final var buy = new JSONObject().put("item", "custom").put("price", 6666);
            error(409, () -> f.write("2", "garage-buy", buy));
            error(409, () -> f.write("1", "garage-buy", new JSONObject(buy.toString()).put("price", 1)));
            f.write("1", "garage-buy", buy);
            error(409, () -> f.write("1", "garage-buy", buy));
            error(409, () -> f.write("1", "garage-buy", new JSONObject().put("item", "legend").put("price", 58888)));
            final var equip = new JSONObject().put("item", "custom").put("enabled", true);
            error(422, () -> f.write("1", "garage-equip", equip.put("plate", "<abc>")));
            f.write("1", "garage-equip", equip.put("plate", "FISH42"));
            final var state = f.service.state("1", "garage", NOW);
            Assert.assertEquals(state.getString("plate"), "FISH42");
            Assert.assertEquals(state.getJSONObject("equipped").getString("plate"), "custom");
            Assert.assertTrue(f.service.state("2", "garage", NOW).getJSONArray("owned").isEmpty());
            equip.remove("plate");
            f.write("1", "garage-equip", equip.put("enabled", false));
            Assert.assertTrue(f.service.state("1", "garage", NOW).getJSONObject("equipped").isEmpty());
            f.checkBalance(8334, 1);
        }
    }
}
