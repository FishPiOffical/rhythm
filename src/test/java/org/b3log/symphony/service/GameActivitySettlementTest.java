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

import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.model.Liveness;
import org.b3log.symphony.repository.ParkingCatalogRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.b3log.symphony.repository.ParkingSessionRepository;
import org.b3log.symphony.repository.ParkingVisitRepository;
import org.b3log.symphony.repository.PartnerEventRepository;
import org.b3log.symphony.repository.PartnerMemberRepository;
import org.b3log.symphony.repository.PartnerStallRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3AppearanceCatalog;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3PetBattle;
import org.b3log.symphony.util.ParkingRules;
import org.json.JSONArray;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 记录业务事务交给活跃度服务的每一次结算。此处故意不去重，避免掩盖重放时的重复调用。 */
public class GameActivitySettlementTest {
    @BeforeClass
    public void initialize() {
        ApiV3ManagedBubbleTest.initialize();
    }

    static void observe(F f, Object target) throws Exception {
        sql(f.db, "CREATE TABLE IF NOT EXISTS game_activity(actor TEXT,kind TEXT,settledAt BIGINT)");
        inject(target, "gameLiveness", new GameLivenessService() {
            @Override public void record(String actor, Liveness.GameKind kind, long now) throws RepositoryException {
                Assert.assertTrue(f.active());
                sql(f.writer, "INSERT INTO game_activity VALUES (?,?,?)", actor, kind.name(), now);
            }
        });
    }

    @Test
    public void petCreditsClaimAndRealFightOnly() throws Exception {
        try (var f = new ApiV3PetBrawlTest.Fixture()) {
            String pet = f.adopt();
            String activity = ApiV3PetActivitiesTest.begin(f, pet, "outing", "riverside");
            var claim = ApiV3PetActivitiesTest.claim(pet, activity);
            error(409, () -> f.pets.claimActivity(identity(), claim, "early"));
            f.clock = ApiV3PetActivitiesTest.row(f, activity).getLong("endsAt");
            f.state();
            Assert.assertEquals(f.count("game_activity"), 0);
            // 计分或回执未能落库时，业务成果、计分和领取标识必须一起回滚。
            for (String failure : List.of("score", "receipt")) {
                if (failure.equals("score")) f.writeFault = "INSERT INTO game_activity";
                else f.fault = failure;
                error(503, () -> f.pets.claimActivity(identity(), claim, "claim"));
                f.writeFault = "";
                f.fault = "";
                Assert.assertEquals(f.count("game_activity"), 0);
                Assert.assertEquals(f.count("pet_activity_result"), 0);
                Assert.assertEquals(ApiV3PetActivitiesTest.row(f, activity).getLong("claimedAt"), 0L);
            }
            // 提交后断线，次日同键恢复只返回原回执，不能把昨天的成果记到今天。
            long settledAt = f.clock;
            f.fault = "ack";
            error(503, () -> f.pets.claimActivity(identity(), claim, "claim"));
            f.fault = "";
            f.clock += 86_400_000;
            f.pets.claimActivity(identity(), claim, "claim");
            error(409, () -> f.pets.claimActivity(identity(), claim, "again"));
            Assert.assertEquals(f.count("game_activity"), 1);
            Assert.assertEquals(rows(f.db, "SELECT * FROM game_activity WHERE actor='1' AND kind='PET' AND settledAt=?", settledAt).size(), 1);

            sql(f.db, "UPDATE user_pet SET experience=900 WHERE oId=?", pet);
            var battle = new JSONObject().put("petId", pet).put("weapon", "SPOON").put("skill", "SPLASH")
                    .put("stage", 1).put("practice", true).put("version", ApiV3PetBattle.VERSION);
            f.pets.brawlFight(identity(), battle, "practice");
            Assert.assertEquals(f.count("game_activity"), 1);
            battle.put("practice", false);
            f.pets.brawlFight(identity(), battle, "fight");
            f.pets.brawlFight(identity(), battle, "fight");
            Assert.assertEquals(f.count("game_activity"), 2);
            Assert.assertEquals(rows(f.db, "SELECT * FROM game_activity WHERE actor='1' AND kind='BRAWL' AND settledAt=?", f.clock).size(), 1);
        }
    }

    @Test
    public void cultivationRequiresActiveSettlement() {
        var awarded = new JSONObject().put("rewarded", true);
        Assert.assertTrue(CultivationService.earnsLiveness("explore", awarded));
        Assert.assertFalse(CultivationService.earnsLiveness("explore", new JSONObject().put("rewarded", false)));
        for (String action : List.of("refine", "guild-contribute", "guild-craft")) {
            Assert.assertTrue(CultivationService.earnsLiveness(action, new JSONObject()));
        }
        for (String action : List.of("hunt", "meditate", "attack", "guild-publish", "artifact-draw", "gear-buy")) {
            Assert.assertFalse(CultivationService.earnsLiveness(action, awarded));
        }
    }

    private static class Fixture extends ApiV3PetTest.Fixture {
        Fixture() throws Exception {
            sql(db, "ALTER TABLE u ADD COLUMN userName TEXT DEFAULT '鱼友'");
            sql(db, "ALTER TABLE u ADD COLUMN userNickname TEXT DEFAULT ''");
            sql(db, "INSERT INTO game_wallet VALUES ('1',1000),('2',1000)");
        }

        @Override List<JSONObject> selectSQL(String query, Object... args) throws RepositoryException {
            return super.selectSQL(query.replace(" FOR SHARE", ""), args);
        }

        void bind(Object game) throws Exception {
            inject(game, "requests", ApiV3QqSettingsTest.field(service, ApiV3IdentityApplicationService.class, "requests"));
            inject(game, "proofs", proof);
            inject(game, "wallet", wallet);
            inject(game, "users", new UserRepository() {
                public String getName() { return "u"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException { return selectSQL(query, args); }
                public JSONObject getForUpdate(String id) throws RepositoryException {
                    return selectSQL("SELECT * FROM u WHERE oId=? FOR UPDATE", id).getFirst();
                }
            });
            observe(this, game);
        }

        ParkingService parking() throws Exception {
            var parking = new ParkingService();
            bind(parking);
            sql(db, "CREATE TABLE garage(oId TEXT PRIMARY KEY,driving TEXT,occupant TEXT,cars TEXT,paintwork TEXT)");
            sql(db, "INSERT INTO garage VALUES('1','','','[\"creek\"]',?),('2','','','[\"punch\"]','{}')",
                    "{\"creek\":{\"owned\":[\"koi\"],\"equipped\":\"koi\"}}");
            sql(db, "CREATE TABLE parking(oId TEXT PRIMARY KEY,driverId TEXT,hostId TEXT,startedAt BIGINT,hourlyRate INT,endedAt BIGINT,ending TEXT,paid INT,car TEXT,restartGapMs BIGINT,verified INT)");
            sql(db, "CREATE TABLE parking_visit(oId TEXT PRIMARY KEY,note TEXT,mountStyle TEXT,pardonedAt BIGINT)");
            var offers = new ParkingCatalogService();
            inject(offers, "catalog", new ParkingCatalogRepository() {
                public String getName() { return "catalog"; }
                public List<JSONObject> select(String query, Object... args) {
                    return List.of(new JSONObject().put("settings", "{}").put("version", 1));
                }
            });
            inject(parking, "offers", offers);
            inject(parking, "garages", new ParkingGarageRepository() {
                public String getName() { return "garage"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException { return selectSQL(query, args); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException { modify("garage", id, row, fields); }
            });
            inject(parking, "sessions", new ParkingSessionRepository() {
                public String getName() { return "parking"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException { return selectSQL(query, args); }
                public String add(JSONObject row) throws RepositoryException { return insert("parking", row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException { modify("parking", id, row, fields); }
            });
            inject(parking, "visits", new ParkingVisitRepository() {
                public String add(JSONObject row) throws RepositoryException { return insert("parking_visit", row); }
            });
            inject(parking, "appearance", new ApiV3AppearanceShopService() {
                @Override public Map<String, ApiV3AppearanceCatalog.Product> mounts(Collection<String> actors, long now) { return Map.of(); }
            });
            inject(parking, "metrics", new ParkingMetricsService() {
                @Override void ticket(String driver, long now) { Assert.assertEquals(driver, "2"); }
                @Override void milestone(String actor, String kind, long now) { Assert.assertEquals(kind, "upgrade"); }
                @Override void firstPark(String actor, long now, String hash, boolean success) { Assert.assertTrue(success); }
            });
            return parking;
        }

        void parked(int session, String driver, String host, long start) throws RepositoryException {
            sql(db, "UPDATE garage SET driving=? WHERE oId=?", String.valueOf(session), driver);
            sql(db, "UPDATE garage SET occupant=? WHERE oId=?", String.valueOf(session), host);
            sql(db, "INSERT INTO parking(oId,driverId,hostId,startedAt,hourlyRate,endedAt,ending,paid) VALUES(?,?,?,?,24,0,'',0)", String.valueOf(session), driver, host, start);
        }
    }

    @Test
    public void premiumCarsAndPaintChargeOnceAndSettleAtTheBookedRate() throws Exception {
        try (var f = new Fixture()) {
            var parking = f.parking();
            var order = new JSONObject().put("car", "qingluan").put("expectedPrice", 18_888);
            Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class,
                    () -> parking.command(identity(), "buy", "short", order)).code, "not_enough_coins");
            Assert.assertEquals(f.count("game_wallet_ledger"), 0);
            sql(f.db, "UPDATE game_wallet SET coins=100000 WHERE oId='1'");
            Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class,
                    () -> parking.command(identity(), "buy", "legacy", new JSONObject().put("car", "nightray"))).code,
                    "parking_price_changed");
            var stale = new JSONObject().put("car", "qingluan").put("expectedPrice", 6_000);
            Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class,
                    () -> parking.command(identity(), "buy", "stale", stale)).code, "parking_price_changed");
            var paint = new JSONObject().put("car", "qingluan").put("paint", "frost").put("expectedPrice", 2_000);
            Assert.assertEquals(Assert.expectThrows(ApiV3Exception.class,
                    () -> parking.command(identity(), "paint-buy", "unowned", paint)).code, "car_unowned");
            for (String car : List.of("qingluan", "flamekoi", "cloudwhale")) {
                var buy = new JSONObject().put("car", car).put("expectedPrice", 18_888);
                Assert.assertEquals(parking.command(identity(), "buy", car, buy).getInt("amount"), -18_888);
                parking.command(identity(), "buy", car, buy);
                for (Object entry : ParkingRules.paintShop(new JSONObject()).getJSONArray("catalog")) {
                    var offer = (JSONObject) entry;
                    if (!car.equals(offer.getString("car"))) continue;
                    String color = offer.getString("paint");
                    var paintOrder = new JSONObject().put("car", car).put("paint", color).put("expectedPrice", 2_000);
                    Assert.assertEquals(parking.command(identity(), "paint-buy", car + color, paintOrder).getInt("amount"), -2_000);
                    parking.command(identity(), "paint-buy", car + color, paintOrder);
                }
                var original = new JSONObject().put("car", car).put("paint", "");
                Assert.assertEquals(parking.command(identity(), "paint-equip", car, original).getInt("amount"), 0);
                var trip = new JSONObject().put("car", car).put("hostId", "2");
                String id = parking.command(identity(), "park", car, trip).getString("sessionId");
                Assert.assertEquals(rows(f.db, "SELECT car FROM parking WHERE oId=? AND hourlyRate=105", id).getFirst().getString("car"), car);
                sql(f.db, "UPDATE parking SET startedAt=? WHERE oId=?", System.currentTimeMillis() - 9 * 3_600_000L, id);
                var collect = new JSONObject().put("sessionId", id);
                Assert.assertEquals(parking.command(identity(), "collect", car, collect).getInt("amount"), 840);
                parking.command(identity(), "collect", car, collect);
            }
            var garage = rows(f.db, "SELECT * FROM garage WHERE oId='1' AND driving=''").getFirst();
            Assert.assertEquals(new JSONArray(garage.getString("cars")).toList(), List.of("creek", "qingluan", "flamekoi", "cloudwhale"));
            var inventory = new JSONObject(garage.getString("paintwork"));
            Assert.assertEquals(ParkingRules.equippedPaint(inventory, "creek"), "koi");
            Assert.assertEquals(ParkingRules.paintShop(inventory).getJSONArray("owned").length(), 13);
            Assert.assertEquals(f.count("game_activity"), 3);
            Assert.assertEquals(f.count("game_wallet_ledger"), 18);
            Assert.assertEquals(rows(f.db, "SELECT coins FROM game_wallet WHERE oId='1'").getFirst().getInt("coins"),
                    100_000 - 3 * (18_888 + 4 * 2_000 - 840));
        }
    }

    @Test
    public void onlyPositiveOwnerCollectionCounts() throws Exception {
        try (var f = new Fixture()) {
            var parking = f.parking();
            long now = System.currentTimeMillis();
            f.parked(20, "1", "2", now);
            Assert.assertEquals(parking.command(identity(), "collect", "fast", new JSONObject().put("sessionId", "20")).getInt("amount"), 0);
            f.parked(21, "2", "1", now - 86_400_000);
            Assert.assertTrue(parking.command(identity(), "ticket", "clear", new JSONObject().put("sessionId", "21")).getInt("amount") > 0);
            Assert.assertEquals(f.count("game_activity"), 0);
            f.parked(22, "1", "2", now - 3_600_000);
            var input = new JSONObject().put("sessionId", "22");
            Assert.assertTrue(parking.command(identity(), "collect", "home", input).getInt("amount") > 0);
            parking.command(identity(), "collect", "home", input);
            Assert.assertEquals(f.count("game_activity"), 1);
            Assert.assertEquals(rows(f.db, "SELECT * FROM game_activity WHERE actor='1' AND kind='PARKING' AND settledAt=(SELECT endedAt FROM parking WHERE oId='22')").size(), 1);
        }
    }

    @Test
    public void hiringAndServingCreditOnlyTheActor() throws Exception {
        try (var f = new Fixture()) {
            var partners = new PartnerService();
            var stall = new PartnerStallService();
            f.bind(partners);
            observe(f, stall);
            sql(f.db, "CREATE TABLE member(oId TEXT PRIMARY KEY,joined INT,holder TEXT,price INT,revision INT,meters TEXT)");
            sql(f.db, "CREATE TABLE stall(oId TEXT PRIMARY KEY,stateJson TEXT)");
            sql(f.db, "CREATE TABLE events(oId TEXT PRIMARY KEY,userId TEXT,createdAt BIGINT,summary TEXT,price INT,amount INT)");
            var members = new PartnerMemberRepository() {
                public String getName() { return "member"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException { return f.selectSQL(query, args); }
                public String add(JSONObject row) throws RepositoryException { return f.insert("member", row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException { f.modify("member", id, row, fields); }
            };
            inject(partners, "members", members);
            inject(partners, "events", new PartnerEventRepository() {
                public String add(JSONObject row) throws RepositoryException { return f.insert("events", row); }
            });
            inject(partners, "operations", new PartnerOperationsService() {
                @Override JSONObject hirePolicy() { return new JSONObject().put("baseRate", 40).put("stepRate", 2).put("version", 1); }
                @Override void trade(String ref, String buyer, String seller, String peer, long now) { Assert.assertEquals(buyer, "1"); }
            });
            inject(partners, "stall", stall);
            inject(stall, "wallet", f.wallet);
            inject(stall, "users", ApiV3QqSettingsTest.field(partners, PartnerService.class, "users"));
            inject(stall, "members", members);
            inject(stall, "stalls", new PartnerStallRepository() {
                public String getName() { return "stall"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException { return f.selectSQL(query, args); }
                public String add(JSONObject row) throws RepositoryException { return f.insert("stall", row); }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException { f.modify("stall", id, row, fields); }
            });
            var other = ApiV3IdentityApplicationTest.reviewer();
            partners.command(identity(), "join", "join", new JSONObject());
            partners.command(other, "join", "join", new JSONObject());
            Assert.assertEquals(f.count("game_activity"), 0);
            var hire = new JSONObject().put("peer", "2").put("revision", 1);
            partners.command(identity(), "hire", "hire", hire);
            partners.command(identity(), "hire", "hire", hire);
            var relation = partners.stall(identity()).getJSONArray("peers").getJSONObject(0).getString("relation");
            var invite = new JSONObject().put("peer", "2").put("customer", "commuter").put("relation", relation)
                    .put("cards", new JSONArray().put("broth").put("cup"));
            String order = partners.command(identity(), "stall-invite", "invite", invite).getString("order");
            partners.command(other, "stall-accept", "accept", new JSONObject().put("order", order));
            Assert.assertEquals(f.count("game_activity"), 1);
            var serve = new JSONObject().put("order", order).put("dish", "clear-cup");
            partners.command(other, "stall-serve", "serve", serve);
            partners.command(other, "stall-serve", "serve", serve);
            Assert.assertEquals(f.count("game_activity"), 2);
            for (String actor : List.of("1", "2")) {
                Assert.assertEquals(rows(f.db, "SELECT * FROM game_activity WHERE actor=? AND kind='PARTNER'", actor).size(), 1);
            }
        }
    }
}
