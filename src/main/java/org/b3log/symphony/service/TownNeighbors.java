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

import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.b3log.symphony.repository.ParkingSessionRepository;
import org.b3log.symphony.repository.PartnerMemberRepository;
import org.b3log.symphony.repository.PartnerStallRepository;
import org.b3log.symphony.repository.PetAccountRepository;
import org.b3log.symphony.repository.PetActivityRepository;
import org.b3log.symphony.repository.PetCollectionRepository;
import org.b3log.symphony.repository.PetInventoryRepository;
import org.b3log.symphony.repository.PetSkillRepository;
import org.b3log.symphony.repository.TownRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.b3log.symphony.util.ApiV3PetRules;
import org.b3log.symphony.util.ParkingRules;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** 只取本人已经保存的结果。不能为了打开手记而调用会建档、推进或结算的旧游戏读取。 */
@Service
public class TownNeighbors {
    @Inject private TownRepository towns;
    @Inject private UserPetRepository pets;
    @Inject private PetAccountRepository accounts;
    @Inject private PetInventoryRepository inventory;
    @Inject private PetActivityRepository activities;
    @Inject private PetCollectionRepository collections;
    @Inject private PetSkillRepository skills;
    @Inject private CultivationPlayerRepository players;
    @Inject private ParkingGarageRepository garages;
    @Inject private ParkingSessionRepository sessions;
    @Inject private PartnerMemberRepository members;
    @Inject private PartnerStallRepository stalls;

    public JSONObject pet(String actor, long now) throws RepositoryException {
        var rows = towns.select("SELECT p.oId,p.speciesId,p.name,p.activityKind,p.activityEndsAt,"
                + "a.courtyardJson,i.quantity,t.kind,t.endsAt FROM " + pets.getName() + " p"
                + " JOIN " + accounts.getName() + " a ON a.oId=p.userId"
                + " LEFT JOIN " + inventory.getName() + " i ON i.userId=p.userId AND i.itemId='food'"
                + " LEFT JOIN " + activities.getName() + " t ON t.userId=p.userId AND t.petId=p.oId AND t.claimedAt=0"
                + " WHERE p.userId=?", actor);
        if (rows.isEmpty()) return null;
        if (rows.size() != 1) throw new IllegalStateException("宠物存档异常");
        var row = rows.getFirst();
        String id = row.getString("oId");
        boolean resting = "rest".equals(row.getString("activityKind")) && row.getLong("activityEndsAt") > now;
        boolean chime = !towns.select("SELECT oId FROM " + collections.getName()
                + " WHERE userId=? AND collectionId='forest-chime'", actor).isEmpty();
        var yard = new ApiV3PetCourtyard(row).state(id);
        return new JSONObject().put("id", id).put("name", row.getString("name")).put("species", row.getString("speciesId"))
                .put("activity", resting ? "rest" : row.optString("kind", ""))
                .put("endsAt", resting ? row.getLong("activityEndsAt") : row.optLong("endsAt", 0L))
                .put("food", row.getInt("quantity")).put("forestChime", chime)
                .put("rain", yard.getBoolean("rainOwned") && "rain".equals(yard.getString("scene")))
                .put("placed", yard.getJSONArray("placed")).put("pose", yard.get("pose"));
    }

    /** 只看当前伙伴已入账的本领。外出、上学、工作即使到点也要先在家园领取。 */
    JSONObject trailPet(String actor, long now) throws RepositoryException {
        var rows = towns.select("SELECT p.oId,p.name,p.speciesId,p.activityKind,p.activityStartedAt,p.activityEndsAt,"
                + "p.hunger,p.water,p.mood,p.energy,p.lastCalculatedAt,t.kind,"
                + "e.experience AS trackXp,x.experience AS talkXp FROM " + pets.getName() + " p"
                + " LEFT JOIN " + activities.getName() + " t ON t.userId=p.userId AND t.petId=p.oId AND t.claimedAt=0"
                + " LEFT JOIN " + skills.getName() + " e ON e.userId=p.userId AND e.petId=p.oId AND e.skillId='exploration'"
                + " LEFT JOIN " + skills.getName() + " x ON x.userId=p.userId AND x.petId=p.oId AND x.skillId='expression'"
                + " WHERE p.userId=?", actor);
        if (rows.isEmpty()) return null;
        if (rows.size() != 1) throw new IllegalStateException("同行伙伴存档异常");
        var row = rows.getFirst();
        // 自动休息可能尚未写回。与家园共用离线推算，只读当前活动，不推进宠物存档。
        boolean busy = !row.isNull("kind") || !ApiV3PetRules.settleIdle(row, now).getString("activityKind").isEmpty();
        return new JSONObject().put("id", row.getString("oId")).put("name", row.getString("name"))
                .put("species", row.getString("speciesId")).put("busy", busy)
                .put("exploration", row.optInt("trackXp") > 0).put("expression", row.optInt("talkXp") > 0);
    }

    public JSONObject mountain(String actor) throws RepositoryException {
        var rows = towns.select("SELECT stateJson FROM " + players.getName() + " WHERE oId=?", actor);
        if (rows.isEmpty()) return null;
        var player = new JSONObject(rows.getFirst().getString("stateJson"));
        var pages = new JSONArray();
        var book = player.optJSONObject("journeyPages");
        for (var route : CultivationJourneyService.Route.values()) {
            var page = book == null ? null : book.optJSONObject("0/" + route.name());
            if (page == null) continue;
            // 早期首游画页没有记录日期。只展示已有内容，不用今天补写旧画页。
            long at = page.isNull("completedAt") ? 0 : page.getLong("completedAt");
            var entry = new JSONObject().put("route", route.name()).put("story", page.getString("story"))
                    .put("petName", page.optString("petName")).put("completedAt", at > 0 ? at : JSONObject.NULL);
            var vehicle = page.optJSONObject("vehicle");
            entry.put("carName", vehicle == null ? "" : vehicle.getString("name"));
            var travelers = page.optJSONObject("travelers");
            entry.put("hostName", travelers == null ? "" : travelers.getString("hostName"))
                    .put("guestName", travelers == null ? "" : travelers.getString("guestName"));
            pages.put(entry);
        }
        var seeds = player.optJSONArray("gardenSeeds");
        var plot = player.optJSONObject("gardenPlot");
        // 沿用当前对外搭配的白名单，不读取备用捏脸或将整份装备投影到小镇。
        var gear = player.optJSONObject("gear");
        var equipped = gear == null ? null : gear.optJSONObject("equipped");
        var look = CultivationEquipment.publicChatLook(gear == null ? null : gear.optJSONObject("paperDoll"),
                equipped == null ? "" : equipped.optString("outfit"));
        var wearing = CultivationEquipment.publicAppearance(CultivationEquipment.outfitForLook(look, ""),
                equipped == null ? "" : equipped.optString("dye"));
        return new JSONObject().put("pages", pages)
                .put("look", look).put("wornDye", wearing.getString("dye"))
                .put("dye", CultivationEquipment.owns(player, CultivationEquipment.Item.MIST.id))
                .put("hasSeed", seeds != null && seeds.toList().contains(0))
                .put("inValley", player.optInt("worldRegion", 0) == 0)
                .put("plot", plot == null ? JSONObject.NULL : new JSONObject(plot, new String[]{"region", "readyAt"}));
    }

    public JSONObject parking(String actor) throws RepositoryException {
        return garage(actor, false).current();
    }

    // 小镇与驿站仍展示原来的车。通邮还可从同一次读取中找一辆空闲的自家车。
    record Garage(String lastId, long parkedUntil, JSONArray cars, JSONObject paint) {
        JSONObject current() {
            return lastId.isEmpty() ? null : vehicle(lastId).put("parkedUntil", parkedUntil);
        }

        JSONObject vehicle(String id) {
            return new JSONObject().put("id", id).put("name", ParkingRules.car(id).name())
                    .put("paint", ParkingRules.equippedPaint(paint, id));
        }
    }

    // 通邮出发与停车并发时，按车库、停车记录的顺序做当前读。普通展示沿用快照读。
    Garage garage(String actor, boolean lock) throws RepositoryException {
        String suffix = lock ? " FOR UPDATE" : "";
        var rows = towns.select("SELECT cars,paintwork,driving FROM " + garages.getName() + " WHERE oId=?" + suffix, actor);
        if (rows.isEmpty()) return new Garage("", 0L, new JSONArray(), new JSONObject());
        var row = rows.getFirst();
        String driving = row.getString("driving");
        var cars = new JSONArray(row.getString("cars"));
        var paint = new JSONObject(row.getString("paintwork"));
        var latest = towns.select("SELECT oId,car,startedAt,endedAt FROM " + sessions.getName()
                + " WHERE driverId=? ORDER BY startedAt DESC,oId DESC LIMIT 1" + suffix, actor);
        var trip = latest.isEmpty() ? null : latest.getFirst();
        if (!driving.isEmpty() && (trip == null || !driving.equals(trip.getString("oId")) || trip.getLong("endedAt") != 0))
            throw new IllegalStateException("车库与停车记录不符");
        String car = trip == null ? cars.getString(0) : trip.getString("car");
        if (!cars.toList().contains(car)) throw new IllegalStateException("车库缺少车辆");
        long until = driving.isEmpty() ? 0L : trip.getLong("startedAt") + ParkingRules.MAX_DURATION;
        return new Garage(car, until, cars, paint);
    }

    JSONObject stall(String actor, boolean lock) throws RepositoryException {
        var rows = towns.select("SELECT stateJson FROM " + stalls.getName() + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""), actor);
        return rows.isEmpty() ? new JSONObject().put("recipes", new JSONObject())
                : new JSONObject(rows.getFirst().getString("stateJson"));
    }

    public JSONObject market(String actor, long now) throws RepositoryException {
        return market(actor, now, stall(actor, false));
    }

    JSONObject market(String actor, long now, JSONObject stall) throws RepositoryException {
        var member = towns.select("SELECT joined,meters FROM " + members.getName() + " WHERE oId=?", actor);
        boolean joined = !member.isEmpty() && member.getFirst().getInt("joined") == 1;
        int partners = 0;
        if (joined) {
            var meters = new JSONArray(member.getFirst().getString("meters"));
            for (int i = 1; i < meters.length(); i++) if (!meters.getJSONObject(i).getString("peer").isEmpty()) partners++;
        }
        var signatures = new JSONArray();
        var book = stall.getJSONObject("recipes");
        for (var dish : List.of("clear-cup", "pepper-skewer", "kelp-pot")) {
            var served = book.optJSONObject(dish);
            if (served == null || !"served".equals(served.getString("status")) || !dish.equals(served.getString("dish"))) continue;
            if (!actor.equals(served.getString("runner")) && !actor.equals(served.getString("cook"))) continue;
            signatures.put(new JSONObject(served, new String[]{"dish", "runnerName", "cookName", "stars"}));
        }
        var active = stall.optJSONObject("active");
        String order = active != null && active.getLong("expiresAt") > now ? active.getString("status") : "";
        return new JSONObject().put("joined", joined).put("partners", partners).put("recipes", signatures)
                .put("order", order).put("lantern", stall.optBoolean("lanternOwned") && "lantern".equals(stall.optString("theme")));
    }
}
