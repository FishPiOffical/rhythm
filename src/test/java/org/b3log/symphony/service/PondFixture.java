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
import org.b3log.symphony.repository.FollowRepository;
import org.b3log.symphony.repository.PetCollectionRepository;
import org.b3log.symphony.repository.PetInventoryRepository;
import org.b3log.symphony.repository.TownFerryRepository;
import org.b3log.symphony.repository.TownSceneryRepository;
import org.b3log.symphony.repository.TownPondMailRepository;
import org.b3log.symphony.repository.TownPondRepository;
import org.b3log.symphony.repository.UserRepository;
import org.json.JSONObject;

import java.util.List;
import java.util.UUID;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

class PondFixture extends TownStoryFixture {
    final TownPondService pond = new TownPondService();
    final PondMailService mail = new PondMailService();
    final TownFerryService ferry = new TownFerryService();

    PondFixture() throws Exception {
        sql(db, "ALTER TABLE follow ADD COLUMN oId TEXT");
        sql(db, "CREATE TABLE pond(oId TEXT PRIMARY KEY,visitGate INT,stateJson TEXT)");
        sql(db, "CREATE TABLE mail(oId TEXT PRIMARY KEY,senderId TEXT,receiverId TEXT,lastAt BIGINT,stateJson TEXT,UNIQUE(senderId,receiverId))");
        sql(db, "CREATE TABLE ferry(oId TEXT PRIMARY KEY,lights INT)");
        sql(db, "CREATE TABLE scenery(oId TEXT PRIMARY KEY,flowers INT,lanterns INT)");
        inject(ferry, "scenery", new TownSceneryRepository() {
            public String getName() { return "scenery"; }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            public void vote(String month, boolean flowers) throws RepositoryException {
                sql(writer, "INSERT INTO scenery VALUES (?,?,?) ON CONFLICT(oId) DO UPDATE SET "
                        + "flowers=flowers+excluded.flowers,lanterns=lanterns+excluded.lanterns",
                        month, flowers ? 1 : 0, flowers ? 0 : 1);
            }
        });
        var ponds = new TownPondRepository() {
            public String getName() { return "pond"; }
            public boolean hasTransactionBegun() { return active(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                return selectSQL(q.replace(" COLLATE utf8mb4_0900_ai_ci", ""), args);
            }
            public String add(JSONObject row) throws RepositoryException { return insert("pond", row); }
            public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                sql(writer, "UPDATE pond SET visitGate=?,stateJson=? WHERE oId=?", row.getInt("visitGate"), row.getString("stateJson"), id);
            }
        };
        inject(town, "pond", pond);
        inject(pond, "transactions", transactions);
        inject(pond, "neighbors", neighbors);
        inject(pond, "ponds", ponds);
        inject(pond, "mail", mail);
        inject(pond, "ferry", ferry);
        inject(pond, "farm", farm);
        inject(pond, "collections", new PetCollectionRepository() { public String getName() { return "collection"; }});
        inject(pond, "inventory", new PetInventoryRepository() { public String getName() { return "inventory"; }});
        inject(mail, "ponds", ponds);
        inject(mail, "users", new UserRepository() { public String getName() { return "u"; }});
        inject(mail, "follows", new FollowRepository() { public String getName() { return "follow"; }});
        inject(mail, "letters", new TownPondMailRepository() {
            public String getName() { return "mail"; }
            public boolean hasTransactionBegun() { return active(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            public String add(JSONObject row) throws RepositoryException { return insert("mail", row); }
            public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                sql(writer, "UPDATE mail SET lastAt=?,stateJson=? WHERE oId=?", row.getLong("lastAt"), row.getString("stateJson"), id);
            }
        });
        inject(ferry, "ferry", new TownFerryRepository() {
            public String getName() { return "ferry"; }
            public boolean hasTransactionBegun() { return active(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            public String add(JSONObject row) throws RepositoryException { return insert("ferry", row); }
            public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                sql(writer, "UPDATE ferry SET lights=? WHERE oId=?", row.getInt("lights"), id);
            }
        });
    }

    JSONObject pondState() throws Exception { return pond.state(identity()); }

    JSONObject write(JSONObject who, String action, JSONObject body) throws Exception {
        int revision = pond.state(who).getInt("revision");
        return pond.command(who, action, UUID.randomUUID().toString(), body.put("revision", revision));
    }

    void gather() throws Exception {
        for (String spot : PondStory.SPOTS) write(identity(), "gather", new JSONObject().put("spot", spot));
    }

    void dry(String color) throws Exception {
        write(identity(), "fold", new JSONObject().put("car", "").put("color", color));
        time += PondStory.DRY_MS;
    }

    void openPonds() throws Exception {
        sql(db, "INSERT INTO follow VALUES('1','2',0,'10'),('2','1',0,'21')");
        write(identity(), "visits", new JSONObject().put("allow", true));
        write(second(), "visits", new JSONObject().put("allow", true));
    }

    JSONObject arrive() throws Exception {
        return pond.friends(second(), 1, "1").getJSONArray("items").getJSONObject(0);
    }

    JSONObject sendLamp() throws Exception {
        write(identity(), "invite", new JSONObject().put("peerId", "2").put("wish", "wind"));
        return new JSONObject().put("peerId", "1").put("ticket", arrive().getJSONObject("invite").getInt("ticket"));
    }
}
