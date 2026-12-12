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
import org.b3log.symphony.model.Permission;
import org.b3log.symphony.repository.CultivationEconomyRepository;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** 只记修仙资源实际入账，交易和对应物资流水使用同一连接。 */
@Service
public class CultivationEconomyService {
    @Inject private CultivationEconomyRepository totals;
    @Inject private CultivationPlayerRepository players;
    @Inject private ApiV3AdminService admin;
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");

    void starter(String actor, JSONObject player, long now) throws RepositoryException {
        var stock = player.getJSONArray("materials").getJSONObject(0);
        add(actor, 0, "starter", "income", stock, player.getLong("stones"), stock.getJSONArray("catalysts"), now);
    }

    void hunt(String actor, JSONObject reward, long now) throws RepositoryException {
        int realm = reward.getInt("realm");
        int reagentRealm = reward.optInt("reagentRealm", realm);
        if (realm == reagentRealm || reward.optJSONObject("reagents") == null) {
            income(actor, realm, "hunt", reward, now);
            return;
        }
        JSONObject basic = new JSONObject(reward, new String[]{"herb", "beast", "catalysts", "stones"});
        income(actor, realm, "hunt", basic, now);
        var regional = new JSONObject().put("reagents", reward.getJSONObject("reagents"));
        add(actor, reagentRealm, "hunt", "income", regional, 0, new JSONArray(new int[4]), now);
    }

    void battle(String actor, int realm, JSONObject reward, long now) throws RepositoryException {
        income(actor, realm, "battle", reward, now);
    }

    void explore(String actor, int realm, JSONObject reward, long now) throws RepositoryException {
        income(actor, realm, "explore", reward, now);
    }

    private void income(String actor, int realm, String source, JSONObject reward, long now) throws RepositoryException {
        add(actor, realm, source, "income", reward, reward.getLong("stones"), reward.getJSONArray("catalysts"), now);
    }

    void command(String actor, String action, JSONObject player, JSONObject result, long now) throws RepositoryException {
        switch (action) {
            case "explore" -> {
                if (result.getBoolean("rewarded")) explore(actor, player.optInt("worldRegion", 0), result, result.getLong("at"));
            }
            case "synthesize" -> {
                int realm = result.getInt("realm");
                var empty = new JSONObject();
                add(actor, realm, action, "expense", empty, 0, catalyst(result.getInt("spentGrade"), result.getInt("spentQuantity")), now);
                add(actor, realm, action, "income", empty, 0, catalyst(result.getInt("grade"), result.getInt("quantity")), now);
            }
            case "recycle" -> recordRecycling(actor, result.getJSONArray("items"), now);
            case "refine", "artifact-convert", "rubbing", "guild-craft", "guild-contribute", "gear-forge", "gear-reforge", "gear-engrave", "formation-upgrade", "path-refine" -> {
                JSONObject cost = result.getJSONObject("cost");
                String source = "refine".equals(action) ? "refine:" + result.getString("pill") : action;
                var grades = cost.has("catalystGrade") ? catalyst(cost.getInt("catalystGrade"), cost.getInt("catalystsUsed"))
                        : new JSONArray(new int[4]);
                add(actor, cost.getInt("realm"), source, "expense", cost, cost.getLong("stones"), grades, now);
            }
            default -> { /* 穿戴、积分购买与其他无材料变化的操作不入修仙物资账。 */ }
        }
    }

    private void recordRecycling(String actor, JSONArray items, long now) throws RepositoryException {
        for (Object value : items) {
            final JSONObject line = (JSONObject) value;
            final int realm = line.getInt("realm"), count = line.getInt("quantity");
            final String item = line.getString("item");
            final var stock = new JSONObject();
            final var grades = item.equals("catalyst") ? catalyst(line.getInt("grade"), count) : new JSONArray(new int[4]);
            switch (item) {
                case "herb", "beast" -> stock.put(item, count);
                case "legacy" -> stock.put("legacyMain", count);
                case "dew" -> stock.put("reagents", new JSONObject().put(item, count));
                default -> { /* 药引已按品级记账，丹药库存不在物资统计列中。 */ }
            }
            add(actor, realm, "recycle", "expense", stock, 0, grades, now);
            add(actor, realm, "recycle", "income", new JSONObject(), line.getLong("stones"), new JSONArray(new int[4]), now);
        }
    }

    private static JSONArray catalyst(int grade, int amount) {
        var quantities = new int[4];
        quantities[grade] = amount;
        return new JSONArray(quantities);
    }

    private void add(String actor, int realm, String source, String direction, JSONObject material,
                     long stones, JSONArray grades, long now) throws RepositoryException {
        String day = bookDay(now).toString();
        String id = day + "/" + actor + "/" + realm + "/" + source + "/" + direction;
        long herb = material.optLong("herb"), beast = material.optLong("beast");
        long legacy = material.has("main") ? material.getLong("main") : material.optLong("legacyMain");
        JSONObject reagents = material.optJSONObject("reagents");
        long dew = reagents == null ? 0 : reagents.optLong("dew");
        long grit = reagents == null ? 0 : reagents.optLong("grit");
        long marrow = reagents == null ? 0 : reagents.optLong("marrow");
        if (stones == 0 && herb == 0 && beast == 0 && legacy == 0 && dew == 0 && grit == 0 && marrow == 0
                && grades.getLong(0) == 0 && grades.getLong(1) == 0 && grades.getLong(2) == 0 && grades.getLong(3) == 0) return;
        String table = "`" + totals.getName() + "`";
        String update = List.of("stones", "herb", "beast", "dew", "grit", "marrow", "legacyMain", "ordinary", "fine", "rare", "perfect")
                .stream().map(field -> field + "=" + table + "." + field + "+incoming." + field)
                .collect(Collectors.joining(","));
        // 账号已由修仙事务串行化，不让不同账号争抢当日同一条总计。
        ApiV3TransactionStatements.execute("INSERT INTO " + table + " "
                + "(oId,bookDay,realm,source,direction,stones,herb,beast,dew,grit,marrow,legacyMain,ordinary,fine,rare,perfect,firstAt) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) AS incoming ON DUPLICATE KEY UPDATE " + update,
                id, day, realm, source, direction, stones, herb, beast, dew, grit, marrow, legacy, grades.getLong(0), grades.getLong(1),
                grades.getLong(2), grades.getLong(3), now);
    }

    static LocalDate bookDay(long timestamp) {
        return Instant.ofEpochMilli(timestamp).atZone(BEIJING).toLocalDate();
    }

    record Window(LocalDate from, LocalDate to, Integer realm) {
        static Window parse(String start, String end, String tier, LocalDate today) {
            try {
                LocalDate to = end == null ? today : LocalDate.parse(end);
                LocalDate from = start == null ? to.minusDays(6) : LocalDate.parse(start);
                if (from.getYear() < 1 || to.getYear() > 9999 || to.isAfter(today) || from.isAfter(to) || ChronoUnit.DAYS.between(from,to) >= 31
                        || (tier != null && !tier.matches("[0-8]"))) throw badRange();
                return new Window(from, to, tier == null ? null : Integer.valueOf(tier));
            } catch (DateTimeException e) { throw badRange(); }
        }

        private static ApiV3Exception badRange() {
            return new ApiV3Exception(422, "invalid_parameters", "请选择不晚于今天的连续 1 至 31 天，境界编号为 0 至 8");
        }
    }

    public JSONObject report(JSONObject identity, String from, String to, String realm) throws RepositoryException {
        var tx = admin.begin();
        try {
            admin.authorizeInCurrentTransaction(identity, "profile.read", Permission.PERMISSION_ID_C_MENU_ADMIN, true);
            long now = System.currentTimeMillis();
            var window = Window.parse(from, to, realm, bookDay(now));
            var start = totals.select("SELECT firstAt FROM `" + totals.getName() + "` WHERE oId='coverage'");
            if (start.size() != 1) throw new ApiV3Exception(503, "unavailable", "修仙经济统计尚未初始化");
            var result = new JSONObject().put("from", window.from.toString()).put("to", window.to.toString())
                    .put("realm", window.realm == null ? JSONObject.NULL : window.realm).put("asOf", now)
                    .put("trackingSince", start.getFirst().getLong("firstAt"))
                    .put("flows", flows(window)).put("gates", gates(window.realm));
            tx.commit();
            return result;
        } finally { ApiV3AdminService.rollbackIfActive(tx); }
    }

    private JSONArray flows(Window window) throws RepositoryException {
        var args = new ArrayList<Object>(List.of(window.from.toString(), window.to.toString()));
        if (window.realm != null) args.add(window.realm);
        var rows = totals.select("SELECT bookDay,realm,source,direction,SUM(stones) stones,SUM(herb) herb,SUM(beast) beast,"
                + "SUM(dew) dew,SUM(grit) grit,SUM(marrow) marrow,SUM(legacyMain) legacyMain,SUM(ordinary) g0,SUM(fine) g1,SUM(rare) g2,SUM(perfect) g3 FROM `" + totals.getName()
                + "` WHERE bookDay BETWEEN ? AND ?" + (window.realm == null ? "" : " AND realm=?")
                + " GROUP BY bookDay,realm,source,direction ORDER BY bookDay DESC,realm,source,direction", args.toArray());
        var out = new JSONArray();
        for (var row : rows) {
            var grades = new JSONArray();
            for (int i = 0; i < 4; i++) grades.put(row.getLong("g" + i));
            out.put(new JSONObject().put("date", row.getString("bookDay")).put("realm", row.getInt("realm"))
                    .put("source", row.getString("source")).put("direction", row.getString("direction"))
                    .put("stones", row.getLong("stones")).put("herb", row.getLong("herb")).put("beast", row.getLong("beast"))
                    .put("reagents", new JSONObject().put("dew", row.getLong("dew")).put("grit", row.getLong("grit")).put("marrow", row.getLong("marrow")))
                    .put("legacyMain", row.getLong("legacyMain")).put("catalysts", grades));
        }
        return out;
    }

    // 在库内聚合已保存的满修为存档。读取不触发账号离线结算，结果最多九行，不传个人存档。
    private JSONArray gates(Integer realm) throws RepositoryException {
        var args = new ArrayList<Object>();
        args.add(CultivationRules.entryRequirements().toString());
        if (realm != null) args.add(realm);
        String sql = """
                WITH rules AS (
                  SELECT t.* FROM JSON_TABLE(?, '$[*]' COLUMNS(
                    r INT PATH '$.realm', thresholdXp BIGINT PATH '$.xp', needH INT PATH '$.herb',
                    needB INT PATH '$.beast', fee BIGINT PATH '$.stones')) AS t
                ), pending AS (
                  SELECT rules.*,p.stateJson s,JSON_EXTRACT(p.stateJson,CONCAT('$.materials[',r,']')) m
                  FROM rules JOIN `%s` p ON JSON_VALUE(p.stateJson,'$.realm' RETURNING SIGNED)=r
                  WHERE JSON_VALUE(p.stateJson,'$.xp' RETURNING SIGNED)>=thresholdXp
                    AND JSON_VALUE(p.stateJson,'$.entryGrade' RETURNING SIGNED)<0
                    AND JSON_UNQUOTE(JSON_EXTRACT(p.stateJson,'$.ascended'))='false' %s
                ), stock AS (
                  SELECT r,GREATEST(0,needH-COALESCE(JSON_VALUE(m,'$.herb' RETURNING SIGNED),0)) h,
                    GREATEST(0,needB-COALESCE(JSON_VALUE(m,'$.beast' RETURNING SIGNED),0)) b,
                    COALESCE(JSON_VALUE(m,'$.legacyMain' RETURNING SIGNED),JSON_VALUE(m,'$.main' RETURNING SIGNED),0) l,
                    COALESCE(JSON_VALUE(m,'$.catalysts[0]' RETURNING SIGNED),0)+COALESCE(JSON_VALUE(m,'$.catalysts[1]' RETURNING SIGNED),0)
                    +COALESCE(JSON_VALUE(m,'$.catalysts[2]' RETURNING SIGNED),0)+COALESCE(JSON_VALUE(m,'$.catalysts[3]' RETURNING SIGNED),0) seeds,
                    JSON_VALUE(s,'$.stones' RETURNING SIGNED)<fee lowStones,
                    (COALESCE(CAST(JSON_UNQUOTE(JSON_EXTRACT(s,CONCAT('$.stacks."',r,'/entry/0"'))) AS SIGNED),0)>0
                      OR COALESCE(CAST(JSON_UNQUOTE(JSON_EXTRACT(s,CONCAT('$.stacks."',r,'/entry/1"'))) AS SIGNED),0)>0
                      OR COALESCE(CAST(JSON_UNQUOTE(JSON_EXTRACT(s,CONCAT('$.stacks."',r,'/entry/2"'))) AS SIGNED),0)>0
                      OR COALESCE(CAST(JSON_UNQUOTE(JSON_EXTRACT(s,CONCAT('$.stacks."',r,'/entry/3"'))) AS SIGNED),0)>0) held
                  FROM pending
                )
                SELECT r realm,COUNT(*) waiting,SUM(held) hasPill,
                  SUM(held=0 AND h+b<=l AND seeds>0 AND lowStones=0) canRefine,
                  SUM(held=0 AND h>l) shortHerb,SUM(held=0 AND b>GREATEST(0,l-h)) shortBeast,
                  SUM(held=0 AND seeds=0) shortCatalyst,SUM(held=0 AND lowStones=1) shortStones
                FROM stock GROUP BY r ORDER BY r
                """.formatted(players.getName(), realm == null ? "" : "AND r=?");
        var counts = new JSONArray();
        var byRealm = players.select(sql, args.toArray());
        var metrics = List.of("waiting", "hasPill", "canRefine", "shortHerb", "shortBeast", "shortCatalyst", "shortStones");
        for (int i = 0; i < 9; i++) {
            if (realm != null && realm != i) continue;
            var item = new JSONObject().put("realm", i);
            for (var field : metrics) item.put(field, 0);
            counts.put(item);
        }
        for (var row : byRealm) {
            var item = counts.getJSONObject(realm == null ? row.getInt("realm") : 0);
            for (var field : metrics) item.put(field, row.getLong(field));
        }
        return counts;
    }
}
