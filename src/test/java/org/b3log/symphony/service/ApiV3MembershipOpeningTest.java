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
import org.b3log.latke.util.Ids;
import org.b3log.symphony.cache.MembershipCache;
import org.b3log.symphony.repository.*;
import org.b3log.symphony.util.ApiV3MembershipDto;
import org.b3log.symphony.util.ApiV3MembershipOpeningInputs;
import org.json.JSONObject;
import org.testng.Assert;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Properties;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** SQLite 运行实际会员、扣款和幂等事务，以仓库适配层替代线上数据库。 */
public class ApiV3MembershipOpeningTest {
    private static final long START = Instant.parse("2026-03-07T18:30:00Z").toEpochMilli();

    private static class Fixture extends ApiV3IdentityApplicationTest.Fixture {
        long clock = START;
        final ApiV3MembershipOpeningService opening = new ApiV3MembershipOpeningService() {
            protected long now() { return clock; }
            protected ZoneId zone() { return ZoneId.of("America/New_York"); }
        };

        Fixture() throws Exception {
            sql(db, "ALTER TABLE u ADD COLUMN userPoint INT DEFAULT 5000");
            sql(db, "ALTER TABLE u ADD COLUMN userUsedPoint INT DEFAULT 0");
            sql(db, "CREATE TABLE levels(oId TEXT PRIMARY KEY,lvCode TEXT,lvName TEXT,price INT,durationType TEXT,durationValue INT,benefits TEXT)");
            sql(db, "INSERT INTO levels VALUES('11','VIP1_MONTH','VIP1',3000,'月卡',30,?),('12','VIP1_YEAR','年度 VIP1',30000,'年卡',365,'{}')",
                    new JSONObject().put("bold", true).toString());
            sql(db, "CREATE TABLE members(oId TEXT PRIMARY KEY,userId TEXT UNIQUE,lvCode TEXT,state INT,expiresAt BIGINT,configJson TEXT,createdAt BIGINT,updatedAt BIGINT)");
            sql(db, "CREATE TABLE activations(oId TEXT PRIMARY KEY,userId TEXT,lvCode TEXT,price INT,durationType TEXT,durationValue INT,couponCode TEXT,configJson TEXT,createdAt BIGINT,updatedAt BIGINT)");
            sql(db, "CREATE TABLE transfers(oId TEXT PRIMARY KEY,fromId TEXT,toId TEXT,type INT,sum INT,sourceScene TEXT,sourceRequestId TEXT)");
            sql(db, "CREATE TABLE indexed(oId TEXT PRIMARY KEY,userId TEXT,rawId TEXT)");
            final var users = new UserRepository() {
                public String getName() { return "u"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
                public JSONObject getForUpdate(String id) throws RepositoryException {
                    return selectSQL("SELECT oId,userPoint,userUsedPoint FROM u WHERE oId=? FOR UPDATE", id).getFirst();
                }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE u SET userPoint=?,userUsedPoint=? WHERE oId=?", row.getInt("userPoint"), row.getInt("userUsedPoint"), id);
                }
            };
            final var transfers = new PointtransferRepository() {
                public String getName() { return "transfers"; }
                public boolean hasTransactionBegun() { return active(); }
                public Transaction beginTransaction() { return begin(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
                public String add(JSONObject row) throws RepositoryException {
                    final String id = Ids.genTimeMillisId();
                    sql(writer, "INSERT INTO transfers VALUES(?,?,?,?,?,?,?)", id, row.get("fromId"), row.get("toId"),
                            row.get("type"), row.get("sum"), row.get("sourceScene"), row.get("sourceRequestId"));
                    return id;
                }
            };
            final var points = new PointtransferMgmtService();
            inject(points, "userRepository", users);
            inject(points, "pointtransferRepository", transfers);
            inject(opening, "users", users);
            inject(opening, "transfers", transfers);
            inject(opening, "points", points);
            inject(opening, "transferIndex", new PointtransferRedcRepository() {
                public String getName() { return "indexed"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            });
            inject(opening, "levels", new MembershipLevelRepository() {
                public String getName() { return "levels"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            });
            inject(opening, "memberships", new MembershipRepository() {
                public String getName() { return "members"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            });
            inject(opening, "activations", new MembershipActivationRepository() {
                public String getName() { return "activations"; }
            });
            inject(opening, "requests", ApiV3QqSettingsTest.field(service, ApiV3IdentityApplicationService.class, "requests"));
            inject(opening, "cache", new MembershipCache());
        }

        JSONObject open(JSONObject body, String key) throws Exception {
            return opening.open("1", ApiV3MembershipOpeningInputs.parse(body), key);
        }

        int balance() throws Exception {
            return rows(db, "SELECT userPoint FROM u WHERE oId='1'").getFirst().getInt("userPoint");
        }
    }

    private static JSONObject day() { return new JSONObject().put("levelId", "11").put("trialDays", 1); }

    public static void main(String[] args) throws Exception {
        final var p = new Properties();
        p.setProperty("runtimeDatabase", "NONE");
        p.setProperty("runtimeCache", "LOCAL_LRU");
        p.setProperty("contextPath", "");
        Latkes.setLatkeProps(p);
        Latkes.setLocalProps(p);
        try (final var f = new Fixture()) {
            for (final var invalid : List.of(0, 2, 8, 7.1, "1", false, JSONObject.NULL))
                error(422, () -> f.open(day().put("trialDays", invalid), "invalid"));
            error(422, () -> f.open(day().put("levelId", "12"), "annual"));
            error(422, () -> f.open(day().put("couponCode", "TESTONLY"), "coupon"));
            Assert.assertEquals(f.count("receipt"), 0);
            f.writeFault = "INSERT INTO `activations`";
            error(503, () -> f.open(day(), "daily"));
            Assert.assertEquals(f.balance(), 5000);
            Assert.assertEquals(f.count("members"), 0);
            Assert.assertEquals(f.count("transfers"), 0);
            f.writeFault = "";
            final var first = f.open(day(), "daily");
            Assert.assertEquals(first.getLong("expiresAt"), START + 86_400_000L);
            Assert.assertEquals(first.getString("levelCode"), "VIP1_MONTH");
            Assert.assertEquals(first.getInt("paidPoints"), 128);
            Assert.assertTrue(first.similar(f.open(day(), "daily")));
            final var week = day().put("trialDays", 7);
            error(409, () -> f.open(week, "daily"));
            error(409, () -> f.open(week, "weekly"));
            Assert.assertEquals(f.balance(), 4872);
            Assert.assertEquals(f.count("indexed"), 2);
            final var current = rows(f.db, "SELECT * FROM members").getFirst();
            f.clock = first.getLong("expiresAt");
            Assert.assertTrue(ApiV3MembershipDto.membership(current, f.clock - 1).getJSONObject("config").getBoolean("bold"));
            Assert.assertFalse(ApiV3MembershipDto.membership(current, f.clock).getBoolean("active"));
            final var second = f.open(week, "weekly");
            Assert.assertEquals(second.getInt("paidPoints"), 896);
            Assert.assertEquals(second.getLong("expiresAt"), f.clock + 7L * 86_400_000L);
            Assert.assertTrue(first.similar(f.open(day(), "daily")));
            Assert.assertEquals(f.balance(), 3976);
            Assert.assertEquals(f.count("activations"), 2);
            Assert.assertEquals(f.count("transfers"), 2);
            Assert.assertEquals(f.count("indexed"), 4);
            Assert.assertEquals(rows(f.db, "SELECT durationValue FROM activations WHERE price=896").getFirst().getInt("durationValue"), 7);
            Assert.assertEquals(rows(f.db, "SELECT expiresAt FROM members").getFirst().getLong("expiresAt"), second.getLong("expiresAt"));
            System.out.println("PASS 体验卡时长、扣分、禁用券、拒绝重复、激活失败回滚与原键恢复");
        }
        try (final var f = new Fixture()) {
            final var normal = new JSONObject().put("levelId", "11");
            Assert.assertTrue(ApiV3MembershipOpeningInputs.parse(normal).normalized().similar(normal.put("couponCode", "")));
            final var receipt = f.open(normal, "month");
            Assert.assertEquals(receipt.getLong("expiresAt"), Instant.parse("2026-04-07T04:00:00Z").toEpochMilli());
            Assert.assertEquals(f.balance(), 2000);
            sql(f.db, "UPDATE members SET expiresAt=0");
            error(409, () -> f.open(day(), "permanent"));
            sql(f.db, "UPDATE members SET expiresAt=1");
            sql(f.db, "UPDATE u SET userPoint=127");
            error(409, () -> f.open(day(), "poor"));
            Assert.assertEquals(f.balance(), 127);
            System.out.println("PASS 旧命令摘要、自然月档跨夏令时、永久会员及余额不足");
        }
    }
}
