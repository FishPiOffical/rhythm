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
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.FarmRepository;
import org.b3log.symphony.repository.FollowRepository;
import org.b3log.symphony.repository.GameWalletLedgerRepository;
import org.b3log.symphony.repository.GameWalletRepository;
import org.b3log.symphony.repository.UserRepository;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 当前账号、第一方权限、回执、农场和钱包共用一间临时 SQLite 库。 */
class TownFixture extends F {
    static final long DAY = 86_400_000L;
    long time = GardenWalletService.start(LocalDate.parse("2026-12-21"));
    boolean failReceipt;
    final FarmService farm = new FarmService();
    final GameWalletService wallet = new GameWalletService();
    final TownTransactions transactions = new TownTransactions() {
        protected long now() { return time; }
    };

    static void initialize() {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
    }

    String insert(String table, JSONObject row) throws RepositoryException {
        final String[] fields = row.keySet().toArray(String[]::new);
        sql(writer, "INSERT INTO " + table + " (" + String.join(",", fields) + ") VALUES ("
                + String.join(",", Collections.nCopies(fields.length, "?")) + ")",
                Arrays.stream(fields).map(row::get).toArray());
        return row.getString("oId");
    }

    TownFixture() throws Exception {
        sql(db, "UPDATE tokens SET scope='profile.read settings.write' WHERE oId='102'");
        sql(db, "ALTER TABLE u ADD COLUMN userName TEXT DEFAULT '小鱼'");
        sql(db, "ALTER TABLE u ADD COLUMN userNickname TEXT DEFAULT ''");
        sql(db, "CREATE TABLE follow(followerId TEXT,followingId TEXT,followingType INT)");
        sql(db, "CREATE TABLE receipt(oId TEXT PRIMARY KEY,userId TEXT,operation TEXT,requestHash TEXT,responseJson TEXT,createdAt BIGINT)");
        sql(db, "CREATE TABLE farm(oId TEXT PRIMARY KEY,visitable INT,stateJson TEXT)");
        sql(db, "CREATE TABLE wallet(oId TEXT PRIMARY KEY,coins BIGINT)");
        sql(db, "CREATE TABLE ledger(oId TEXT PRIMARY KEY,userId TEXT,operation TEXT,coinDelta INT,referenceId TEXT,createdAt BIGINT)");
        inject(transactions, "requests", new ApiV3RequestRepository() {
            public Transaction beginTransaction() { return begin(); }
            public boolean hasTransactionBegun() { return active(); }
            public JSONObject getForUpdate(String id) throws RepositoryException {
                final var found = selectSQL("SELECT * FROM receipt WHERE oId=? FOR UPDATE", id);
                return found.isEmpty() ? null : found.getFirst();
            }
            public String add(JSONObject r) throws RepositoryException { return insert("receipt", r); }
            public void update(String id, JSONObject r, String... fields) throws RepositoryException {
                if (failReceipt) throw new RepositoryException("模拟回执失败");
                sql(writer, "UPDATE receipt SET responseJson=? WHERE oId=?", r.getString("responseJson"), id);
            }
        });
        inject(transactions, "proofs", proof);
        inject(wallet, "wallets", new GameWalletRepository() {
            public String getName() { return "wallet"; }
            public boolean hasTransactionBegun() { return active(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            public String add(JSONObject row) throws RepositoryException { return insert("wallet", row); }
            public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                sql(writer, "UPDATE wallet SET coins=? WHERE oId=?", row.getLong("coins"), id);
            }
        });
        inject(wallet, "ledger", new GameWalletLedgerRepository() {
            public String getName() { return "ledger"; }
            public String add(JSONObject row) throws RepositoryException { return insert("ledger", row); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
        });
        inject(farm, "farms", new FarmRepository() {
            public String getName() { return "farm"; }
            public boolean hasTransactionBegun() { return active(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                return selectSQL(q.replace(" COLLATE utf8mb4_0900_ai_ci", ""), args);
            }
            public String add(JSONObject r) throws RepositoryException { return insert("farm", r); }
            public void update(String id, JSONObject r, String... fields) throws RepositoryException {
                sql(writer, "UPDATE farm SET visitable=?,stateJson=? WHERE oId=?", r.getInt("visitable"), r.getString("stateJson"), id);
            }
        });
        inject(farm, "users", new UserRepository() {
            public String getName() { return "u"; }
        });
        inject(farm, "follows", new FollowRepository() {
            public String getName() { return "follow"; }
        });
        inject(farm, "transactions", transactions);
        inject(farm, "wallet", wallet);
    }

    JSONObject second() { return new JSONObject().put("tokenId", "102").put("user", new JSONObject().put("oId", "2")); }
    JSONObject state() throws Exception { return farm.state(identity()); }
    JSONObject act(String action, JSONObject input) throws Exception {
        return farm.command(identity(), action, UUID.randomUUID().toString(), input.put("revision", state().getInt("revision")));
    }
    JSONObject stored() throws RepositoryException {
        return new JSONObject(selectSQL("SELECT stateJson FROM farm WHERE oId='1'").getFirst().getString("stateJson"));
    }
    void setData(JSONObject data) throws RepositoryException {
        sql(db, "UPDATE farm SET stateJson=? WHERE oId='1'", data.toString());
    }
}
