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
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONArray;
import org.json.JSONObject;

/** 修仙境界榜只读取上次结算的进度，查询不会创建角色或结算离线收益。 */
@Service
public class CultivationRankingService {
    @Inject private CultivationPlayerRepository players;
    @Inject private UserRepository users;
    @Inject private ApiV3SecurityProofService proofs;

    public JSONObject read(JSONObject identity, int page, int size) throws RepositoryException {
        var tx = ApiV3Transactions.strict(players.beginTransaction());
        try {
            String actor = proofs.authorizePartnerInCurrentTransaction(identity, "profile.read").getString("oId");
            long offset = (long) (page - 1) * size;
            var rows = players.select(rankingSql(), UserExt.USER_STATUS_C_VALID, offset + 1, offset + size, actor);
            long total = rows.getFirst().getLong("total");
            var list = new JSONArray();
            Object me = JSONObject.NULL;
            for (var row : rows) {
                if (row.isNull("userId")) continue;
                int tier = row.getInt("tier");
                boolean ascended = tier == CultivationRules.realmCount();
                long xp = row.getLong("xp");
                var entry = CultivationRules.publicRealm(ascended ? tier - 1 : tier, xp, ascended);
                if (entry == null) throw new IllegalStateException("境界排行进度无效");
                String id = row.getString("userId");
                entry.put("rank", row.getLong("place")).put("tied", row.getLong("peers") > 1)
                        .put("xp", xp).put("userId", id).put("userName", row.getString("userName"))
                        .put("userNickname", row.optString("userNickname", ""));
                long position = row.getLong("positionNo");
                if (offset < position && position <= offset + size) list.put(entry);
                if (actor.equals(id)) me = entry;
            }
            var result = new JSONObject().put("list", list).put("me", me)
                    .put("pagination", new JSONObject().put("page", page).put("pageSize", size)
                            .put("total", total).put("pageCount", (total + size - 1) / size));
            tx.commit();
            return result;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    // SQL 使用和小境界显示相同的九境门槛，在排名前排除损坏的历史修为。
    private static final String XP_LIMIT = xpLimit();

    private static String xpLimit() {
        var limit = new StringBuilder("CASE p.rankRealm");
        for (int realm = 0; realm < CultivationRules.realmCount(); realm++) {
            limit.append(" WHEN ").append(realm).append(" THEN ").append(CultivationRules.realmThreshold(realm));
        }
        return limit.append(" WHEN ").append(CultivationRules.realmCount()).append(" THEN ")
                .append(CultivationRules.realmThreshold(CultivationRules.realmCount() - 1)).append(" ELSE -1 END").toString();
    }

    private String rankingSql() {
        // ID 只稳定翻页顺序；rank 和 peers 只比较进度。飞升统一在同一组。
        return """
                WITH eligible AS (
                    SELECT p.oId userId,p.rankRealm tier,p.rankXp xp,
                           CASE WHEN p.rankRealm=%d THEN 0 ELSE p.rankXp END sortXp
                    FROM `%s` p JOIN `%s` u ON u.oId=p.oId
                    WHERE u.userStatus=? AND u.userName IS NOT NULL AND u.userName<>''
                      AND p.rankRealm IS NOT NULL AND p.rankXp BETWEEN 0 AND %s
                ), ranked AS (
                    SELECT e.*,RANK() OVER (ORDER BY tier DESC,sortXp DESC) place,
                           COUNT(*) OVER (PARTITION BY tier,sortXp) peers,
                           ROW_NUMBER() OVER (ORDER BY tier DESC,sortXp DESC,userId) positionNo
                    FROM eligible e
                ), selected AS (
                    SELECT * FROM ranked WHERE positionNo BETWEEN ? AND ? OR userId=?
                )
                SELECT n.total,s.*,u.userName,u.userNickname FROM (SELECT COUNT(*) total FROM eligible) n
                LEFT JOIN selected s ON 1=1 LEFT JOIN `%s` u ON u.oId=s.userId ORDER BY s.positionNo
                """.formatted(CultivationRules.realmCount(), players.getName(), users.getName(), XP_LIMIT, users.getName());
    }
}
