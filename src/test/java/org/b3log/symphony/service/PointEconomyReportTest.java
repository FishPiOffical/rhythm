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

import org.b3log.latke.repository.Transaction;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.HashMap;

public class PointEconomyReportTest {
    private static final long NOW = Instant.parse("2026-12-15T16:01:00Z").toEpochMilli();
    private static final long START = Instant.parse("2026-12-09T16:00:00Z").toEpochMilli();

    private static Connection database() throws Exception {
        final var db = DriverManager.getConnection("jdbc:sqlite::memory:");
        try (var ddl = db.createStatement()) {
            ddl.execute("CREATE TABLE ledger(oId TEXT PRIMARY KEY,time INTEGER,fromId TEXT,toId TEXT,type INTEGER,"
                    + "sum INTEGER,fromBalance INTEGER,toBalance INTEGER,sourceScene TEXT)");
            ddl.execute("CREATE TABLE users(userPoint INTEGER)");
        }
        return db;
    }

    @Test public void signedFlowsAndConsistentTimeWindow() throws Exception {
        try (var db = database(); var sql = db.createStatement()) {
            sql.execute("INSERT INTO users VALUES(-13),(-1),(0),(550)");
            sql.execute("INSERT INTO ledger VALUES"
                    + "('0'," + (START - 1) + ",'sys','private-A',9,1,0,1,''),"
                    + "('1'," + START + ",'sys','private-A',9,100000,0,100000,'admin.salary'),"
                    + "('2'," + START + ",'private-A','private-B',9,150,99850,150,''),"
                    + "('3'," + START + ",'sys','private-A',41,-10,0,99840,''),"
                    + "('4'," + START + ",'private-A','sys',55,14,99826,0,'game_payment'),"
                    + "('5'," + START + ",'sys','private-B',55,14,0,165,'game_refund'),"
                    + "('6'," + START + ",'sys','private-B',55,1,0,166,'game_reward'),"
                    + "('7'," + START + ",'sys','private-A',9,2,0,99828,'private-free-text'),"
                    + "('8'," + NOW + ",'sys','private-B',44,0,0,166,''),"
                    + "('9'," + (NOW + 1) + ",'sys','private-A',9,7,0,1,'')");
            final JSONObject report = PointEconomyReport.read(db, "ledger", "users", 7, NOW);
            Assert.assertEquals(report.getString("startDate"), "2026-12-10");
            Assert.assertEquals(report.getString("endDate"), "2026-12-16");
            Assert.assertFalse(report.toString().contains("private"));
            final var totals = report.getJSONObject("totals");
            Assert.assertEquals(totals.getLong("count"), 8L);
            Assert.assertEquals(totals.getLong("issued"), 100017L);
            Assert.assertEquals(totals.getLong("recovered"), 24L);
            Assert.assertEquals(totals.getLong("net"), 99993L);
            Assert.assertEquals(totals.getLong("peer"), 150L);
            final var sources = new HashMap<String, Long>();
            for (Object row : report.getJSONArray("sources")) {
                final var source = (JSONObject) row;
                sources.put(source.getString("code"), source.getLong("net"));
            }
            Assert.assertEquals(sources.get("salary").longValue(), 100000L);
            Assert.assertEquals(sources.get("game_reward").longValue(), 1L);
            Assert.assertEquals(sources.get("game_payment").longValue(), -14L);
            Assert.assertEquals(sources.get("game_refund").longValue(), 14L);
            Assert.assertEquals(sources.get("mixed_transfer").longValue(), 2L);
            final var alerts = report.getJSONObject("alerts");
            Assert.assertEquals(alerts.getInt("negativeAccounts"), 2);
            Assert.assertEquals(alerts.getInt("negativeBalance"), -14);
            Assert.assertEquals(alerts.getInt("largeTransfers"), 1);
            Assert.assertEquals(alerts.getInt("balanceGaps"), 1);
        }
    }

    @Test public void paginationFrequencyBoundariesAndWideAmounts() throws Exception {
        try (var db = database(); var sql = db.createStatement()) {
            sql.execute("WITH RECURSIVE seq(i) AS (VALUES (1) UNION ALL SELECT i+1 FROM seq WHERE i<4100)"
                    + " INSERT INTO ledger SELECT printf('%05d',i)," + START + ",'alice','sys',17,1,4100-i,0,'admin.penalty' FROM seq");
            sql.execute("WITH RECURSIVE seq(i) AS (VALUES (1) UNION ALL SELECT i+1 FROM seq WHERE i<30)"
                    + " INSERT INTO ledger SELECT printf('b%05d',i)," + START + "+CASE WHEN i=30 THEN 60000 ELSE 0 END,"
                    + "'bob','sys',17,1,30-i,0,'legacy.adjust' FROM seq");
            sql.execute("INSERT INTO ledger VALUES('x'," + NOW + ",'sys','a',61,2147483647,0,2147483647,''),"
                    + "('y'," + NOW + ",'sys','b',62,2147483647,0,2147483647,''),"
                    + "('z'," + NOW + ",'sys','c',63,1,0,1,'')");
            final var report = PointEconomyReport.read(db, "ledger", "users", 7, NOW);
            Assert.assertEquals(report.getJSONObject("totals").getLong("issued"), 4294967295L);
            Assert.assertEquals(report.getJSONObject("totals").getInt("count"), 4133);
            Assert.assertEquals(report.getJSONObject("alerts").getInt("highFrequencyAccounts"), 1);
            Assert.assertEquals(report.getJSONObject("alerts").getInt("balanceGaps"), 0);
            Assert.assertEquals(report.getJSONArray("sources").length(), 5);
        }
    }

    @Test public void requireAdministratorBeforeReadingAnyLedger() throws Exception {
        final var service = new ApiV3AdminPointEconomyService();
        final var admin = new ApiV3AdminService() {
            boolean active;
            @Override Transaction begin() {
                active = true;
                return new Transaction() {
                    public String getId() { return "test"; }
                    public boolean isActive() { return active; }
                    public void commit() { throw new AssertionError(); }
                    public void rollback() { active = false; }
                };
            }
            @Override AuthorizedActor authorizeInCurrentTransaction(final JSONObject identity, final String scope,
                    final String permission, final boolean adminOnly) {
                Assert.assertTrue(active && adminOnly);
                Assert.assertEquals(scope, "profile.read");
                Assert.assertEquals(permission, "menuAdmin");
                throw ApiV3Requests.forbidden();
            }
        };
        final var field = service.getClass().getDeclaredField("admin");
        field.setAccessible(true);
        field.set(service, admin);
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class, () -> service.report(null, 7)).status, 403);
        Assert.assertFalse(admin.active);
        Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class, () -> service.report(null, 31)).status, 422);
    }
}
