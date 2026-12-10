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
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.repository.CultivationDrawResultRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** 修仙付费抽奖后台报表。每笔原始积分扣款只进入统计一次。 */
@Service
public class CultivationDrawReportService {
    @Inject private ApiV3AdminService admin;
    @Inject private PointtransferRepository transfers;
    @Inject private CultivationDrawResultRepository results;
    @Inject private UserRepository users;

    private static final String SCENE = CultivationArtifacts.DRAW_SCENE;
    private static final String LABEL_PREFIX = "修仙神器抽取·";
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");

    public JSONObject report(JSONObject identity, String from, String to, String player, String target,
                             String result, String view, int page, int size) throws RepositoryException {
        var tx = admin.begin();
        try {
            admin.authorizeInCurrentTransaction(identity, "profile.read", Permission.PERMISSION_ID_C_MENU_ADMIN, true);
            long now = System.currentTimeMillis();
            var args = new ArrayList<Object>(List.of(SCENE, Pointtransfer.TRANSFER_TYPE_C_CULTIVATION_PURCHASE,
                    Pointtransfer.ID_C_SYS, now));
            StringBuilder where = new StringBuilder("WHERE t.sourceScene=? AND t.type=? AND t.toId=? AND t.sum>0 AND t.time<=?");
            if (from != null || to != null) {
                if (from == null || to == null) throw ApiV3Requests.invalid();
                var window = CultivationEconomyService.Window.parse(from, to, null, CultivationEconomyService.bookDay(now));
                where.append(" AND t.time>=? AND t.time<?");
                args.add(window.from().atStartOfDay(BEIJING).toInstant().toEpochMilli());
                args.add(window.to().plusDays(1).atStartOfDay(BEIJING).toInstant().toEpochMilli());
            }
            if (!player.isEmpty()) {
                // 流水里的账号可能已删除；碰到数字用户名与另一玩家 ID 相同，优先按 ID 取账。
                where.append("""
                         AND t.fromId=COALESCE(
                           (SELECT oId FROM `%s` WHERE oId=?),
                           (SELECT fromId FROM `%s` WHERE sourceScene=? AND fromId=? LIMIT 1),
                           (SELECT oId FROM `%s` WHERE userName=?))
                        """.formatted(users.getName(), transfers.getName(), users.getName()));
                args.addAll(List.of(player, SCENE, player, player));
            }
            if (!target.isEmpty()) {
                var item = artifact(target);
                if (item == null) throw ApiV3Requests.invalid();
                where.append(" AND (r.artifact=? OR (r.oId IS NULL AND t.dataId=?))");
                args.addAll(List.of(item.id, LABEL_PREFIX + item.title));
            }
            where.append(switch (result) {
                case "" -> "";
                case "won" -> " AND r.won=1";
                case "missed" -> " AND r.won=0";
                case "unknown" -> " AND r.oId IS NULL";
                default -> throw ApiV3Requests.invalid();
            });
            boolean byPlayer = switch (view) {
                case "detail" -> false;
                case "player" -> true;
                default -> throw ApiV3Requests.invalid();
            };
            args.add(size);
            args.add((page - 1L) * size);
            // 同一个 SQL 快照返回合计及当前页。即使当前页为空也保留真实合计。
            var rows = transfers.select(query(where.toString(), byPlayer), args.toArray());
            var totals = rows.getFirst();
            var summary = new JSONObject().put("drawCount", totals.getLong("draws")).put("winCount", totals.getLong("wins"))
                    .put("playerCount", totals.getLong("players")).put("spentPoints", totals.getLong("spent"));
            long total = summary.getLong(byPlayer ? "playerCount" : "drawCount");
            var pagination = new JSONObject().put("page", page).put("pageSize", size)
                    .put("total", total).put("pageCount", (total + size - 1) / size);
            var items = new JSONArray();
            for (var row : rows) {
                if (row.isNull("userId")) continue;
                var item = new JSONObject().put("userId", row.getString("userId"))
                        .put("userName", row.isNull("userName") ? JSONObject.NULL : row.getString("userName"))
                        .put("spentPoints", row.getLong("spentPoints"));
                if (byPlayer) {
                    item.put("drawCount", row.getLong("drawCount")).put("winCount", row.getLong("winCount"))
                            .put("unknownCount", row.getLong("unknownCount"));
                } else {
                    detail(row, item);
                }
                items.put(item);
            }
            var targets = new JSONArray();
            for (var item : CultivationArtifacts.Artifact.values())
                targets.put(new JSONObject().put("id", item.id).put("name", item.title));
            var response = new JSONObject().put("asOf", now).put("view", view).put("targets", targets)
                    .put("summary", summary).put("pagination", pagination).put("items", items);
            tx.commit();
            return response;
        } finally {
            ApiV3AdminService.rollbackIfActive(tx);
        }
    }

    private String query(String where, boolean byPlayer) {
        String order = byPlayer ? "spentPoints DESC,userId" : "eventTime DESC,transferId DESC";
        String pageRows = byPlayer ? """
                SELECT userId,COUNT(*) drawCount,COUNT(CASE WHEN won=1 THEN 1 END) winCount,
                       COUNT(*)-COUNT(won) unknownCount,SUM(spentPoints) spentPoints
                FROM filtered GROUP BY userId
                """ : "SELECT * FROM filtered";
        return """
                WITH filtered AS (
                    SELECT t.oId transferId,t.fromId userId,t.time eventTime,t.sum spentPoints,t.dataId label,r.artifact,r.won
                    FROM `%s` t LEFT JOIN `%s` r ON r.oId=t.oId %s
                ), totals AS (
                    SELECT COUNT(*) draws,COUNT(DISTINCT userId) players,COALESCE(SUM(spentPoints),0) spent,
                           COUNT(CASE WHEN won=1 THEN 1 END) wins FROM filtered
                ), page_rows AS (
                    %s ORDER BY %s LIMIT ? OFFSET ?
                )
                SELECT totals.*,p.*,u.userName FROM totals LEFT JOIN page_rows p ON TRUE
                LEFT JOIN `%s` u ON u.oId=p.userId ORDER BY %s
                """.formatted(transfers.getName(), results.getName(), where, pageRows, order, users.getName(), order);
    }

    private static CultivationArtifacts.Artifact artifact(String id) {
        for (var item : CultivationArtifacts.Artifact.values()) if (item.id.equals(id)) return item;
        return null;
    }

    private static void detail(JSONObject row, JSONObject item) {
        String id = row.optString("artifact", "");
        String label = row.optString("label", "");
        String name = label.startsWith(LABEL_PREFIX) ? label.substring(LABEL_PREFIX.length()) : "";
        if (id.isEmpty()) {
            for (var target : CultivationArtifacts.Artifact.values()) if (target.title.equals(name)) id = target.id;
        } else if (name.isEmpty()) {
            var target = artifact(id);
            if (target != null) name = target.title;
        }
        item.put("transferId", row.getString("transferId")).put("at", row.getLong("eventTime"))
                .put("target", id.isEmpty() ? JSONObject.NULL : id).put("targetName", name.isEmpty() ? JSONObject.NULL : name)
                .put("result", row.isNull("won") ? "unknown" : row.getInt("won") == 1 ? "won" : "missed");
    }
}
