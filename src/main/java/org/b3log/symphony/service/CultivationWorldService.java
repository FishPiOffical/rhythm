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
import org.b3log.latke.util.Ids;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.CultivationPortraitRepository;
import org.b3log.symphony.repository.CultivationWorldDailyRepository;
import org.b3log.symphony.repository.CultivationWorldGuildRepository;
import org.b3log.symphony.repository.CultivationWorldMonsterRepository;
import org.b3log.symphony.repository.CultivationWorldPositionRepository;
import org.b3log.symphony.repository.CultivationWorldRewardRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.b3log.symphony.repository.PartnerMemberRepository;
import org.b3log.symphony.repository.PetArchiveRepository;
import org.b3log.symphony.repository.PetSkillRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3PetRules;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import static org.b3log.symphony.service.CultivationWorld.*;

/** 以下读写均在修仙账号事务内执行。公共战斗结算只写各人的待领奖励，不反向锁其他账号。 */
@Service
public class CultivationWorldService {
    @Inject private CultivationEconomyService economy;
    @Inject private CultivationPetPracticeService practice;
    @Inject private CultivationWorldDailyRepository daily;
    @Inject private CultivationPlayerRepository players;
    @Inject private CultivationPortraitRepository portraits;
    @Inject private CultivationWorldMonsterRepository monsters;
    @Inject private CultivationWorldRewardRepository rewards;
    @Inject private CultivationWorldPositionRepository positions;
    @Inject private CultivationWorldGuildRepository guilds;
    @Inject private UserRepository users;
    @Inject private UserPetRepository pets;
    @Inject private PetSkillRepository skills;
    @Inject private PetArchiveRepository archives;
    @Inject private ParkingGarageRepository garages;
    @Inject private PartnerMemberRepository partners;

    @FunctionalInterface
    interface HuntClock {
        void settle(long at) throws RepositoryException;
    }

    JSONObject configureExpedition(String actor, JSONObject p, JSONObject input, long now, JSONObject homePet) throws RepositoryException {
        boolean active = input.getBoolean("active");
        if (input.has("realm") && number(input, "realm", 8) != p.getInt("realm")) throw denied("适用境界已变化，请重新查看");
        boolean choose = input.has("region");
        if (choose != input.has("path") || !choose && (input.has("petId") || input.has("feed") || input.has("preferHerbs")
                || input.has("suppliesOnlyWhenRewarded")) || choose && !active) {
            throw ApiV3WriteInputs.invalid();
        }
        JSONObject trip = p.optJSONObject("expedition");
        if (active && (choose || trip == null)) {
            int destination = choose ? number(input, "region", 8) : region(p);
            if (destination > p.getInt("realm")) throw denied("当前境界尚未解锁这张地图");
            var path = choose ? CultivationEncounters.path(input, destination) : null;
            JSONObject pet = path == CultivationEncounters.Path.footprints ? null : homePet;
            if (path == CultivationEncounters.Path.scent && (pet == null || !pet.getString("id").equals(input.getString("petId")))) {
                throw denied("出游灵宠已变更，请重新选择");
            }
            boolean feed = ApiV3WriteInputs.bool(input, "feed", false);
            boolean suppliesOnlyWhenRewarded = ApiV3WriteInputs.bool(input, "suppliesOnlyWhenRewarded",
                    trip == null || trip.optBoolean("suppliesOnlyWhenRewarded", true));
            if (feed && pet == null) throw denied("独行时不能喂食兽粮");
            var previousPet = CultivationExpedition.companion(p);
            String previousId = previousPet == null ? "" : previousPet.getString("id");
            String petId = pet == null ? "" : pet.getString("id");
            boolean preferHerbs = ApiV3WriteInputs.bool(input, "preferHerbs",
                    trip != null && !petId.isEmpty() && petId.equals(previousId) && trip.optBoolean("preferHerbs"));
            if (preferHerbs && CultivationPetSpecialty.of(pet) != CultivationPetSpecialty.momota)
                throw denied("只有摸摸獭能整理战利品");
            if (pet != null && !petId.equals(p.optString("tidePetId"))) p.remove("tidePetId");
            if (trip == null || destination != trip.getInt("region") || !petId.equals(previousId)) {
                trip = CultivationExpedition.fresh(destination, pet, feed, now);
                p.put("expedition", trip);
            }
            trip.put("feed", feed).put("preferHerbs", preferHerbs).put("suppliesOnlyWhenRewarded", suppliesOnlyWhenRewarded);
            if (choose && region(p) != destination) {
                leaveWorldFight(actor, p);
                p.put("worldRegion", destination).put("worldX", 2).put("worldY", 2);
                markPresence(actor, destination, 2, 2, now);
            }
        }
        CultivationFormation.setHunting(p, active);
        return new JSONObject().put("active", active).put("realm", p.getInt("realm"))
                .put("message", active ? "已在" + regionName(trip.getInt("region")) + "开始后台历练" : "已暂停历练");
    }

    boolean settleExpedition(String actor, JSONObject p, long from, long until, long now, JSONObject homePet, HuntClock hunt) throws RepositoryException {
        if (!p.has("expedition")) {
            // 升级前的巡猎仍结算全部应得基础物资，额外地图事件从首次读取后开始。
            if (p.getBoolean("hunting") && until > p.getLong("lastAt")) {
                p.put("expedition", CultivationExpedition.fresh(region(p), homePet, false, now));
            }
            return false;
        }
        boolean changedHome = false;
        var trip = p.getJSONObject("expedition");
        var savedPet = CultivationExpedition.companion(p);
        boolean advancing = p.getBoolean("hunting") && from < until && !p.has("worldFight");
        if (savedPet != null && (homePet == null || !savedPet.getString("id").equals(homePet.getString("id")))) {
            if (advancing) {
                // 完成时间早于退休的事件仍属旧宠。恰在退休毫秒或没有归档的按独行结算。
                var retired = archives.select("SELECT retiredAt FROM `" + archives.getName() + "` WHERE oId=? AND userId=? FOR SHARE",
                        savedPet.getString("id"), actor);
                if (!retired.isEmpty()) {
                    long lastWithPet = Math.min(until, retired.getFirst().getLong("retiredAt") - 1);
                    if (from < lastWithPet) {
                        changedHome = advanceExpedition(actor, p, from, lastWithPet, hunt);
                        from = lastWithPet;
                    }
                }
            }
            trip.put("companion", JSONObject.NULL).put("path", "footprints").put("feed", false).put("preferHerbs", false);
            p.remove("tidePetId");
        }
        if (advancing && from < until) {
            changedHome |= advanceExpedition(actor, p, from, until, hunt);
        }
        return changedHome;
    }

    private boolean advanceExpedition(String actor, JSONObject p, long from, long until, HuntClock hunt) throws RepositoryException {
        var events = new CultivationExpedition.Events() {
            boolean changedHome;
            // 离线事件按发生日结算。持有当日行锁，本段后续遭遇复用已用次数。
            String dailyId;
            JSONObject counts;
            Boolean garage, partners;
            public void settleHunt(long at) throws RepositoryException { hunt.settle(at); }
            private JSONObject dayCounts(long at) throws RepositoryException {
                String id = rewardDate(at) + ":" + actor;
                if (!id.equals(dailyId)) {
                    ensureDailyRow(id);
                    counts = daily.select("SELECT `normal`,`explore` FROM `" + daily.getName()
                            + "` WHERE oId=? FOR UPDATE", id).getFirst();
                    dailyId = id;
                }
                return counts;
            }
            public boolean normalRewardAvailable(long at) throws RepositoryException {
                return dayCounts(at).getInt("normal") < Quota.normal.limit;
            }
            public boolean reserve(Quota quota, long at) throws RepositoryException {
                int used = dayCounts(at).getInt(quota.name());
                if (used >= quota.limit || !incrementQuota(dailyId, quota)) return false;
                counts.put(quota.name(), used + 1);
                return true;
            }
            public JSONObject income(int region, Quota quota, Loot loot, String name, long at, long ordinal, JSONObject pet) throws RepositoryException {
                var growth = pet == null ? null : practice.award(actor, "out:" + ordinal, pet, quota, at);
                var receipt = loot.json().put("event", name).put("at", at).put("homeGrowth", growth);
                record(p, receipt, region, at);
                if (quota == Quota.normal) economy.battle(actor, region, receipt, at);
                else economy.explore(actor, region, receipt, at);
                if (growth != null && !growth.getBoolean("archived")) changedHome = true;
                return growth;
            }
            public boolean hasGarage() throws RepositoryException {
                if (garage == null) garage = CultivationWorldService.this.hasGarage(actor);
                return garage;
            }
            public boolean hasPartners() throws RepositoryException {
                if (partners == null) partners = CultivationWorldService.this.hasPartners(actor);
                return partners;
            }
        };
        CultivationExpedition.advance(p, from, until, events);
        return events.changedHome;
    }

    public JSONObject catalog() { return CultivationWorld.catalog(); }

    public boolean supports(String action) {
        return switch (action) {
            case "travel","attack","boss-join","boss-leave","explore","guild-create","guild-join","guild-leave",
                    "guild-craft","guild-contribute","guild-publish" -> true;
            default -> false;
        };
    }

    boolean settle(final String actor, final JSONObject p, final long now) throws RepositoryException {
        boolean changedHome = false;
        // 账号锁已保证只有一个领取者。此处不锁待领索引范围，其他战斗可以继续插入新奖励。
        for (var candidate : rewards.select("SELECT oId FROM `" + rewards.getName()
                + "` WHERE actor=? ORDER BY earnedAt,oId LIMIT 100", actor)) {
            final var current = rewards.select("SELECT oId,realm,earnedAt,lootJson FROM `" + rewards.getName()
                    + "` WHERE oId=? FOR UPDATE", candidate.getString("oId"));
            if (current.isEmpty()) continue;
            final var row = current.getFirst();
            final var loot = new JSONObject(row.getString("lootJson"));
            final int realm = row.getInt("realm");
            final boolean rewarded = !loot.optBoolean("bossEnded");
            var participantPet = (JSONObject) loot.remove("practicePet");
            if (rewarded && participantPet != null) {
                var growth = practice.award(actor, "boss:" + realm + ":" + loot.getInt("generation"),
                        participantPet, Quota.elite, row.getLong("earnedAt"));
                loot.put("homeGrowth", growth);
                if (growth != null && !growth.getBoolean("archived")) changedHome = true;
            }
            if (loot.has("generation")) {
                rememberBoss(p, realm, loot.getInt("generation"), row.getLong("earnedAt"),
                        loot.optBoolean("exhausted") ? "exhausted" : "victory", rewarded, loot);
            }
            if (!rewarded) {
                // 弃领或次数已满的同行者也能确认准确离场时刻，无奖励、无收支流水。
                rewards.remove(row.getString("oId"));
                continue;
            }
            final JSONArray grades = loot.getJSONArray("catalysts");
            int[] catalysts = {grades.getInt(0), grades.getInt(1), grades.getInt(2), grades.getInt(3)};
            if (loot.has("herb")) {
                CultivationRules.award(p, realm, loot.getInt("herb"), loot.getInt("beast"), catalysts,
                        loot.getLong("stones"), loot.getInt("food"));
            } else {
                CultivationRules.awardLegacy(p, realm, loot.getInt("main"), catalysts, loot.getLong("stones"));
            }
            loot.remove("petTalent");
            loot.remove("battleReport");
            loot.remove("exhausted");
            loot.remove("generation");
            record(p, loot, realm, row.getLong("earnedAt"));
            economy.battle(actor, realm, loot, now);
            rewards.remove(row.getString("oId"));
        }
        final JSONObject battle = p.optJSONObject("worldFight");
        if (battle != null && !battle.optBoolean("auto")) {
            int realm = battle.getInt("region");
            String target = battle.getString("target");
            JSONObject live = monster(monsterRow(realm + ":" + target, true), realm, "elite".equals(target), now);
            if (live.getInt("generation") != battle.getInt("generation") || live.getInt("hp") <= 0
                    || now >= battle.getLong("until")) leaveBattle(p);
        }
        if (p.getInt("hp") == 0 && now >= p.optLong("worldNextAttack")) p.put("hp", p.getInt("maxHp"));
        return changedHome;
    }

    public JSONObject view(String actor, JSONObject p, long now, JSONObject companion) throws RepositoryException {
        int realm = region(p), x = x(p), y = y(p);
        markPresence(actor, realm, x, y, now);
        final JSONArray nearby = new JSONArray();
        for (var row : positions.select("SELECT u.userName,u.userNickname,p.tileX,p.tileY,style.variant AS portraitVariant,"
                + "JSON_UNQUOTE(JSON_EXTRACT(c.stateJson,'$.gear.equipped.outfit')) outfit,"
                + "JSON_UNQUOTE(JSON_EXTRACT(c.stateJson,'$.gear.equipped.dye')) dye,"
                + "JSON_UNQUOTE(JSON_EXTRACT(c.stateJson,'$.gear.equipped.relic')) relic,"
                + "JSON_UNQUOTE(JSON_EXTRACT(c.stateJson,'$.gear.paperDoll')) paperDoll FROM `" + positions.getName()
                + "` p LEFT JOIN `" + players.getName() + "` c ON c.oId=p.oId LEFT JOIN `" + portraits.getName() + "` style ON style.oId=c.oId JOIN `" + users.getName() + "` u ON u.oId COLLATE utf8mb4_0900_ai_ci=p.oId"
                + " WHERE p.region=? AND p.seenAt>? AND p.oId<>? AND u.userStatus=0 ORDER BY p.seenAt DESC,p.oId",
                realm, now - 5 * MINUTE, actor)) {
            String nickname = row.optString("userNickname");
            String stored = row.optString("paperDoll");
            JSONObject look = stored.isEmpty() ? null : new JSONObject(stored);
            String outfit = CultivationEquipment.outfitForLook(look, row.optString("outfit"));
            nearby.put(CultivationEquipment.publicAppearance(outfit, row.optString("dye"))
                    .put("relic", CultivationEquipment.publicRelic(row.optString("relic")))
                    .put("portraitVariant", CultivationEquipment.publicPortraitVariant(row))
                    .put("paperDoll", CultivationEquipment.publicPaperDoll(look))
                    .put("name", nickname.isBlank() ? row.getString("userName") : nickname)
                    .put("x", row.getInt("tileX")).put("y", row.getInt("tileY")));
        }
        final String guild = p.optString("guildId");
        var directory = guilds.select("SELECT oId,name,theme,members FROM `" + guilds.getName()
                + "` WHERE members>0 AND members<? ORDER BY members DESC,oId LIMIT 30", GUILD_LIMIT);
        final JSONArray available = new JSONArray();
        directory.forEach(row -> available.put(guildView(row)));
        final JSONArray inhabitants = new JSONArray().put(currentBoss(actor, p, realm, now));
        return new JSONObject().put("region", realm).put("x", x).put("y", y).put("nearby", nearby)
                .put("companion", companion == null ? JSONObject.NULL : companion).put("groveJournal", CultivationEncounters.groveJournal(p))
                .put("encounterJournal", CultivationEncounters.journal(p))
                .put("monsters", inhabitants).put("bossReports", list(p, "bossReports")).put("guild", guild.isEmpty() ? JSONObject.NULL : memberGuild(actor, p, guild, now))
                .put("guilds", available).put("collection", list(p, "worldCollection"))
                .put("recent", recentView(p)).put("fusion", new JSONObject().put("pet", companion != null)
                        .put("garage", hasGarage(actor)).put("partners", hasPartners(actor))).put("daily", dailyView(actor, now))
                .put("nextAttackAt", p.optLong("worldNextAttack")).put("nextExploreAt", p.optLong("worldNextExplore"));
    }

    public JSONObject command(String actor, JSONObject p, String action, JSONObject input, long now, JSONObject homePet) throws RepositoryException {
        final Set<String> fields = switch (action) {
            case "travel" -> Set.of("region", "x", "y");
            case "attack" -> Set.of("region", "target", "generation");
            case "boss-join" -> Set.of("region", "generation");
            case "boss-leave" -> Set.of();
            case "guild-create" -> Set.of("name", "theme");
            case "guild-join", "guild-publish" -> Set.of("guildId");
            case "guild-contribute" -> Set.of("guildId", "theme", "realm", "date");
            case "explore", "guild-leave", "guild-craft" -> Set.of();
            default -> throw ApiV3WriteInputs.invalid();
        };
        var optional = switch (action) {
            case "attack" -> Set.of("mode", "feed", "seal");
            case "boss-join" -> Set.of("mode", "feed");
            case "explore" -> Set.of("region", "path", "petId");
            case "guild-leave" -> Set.of("guildId", "confirmDissolve");
            case "guild-craft" -> Set.of("realm", "guildId", "theme");
            default -> Set.<String>of();
        };
        if (!input.keySet().containsAll(fields) || input.keySet().stream().anyMatch(k -> !fields.contains(k) && !optional.contains(k)))
            throw ApiV3WriteInputs.invalid();
        return switch (action) {
            case "travel" -> {
                int realm = number(input, "region", 8), x = number(input, "x", SIZE - 1), y = number(input, "y", SIZE - 1);
                if (realm > p.getInt("realm")) throw denied("当前境界尚未解锁这张地图");
                if (realm != region(p) || x != x(p) || y != y(p)) leaveWorldFight(actor, p);
                p.put("worldRegion", realm).put("worldX", x).put("worldY", y);
                markPresence(actor, realm, x, y, now);
                yield new JSONObject().put("message", "已前往" + regionName(realm)).put("region", realm).put("x", x).put("y", y);
            }
            case "attack", "boss-join" -> attack(actor, p, input, action.equals("boss-join"), homePet);
            case "boss-leave" -> {
                if (!autoFight(p)) throw denied("当前没有正在迎战的首领");
                leaveWorldFight(actor, p);
                yield new JSONObject().put("message", "已撤出首领战，本场有效伤害仍参与分奖");
            }
            case "explore" -> explore(actor, p, input, homePet);
            case "guild-create", "guild-join", "guild-leave" -> membership(p, action, input);
            case "guild-craft", "guild-contribute", "guild-publish" -> study(actor, p, action, input, now);
            default -> throw ApiV3WriteInputs.invalid();
        };
    }

    private static boolean autoFight(JSONObject player) {
        var fight = player.optJSONObject("worldFight");
        return fight != null && fight.optBoolean("auto");
    }

    void disarm(String actor, String slot, int generation) throws RepositoryException {
        var row = monsterRow(slot, true);
        if (row.getInt("generation") != generation) return;
        var hits = new JSONObject(row.getString("damageJson"));
        var hit = hits.optJSONObject(actor);
        if (hit != null && hit.optBoolean("auto")) {
            hit.put("auto", false);
            monsters.update(slot, new JSONObject().put("damageJson", hits.toString()), "damageJson");
        }
    }

    private void leaveWorldFight(String actor, JSONObject p) throws RepositoryException {
        if (autoFight(p)) {
            var fight = p.getJSONObject("worldFight");
            disarm(actor, fight.getInt("region") + ":elite", fight.getInt("generation"));
            p.put("worldBossOccupiedUntil", System.currentTimeMillis());
        }
        leaveBattle(p);
    }

    JSONObject battleCompanion(String actor, JSONObject p) throws RepositoryException {
        return selectedCompanion(p, currentHomeCompanion(actor));
    }

    private static JSONObject selectedCompanion(JSONObject p, JSONObject current) {
        if (!p.has("expedition")) return current;
        var chosen = CultivationExpedition.companion(p);
        return current != null && chosen != null && chosen.getString("id").equals(current.getString("id")) ? current : null;
    }

    private JSONObject attack(String actor, JSONObject p, JSONObject input, boolean join, JSONObject homePet) throws RepositoryException {
        final int realm = number(input, "region", 8);
        if (!join && !"elite".equals(ApiV3WriteInputs.string(input, "target", 8, false)))
            throw denied("普通魔兽会在外出历练时随机遭遇");
        final int generation = number(input, "generation", Integer.MAX_VALUE);
        final String mode = input.has("mode") ? ApiV3WriteInputs.string(input, "mode", 6, false) : null;
        if (mode != null && !Set.of("assist", "reward").contains(mode)) throw ApiV3WriteInputs.invalid();
        final boolean feed = ApiV3WriteInputs.bool(input, "feed", false);
        final String seal = input.has("seal") ? ApiV3WriteInputs.string(input, "seal", 6, false) : null;
        if (realm != region(p) || realm > p.getInt("realm")) throw denied("请先进入首领所在地图");
        final JSONObject row = monsterRow(realm + ":elite", true);
        final long now = System.currentTimeMillis();
        final JSONObject live = monster(row, realm, true, now);
        if (generation != live.getInt("generation") || live.getInt("hp") <= 0) throw denied("这场战斗已结束，请刷新地图");
        JSONObject existing = p.optJSONObject("worldFight");
        if (autoFight(p)) {
            if (join || seal == null) throw denied("本场首领战正在自动出招");
            if (existing.getInt("region") != realm || existing.getInt("generation") != generation)
                throw denied("这场战斗已结束，请刷新地图");
            JSONObject hit = new JSONObject(row.getString("damageJson")).getJSONObject(actor);
            if (!"tide-seal".equals(hit.getJSONObject("loadout").optString("active")) || hit.optInt("charge") != 4
                    || !Set.of("attack", "guard").contains(seal) || existing.has("seal"))
                throw denied("归潮印须蓄满四次，且每次只能选择一种战技");
            existing.put("seal", seal);
            return new JSONObject().put("message", "已选好归潮印战技，下一击施放");
        }
        if (!join && (x(p) != live.getInt("x") || y(p) != live.getInt("y"))) throw denied("请先移动到首领所在的位置");
        if (now < p.optLong("worldNextAttack") || p.getInt("hp") <= 0) throw denied("还在调息，稍后再出招");
        if (join) {
            p.put("worldX", live.getInt("x")).put("worldY", live.getInt("y"));
            CultivationBossTicker.wake(now);
        }
        var pet = selectedCompanion(p, homePet);
        var fight = new JSONObject().put("region", realm).put("target", "elite").put("generation", generation)
                .put("auto", join).put("pet", pet != null).put("companion", pet).put("feed", feed);
        p.remove("meditating");
        return strikeBoss(actor, p, realm, row, live, fight, mode, seal, now);
    }

    /** 只推进本人已主动选择的首领，不追打新一代。持有本人角色行锁后才取得公共首领锁。 */
    long settleBoss(String actor, JSONObject p, long now) throws RepositoryException {
        long occupied = p.optLong("worldBossOccupiedUntil");
        if (!autoFight(p)) return occupied;
        final var fight = p.getJSONObject("worldFight");
        final int realm = fight.getInt("region");
        var row = monsterRow(realm + ":elite", true);
        final long nextAt = p.getLong("worldNextAttack");
        if (row.getInt("generation") != fight.getInt("generation") || row.getInt("hp") <= 0) {
            long end = row.getLong("respawnAt") - BOSS_RESPAWN_MS;
            if (row.getInt("generation") != fight.getInt("generation")) {
                String receiptId = realm + ":elite:" + fight.getInt("generation") + ":" + actor;
                var closed = rewards.select("SELECT earnedAt FROM `" + rewards.getName() + "` WHERE oId=? FOR SHARE", receiptId);
                end = closed.isEmpty() ? nextAt : closed.getFirst().getLong("earnedAt");
            }
            occupied = Math.max(occupied, Math.min(now, end));
            p.put("worldBossOccupiedUntil", occupied);
            leaveBattle(p);
            return occupied;
        }
        // 同境最弱徒手每击至少削去首领 1/20 气血，整战至多 20 回合。
        long cutoff = bossTurnCutoff(new JSONObject(row.getString("damageJson")), actor, now);
        for (long at = nextAt; at <= cutoff && autoFight(p); at += BOSS_TURN_MS) {
            var live = monster(row, realm, true, at);
            String seal = fight.has("seal") ? (String) fight.remove("seal") : null;
            strikeBoss(actor, p, realm, row, live, fight, null, seal, at);
            occupied = Math.max(occupied, row.getInt("hp") == 0 ? row.getLong("respawnAt") - BOSS_RESPAWN_MS : at);
        }
        // 返回值暂停正在进行的首领战期间的普通历练。持久值只记录已经发生的回合，
        // 避免查看页面把跨日补算的实际止战时间推迟到打开页面之时。
        p.put("worldBossOccupiedUntil", occupied);
        return autoFight(p) ? now : occupied;
    }

    private JSONObject strikeBoss(String actor, JSONObject p, int realm, JSONObject row, JSONObject live,
                                  JSONObject fight, String mode, String seal, long at) throws RepositoryException {
        final String slot = realm + ":elite";
        final int generation = fight.getInt("generation");
        final String fightId = slot + ":" + generation;
        JSONObject contributions = new JSONObject(row.getString("damageJson"));
        final JSONObject hit = participant(contributions, actor, mode);
        if (!hit.has("loadout")) {
            hit.put("loadout", hit.optInt("damage") == 0 ? CultivationEquipment.loadout(p) : CultivationCombat.bare());
        }
        // 沿用同一世代第一次出手时的同行与装备。中途换宠、离开再加入都不改变已造成的贡献。
        if (!hit.has("pet")) hit.put("pet", fight.getBoolean("pet"));
        if (hit.optInt("damage") == 0 && hit.optInt("hits") == 0) {
            var pet = fight.optJSONObject("companion");
            if (pet != null) {
                CultivationPetTalent.begin(hit, pet, CultivationExpedition.takeTide(p, pet));
                if (hit.has("petTalent")) {
                    var payoutPet = new JSONObject(pet, new String[]{"id", "name", "species"});
                    var growth = pet.optJSONObject("growth");
                    if (growth != null) payoutPet.put("growth", new JSONObject(growth,
                            new String[]{"combatHomeExperience", "combatExperience"}));
                    hit.put("practicePet", payoutPet);
                }
                var trip = p.optJSONObject("expedition");
                if ("momota".equals(pet.optString("species")) && trip != null && trip.optBoolean("preferHerbs")) {
                    hit.put("preferHerbs", true);
                }
            }
        }
        fight.remove("companion"); // 首击后只有本代公共贡献行决定特长，即使中途换宠也不会再预蓄。
        hit.remove("exhausted");
        long validUntil = at + 3 * MINUTE;
        CultivationRules.beginBattle(p, fightId, validUntil);
        p.put("worldFight", fight.put("until", validUntil)).put("worldNextAttack", at + BOSS_TURN_MS);
        final JSONObject result = CultivationCombat.turn(p, hit, realm, true, hit.getBoolean("pet"), fight.getBoolean("feed"),
                live.getInt("hp"), seal).put("at", at).put("generation", generation);
        final int damage = result.getInt("damage"), hp = result.getInt("remaining");
        credit(hit, damage, 0);
        hit.put("remainingHp", p.getInt("hp")).put("maxHp", p.getInt("maxHp"))
                .put("monsterRemainingHp", hp).put("monsterMaxHp", live.getInt("maxHp"));
        hit.put("auto", fight.getBoolean("auto") && p.getInt("hp") > 0).put("lastHitAt", at);
        long respawn = 0;
        if (hp == 0) {
            // 离线补算不能将公共击杀记到其他玩家的真实出手之前。
            long killedAt = at;
            for (String id : contributions.keySet()) killedAt = Math.max(killedAt, contributions.getJSONObject(id).optLong("lastHitAt"));
            for (Share share : distribute(contributions, realm, true, fightId, ThreadLocalRandom.current())) {
                var participant = contributions.getJSONObject(share.actor());
                boolean eligible = !"assist".equals(mode(participant)) && reserve(share.actor(), Quota.elite, killedAt);
                var talent = participant.optJSONObject("petTalent");
                JSONObject loot;
                if (eligible) {
                    Loot sorted = CultivationExpedition.sortLoot(share.loot(), participant.optBoolean("preferHerbs"));
                    if (sorted != share.loot()) CultivationPetTalent.converted(participant);
                    loot = sorted.json().put("event", ELITE[realm] + "战利品");
                } else {
                    loot = new JSONObject().put("bossEnded", true);
                }
                if (eligible && actor.equals(share.actor())) result.put("reward", new JSONObject(loot.toString()));
                // 与该参与者的唯一胜利回执同行，保留助战者的报告；只存该物种实际触发的字段。
                loot.put("generation", generation).put("battleReport", bossReport(participant, true));
                if (talent != null) loot.put("petTalent", talent);
                if (participant.has("wardBlocked")) loot.put("wardBlocked", participant.getInt("wardBlocked"));
                if (eligible) loot.put("practicePet", participant.optJSONObject("practicePet"));
                if (participant.optBoolean("exhausted")) loot.put("exhausted", true);
                rewards.add(new JSONObject().put("oId", fightId + ":" + share.actor()).put("actor", share.actor())
                        .put("realm", realm).put("earnedAt", killedAt).put("lootJson", loot.toString()));
            }
            contributions = new JSONObject();
            respawn = killedAt + BOSS_RESPAWN_MS;
            leaveBattle(p);
            result.put("message", "首领已击败，按有效伤害分配了战利品");
        } else if (p.getInt("hp") == 0) {
            hit.put("exhausted", true);
            rememberBoss(p, realm, generation, at, "exhausted", false, hit);
            leaveBattle(p);
            p.put("worldNextAttack", at + 10 * MINUTE);
            result.put("message", "力竭退场，十分钟后恢复气血；已造成的伤害仍参与分配");
        } else result.put("message", "造成 " + damage + " 点有效伤害");
        var counter = result.optJSONObject("counterattack");
        if (counter != null && counter.optInt("wardBlocked") > 0) {
            result.put("message", result.getString("message") + "，金甲丹挡下 " + counter.getInt("wardBlocked") + " 点反击伤害");
        }
        monsters.update(slot, row.put("generation", generation).put("respawnAt", respawn).put("hp", hp)
                .put("damageJson", contributions.toString()), "generation", "respawnAt", "hp", "damageJson");
        return result.put("pathReport", CultivationPathCombat.report(hit)).put("petReport", CultivationPetTalent.report(hit));
    }

    private static final String[] BOSS_VITALS = {"remainingHp", "maxHp", "monsterRemainingHp", "monsterMaxHp"};

    static JSONObject bossReport(JSONObject hit, boolean bossDefeated) {
        var report = CultivationCombat.attachReport(new JSONObject(hit, BOSS_VITALS), CultivationCombat.battleReport(hit));
        // 同伴终结战斗时沿用本人最后一回合的气血。已力竭者同时保留退场时的首领气血。
        if (bossDefeated && !hit.optBoolean("exhausted")) {
            report.put("monsterRemainingHp", 0);
        }
        return report;
    }

    /** 力竭后若仍分到战利品，用同一代的完整结算替换旧报告。迟领的旧代不会冲掉新战报。 */
    static void rememberBoss(JSONObject p, int realm, int generation, long at, String outcome, boolean rewarded, JSONObject details) {
        var report = CultivationPetTalent.report(details);
        var battleReport = details.optJSONObject("battleReport");
        if (battleReport == null) battleReport = bossReport(details, false);
        var entry = new JSONObject().put("region", realm).put("generation", generation).put("at", at)
                .put("outcome", outcome).put("rewarded", rewarded).put("petReport", report).put("wardBlocked", details.optInt("wardBlocked"))
                .put("homeGrowth", details.optJSONObject("homeGrowth"));
        CultivationCombat.attachReport(entry, battleReport);
        var history = new java.util.ArrayList<JSONObject>();
        for (Object previous : list(p, "bossReports")) {
            var row = (JSONObject) previous;
            if (row.getInt("region") == realm && row.getInt("generation") == generation) {
                if (row.getLong("at") > at) return;
            } else history.add(row);
        }
        history.add(entry);
        history.sort(java.util.Comparator.comparingLong(row -> row.getLong("at")));
        p.put("bossReports", new JSONArray(history.subList(Math.max(0, history.size() - 8), history.size())));
    }

    private JSONObject explore(String actor, JSONObject p, JSONObject input, JSONObject homePet) throws RepositoryException {
        if (p.has("expedition")) throw denied("奇遇会在后台历练时自动触发");
        int realm = region(p);
        CultivationEncounters.Path path = CultivationEncounters.path(input, realm);
        JSONObject pet = path == CultivationEncounters.Path.scent ? homePet : null;
        if (path == CultivationEncounters.Path.scent && (pet == null || !pet.getString("id").equals(input.getString("petId")))) {
            throw denied("出游灵宠已变更，请重新选择");
        }
        boolean garage = hasGarage(actor);
        final long now = System.currentTimeMillis();
        if (now < p.optLong("worldNextExplore")) throw denied("这次历练尚未结束");
        boolean rewarded = reserve(actor, Quota.explore, now);
        if (!rewarded && path == null) throw denied("今日三次探索奖励已领完，明天再来历练");
        final int roll = ThreadLocalRandom.current().nextInt(100);
        final var encounter = CultivationExpedition.chooseEncounter(p, realm, pet, roll, now, rewarded);
        final var draw = encounter.draw();
        p.put("worldNextExplore", now + (garage ? 15 : 20) * MINUTE);
        JSONObject result = new JSONObject();
        String message = CultivationExpedition.NO_ENCOUNTER_REWARD;
        if (rewarded) {
            final var loot = CultivationExpedition.explorationLoot(p, realm, draw, hasPartners(actor));
            CultivationExpedition.award(p, realm, loot);
            result = loot.json();
            if (pet != null) result.put("homeGrowth", practice.award(actor, "explore:" + now, pet, Quota.explore, now));
            message = draw.event + "，获得灵植 " + loot.herb() + "、兽材 " + loot.beast()
                    + "、普通药引 " + draw.common + "、灵石 " + loot.stones() + "、兽粮 " + loot.food();
            if (loot.forageHerb() > 0) message += "（含采芝丹多采的 " + loot.forageHerb() + " 份灵植）";
        }
        result.put("event", draw.event).put("at", now).put("rewarded", rewarded);
        if (rewarded) record(p, result, realm, now);
        if (path != null) {
            JSONObject page = CultivationEncounters.visit(p, realm, path, pet, draw, now);
            result.put("grove", page);
            message = page.getString("story") + " " + message;
        }
        return result.put("message", message + encounter.help());
    }

    static boolean dissolveOnExit(JSONObject input, String current, int members) {
        boolean confirmed = false;
        if (!input.isEmpty()) {
            if (!input.has("guildId") || !input.has("confirmDissolve")) throw ApiV3WriteInputs.invalid();
            String expected = ApiV3WriteInputs.string(input, "guildId", 19, false);
            if (!expected.matches("[1-9][0-9]{0,18}")) throw ApiV3WriteInputs.invalid();
            confirmed = ApiV3WriteInputs.bool(input, "confirmDissolve", false);
            if (!expected.equals(current)) {
                throw new ApiV3Exception(409, "guild_membership_changed", "所属宗门已变化，请重新查看。");
            }
        }
        if (members < 1 || confirmed != (members == 1)) {
            throw new ApiV3Exception(409, "guild_membership_changed", "宗门成员情况已变化，请重新查看并确认。");
        }
        return confirmed;
    }

    private JSONObject membership(JSONObject p, String action, JSONObject input) throws RepositoryException {
        final String current = p.optString("guildId");
        if (action.equals("guild-leave")) {
            if (current.isEmpty()) throw new ApiV3Exception(409, "guild_membership_changed", "当前已不在宗门，请重新查看。");
            var guild = requireGuild(current, true);
            int members = guild.getInt("members");
            boolean dissolve = dissolveOnExit(input, current, members);
            if (dissolve) guilds.remove(current);
            else guilds.update(current, guild.put("members", members - 1), "members");
            p.remove("guildId");
            // 此次入宗的贡献随退宗清零，账号当天的共建记录跨宗保留。
            p.remove("guildContributions");
            return new JSONObject().put("message", dissolve ? "已解散宗门，个人收藏保留" : "已离开宗门，个人收藏保留");
        }
        if (!current.isEmpty()) throw denied("已是宗门成员");
        if (action.equals("guild-create")) {
            if (p.getInt("realm") < GUILD_CREATE_REALM) throw denied("达到结丹境才能创建宗门");
            String name = ApiV3WriteInputs.string(input, "name", 24, true);
            if (!name.matches("[\\p{IsHan}A-Za-z0-9·]{2,12}")) throw ApiV3WriteInputs.invalid();
            int theme = number(input, "theme", THEMES.length - 1);
            String id = Ids.genTimeMillisId();
            guilds.add(new JSONObject().put("oId", id).put("name", name).put("theme", theme).put("members", 1));
            p.put("guildId", id);
            return new JSONObject().put("message", "已创立" + name).put("guildId", id);
        }
        final String id = ApiV3WriteInputs.string(input, "guildId", 19, false);
        if (!id.matches("[1-9][0-9]{0,18}")) throw ApiV3WriteInputs.invalid();
        var guild = requireGuild(id, true);
        if (guild.getInt("members") >= GUILD_LIMIT) throw denied("宗门已满员");
        guilds.update(id, guild.put("members", guild.getInt("members") + 1), "members");
        p.put("guildId", id);
        return new JSONObject().put("message", "已加入" + guild.getString("name")).put("guildId", id);
    }

    private JSONObject study(String actor, JSONObject player, String action, JSONObject input, long now) throws RepositoryException {
        String current = player.optString("guildId");
        if (current.isEmpty()) throw new ApiV3Exception(409, "guild_membership_changed", "请先加入宗门");
        // 先锁本人的存档，再锁宗门。两人同时投最后一份或首录同一页时，后到者看到最新进度。
        var study = new CultivationGuild(requireGuild(current, true));
        var result = study.act(actor, player, action, input, now);
        guilds.update(current, new JSONObject().put("progressJson", study.serialize()), "progressJson");
        return result;
    }

    private JSONObject memberGuild(String actor, JSONObject player, String id, long now) throws RepositoryException {
        var row = requireGuild(id, false);
        var roster = new JSONArray();
        var names = new HashMap<String, String>();
        // 只通过宗门索引读取当前同门的公开信息，不锁其他账号，也不向宗门目录投影名册。
        String sql = """
                SELECT p.oId, u.userName, u.userNickname,
                       JSON_VALUE(p.stateJson,'$.realm' RETURNING UNSIGNED) AS tier,
                       JSON_UNQUOTE(JSON_EXTRACT(p.stateJson,'$.ascended')) AS ascended,
                       COALESCE(JSON_VALUE(p.stateJson,'$.guildContributions' RETURNING UNSIGNED),0) AS contributions
                FROM `%s` p JOIN `%s` u ON u.oId COLLATE utf8mb4_0900_ai_ci=p.oId
                WHERE p.guildNo=? AND u.userStatus=?
                ORDER BY contributions DESC, p.oId LIMIT %d
                """.formatted(players.getName(), users.getName(), GUILD_LIMIT);
        for (var member : players.select(sql, id, UserExt.USER_STATUS_C_VALID)) {
            String key = member.getString("oId");
            String nickname = member.optString("userNickname");
            String display = nickname.isBlank() ? member.getString("userName") : nickname;
            names.put(key, display);
            roster.put(new JSONObject().put("name", display).put("me", key.equals(actor))
                    .put("realm", member.getInt("tier")).put("ascended", member.getBoolean("ascended"))
                    .put("contributions", member.getInt("contributions")));
        }
        var study = new CultivationGuild(row).view(player, now, names).put("roster", roster);
        return guildView(row).put("study", study);
    }

    private JSONObject requireGuild(String id, boolean lock) throws RepositoryException {
        var rows = guilds.select("SELECT oId,name,theme,members,progressJson FROM `" + guilds.getName() + "` WHERE oId=?" + (lock ? " FOR UPDATE" : ""), id);
        if (rows.isEmpty()) throw denied("宗门已解散");
        return rows.getFirst();
    }

    private static JSONObject guildView(JSONObject row) {
        return new JSONObject().put("id", row.getString("oId")).put("name", row.getString("name"))
                .put("theme", row.getInt("theme")).put("members", row.getInt("members"));
    }

    private JSONObject monsterRow(String slot, boolean lock) throws RepositoryException {
        var rows = monsters.select("SELECT generation,hp,respawnAt,damageJson FROM `" + monsters.getName() + "` WHERE oId=?"
                + (lock ? " FOR UPDATE" : ""), slot);
        if (rows.isEmpty()) throw new IllegalStateException("修仙区域尚未初始化");
        return rows.getFirst();
    }

    private JSONObject currentBoss(String actor, JSONObject player, int realm, long now) throws RepositoryException {
        var row = monsterRow(realm + ":elite", false);
        var live = monster(row, realm, true, now);
        var fight = player.optJSONObject("worldFight");
        boolean active = autoFight(player) && fight.getInt("region") == realm && fight.getInt("generation") == live.getInt("generation") && live.getInt("hp") > 0;
        var hit = live.getInt("generation") == row.getInt("generation")
                ? new JSONObject(row.getString("damageJson")).optJSONObject(actor) : null;
        var gear = hit == null ? null : hit.optJSONObject("loadout");
        CultivationCombat.attachReport(live, CultivationCombat.battleReport(hit));
        return live.put("petReport", CultivationPetTalent.report(hit)).put("autoBattle", active).put("queuedSeal", active && fight.has("seal") ? fight.getString("seal") : JSONObject.NULL)
                .put("technique", gear == null ? "" : gear.optString("active"))
                .put("hits", hit == null ? 0 : hit.optInt("hits")).put("counters", hit == null ? 0 : hit.optInt("counters"))
                .put("charge", hit == null ? 0 : hit.optInt("charge")).put("mode", hit == null ? JSONObject.NULL : mode(hit))
                .put("countered", hit != null && countered(hit)).put("fed", hit != null && hit.optBoolean("fed"));
    }

    private JSONObject dailyView(String actor, long now) throws RepositoryException {
        String date = rewardDate(now);
        var rows = daily.select("SELECT `normal`,`elite`,`explore` FROM `" + daily.getName() + "` WHERE oId=?", date + ":" + actor);
        var result = rows.isEmpty() ? new JSONObject().put("normal", 0).put("elite", 0).put("explore", 0) : rows.getFirst();
        return result.put("date", date);
    }

    /** 在当前战斗事务内按账号和击杀日期记账。领取旧战利品不会再次占用额度。 */
    private boolean reserve(String actor, Quota quota, long now) throws RepositoryException {
        String id = rewardDate(now) + ":" + actor;
        ensureDailyRow(id);
        return incrementQuota(id, quota);
    }

    private void ensureDailyRow(String id) throws RepositoryException {
        ApiV3TransactionStatements.execute("INSERT INTO `" + daily.getName() + "` (oId,`normal`,`elite`,`explore`) VALUES (?,0,0,0)"
                + " ON DUPLICATE KEY UPDATE oId=oId", id);
    }

    private boolean incrementQuota(String id, Quota quota) throws RepositoryException {
        String table = "`" + daily.getName() + "`", column = "`" + quota.name() + "`";
        return ApiV3TransactionStatements.execute("UPDATE " + table + " SET " + column + "=" + column + "+1"
                + " WHERE oId=? AND " + column + "<?", id, quota.limit) == 1;
    }

    private void markPresence(String actor, int realm, int x, int y, long now) throws RepositoryException {
        var rows = positions.select("SELECT region,tileX,tileY,seenAt FROM `" + positions.getName() + "` WHERE oId=?", actor);
        JSONObject next = new JSONObject().put("oId", actor).put("region", realm).put("tileX", x).put("tileY", y).put("seenAt", now);
        if (rows.isEmpty()) { positions.add(next); return; }
        var old = rows.getFirst();
        if (old.getInt("region") != realm || old.getInt("tileX") != x || old.getInt("tileY") != y || now - old.getLong("seenAt") >= 45_000) {
            positions.update(actor, next, "region", "tileX", "tileY", "seenAt");
        }
    }

    boolean hasPet(String actor) throws RepositoryException {
        return !pets.select("SELECT oId FROM `" + pets.getName() + "` WHERE userId=? LIMIT 1", actor).isEmpty();
    }

    /** 只在已授权的本人事务内查询，一次取走当前宠物与已入账技能，整段离线结算复用此快照。 */
    JSONObject currentHomeCompanion(String actor) throws RepositoryException {
        var rows = pets.select("SELECT p.oId,p.name,p.speciesId,p.experience,s.skillId,s.experience AS skillExperience,s.practiceExperience FROM `"
                + pets.getName() + "` p LEFT JOIN `" + skills.getName() + "` s ON s.petId=p.oId AND s.userId=p.userId"
                + " WHERE p.userId=? FOR SHARE", actor);
        if (rows.isEmpty()) return null;
        var pet = rows.getFirst();
        var companion = new JSONObject().put("id", pet.getString("oId")).put("name", pet.getString("name"))
                .put("species", pet.getString("speciesId"));
        var specialty = CultivationPetSpecialty.of(companion);
        if (specialty != null) {
            int combatExperience = 0, fieldExperience = 0, combatHome = 0, fieldHome = 0;
            for (var row : rows) {
                String skill = row.optString("skillId");
                if (!specialty.combatSkill.equals(skill) && !specialty.fieldSkill.equals(skill)) continue;
                int total = row.getInt("skillExperience"), applied = row.getInt("practiceExperience");
                if (applied < 0 || total < applied)
                    throw new ApiV3Exception(503, "temporarily_unavailable", "宠物成长记录暂不可用，请稍后再试");
                if (specialty.combatSkill.equals(skill)) {
                    combatExperience = total;
                    combatHome = total - applied;
                } else {
                    fieldExperience = total;
                    fieldHome = total - applied;
                }
            }
            int experience = pet.getInt("experience");
            if (experience < 0)
                throw new ApiV3Exception(503, "temporarily_unavailable", "宠物成长记录暂不可用，请稍后再试");
            companion.put("growth", specialty.growth(ApiV3PetRules.level(experience), combatExperience, fieldExperience)
                    .put("combatHomeExperience", combatHome).put("fieldHomeExperience", fieldHome));
        }
        return companion;
    }

    private boolean hasGarage(String actor) throws RepositoryException {
        return !garages.select("SELECT oId FROM `" + garages.getName() + "` WHERE oId=?", actor).isEmpty();
    }

    private boolean hasPartners(String actor) throws RepositoryException {
        return !partners.select("SELECT oId FROM `" + partners.getName() + "` WHERE holder=? AND joined=1 LIMIT 1", actor).isEmpty();
    }

    private static void leaveBattle(JSONObject p) {
        p.remove("worldFight");
        CultivationRules.endBattle(p);
    }

    private static void record(JSONObject p, JSONObject reward, int realm, long now) {
        JSONArray recent = list(p, "worldRecent");
        if (recent.length() >= 16) recent.remove(0);
        p.put("worldRecent", recent.put(new JSONObject(reward.toString()).put("realm", realm).put("at", now)));
    }

    private static JSONArray recentView(JSONObject p) {
        var result = new JSONArray();
        var old = list(p, "worldRecent");
        for (int i = 0; i < old.length(); i++) {
            var entry = old.getJSONObject(i);
            boolean legacy = !entry.has("herb");
            result.put(new JSONObject().put("event", entry.getString("event")).put("at", entry.getLong("at"))
                    .put("realm", entry.getInt("realm")).put("stones", entry.getLong("stones")).put("catalysts", entry.getJSONArray("catalysts"))
                    .put("legacyMain", legacy ? entry.getInt("main") : 0).put("herb", legacy ? 0 : entry.getInt("herb"))
                    .put("beast", legacy ? 0 : entry.getInt("beast")).put("food", legacy ? 0 : entry.getInt("food"))
                    .put("reagents", entry.optJSONObject("reagents")).put("forageHerb", entry.optInt("forageHerb"))
                    .put("homeGrowth", entry.optJSONObject("homeGrowth")));
        }
        return result;
    }

    private static JSONArray list(JSONObject p, String key) {
        JSONArray result = p.optJSONArray(key);
        return result == null ? new JSONArray() : result;
    }

    private static int region(JSONObject p) { return p.optInt("worldRegion", 0); }
    private static int x(JSONObject p) { return p.optInt("worldX", 2); }
    private static int y(JSONObject p) { return p.optInt("worldY", 2); }
    private static int number(JSONObject input, String key, int max) {
        return ApiV3WriteInputs.integer(input, key, -1, 0, max);
    }
}
