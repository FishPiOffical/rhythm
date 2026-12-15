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
import org.b3log.symphony.repository.*;
import org.b3log.symphony.util.*;
import org.b3log.symphony.model.PointtransferSource;
import org.json.JSONObject;
import org.testng.Assert;
import java.util.*;
import java.util.concurrent.Callable;
import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 隔离 SQLite 覆盖真实事务；积分适配器只模拟余额和流水落库，不访问真实账号。 */
public class ApiV3AppearanceShopTest {
    static class Fixture extends ApiV3ChatAppearanceTest.Fixture {
        long clock = NOW;
        boolean failIndex;
        final ApiV3AppearanceShopService shop = new ApiV3AppearanceShopService() {
            protected long now() { return clock; }
        };
        Fixture() throws Exception {
            sql(db, "ALTER TABLE u ADD COLUMN userPoint INTEGER DEFAULT 10000");
            sql(db, "CREATE TABLE product(oId TEXT PRIMARY KEY,price7 INT,price30 INT,enabled INT,revision BIGINT)");
            sql(db, "CREATE TABLE entitlement(oId TEXT PRIMARY KEY,userId TEXT,productId TEXT,expiresAt BIGINT,equipped INT,updatedAt BIGINT,UNIQUE(userId,productId))");
            sql(db, "CREATE TABLE purchase(oId TEXT PRIMARY KEY,userId TEXT,productId TEXT,days INT,paidPoints INT,expiresAt BIGINT,transferId TEXT,createdAt BIGINT)");
            sql(db, "CREATE TABLE transfers(oId TEXT PRIMARY KEY,paid INT)");
            sql(db, "CREATE TABLE transfer_index(oId TEXT PRIMARY KEY,userId TEXT,rawId TEXT)");
            for (var item : ApiV3AppearanceCatalog.PRODUCTS) {
                final int price7 = item.vipIncluded() ? (item.kind().equals("frame") ? 128 : 256) : item.noMonthlyPlan() ? 128 : 1024;
                sql(db, "INSERT INTO product VALUES(?,?,?,1,1)", item.id(), price7, item.noMonthlyPlan() ? 0 : 3584);
            }
            inject(shop, "products", new AppearanceProductRepository() {
                public String getName() { return "product"; }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q,a); }
            });
            inject(shop, "entitlements", new AppearanceEntitlementRepository() {
                public String getName() { return "entitlement"; }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q,a); }
                public String add(JSONObject row) throws RepositoryException { return insert("entitlement",row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException { modify("entitlement",id,row,fields); }
            });
            inject(shop, "purchases", new AppearancePurchaseRepository() {
                public String add(JSONObject row) throws RepositoryException { return insert("purchase",row); }
            });
            inject(shop, "transferIndex", new PointtransferRedcRepository() {
                public String add(JSONObject row) throws RepositoryException {
                    if (failIndex) throw new RepositoryException("索引故障");
                    return insert("transfer_index",row);
                }
            });
            inject(shop, "users", new UserRepository() {
                public String getName() { return "u"; }
                public List<JSONObject> select(String q, Object... a) throws RepositoryException { return selectSQL(q,a); }
            });
            inject(shop, "points", new PointtransferMgmtService() {
                public <T> T executeWithTransferLocks(String actor,List<String> destinations,Callable<T> call) throws Exception { return call.call(); }
                public String transferInCurrentTransaction(String from,String to,int type,int sum,String data,long time,String memo,PointtransferSource source,boolean async) {
                    Assert.assertTrue(active()); Assert.assertFalse(async);
                    try {
                        sql(writer,"UPDATE u SET userPoint=userPoint-? WHERE oId=?",sum,from);
                        return insert("transfers",new JSONObject().put("oId",org.b3log.latke.util.Ids.genTimeMillisId()).put("paid",sum));
                    } catch (RepositoryException failure) { throw new IllegalStateException(failure); }
                }
            });
            inject(shop,"requests",ApiV3QqSettingsTest.field(service,ApiV3IdentityApplicationService.class,"requests"));
            inject(shop,"proofs",proof);
            inject(shop,"memberships",ApiV3QqSettingsTest.field(appearance,ApiV3ChatAppearanceService.class,"memberships"));
            inject(appearance,"shop",shop);
        }
        String insert(String table,JSONObject row) throws RepositoryException {
            Assert.assertTrue(active());
            final List<String> keys = new ArrayList<>(row.keySet());
            sql(writer,"INSERT INTO " + table + "("+String.join(",",keys)+") VALUES("+String.join(",",Collections.nCopies(keys.size(),"?"))+")",keys.stream().map(row::get).toArray());
            return row.getString("oId");
        }
        void modify(String table,String id,JSONObject row,String... fields) throws RepositoryException {
            Assert.assertTrue(active());
            final List<Object> args = new ArrayList<>();
            for (String field:fields) args.add(row.get(field));
            args.add(id);
            sql(writer,"UPDATE "+table+" SET "+String.join(",",Arrays.stream(fields).map(f->f+"=?").toList())+" WHERE oId=?",args.toArray());
        }
        int balance() throws Exception { return rows(db,"SELECT userPoint FROM u WHERE oId='1'").getFirst().getInt("userPoint"); }
    }
    static JSONObject purchase(String id) { return new JSONObject().put("productId",id).put("days",7).put("revision",1); }
    public static void main(String[] args) throws Exception {
        final Properties props = new Properties(); props.setProperty("runtimeDatabase","NONE"); props.setProperty("contextPath",""); Latkes.setLatkeProps(props); Latkes.setLocalProps(props);
        final String mount="mount-paipai-scooter";
        try(var f=new Fixture()) {
            Assert.assertEquals(f.shop.catalog(false).getJSONArray("list").length(),9);
            error(403,()->f.shop.equipMount(identity(),mount,"unowned"));
            final JSONObject first=f.shop.buy(identity(),purchase(mount),"buy");
            Assert.assertEquals(f.balance(),8976); Assert.assertEquals(f.count("purchase"),1);
            Assert.assertTrue(first.similar(f.shop.buy(identity(),purchase(mount),"buy")));
            Assert.assertEquals(f.balance(),8976);
            Assert.assertEquals(f.shop.inventory(identity()).getString("mountId"),"");
            f.shop.equipMount(identity(),mount,"equip");
            Assert.assertEquals(f.shop.inventory(identity()).getString("mountId"),"paipai-scooter");
            final JSONObject second=f.shop.buy(identity(),purchase(mount),"renew");
            Assert.assertEquals(second.getLong("expiresAt"),NOW+14*86400000L);
            Assert.assertEquals(f.count("entitlement"),1);
            f.clock=second.getLong("expiresAt");
            Assert.assertEquals(f.shop.inventory(identity()).getString("mountId"),"");
            Assert.assertTrue(f.shop.mounts(List.of("1"),f.clock).isEmpty());
            error(403,()->f.shop.equipMount(identity(),mount,"expired"));
            f.shop.buy(identity(),purchase(mount),"renew-expired");
            sql(f.db,"UPDATE product SET revision=2");
            error(409,()->f.shop.buy(identity(),purchase(mount),"stale"));
            sql(f.db,"UPDATE tokens SET state=1 WHERE oId='100'");
            error(403,()->f.shop.buy(identity(),purchase(mount),"buy"));
        }
        System.out.println("PASS 商城购买、同键恢复、续期、到期、未购买禁止装备、旧报价和凭据撤销");
        try(var f=new Fixture()) {
            f.failIndex=true;
            try { f.shop.buy(identity(),purchase(mount),"rollback"); Assert.fail("故障必须回滚"); } catch(RepositoryException expected) { }
            Assert.assertEquals(f.balance(),10000); Assert.assertEquals(f.count("purchase"),0); Assert.assertEquals(f.count("entitlement"),0); Assert.assertEquals(f.count("receipt"),0); Assert.assertEquals(f.count("transfers"),0);
            f.failIndex=false; f.shop.buy(identity(),purchase(mount),"rollback");
            Assert.assertEquals(f.balance(),8976); Assert.assertEquals(f.count("transfer_index"),2);
            sql(f.db,"UPDATE u SET userPoint=0"); error(409,()->f.shop.buy(identity(),purchase(mount),"poor"));
        }
        System.out.println("PASS 扣款后索引失败整体回滚，原键可恢复且余额不足不写权益");
        try(var f=new Fixture()) {
            error(403,()->f.appearance.update(identity(),ApiV3ChatAppearanceTest.input("sea-soda","none"),"not-owned"));
            f.shop.buy(identity(),purchase("bubble-sea-soda"),"bubble");
            f.appearance.update(identity(),ApiV3ChatAppearanceTest.input("sea-soda","none"),"wear");
            Assert.assertEquals(f.snapshot("10").getJSONObject("appearance").getString("bubbleId"),"sea-soda");
            f.clock=NOW+8*86400000L;
            Assert.assertEquals(f.snapshot("11").getJSONObject("appearance").getString("bubbleId"),"classic");
            Assert.assertEquals(f.projected("10").getJSONObject("appearance").getString("bubbleId"),"sea-soda");
        }
        final JSONObject user=new JSONObject().put("oId","1").put("userName","owner").put("userNickname","昵称").put("userStatus",0).put("userOnlineStatus",0);
        Assert.assertNotNull(ApiV3RealtimeService.chatMountNotice(user,ApiV3AppearanceCatalog.find(mount),NOW));
        user.put("userOnlineStatus",1);
        Assert.assertNotNull(ApiV3RealtimeService.chatMountNotice(user,ApiV3AppearanceCatalog.find(mount),NOW));
        user.remove("userOnlineStatus");
        Assert.assertNotNull(ApiV3RealtimeService.chatMountNotice(user,ApiV3AppearanceCatalog.find(mount),NOW));
        Assert.assertNull(ApiV3RealtimeService.chatMountNotice(user,null,NOW));
        user.put("userStatus",-1);
        Assert.assertNull(ApiV3RealtimeService.chatMountNotice(user,ApiV3AppearanceCatalog.find(mount),NOW));
        System.out.println("PASS 消息外观历史快照和到期回退、座驾独立于在线隐私");
        for (final String style : List.of("sakura-letter", "sakura-moon")) try (var f = new Fixture()) {
            final var catalog = f.shop.catalog(true).getJSONArray("list");
            Assert.assertEquals(catalog.length(), 13);
            Assert.assertFalse(catalog.toString().contains("夜樱雨"));
            final var sku = style.equals("sakura-letter") ? "night-sakura" : style;
            final var bubbleId = "bubble-" + sku;
            final var frameId = "frame-" + sku;
            final var bubble = catalog.toList().stream()
                    .filter(row -> row instanceof Map<?, ?> item && bubbleId.equals(item.get("id"))).findFirst().orElseThrow();
            Assert.assertEquals(((Map<?, ?>) bubble).get("vipIncluded"), true);
            final JSONObject selection = ApiV3ChatAppearanceTest.input(style, style);
            error(403, () -> f.appearance.update(identity(), selection, "no-night-permission"));
            error(409, () -> f.shop.buy(identity(), purchase(bubbleId).put("days", 30), "no-month"));
            final JSONObject rentedFrame = f.shop.buy(identity(), purchase(frameId), "rent-frame");
            Assert.assertEquals(rentedFrame.getInt("paidPoints"), 128);
            sql(f.db, "INSERT INTO member_data VALUES('1',1,?)", NOW + 86400000L);
            error(409, () -> f.shop.buy(identity(), purchase(bubbleId), "vip-no-charge"));
            Assert.assertTrue(rentedFrame.similar(f.shop.buy(identity(), purchase(frameId), "rent-frame")));
            Assert.assertEquals(f.balance(), 9872);
            if (style.equals("sakura-letter")) {
                sql(f.db, "INSERT INTO chat_appearance (oId,bubbleId,frameId,version,updatedAt) VALUES('1','night-sakura','night-sakura',1,?)", NOW);
                Assert.assertEquals(f.appearance.read(identity()).getString("frameId"), style);
                final JSONObject legacy = f.snapshot("11").put("appearance",
                        ApiV3ChatAppearanceTest.input("night-sakura", "night-sakura").put("version", 1));
                sql(f.db, "UPDATE chat_data SET content=? WHERE oId='11'", legacy.toString());
                Assert.assertEquals(f.projected("11").getJSONObject("appearance").getString("bubbleId"), "night-sakura");
                f.appearance.update(identity(), ApiV3ChatAppearanceTest.input("night-sakura", "night-sakura"), "legacy-client-selection");
            }
            f.appearance.update(identity(), selection, "wear-night-as-vip");
            Assert.assertEquals(f.balance(), 9872);
            Assert.assertEquals(f.snapshot("12").getJSONObject("appearance").getString("bubbleId"), style);
            f.clock = NOW + 86400000L;
            final JSONObject read = f.appearance.read(identity());
            Assert.assertEquals(read.getString("bubbleId"), "classic");
            Assert.assertEquals(read.getString("frameId"), style);
            final JSONObject purchase = f.shop.buy(identity(), purchase(bubbleId), "rent-bubble");
            Assert.assertEquals(purchase.getInt("paidPoints"), 256);
            final JSONObject renewed = f.shop.buy(identity(), purchase(bubbleId), "renew-bubble");
            Assert.assertEquals(renewed.getLong("expiresAt"), f.clock + 14 * 86400000L);
            f.appearance.update(identity(), selection, "wear-night-with-rental");
            f.clock = renewed.getLong("expiresAt");
            final JSONObject current = f.snapshot("13").getJSONObject("appearance");
            Assert.assertEquals(current.getString("bubbleId"), "classic");
            Assert.assertEquals(current.getString("frameId"), "none");
            final JSONObject history = f.projected("12").getJSONObject("appearance");
            Assert.assertEquals(history.getString("bubbleId"), style);
            Assert.assertEquals(history.getString("frameId"), style);
        }
        System.out.println("PASS 两款樱花周租、会员零扣款、旧款权益、幂等、到期及历史快照");
        redPacketSkins();
        dailyFrames();
    }

    private static void dailyFrames() throws Exception {
        try (final var f = new Fixture()) {
            final var list = f.shop.catalog(true, true).getJSONArray("list");
            for (int i = 0; i < list.length(); i++) {
                final var item = list.getJSONObject(i);
                if ("frame".equals(item.getString("kind"))) {
                    Assert.assertEquals(item.getInt("price1"), 50);
                } else {
                    Assert.assertFalse(item.has("price1"));
                    final var invalid = purchase(item.getString("id")).put("days", 1);
                    error(409, () -> f.shop.buy(identity(), invalid, "other-" + item.getString("id")));
                }
            }
            final var day = purchase("frame-tide").put("days", 1);
            final var first = f.shop.buy(identity(), day, "day");
            Assert.assertEquals(first.getLong("expiresAt"), NOW + 86_400_000L);
            Assert.assertTrue(first.similar(f.shop.buy(identity(), day, "day")));
            error(409, () -> f.shop.buy(identity(), purchase("frame-tide"), "day"));
            Assert.assertEquals(f.balance(), 9950);
            f.appearance.update(identity(), ApiV3ChatAppearanceTest.input("classic", "tide"), "wear");
            Assert.assertEquals(f.snapshot("10").getJSONObject("appearance").getString("frameId"), "tide");
            f.clock += 5000L;
            final var renewed = f.shop.buy(identity(), day, "renew-day");
            Assert.assertEquals(renewed.getLong("expiresAt"), NOW + 2 * 86_400_000L);
            f.clock = renewed.getLong("expiresAt");
            Assert.assertEquals(f.snapshot("11").getJSONObject("appearance").getString("frameId"), "none");
            Assert.assertEquals(f.projected("10").getJSONObject("appearance").getString("frameId"), "tide");
            f.clock += 1000L;
            final var newDay = f.shop.buy(identity(), day, "after-expiry");
            Assert.assertEquals(newDay.getLong("expiresAt"), f.clock + 86_400_000L);
            final var vipFrame = purchase("frame-night-sakura").put("days", 1);
            Assert.assertEquals(f.shop.buy(identity(), vipFrame, "sakura").getInt("paidPoints"), 50);
            sql(f.db, "INSERT INTO member_data VALUES('1',1,0)");
            error(409, () -> f.shop.buy(identity(), vipFrame, "included"));
            Assert.assertEquals(f.balance(), 9800);
        }
        System.out.println("PASS 头像框 24 小时租期、续期、原键恢复、到期回退、历史快照与会员免购");
    }

    private static void redPacketSkins() throws Exception {
        final List<String> styles = List.of("pet-momota", "pet-hexiaotun", "pet-yubingmiao", "sakura-letter", "sakura-moon");
        try (var f = new Fixture()) {
            Assert.assertEquals(f.shop.catalog(false, false).getJSONArray("list").length(), 9);
            Assert.assertEquals(f.shop.catalog(true, false).getJSONArray("list").length(), 13);
            Assert.assertEquals(f.shop.catalog(false, true).getJSONArray("list").length(), 14);
            final var catalog = f.shop.catalog(true, true).getJSONArray("list");
            Assert.assertEquals(catalog.length(), 18);
            for (String style : styles) {
                JSONObject item = null;
                for (int i = 0; i < catalog.length(); i++) {
                    final JSONObject row = catalog.getJSONObject(i);
                    if (("red-packet-" + style).equals(row.getString("id"))) item = row;
                }
                Assert.assertNotNull(item);
                Assert.assertEquals(item.getString("kind"), "redPacket");
                Assert.assertEquals(item.optBoolean("vipIncluded"), style.startsWith("sakura-"));
                Assert.assertEquals(item.getInt("price7"), style.startsWith("sakura-") ? 256 : 128);
                Assert.assertEquals(item.getInt("price30"), 0);
                error(409, () -> f.shop.buy(identity(), purchase("red-packet-" + style).put("days", 30), "month-" + style));
            }
            for (Object bad : List.of("night-sakura", "unpublished", "", 1, JSONObject.NULL)) {
                error(422, () -> ApiV3ChatAppearance.input(new JSONObject().put("redPacketSkinId", bad)));
                Assert.assertEquals(ApiV3AppearanceCatalog.redPacketSkin(bad), "classic");
            }
            error(422, () -> ApiV3ChatAppearance.input(new JSONObject().put("bubbleId", "classic").put("redPacketSkinId", "pet-momota")));
            final var pet = new JSONObject().put("redPacketSkinId", "pet-momota");
            error(403, () -> f.appearance.update(identity(), pet, "requires-rental"));
            final var bought = f.shop.buy(identity(), purchase("red-packet-pet-momota"), "pet-week");
            Assert.assertEquals(bought.getInt("paidPoints"), 128);
            Assert.assertTrue(bought.similar(f.shop.buy(identity(), purchase("red-packet-pet-momota"), "pet-week")));
            f.appearance.update(identity(), ApiV3ChatAppearanceTest.input("paipai-orange", "fishpond-blue"), "old-client");
            final var equipped = f.appearance.update(identity(), pet, "wear-pet");
            Assert.assertEquals(equipped.getString("redPacketSkinId"), "pet-momota");
            Assert.assertEquals(equipped.getString("bubbleId"), "paipai-orange");
            Assert.assertEquals(equipped.getString("frameId"), "fishpond-blue");
            Assert.assertEquals(f.appearance.update(identity(), ApiV3ChatAppearanceTest.input("classic", "none"), "old-client-2").getString("redPacketSkinId"), "pet-momota");
            final var tx = f.begin();
            try {
                Assert.assertEquals(f.appearance.snapshotInCurrentTransaction("1", true).getString("redPacketSkinId"), "pet-momota");
                Assert.assertFalse(f.appearance.snapshotInCurrentTransaction("1").has("redPacketSkinId"));
                tx.commit();
            } finally { if (tx.isActive()) tx.rollback(); }
            f.clock = bought.getLong("expiresAt");
            Assert.assertEquals(f.appearance.read(identity()).getString("redPacketSkinId"), "classic");
            Assert.assertEquals(f.appearance.update(identity(), ApiV3ChatAppearanceTest.input("fishpond-blue", "none"), "old-after-expiry").getString("redPacketSkinId"), "classic");
            Assert.assertTrue(f.appearance.update(identity(), pet, "wear-pet").similar(equipped));
            error(403, () -> f.appearance.update(identity(), pet, "expired-fresh-key"));
            sql(f.db, "INSERT INTO member_data VALUES('1',1,?)", f.clock + 86400000L);
            error(403, () -> f.appearance.update(identity(), pet, "pet-is-not-vip"));
            for (String style : List.of("sakura-letter", "sakura-moon")) {
                final var selection = ApiV3ChatAppearanceTest.input("classic", "none").put("redPacketSkinId", style);
                Assert.assertEquals(f.appearance.update(identity(), selection, "vip-" + style).getString("redPacketSkinId"), style);
                error(409, () -> f.shop.buy(identity(), purchase("red-packet-" + style), "duplicate-vip-" + style));
            }
            Assert.assertEquals(f.balance(), 9872);
            f.clock += 86400000L;
            Assert.assertEquals(f.appearance.read(identity()).getString("redPacketSkinId"), "classic");
            final var moon = f.shop.buy(identity(), purchase("red-packet-sakura-moon"), "moon-week");
            Assert.assertEquals(moon.getInt("paidPoints"), 256);
            Assert.assertEquals(f.appearance.read(identity()).getString("redPacketSkinId"), "sakura-moon");
            f.appearance.update(identity(), new JSONObject().put("redPacketSkinId", "classic"), "remove-cover");
            Assert.assertEquals(f.appearance.read(identity()).getString("redPacketSkinId"), "classic");
        }
        System.out.println("PASS 红包封面目录协商、旧客户端保留设置、周租/会员、过期回退及幂等快照");
    }
}
