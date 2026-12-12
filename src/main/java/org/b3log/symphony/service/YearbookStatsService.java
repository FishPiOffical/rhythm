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

import org.b3log.latke.Latkes;
import org.b3log.latke.repository.jdbc.util.Connections;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Pointtransfer;
import org.json.JSONObject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** 只供已领取预约的后台任务调用，不依赖页面登录态。仅聊天回顾读取本人留存发言。 */
@Service
public class YearbookStatsService {
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 1, 1);
    private static final long START = FIRST_DAY.atStartOfDay(BEIJING).toInstant().toEpochMilli();
    private static final long END = FIRST_DAY.plusYears(1).atStartOfDay(BEIJING).toInstant().toEpochMilli();
    private static final String SELECT = "SELECT /*+ MAX_EXECUTION_TIME(1500) */ ";
    private static final long HIGHLIGHTS_BUDGET_MS = 5_000;
    private static final long SAVE_RESERVE_MS = 5_000;
    private static final String PUBLIC_ARTICLE = "a.articleStatus=0 AND a.articleAnonymous=0 AND a.articleShowInList=1"
            + " AND a.articleType<>1 AND a.articleTags<>'Sandbox' AND a.articleTags NOT LIKE 'B3log%'";
    private static final String PUBLIC_COMMENT = "c.commentStatus=0 AND c.commentAnonymous=0 AND c.commentVisible=0";

    public JSONObject generate(final String userId, final long asOf, final long leaseUntil) throws SQLException {
        final String prefix = Latkes.getLocalProperty("jdbc.tablePrefix");
        // 专用池连接，同一个只读快照内完成各项汇总。任一查询失败，由队列整份重试。
        try (final Connection connection = Connections.getConnection()) {
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            try {
                return snapshot(connection, prefix, userId, asOf, leaseUntil);
            } finally {
                connection.rollback();
            }
        }
    }

    static JSONObject snapshot(final Connection connection, final String prefix, final String userId,
                               final long asOf, final long leaseUntil) throws SQLException {
        if (prefix == null || !prefix.matches("[A-Za-z0-9_]+") || userId == null || !userId.matches("[1-9][0-9]{0,18}")
                || asOf <= START || asOf > END) {
            throw new IllegalArgumentException("年报统计参数无效");
        }
        final JSONObject report = new JSONObject();
        // 与站内注册时间展示一致。非毫秒格式的旧账号不猜日期。
        if (userId.length() == 13 && Long.parseLong(userId) < asOf) {
            report.put("joinedAt", Long.parseLong(userId));
        }
        final LocalDate lastDay = Instant.ofEpochMilli(asOf - 1).atZone(BEIJING).toLocalDate();
        final String table = "`" + prefix + "_";
        activity(connection, table, userId, lastDay, report);
        // 签到只计实际签到积分流水，按北京时间自然日去重，补签卡和连签奖励不重复计入。
        report.put("checkins", count(connection, "DISTINCT ((`time`+28800000) DIV 86400000)",
                table + "pointtransfer` WHERE fromId=? AND toId=? AND type=? AND `time`>=? AND `time`<?",
                Pointtransfer.ID_C_SYS, userId, Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_CHECKIN, START, asOf));

        // 从本人文章或本人评论的索引出发。收到的评论按评论时间计算，包含旧文章今年的新回帖。
        final String articles = table + "article` a";
        final String comments = table + "comment` c";
        final String relation = " ON a.oId=c.commentOnArticleId";
        final String users = table + "user` u";
        final String visible = " AND u.userStatus NOT IN (1,4) AND " + PUBLIC_ARTICLE + " AND " + PUBLIC_COMMENT;
        report.put("articles", count(connection, "*", articles + " WHERE a.articleAuthorId=? AND "
                + PUBLIC_ARTICLE + " AND a.articleCreateTime>=? AND a.articleCreateTime<?", userId, START, asOf));
        report.put("comments", count(connection, "*", comments + " STRAIGHT_JOIN " + articles + relation
                + " STRAIGHT_JOIN " + users + " ON u.oId=a.articleAuthorId WHERE c.commentAuthorId=?" + visible
                + " AND c.commentCreateTime>=? AND c.commentCreateTime<?", userId, START, asOf));
        report.put("repliesReceived", count(connection, "*", articles + " STRAIGHT_JOIN " + comments + relation
                + " STRAIGHT_JOIN " + users + " ON u.oId=c.commentAuthorId WHERE a.articleAuthorId=?" + visible
                + " AND c.commentAuthorId<>a.articleAuthorId AND c.commentCreateTime>=? AND c.commentCreateTime<?",
                userId, START, asOf));
        report.put("breezemoons", count(connection, "*", table + "breezemoon` WHERE breezemoonAuthorId=?"
                + " AND breezemoonStatus=0 AND breezemoonCreated>=? AND breezemoonCreated<?", userId, START, asOf));
        report.put("reads", count(connection, "DISTINCT articleId", table + "article_long_read_user` WHERE userId=?"
                + " AND firstReadAt>=? AND firstReadAt<?", userId, START, asOf));
        report.put("reactions", count(connection, "*", table + "reaction` WHERE reactionUserId=?"
                + " AND reactionCreatedTime>=? AND reactionCreatedTime<?", userId, START, asOf));
        report.put("packetsSent", count(connection, "*", table + "chat_red_packet` WHERE senderId=?"
                + " AND createdAt>=? AND createdAt<?", userId, START, asOf));

        report.put("petTrips", count(connection, "*", table + "pet_activity` WHERE userId=? AND kind='outing'"
                + " AND claimedAt>=? AND claimedAt<?", userId, START, asOf));
        report.put("parkingTrips", count(connection, "*", table + "parking_session` WHERE driverId=?"
                + " AND startedAt>=? AND startedAt<?", userId, START, asOf));
        report.put("partnerTrades", count(connection, "*", table + "partner_trade` WHERE peer=?"
                + " AND createdAt>=? AND createdAt<?", userId, START, asOf));

        // 修仙日表只有“北京日期:账号”主键。按完整主键查最多 365 天，不按后缀扫所有玩家。
        final List<String> keys = FIRST_DAY.datesUntil(lastDay.plusDays(1)).map(date -> date + ":" + userId).toList();
        final String placeholders = String.join(",", Collections.nCopies(keys.size(), "?"));
        report.put("cultivationDays", count(connection, "*", table + "cultivation_daily` FORCE INDEX (PRIMARY)"
                + " WHERE oId IN (" + placeholders + ") AND (`normal`>0 OR elite>0 OR explore>0)", keys.toArray()));

        final long remaining = Math.max(0, leaseUntil - System.currentTimeMillis() - SAVE_RESERVE_MS);
        final long budget = TimeUnit.MILLISECONDS.toNanos(Math.min(HIGHLIGHTS_BUDGET_MS, remaining));
        final long started = System.nanoTime();
        YearbookChatStats.append(connection, prefix, userId, asOf, report,
                () -> System.nanoTime() - started >= budget || System.currentTimeMillis() >= leaseUntil - SAVE_RESERVE_MS);
        return report;
    }

    private static long count(final Connection connection, final String expression, final String from,
                              final Object... params) throws SQLException {
        try (final PreparedStatement statement = connection.prepareStatement(SELECT + "COUNT(" + expression + ") FROM " + from)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            try (final var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("年报统计缺少汇总结果");
                }
                return rows.getLong(1);
            }
        }
    }

    private static void activity(final Connection connection, final String table, final String userId,
                                 final LocalDate lastDay, final JSONObject report) throws SQLException {
        // 日表的分数为动态计算，历史 livenessPoint 可能为零，使用实际活动项判定。
        final String sql = SELECT + "DISTINCT livenessDate FROM " + table + "liveness`"
                + " WHERE livenessUserId=? AND livenessDate BETWEEN ? AND ?"
                + " AND (livenessActivity>0 OR livenessArticle>0 OR livenessComment>0 OR livenessPV>0"
                + " OR livenessReward>0 OR livenessThank>0 OR livenessVote>0 OR livenessAcceptAnswer>0)"
                + " ORDER BY livenessDate";
        try (final PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, userId);
            statement.setString(2, FIRST_DAY.format(DateTimeFormatter.BASIC_ISO_DATE));
            statement.setString(3, lastDay.format(DateTimeFormatter.BASIC_ISO_DATE));
            int days = 0;
            int streak = 0;
            int longest = 0;
            LocalDate previous = null;
            try (final var rows = statement.executeQuery()) {
                while (rows.next()) {
                    final LocalDate current = LocalDate.parse(rows.getString(1), DateTimeFormatter.BASIC_ISO_DATE);
                    streak = previous != null && previous.plusDays(1).equals(current) ? streak + 1 : 1;
                    longest = Math.max(longest, streak);
                    previous = current;
                    days++;
                }
            }
            report.put("activeDays", days).put("longestStreak", longest);
        }
    }
}
