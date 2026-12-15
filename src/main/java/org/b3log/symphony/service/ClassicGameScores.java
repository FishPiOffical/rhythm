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
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.repository.ClassicGameRoundRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.json.JSONObject;

import java.util.List;

/** 旧账只读。闯关取关卡数，ADR 与表情取原始成绩，不把游园币奖励当作成绩。 */
@Service
public class ClassicGameScores {
    @Inject private ClassicGameRoundRepository rounds;
    @Inject private PointtransferRepository points;
    @Inject private UserRepository users;

    public List<JSONObject> top(final int game, final boolean total, final int count) throws RepositoryException {
        if (game == Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_MOFISH
                || game == Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_SMALLMOFISH) {
            // 两款外部游戏仍按积分流水排名，保留字符串类型的通关时间。
            return users.select("SELECT u.*,r.point,r.passTime FROM `" + users.getName()
                    + "` u JOIN (SELECT toId,MAX(sum) AS point,MAX(dataId) AS passTime FROM `" + points.getName()
                    + "` WHERE type=? GROUP BY toId) r ON r.toId=u.oId ORDER BY r.point DESC,r.passTime ASC,u.oId LIMIT ?",
                    game, count);
        }
        final boolean snake = game == Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_EATINGSNAKE_COLLECT;
        if (!snake && game != Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_ADR
                && game != Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_PLAY_EMOJI_PAIR)
            throw new IllegalArgumentException("未知经典游戏榜单");
        final String aggregate = total ? "SUM(score)" : "MAX(score)";
        // 末局时间和最高成绩沿用原榜单分别聚合的规则。贪吃蛇继续按封顶后的正数成绩统计。
        final String result = "SELECT userId," + aggregate + " AS point,MAX(passTime) AS passTime FROM ("
                + "SELECT toId AS userId," + (snake ? "sum" : "dataId+0") + " AS score,time AS passTime FROM `"
                + points.getName() + "` WHERE type=? UNION ALL SELECT userId," + (snake ? "award" : "score")
                + ",passTime FROM `" + rounds.getName() + "` WHERE gameType=? AND settledAt>0"
                + (snake ? " AND award>0" : "") + ") combined GROUP BY userId";
        return users.select("SELECT u.*,r.point" + (snake ? "" : ",r.passTime") + " FROM `" + users.getName()
                + "` u JOIN (" + result + ") r ON r.userId=u.oId ORDER BY r.point DESC,"
                + (snake ? "" : "r.passTime ASC,") + "u.oId LIMIT ?", game, game, count);
    }

    /** 旧版按正数结算成绩的均值向下取整，无成绩时收默认费用。查询异常不能按默认费用扣款。 */
    public int snakeFee(final String user) throws RepositoryException {
        final var rows = rounds.select("SELECT AVG(score) AS averageScore FROM ("
                + "SELECT sum AS score FROM `" + points.getName() + "` WHERE type=? AND toId=?"
                + " UNION ALL SELECT award FROM `" + rounds.getName()
                + "` WHERE gameType=? AND userId=? AND settledAt>0 AND award>0) combined",
                Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_EATINGSNAKE_COLLECT, user,
                Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_EATINGSNAKE_COLLECT, user);
        final int fee = rows.getFirst().optInt("averageScore", 0);
        return fee > 0 ? fee : Pointtransfer.TRANSFER_SUM_C_ACTIVITY_EATINGSNAKE;
    }

    int legacySnakeStarts(final String actor, final long since) throws RepositoryException {
        return points.select("SELECT COUNT(*) AS n FROM `" + points.getName()
                + "` WHERE fromId=? AND type=? AND time>?", actor,
                Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_EATINGSNAKE, since).getFirst().getInt("n");
    }

    boolean legacyAward(final String actor, final int game, final long since) throws RepositoryException {
        return !points.select("SELECT oId FROM `" + points.getName()
                + "` WHERE toId=? AND type=? AND time>=? LIMIT 1", actor, game, since).isEmpty();
    }
}
