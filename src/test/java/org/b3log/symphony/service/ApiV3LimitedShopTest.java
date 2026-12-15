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
import org.b3log.symphony.repository.AppearancePurchaseRepository;
import org.b3log.symphony.repository.LimitedAppearanceRepository;
import org.json.JSONObject;
import org.testng.Assert;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3QqSettingsTest.field;
import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 复用临时 SQLite 和基金测试适配层，走真实的令牌鉴权、扣款、授权、分账、回执与严格根事务。 */
public class ApiV3LimitedShopTest {
    private static final long DAY = 86_400_000L;
    private static final String FRAME = "night-voyage";
    private static final String COVER = "aquarium";
    private static final String MEDAL = "moonrise";
    private static final String BEACON = "lighthouse";

    private static class Fixture extends CommunityFundTest.Fixture {
        long clock = NOW;
        final ApiV3LimitedShopService limited = new ApiV3LimitedShopService() {
            protected long now() {
                return clock;
            }
        };

        Fixture() throws Exception {
            sql(db, "ALTER TABLE u ADD COLUMN userNickname TEXT DEFAULT '友人'");
            sql(db, "UPDATE u SET userPoint=300000");
            sql(db, "CREATE TABLE rights(oId TEXT PRIMARY KEY,userId TEXT,productId TEXT,expiresAt BIGINT,"
                    + "equipped INT,updatedAt BIGINT,UNIQUE(userId,productId))");
            sql(db, "INSERT INTO rights VALUES('lighthouse','','lighthouse',0,0,0)");
            sql(db, "CREATE TABLE purchase(oId TEXT PRIMARY KEY,userId TEXT,productId TEXT,days INT,"
                    + "paidPoints INT,expiresAt BIGINT,transferId TEXT,createdAt BIGINT)");
            inject(limited, "rights", new LimitedAppearanceRepository() {
                public String getName() { return "rights"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return selectSQL(q, args);
                }
            });
            inject(limited, "purchases", new AppearancePurchaseRepository() {
                public String add(JSONObject row) throws RepositoryException {
                    sql(writer, "INSERT INTO purchase VALUES(?,?,?,?,?,?,?,?)", row.getString("oId"), row.getString("userId"),
                            row.getString("productId"), row.getInt("days"), row.getInt("paidPoints"), row.getLong("expiresAt"),
                            row.getString("transferId"), row.getLong("createdAt"));
                    return row.getString("oId");
                }
            });
            for (String name : List.of("requests", "users", "points", "transferIndex")) {
                inject(limited, name, field(transfers, ApiV3PointTransferService.class, name));
            }
            inject(limited, "proofs", proof);
            inject(limited, "fund", fund);
        }

        JSONObject buy(String product, String key) throws Exception {
            return limited.buy(identity(), order(product), key);
        }

        JSONObject equip(String product, boolean equipped, String key) throws Exception {
            return limited.equip(identity(), choice(product, equipped), key);
        }

        JSONObject product(String id) throws Exception {
            final var items = limited.inventory(identity()).getJSONArray("list");
            Assert.assertEquals(items.length(), 4);
            for (int i = 0; i < items.length(); i++) {
                if (items.getJSONObject(i).getString("productId").equals(id)) return items.getJSONObject(i);
            }
            throw new AssertionError(id);
        }

        int balance() throws Exception {
            return limited.inventory(identity()).getInt("balance");
        }
    }

    private static JSONObject order(String product) {
        return new JSONObject().put("productId", product).put("revision", 1);
    }

    private static JSONObject choice(String product, boolean equipped) {
        return new JSONObject().put("productId", product).put("equipped", equipped);
    }

    public static void main(String[] args) throws Exception {
        final var p = new Properties();
        p.setProperty("runtimeDatabase", "NONE");
        p.setProperty("runtimeCache", "LOCAL_LRU");
        p.setProperty("contextPath", "");
        Latkes.setLatkeProps(p);
        Latkes.setLocalProps(p);
        guard();
        rentals();
        medal();
        sponsorship();
        pointFlows();
        rollback();
    }

    private static void guard() throws Exception {
        try (var f = new Fixture()) {
            error(403, () -> f.limited.inventory(null));
            error(403, () -> f.limited.buy(identity().put("tokenId", "101"), order(FRAME), "third"));
            error(403, () -> f.limited.buy(identity().put("tokenId", "102"), order(FRAME), "other"));
            error(409, () -> f.limited.buy(identity(), order(COVER).put("revision", 2), "stale"));
            error(422, () -> f.limited.buy(identity(), order(COVER).put("price", 1), "price"));
            error(422, () -> f.limited.buy(identity(), order(COVER).put("revision", 1.01), "fraction"));
            error(422, () -> f.limited.buy(identity(), order(COVER).put("days", 1), "daily"));
            error(422, () -> f.buy("unknown", "x"));
            error(422, () -> f.limited.equip(identity(), choice(MEDAL, true).put("equipped", "true"), "bad"));
            error(422, () -> f.equip(BEACON, true, "sponsor"));
            error(403, () -> f.equip(FRAME, true, "wear"));
            sql(f.db, "UPDATE u SET userPoint=9999");
            error(409, () -> f.buy(FRAME, "poor"));
            Assert.assertEquals(f.balance(), 9999);
            Assert.assertEquals(f.count("ledger"), 0);
            Assert.assertEquals(f.count("receipt"), 0);
        }
        System.out.println("PASS 第一方账号、越权、报价、字段白名单、资格和余额检查");
    }

    private static void rentals() throws Exception {
        try (var f = new Fixture()) {
            for (final String item : List.of(FRAME, COVER)) {
                f.clock = NOW;
                final var receipt = f.buy(item, item);
                Assert.assertEquals(receipt.getLong("expiresAt"), NOW + 90 * DAY);
                Assert.assertEquals(receipt.getInt("paidPoints"), item.equals(FRAME) ? 10000 : 20000);
                Assert.assertTrue(receipt.similar(f.buy(item, item)));
                Assert.assertFalse(f.product(item).getBoolean("equipped"));
                final var wear = f.equip(item, true, item);
                f.clock += DAY;
                final var renewal = f.buy(item, item + ":renew");
                Assert.assertEquals(renewal.getLong("expiresAt"), NOW + 180 * DAY);
                Assert.assertTrue(f.product(item).getBoolean("equipped"));
                f.equip(item, false, item + ":off");
                Assert.assertTrue(wear.similar(f.equip(item, true, item)));
                Assert.assertFalse(f.product(item).getBoolean("equipped"));
                f.equip(item, true, item + ":again");
                f.clock = renewal.getLong("expiresAt");
                Assert.assertFalse(f.product(item).getBoolean("owned"));
                Assert.assertFalse(f.product(item).getBoolean("equipped"));
                error(403, () -> f.equip(item, true, item + ":expired"));
                f.clock += DAY;
                Assert.assertEquals(f.buy(item, item + ":restart").getLong("expiresAt"), f.clock + 90 * DAY);
                Assert.assertFalse(f.product(item).getBoolean("equipped"));
            }
            error(409, () -> f.buy(COVER, FRAME));
            Assert.assertEquals(f.balance(), 210000);
            Assert.assertEquals(f.count("purchase"), 6);
            Assert.assertEquals(f.count("ix"), 6);
            Assert.assertEquals(f.count("entries"), 0);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM ledger WHERE type=57 AND dataId LIKE '续期外观%'"), 2);
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.buy(FRAME, FRAME));
            error(403, () -> f.equip(FRAME, true, FRAME));
        }
        System.out.println("PASS 租期、佩戴、续期、到期边界与续购，回放不覆盖后续选择且重验凭据");
    }

    private static void medal() throws Exception {
        try (var f = new Fixture()) {
            final var receipt = f.buy(MEDAL, "medal");
            Assert.assertEquals(receipt.getLong("expiresAt"), 0L);
            Assert.assertEquals(receipt.getInt("paidPoints"), 50000);
            Assert.assertEquals(f.product(MEDAL).getInt("days"), 0);
            Assert.assertTrue(f.product(MEDAL).getBoolean("equipped"));
            f.equip(MEDAL, false, "hide");
            f.clock += DAY * 3650;
            Assert.assertTrue(f.product(MEDAL).getBoolean("owned"));
            Assert.assertFalse(f.product(MEDAL).getBoolean("equipped"));
            Assert.assertTrue(new JSONObject(receipt.toString()).similar(f.buy(MEDAL, "medal")));
            error(409, () -> f.buy(MEDAL, "duplicate"));
            f.equip(MEDAL, true, "show");
            Assert.assertTrue(f.product(MEDAL).getBoolean("equipped"));
            Assert.assertEquals(f.balance(), 250000);
            Assert.assertEquals(f.count("ledger"), 1);
            Assert.assertEquals(f.count("entries"), 0);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM ledger WHERE dataId LIKE '%永久%'"), 1);
        }
        System.out.println("PASS 永久勋章禁止重复购买，隐藏后仍属于本人");
    }

    private static void sponsorship() throws Exception {
        try (var f = new Fixture()) {
            final var other = ApiV3IdentityApplicationTest.reviewer();
            Assert.assertTrue(new JSONObject(f.limited.lighthouse().toString()).get("lighthouse") == JSONObject.NULL);
            final var purchase = f.buy(BEACON, "sponsor");
            final long end = NOW + DAY * 7;
            Assert.assertEquals(purchase.getLong("expiresAt"), end);
            Assert.assertTrue(f.product(BEACON).getBoolean("equipped"));
            final var seat = f.limited.inventory(other).getJSONObject("lighthouse");
            Assert.assertEquals(seat.keySet(), Set.of("userId", "userName", "userNickname", "expiresAt"));
            Assert.assertTrue(seat.similar(f.limited.lighthouse().getJSONObject("lighthouse")));
            Assert.assertEquals(seat.getString("userId"), "1");
            error(409, () -> f.buy(BEACON, "another"));
            error(409, () -> f.limited.buy(other, order(BEACON), "other"));
            Assert.assertEquals(f.val("SELECT userPoint n FROM u WHERE oId='2'"), 300000);
            Assert.assertEquals(f.balance(), 200000);
            sql(f.db, "UPDATE u SET userStatus=4 WHERE oId='1'");
            final var masked = f.limited.lighthouse().getJSONObject("lighthouse");
            Assert.assertEquals(masked.getString("userId") + masked.getString("userName") + masked.getString("userNickname"), "");
            error(409, () -> f.limited.buy(other, order(BEACON), "occupied"));
            sql(f.db, "UPDATE u SET userStatus=0 WHERE oId='1'");
            final var report = f.fund.report(f.identity);
            Assert.assertEquals(report.getInt("received"), 100000);
            Assert.assertEquals(report.getInt("burned"), 50000);
            Assert.assertEquals(report.getInt("taskAvailable"), 30000);
            Assert.assertEquals(report.getInt("rewardAvailable"), 20000);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM entries e JOIN purchase p ON p.oId=e.referenceId "
                    + "JOIN ledger l ON l.oId=e.transferId WHERE e.kind='lighthouse' AND l.sourceScene='limited.buy' "
                    + "AND p.transferId=l.oId AND l.dataId LIKE '赞助%' AND l.sum=e.amount AND e.amount=p.paidPoints"), 1);
            f.clock = end;
            Assert.assertTrue(f.limited.lighthouse().isNull("lighthouse"));
            f.limited.buy(other, order(BEACON), "next");
            Assert.assertTrue(purchase.similar(f.buy(BEACON, "sponsor")));
            Assert.assertEquals(f.limited.lighthouse().getJSONObject("lighthouse").getString("userId"), "2");
            Assert.assertFalse(f.product(BEACON).getBoolean("owned"));
            Assert.assertEquals(f.count("rights"), 1);
            Assert.assertEquals(f.count("entries"), 2);
            Assert.assertEquals(f.fund.report(f.identity).getInt("received"), 200000);
        }
        System.out.println("PASS 全站单席、赞助人展示边界、到期交接、赞助流水和基金原子分账");
    }

    private static void pointFlows() throws Exception {
        try (var f = new Fixture()) {
            f.clock = System.currentTimeMillis();
            for (final String product : List.of(FRAME, COVER, MEDAL, BEACON)) {
                f.buy(product, product);
                f.clock++;
            }
            final var award = new JSONObject().put("userId", "2").put("referenceId", "91")
                    .put("kind", "task").put("amount", 30000);
            f.fund.pay(f.identity, "answer", award);
            award.put("referenceId", "82").put("kind", "quality").put("amount", 20000);
            f.fund.pay(f.identity, "quality", award);
            final var fund = f.fund.report(f.identity);
            Assert.assertEquals(fund.getInt("taskAvailable") + fund.getInt("rewardAvailable"), 0);
            final var report = PointEconomyReport.read(f.db, "ledger", "u", 7, Math.max(f.clock, System.currentTimeMillis()));
            final var totals = report.getJSONObject("totals");
            Assert.assertEquals(totals.getInt("recovered"), 180000);
            Assert.assertEquals(totals.getInt("issued"), 50000);
            Assert.assertEquals(totals.getInt("net"), -130000);
            Assert.assertEquals(totals.getInt("peer"), 0);
            Assert.assertEquals(report.getJSONObject("alerts").getInt("balanceGaps"), 0);
            final var sources = new HashMap<String, Integer>();
            for (final Object raw : report.getJSONArray("sources")) {
                final JSONObject row = (JSONObject) raw;
                sources.put(row.getString("code"), row.getInt("net"));
            }
            Assert.assertEquals(sources, Map.of("purchase", -180000, "fund_award", 50000));
        }
        System.out.println("PASS 四项购买与两类基金实际发放分别计收支，报表净回收 130000 分");
    }

    private static void rollback() throws Exception {
        try (var f = new Fixture()) {
            for (final String step : List.of("INSERT INTO `ix`", "UPDATE `rights`", "INSERT INTO purchase",
                    "INSERT INTO `entries`", "UPDATE `funds`", "UPDATE receipt")) {
                f.writeFault = step;
                Assert.expectThrows(RepositoryException.class, () -> f.buy(BEACON, "retry"));
                f.writeFault = "";
                Assert.assertEquals(f.balance(), 300000);
                Assert.assertTrue(f.limited.lighthouse().isNull("lighthouse"));
                for (final String table : List.of("ledger", "ix", "purchase", "entries", "funds", "receipt")) {
                    Assert.assertEquals(f.count(table), 0);
                }
            }
            f.fault = "ack";
            Assert.expectThrows(IllegalStateException.class, () -> f.buy(BEACON, "retry"));
            f.fault = "";
            final var recovered = f.buy(BEACON, "retry");
            Assert.assertEquals(f.balance(), 200000);
            Assert.assertEquals(f.count("purchase"), 1);
            Assert.assertEquals(f.count("entries"), 1);
            Assert.assertEquals(f.count("receipt"), 1);
            Assert.assertEquals(recovered.getInt("paidPoints"), 100000);
        }
        System.out.println("PASS 多阶段故障整体回滚，提交应答丢失后同键恢复不重复扣款");
    }
}
