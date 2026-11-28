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
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.CultivationWorldDailyRepository;
import org.b3log.symphony.repository.CultivationWorldGuildRepository;
import org.b3log.symphony.repository.CultivationWorldMonsterRepository;
import org.b3log.symphony.repository.CultivationWorldPositionRepository;
import org.b3log.symphony.repository.CultivationWorldRewardRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.b3log.symphony.repository.PartnerMemberRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import static org.b3log.symphony.service.CultivationWorld.*;

/** 以下读写均在修仙账号事务内执行。公共战斗结算只写各人的待领奖励，不反向锁其他账号。 */
@Service
public class CultivationWorldService {
    @Inject private CultivationEconomyService economy;
    @Inject private CultivationWorldDailyRepository daily;
    @Inject private CultivationPlayerRepository players;
    @Inject private CultivationWorldMonsterRepository monsters;
    @Inject private CultivationWorldRewardRepository rewards;
    @Inject private CultivationWorldPositionRepository positions;
    @Inject private CultivationWorldGuildRepository guilds;
    @Inject private UserRepository users;
    @Inject private UserPetRepository pets;
    @Inject private ParkingGarageRepository garages;
    @Inject private PartnerMemberRepository partners;

    public JSONObject catalog() { return CultivationWorld.catalog(); }

    public boolean supports(String action) {
        return switch (action) {
            case "travel","attack","explore","guild-create","guild-join","guild-leave","guild-craft" -> true;
            default -> false;
        };
    }

    public void settle(final String actor, final JSONObject p, final long now) throws RepositoryException {
        // 账号锁已保证只有一个领取者。此处不锁待领索引范围，其他战斗可以继续插入新奖励。
        for (var candidate : rewards.select("SELECT oId FROM `" + rewards.getName()
                + "` WHERE actor=? ORDER BY earnedAt,oId LIMIT 100", actor)) {
            final var current = rewards.select("SELECT oId,realm,earnedAt,lootJson FROM `" + rewards.getName()
                    + "` WHERE oId=? FOR UPDATE", candidate.getString("oId"));
            if (current.isEmpty()) continue;
            final var row = current.getFirst();
            final var loot = new JSONObject(row.getString("lootJson"));
            int realm = row.getInt("realm");
            final JSONArray grades = loot.getJSONArray("catalysts");
            int[] catalysts = {grades.getInt(0), grades.getInt(1), grades.getInt(2), grades.getInt(3)};
            if (loot.has("herb")) {
                CultivationRules.award(p, realm, loot.getInt("herb"), loot.getInt("beast"), catalysts,
                        loot.getLong("stones"), loot.getInt("food"));
            } else {
                CultivationRules.awardLegacy(p, realm, loot.getInt("main"), catalysts, loot.getLong("stones"));
            }
            record(p, loot, realm, row.getLong("earnedAt"));
            economy.battle(actor, realm, loot, now);
            rewards.remove(row.getString("oId"));
        }
        final JSONObject battle = p.optJSONObject("worldFight");
        if (battle != null) {
            int realm = battle.getInt("region");
            String target = battle.getString("target");
            JSONObject live = monster(monsterRow(realm + ":" + target, true), realm, "elite".equals(target), now);
            if (live.getInt("generation") != battle.getInt("generation") || live.getInt("hp") <= 0
                    || now >= battle.getLong("until")) leaveBattle(p);
        }
        if (p.getInt("hp") == 0 && now >= p.optLong("worldNextAttack")) p.put("hp", p.getInt("maxHp"));
    }

    public JSONObject view(String actor, JSONObject p, long now) throws RepositoryException {
        int realm = region(p), x = x(p), y = y(p);
        markPresence(actor, realm, x, y, now);
        final JSONArray nearby = new JSONArray();
        for (var row : positions.select("SELECT u.userName,u.userNickname,p.tileX,p.tileY,"
                + "JSON_UNQUOTE(JSON_EXTRACT(c.stateJson,'$.gear.equipped.outfit')) outfit,"
                + "JSON_UNQUOTE(JSON_EXTRACT(c.stateJson,'$.gear.equipped.dye')) dye,"
                + "JSON_UNQUOTE(JSON_EXTRACT(c.stateJson,'$.gear.paperDoll')) paperDoll FROM `" + positions.getName()
                + "` p LEFT JOIN `" + players.getName() + "` c ON c.oId=p.oId JOIN `" + users.getName() + "` u ON u.oId COLLATE utf8mb4_0900_ai_ci=p.oId"
                + " WHERE p.region=? AND p.seenAt>? AND p.oId<>? AND u.userStatus=0 ORDER BY p.seenAt DESC,p.oId",
                realm, now - 5 * MINUTE, actor)) {
            String nickname = row.optString("userNickname");
            String stored = row.optString("paperDoll");
            JSONObject look = stored.isEmpty() ? null : new JSONObject(stored);
            String outfit = CultivationEquipment.outfitForLook(look, row.optString("outfit"));
            nearby.put(CultivationEquipment.publicAppearance(outfit, row.optString("dye"))
                    .put("paperDoll", CultivationEquipment.publicPaperDoll(look))
                    .put("name", nickname.isBlank() ? row.getString("userName") : nickname)
                    .put("x", row.getInt("tileX")).put("y", row.getInt("tileY")));
        }
        final String guild = p.optString("guildId");
        var directory = guilds.select("SELECT oId,name,theme,members FROM `" + guilds.getName()
                + "` WHERE members>0 AND members<? ORDER BY members DESC,oId LIMIT 30", GUILD_LIMIT);
        final JSONArray available = new JSONArray();
        directory.forEach(row -> available.put(guildView(row)));
        final JSONArray inhabitants = new JSONArray().put(currentMonster(actor, realm, "normal", now)).put(currentMonster(actor, realm, "elite", now));
        final JSONObject companion = companion(actor, false);
        return new JSONObject().put("region", realm).put("x", x).put("y", y).put("nearby", nearby)
                .put("companion", companion == null ? JSONObject.NULL : companion).put("groveJournal", CultivationEncounters.groveJournal(p))
                .put("encounterJournal", CultivationEncounters.journal(p))
                .put("monsters", inhabitants).put("guild", guild.isEmpty() ? JSONObject.NULL : guildView(requireGuild(guild, false)))
                .put("guilds", available).put("collection", list(p, "worldCollection"))
                .put("recent", recentView(p)).put("fusion", new JSONObject().put("pet", companion != null)
                        .put("garage", hasGarage(actor)).put("partners", hasPartners(actor))).put("daily", dailyView(actor, now))
                .put("nextAttackAt", p.optLong("worldNextAttack")).put("nextExploreAt", p.optLong("worldNextExplore"));
    }

    public JSONObject command(String actor, JSONObject p, String action, JSONObject input, long now) throws RepositoryException {
        final Set<String> fields = switch (action) {
            case "travel" -> Set.of("region", "x", "y");
            case "attack" -> Set.of("region", "target", "generation");
            case "guild-create" -> Set.of("name", "theme");
            case "guild-join" -> Set.of("guildId");
            case "explore", "guild-leave", "guild-craft" -> Set.of();
            default -> throw ApiV3WriteInputs.invalid();
        };
        var optional = switch (action) {
            case "attack" -> Set.of("mode", "feed", "seal");
            case "explore" -> Set.of("region", "path", "petId");
            case "guild-craft" -> Set.of("realm");
            default -> Set.<String>of();
        };
        if (!input.keySet().containsAll(fields) || input.keySet().stream().anyMatch(k -> !fields.contains(k) && !optional.contains(k)))
            throw ApiV3WriteInputs.invalid();
        return switch (action) {
            case "travel" -> {
                int realm = number(input, "region", 8), x = number(input, "x", SIZE - 1), y = number(input, "y", SIZE - 1);
                if (realm > p.getInt("realm")) throw denied("当前境界尚未解锁这张地图");
                if (realm != region(p) || x != x(p) || y != y(p)) leaveBattle(p);
                p.put("worldRegion", realm).put("worldX", x).put("worldY", y);
                markPresence(actor, realm, x, y, now);
                yield new JSONObject().put("message", "已前往" + regionName(realm)).put("region", realm).put("x", x).put("y", y);
            }
            case "attack" -> attack(actor, p, input);
            case "explore" -> explore(actor, p, input);
            case "guild-create", "guild-join", "guild-leave" -> membership(p, action, input);
            case "guild-craft" -> craft(p, input);
            default -> throw ApiV3WriteInputs.invalid();
        };
    }

    private JSONObject attack(String actor, JSONObject p, JSONObject input) throws RepositoryException {
        final int realm = number(input, "region", 8);
        final String target = ApiV3WriteInputs.string(input, "target", 8, false);
        if (!Set.of("normal", "elite").contains(target)) throw ApiV3WriteInputs.invalid();
        final String mode = input.has("mode") ? ApiV3WriteInputs.string(input, "mode", 6, false) : null;
        if (mode != null && !Set.of("assist", "reward").contains(mode)) throw ApiV3WriteInputs.invalid();
        final boolean feed = ApiV3WriteInputs.bool(input, "feed", false);
        final boolean elite = target.equals("elite");
        int generation = number(input, "generation", Integer.MAX_VALUE);
        if (region(p) != realm || x(p) != (elite ? 3 : 1) || y(p) != (elite ? 3 : 1)) throw denied("请先移动到魔兽所在的位置");
        final String slot = realm + ":" + target;
        final JSONObject row = monsterRow(slot, true);
        // 请求可能在午夜前进入并在午夜后才取得魔兽锁，整队按这次实际出招时间结算。
        final long now = System.currentTimeMillis();
        if (now < p.optLong("worldNextAttack") || p.getInt("hp") <= 0) throw denied("还在调息，稍后再出招");
        final JSONObject live = monster(row, realm, elite, now);
        if (generation != live.getInt("generation") || live.getInt("hp") <= 0) throw denied("这场战斗已结束，请刷新地图");
        final boolean pet = hasPet(actor);
        final String seal = input.has("seal") ? ApiV3WriteInputs.string(input, "seal", 6, false) : null;
        JSONObject contributions = new JSONObject(row.getString("damageJson"));
        final JSONObject hit = participant(contributions, actor, mode);
        if (!hit.has("loadout")) {
            // 升级前就出过手的旧参战记录，本场保持原来的徒手属性。
            hit.put("loadout", hit.optInt("damage") == 0 ? CultivationEquipment.loadout(p) : CultivationCombat.bare());
        }
        final String fightId = slot + ":" + generation;
        long validUntil = now + 3 * MINUTE;
        CultivationRules.beginBattle(p, fightId, validUntil);
        p.put("worldFight", new JSONObject().put("region", realm).put("target", target).put("generation", generation).put("until", validUntil));
        p.put("worldNextAttack", now + 3_000);
        final JSONObject result = CultivationCombat.turn(p, hit, realm, elite, pet, feed, live.getInt("hp"), seal)
                .put("at", now).put("generation", generation);
        final int damage = result.getInt("damage"), hp = result.getInt("remaining");
        credit(hit, damage, elite ? 0 : CultivationRules.treasureChance(p));
        long respawn = 0;
        if (hp == 0) {
            final var quota = elite ? Quota.elite : Quota.normal;
            // 奖池先决出全体份额，再按账号顺序占用当日额度，弃领的份额作废。
            for (Share share : distribute(contributions, realm, elite, fightId, ThreadLocalRandom.current())) {
                if ("assist".equals(mode(contributions.getJSONObject(share.actor()))) || !reserve(share.actor(), quota, now)) continue;
                JSONObject loot = share.loot().json().put("event", (elite ? ELITE : NORMAL)[realm] + "战利品");
                rewards.add(new JSONObject().put("oId", fightId + ":" + share.actor()).put("actor", share.actor())
                        .put("realm", realm).put("earnedAt", now).put("lootJson", loot.toString()));
                if (actor.equals(share.actor())) result.put("reward", loot);
            }
            contributions = new JSONObject();
            respawn = now + (elite ? 15 : 1) * MINUTE;
            leaveBattle(p);
            result.put("message", "魔兽已击败，按有效伤害分配了战利品");
        } else {
            if (p.getInt("hp") == 0) {
                leaveBattle(p);
                p.put("worldNextAttack", now + 10 * MINUTE);
                result.put("message", "力竭退场，十分钟后恢复气血；已造成的伤害仍参与分配");
            } else result.put("message", "造成 " + damage + " 点有效伤害");
        }
        monsters.update(slot, row.put("generation", generation).put("respawnAt", respawn).put("hp", hp)
                .put("damageJson", contributions.toString()), "generation", "respawnAt", "hp", "damageJson");
        return result;
    }

    private JSONObject explore(String actor, JSONObject p, JSONObject input) throws RepositoryException {
        int realm = region(p);
        CultivationEncounters.Path path = CultivationEncounters.path(input, realm);
        JSONObject pet = path == CultivationEncounters.Path.scent ? companion(actor, true) : null;
        if (path == CultivationEncounters.Path.scent && (pet == null || !pet.getString("id").equals(input.getString("petId")))) {
            throw denied("出游灵宠已变更，请重新选择");
        }
        boolean garage = hasGarage(actor), partner = hasPartners(actor);
        final long now = System.currentTimeMillis();
        if (now < p.optLong("worldNextExplore")) throw denied("这次历练尚未结束");
        if (!reserve(actor, Quota.explore, now)) throw denied("今日三次探索奖励已领完，明天再来历练");
        final var draw = Exploration.forRoll(ThreadLocalRandom.current().nextInt(100));
        int herb = draw.herb + (partner ? 1 : 0);
        final var loot = new Loot(herb, draw.beast, new int[]{draw.common, 0, 0, 0},
                draw.stoneUnits * CultivationRules.stoneRate(realm), draw.food);
        CultivationRules.award(p, realm, loot.herb(), loot.beast(), loot.catalysts(), loot.stones(), loot.food());
        JSONObject result = loot.json().put("event", draw.event).put("at", now);
        p.put("worldNextExplore", now + (garage ? 15 : 20) * MINUTE);
        record(p, result, realm, now);
        String message = draw.event + "，获得灵植 " + herb + "、兽材 " + loot.beast()
                + "、普通药引 " + draw.common + "、灵石 " + loot.stones() + "、兽粮 " + loot.food();
        if (path != null) {
            JSONObject page = CultivationEncounters.visit(p, realm, path, pet, draw, now);
            result.put("grove", page);
            message = page.getString("story") + " " + message;
        }
        return result.put("message", message);
    }

    private JSONObject membership(JSONObject p, String action, JSONObject input) throws RepositoryException {
        final String current = p.optString("guildId");
        if (action.equals("guild-leave")) {
            if (current.isEmpty()) throw denied("尚未加入宗门");
            var guild = requireGuild(current, true);
            int members = guild.getInt("members") - 1;
            if (members == 0) guilds.remove(current);
            else guilds.update(current, guild.put("members", members), "members");
            p.remove("guildId");
            return new JSONObject().put("message", "已离开宗门，个人收藏保留");
        }
        if (!current.isEmpty()) throw denied("已是宗门成员");
        if (action.equals("guild-create")) {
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

    private JSONObject craft(JSONObject p, JSONObject input) throws RepositoryException {
        String id = p.optString("guildId");
        if (id.isEmpty()) throw denied("须先加入宗门才能使用宗门丹坊");
        int theme = requireGuild(id, false).getInt("theme");
        int unlocked = Math.min(8, p.getInt("realm"));
        int realm = input.has("realm") ? number(input, "realm", 8) : unlocked;
        if (realm > unlocked) throw denied("当前境界尚未解锁这张地图");
        var collection = list(p, "worldCollection");
        for (int i = 0; i < collection.length(); i++) {
            var obtained = collection.getJSONObject(i);
            if (realm == obtained.getInt("realm") && theme == obtained.getInt("theme")) throw denied("这一境阶的宗门丹方已收藏");
        }
        var cost = CultivationRules.spend(p, realm, THEME_HERB, THEME_BEAST, (long) THEME_FEE * CultivationRules.stoneRate(realm));
        final var item = new JSONObject().put("name", RECIPES[theme]).put("theme", theme).put("realm", realm);
        p.put("worldCollection", collection.put(item));
        return new JSONObject().put("item", item).put("cost", cost).put("message", "宗门丹坊已炼成" + RECIPES[theme]);
    }

    private JSONObject requireGuild(String id, boolean lock) throws RepositoryException {
        var rows = guilds.select("SELECT oId,name,theme,members FROM `" + guilds.getName() + "` WHERE oId=?" + (lock ? " FOR UPDATE" : ""), id);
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

    private JSONObject currentMonster(String actor, int realm, String target, long now) throws RepositoryException {
        var row = monsterRow(realm + ":" + target, false);
        var live = monster(row, realm, "elite".equals(target), now);
        var hit = live.getInt("generation") == row.getInt("generation")
                ? new JSONObject(row.getString("damageJson")).optJSONObject(actor) : null;
        var gear = hit == null ? null : hit.optJSONObject("loadout");
        return live.put("technique", gear == null ? "" : gear.optString("active"))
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
        String table = "`" + daily.getName() + "`", column = "`" + quota.name() + "`";
        ApiV3TransactionStatements.execute("INSERT INTO " + table + " (oId,`normal`,`elite`,`explore`) VALUES (?,0,0,0)"
                + " ON DUPLICATE KEY UPDATE oId=oId", id);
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

    private JSONObject companion(String actor, boolean lock) throws RepositoryException {
        // 名字、物种和领养身份取同一行；携宠出游时与改名、换宠串行确认本次快照。
        var rows = pets.select("SELECT oId,name,speciesId FROM `" + pets.getName()
                + "` WHERE userId=? LIMIT 1" + (lock ? " FOR SHARE" : ""), actor);
        if (rows.isEmpty()) return null;
        var row = rows.getFirst();
        return new JSONObject().put("id", row.getString("oId")).put("name", row.getString("name"))
                .put("species", row.getString("speciesId"));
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
                    .put("beast", legacy ? 0 : entry.getInt("beast")).put("food", legacy ? 0 : entry.getInt("food")));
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
