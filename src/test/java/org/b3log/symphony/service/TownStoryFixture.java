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
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.b3log.symphony.repository.ParkingSessionRepository;
import org.b3log.symphony.repository.PartnerMemberRepository;
import org.b3log.symphony.repository.PartnerStallRepository;
import org.b3log.symphony.repository.PetAccountRepository;
import org.b3log.symphony.repository.PetActivityRepository;
import org.b3log.symphony.repository.PetCollectionRepository;
import org.b3log.symphony.repository.PetInventoryRepository;
import org.b3log.symphony.repository.PetJournalRepository;
import org.b3log.symphony.repository.PetLedgerRepository;
import org.b3log.symphony.repository.PetSkillRepository;
import org.b3log.symphony.repository.TownRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.UUID;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 在农场测试库中装入旧游戏实际使用的存档格式，不接入外部账号或在线数据库。 */
class TownStoryFixture extends TownFixture {
    final TownService town = new TownService();
    final TownNeighbors neighbors = new TownNeighbors();

    TownStoryFixture() throws Exception {
        sql(db, "CREATE TABLE town(oId TEXT PRIMARY KEY,stateJson TEXT)");
        sql(db, "CREATE TABLE player(oId TEXT PRIMARY KEY,stateJson TEXT)");
        sql(db, "CREATE TABLE garage(oId TEXT PRIMARY KEY,cars TEXT,paintwork TEXT,driving TEXT)");
        sql(db, "CREATE TABLE drive(oId TEXT PRIMARY KEY,driverId TEXT,car TEXT,startedAt BIGINT,endedAt BIGINT)");
        sql(db, "CREATE TABLE member(oId TEXT PRIMARY KEY,joined INT,meters TEXT)");
        sql(db, "CREATE TABLE stall(oId TEXT PRIMARY KEY,stateJson TEXT)");
        sql(db, "CREATE TABLE account(oId TEXT PRIMARY KEY,courtyardJson TEXT,growthCount INT,growthDate TEXT,supplyDate TEXT,updatedAt BIGINT)");
        sql(db, "CREATE TABLE pet(oId TEXT PRIMARY KEY,userId TEXT,speciesId TEXT,name TEXT,activityKind TEXT,activityEndsAt BIGINT,"
                + "hunger INT,water INT,mood INT,energy INT,experience INT,friendship INT,lastCalculatedAt BIGINT,"
                + "activityStartedAt BIGINT,petAvailableAt BIGINT,playAvailableAt BIGINT,adoptedAt BIGINT)");
        sql(db, "CREATE TABLE inventory(oId TEXT PRIMARY KEY,userId TEXT,itemId TEXT,quantity INT,updatedAt BIGINT)");
        sql(db, "CREATE TABLE activity(userId TEXT,petId TEXT,kind TEXT,endsAt BIGINT,claimedAt BIGINT)");
        sql(db, "CREATE TABLE collection(oId TEXT PRIMARY KEY,userId TEXT,collectionId TEXT)");
        sql(db, "CREATE TABLE pet_log(oId TEXT PRIMARY KEY,userId TEXT,petId TEXT,kind TEXT,action TEXT,occurredAt BIGINT,eventJson TEXT)");
        sql(db, "CREATE TABLE pet_ledger(oId TEXT PRIMARY KEY,userId TEXT,petId TEXT,operation TEXT,coinDelta INT,foodDelta INT,createdAt BIGINT)");
        sql(db, "CREATE TABLE skill(userId TEXT,petId TEXT,skillId TEXT,experience INT)");
        inject(neighbors, "skills", new PetSkillRepository() { public String getName() { return "skill"; }});
        var store = new TownRepository() {
            public String getName() { return "town"; }
            public boolean hasTransactionBegun() { return active(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            public String add(JSONObject r) throws RepositoryException { return insert("town", r); }
            public void update(String id, JSONObject r, String... fields) throws RepositoryException {
                sql(writer, "UPDATE town SET stateJson=? WHERE oId=?", r.getString("stateJson"), id);
            }
        };
        inject(town, "towns", store);
        inject(town, "transactions", transactions);
        inject(town, "farms", farm);
        inject(town, "wallet", wallet);
        inject(town, "neighbors", neighbors);
        inject(neighbors, "towns", store);
        inject(neighbors, "players", new CultivationPlayerRepository() { public String getName() { return "player"; }});
        inject(neighbors, "garages", new ParkingGarageRepository() { public String getName() { return "garage"; }});
        inject(neighbors, "sessions", new ParkingSessionRepository() { public String getName() { return "drive"; }});
        inject(neighbors, "members", new PartnerMemberRepository() { public String getName() { return "member"; }});
        inject(neighbors, "stalls", new PartnerStallRepository() { public String getName() { return "stall"; }});
        inject(neighbors, "activities", new PetActivityRepository() { public String getName() { return "activity"; }});
        inject(neighbors, "collections", new PetCollectionRepository() { public String getName() { return "collection"; }});
        var pet = new ApiV3PetService();
        inject(town, "pets", pet);
        inject(pet, "requests", new ApiV3RequestRepository() { public boolean hasTransactionBegun() { return active(); }});
        var accounts = new PetAccountRepository() {
            public String getName() { return "account"; }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                sql(writer, "UPDATE account SET updatedAt=? WHERE oId=?", row.getLong("updatedAt"), id);
            }
        };
        var pets = new UserPetRepository() {
            public String getName() { return "pet"; }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
        };
        var inventory = new PetInventoryRepository() {
            public String getName() { return "inventory"; }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                sql(writer, "UPDATE inventory SET quantity=?,updatedAt=? WHERE oId=?", row.getInt("quantity"), row.getLong("updatedAt"), id);
            }
        };
        for (Object target : List.of(pet, neighbors)) {
            inject(target, "pets", pets);
            inject(target, "accounts", accounts);
            inject(target, "inventory", inventory);
        }
        inject(pet, "journal", new PetJournalRepository() {
            public String add(JSONObject r) throws RepositoryException { return insert("pet_log", r); }
        });
        inject(pet, "ledger", new PetLedgerRepository() {
            public String add(JSONObject r) throws RepositoryException { return insert("pet_ledger", r); }
        });
    }

    void adopt() throws Exception {
        sql(db, "INSERT INTO pet VALUES ('1000','1','hexiaotun','涼草','',0,60,70,80,90,0,0,0,0,0,0,0)");
        sql(db, "INSERT INTO account VALUES ('1','',0,'','',0)");
        sql(db, "INSERT INTO inventory VALUES ('1:food','1','food',3,0)");
    }

    void car() throws Exception {
        sql(db, "INSERT INTO garage VALUES ('1','[\"lotus\",\"creek\"]','{}','')");
        sql(db, "INSERT INTO drive VALUES ('9','1','creek',?,?)", time - DAY, time - DAY / 2);
    }

    JSONObject journey(boolean together) throws Exception {
        var player = CultivationRules.initial(time);
        var route = CultivationJourneyService.Route.foot;
        var page = new JSONObject().put("region", 0).put("route", "foot").put("story", route.story(0)).put("completedAt", time);
        if (together) page.put("travelers", new JSONObject().put("hostName", "涼草").put("guestName", "阿禾"));
        CultivationJourneyService.collect(player, page);
        savePlayer(player);
        return player;
    }

    void savePlayer(JSONObject p) throws Exception {
        sql(db, "INSERT OR REPLACE INTO player VALUES ('1',?)", p.toString());
    }

    JSONObject partnerOrder() throws Exception {
        var order = PartnerStallService.invite("1", "2", "涼草", "阿禾", "2/private",
                new JSONObject().put("customer", "commuter").put("cards", new JSONArray().put("broth").put("cup")), time);
        var stall = new JSONObject().put("recipes", new JSONObject()).put("active", order);
        sql(db, "INSERT INTO member VALUES ('1',1,'[{}, {\"peer\":\"2\"}]')");
        sql(db, "INSERT INTO stall VALUES ('1',?)", stall.toString());
        return stall;
    }

    void finishStall(JSONObject stall) throws Exception {
        var order = stall.getJSONObject("active");
        PartnerStallService.respond(order, "2", "stall-accept", new JSONObject(), time);
        PartnerStallService.respond(order, "2", "stall-serve", new JSONObject().put("dish", "clear-cup"), time);
        PartnerStallService.finish(stall, order);
        sql(db, "UPDATE stall SET stateJson=? WHERE oId='1'", stall.toString());
    }

    void stock(String crop, int count) throws Exception {
        if (state().getInt("revision") == 0) act("open", new JSONObject());
        var data = stored();
        data.getJSONObject("stock").put(crop, count);
        setData(data);
    }

    JSONObject home() throws Exception { return town.state(identity()); }

    JSONObject input(boolean linked) throws Exception {
        var current = home();
        var input = new JSONObject().put("revision", current.getInt("revision"));
        if (linked) input.put("day", current.getString("day")).put("farmRevision", current.getJSONObject("farm").getInt("revision"));
        return input;
    }

    JSONObject send(String action, JSONObject input) throws Exception {
        return town.command(identity(), action, UUID.randomUUID().toString(), input);
    }
}
