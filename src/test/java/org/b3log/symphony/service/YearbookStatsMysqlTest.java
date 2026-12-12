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

import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** 在本机一次性 MySQL 8 的 yr_stats_fixture 库运行，参数只接受回环端口。 */
public final class YearbookStatsMysqlTest {
    private static final String USER = "1630000000000";
    private static final long FIRST = 1767196800000L;
    private static final long END = 1798732800000L;

    public static void main(final String[] args) throws Exception {
        if (args.length != 1 || !args[0].matches("[1-9][0-9]{0,4}")) {
            throw new IllegalArgumentException("请指定本地隔离测试库的端口");
        }
        final String prefix = "yr_" + UUID.randomUUID().toString().replace("-", "");
        final String url = "jdbc:mysql://127.0.0.1:" + args[0] + "/yr_stats_fixture";
        try (Connection db = DriverManager.getConnection(url, System.getenv("YEARBOOK_TEST_USER"), System.getenv("YEARBOOK_TEST_PASSWORD"));
             Statement sql = db.createStatement()) {
            // 只有聊天索引探测需要元数据可见的实体表。随机前缀对应本次测试，其他表均为会话临时表。
            sql.execute("CREATE TABLE " + prefix + "_chat_room (oId VARCHAR(19) PRIMARY KEY,content MEDIUMTEXT)");
            try {
                fixtures(sql, prefix);
                check(db, prefix, false);
                final String migration = Files.readString(Path.of("sql/20261212_yearbook_chat_index.sql"));
                execute(sql, prefix, migration);
                execute(sql, prefix, migration);
                check(db, prefix, true);
                sql.execute("DELETE FROM " + prefix + "_chat_room");
                chatHighlights(db, prefix);
                sql.execute("DROP TEMPORARY TABLE " + prefix + "_parking_session");
                try {
                    YearbookStatsService.snapshot(db, prefix, USER, END, Long.MAX_VALUE);
                    throw new AssertionError("缺少必要表时不允许保存半份年报");
                } catch (final SQLException e) {
                    if (e.getErrorCode() != 1146) throw e;
                }
            } finally {
                sql.execute("DROP TABLE " + prefix + "_chat_room");
            }
        }
        System.out.println("YearbookStatsMysqlTest passed");
    }

    private static void chatHighlights(final Connection db, final String prefix) throws SQLException {
        final long hour = 3_600_000L;
        final String actor = "567";
        final long midnight = FIRST + 24 * hour;
        final long late = midnight + 2 * hour + 12345;
        try (final var insert = db.prepareStatement("INSERT INTO " + prefix + "_chat_room(oId,content) VALUES(?,?)")) {
            // 按时间打破平局，不能由 SQL 返回顺序或散列表决定。跨页重复同一句。
            message(insert, FIRST - 1, actor, "去年");
            message(insert, FIRST, actor, "早上好");
            message(insert, FIRST + 1, actor, "下班了吗？ :joy:");
            message(insert, FIRST + 2, actor, "摸鱼");
            message(insert, FIRST + 3, actor, "第四名");
            for (int i = 0; i < 260; i++) message(insert, FIRST + 12 * hour + i, actor, "不同消息" + i);
            message(insert, midnight - 1, actor, "第四名");
            message(insert, midnight, actor, "摸鱼");
            message(insert, midnight + 1, actor, " 早上好 ");
            message(insert, late, actor, "下班了吗？😂😂");
            message(insert, late + 1, "568", "别人的话");
            message(insert, late + 24 * hour, actor, "下班了吗？");
            message(insert, midnight + 6 * hour, actor, "白天了 :huaji:");
            message(insert, END, actor, "下班了吗？");
            // 长句和数字串仍是正常发言，只排除在口头禅外。
            for (int i = 0; i < 4; i++) {
                message(insert, FIRST + 8 * hour + i, actor, "一".repeat(41));
                message(insert, FIRST + 9 * hour + i, actor, "123456");
            }
            // 在更晚的时刻反复发送特殊内容，不能成为任一亮点。
            long time = late + 50;
            for (final Object excluded : new Object[]{"![图](https://example.org/a.png)", "example.org/a :joy:",
                    "https://example.org", "回话\n\n##### 引用 @人\n> 早上好", "> 引用", "系统消息：通知",
                    "<img src='x'>", "[music]歌[/music]", "执法 帮助", "@别人 早上好",
                    new JSONObject().put("msgType", "redPacket"),
                    new JSONObject().put("msgType", "weather").toString()}) {
                for (int i = 0; i < 4; i++) message(insert, ++time, actor, excluded);
            }
            for (int i = 0; i < 4; i++) {
                insert.setString(1, Long.toString(++time));
                insert.setString(2, new JSONObject().put("userOId", actor).put("type", "system")
                        .put("content", "系统通知 :joy:").toString());
                insert.addBatch();
            }
            message(insert, midnight + 22 * hour, "569", ":huaji:");
            message(insert, midnight + 22 * hour + 1, "569", "只有一次");
            message(insert, midnight + 6 * hour + 1, "570", "今天很好 👨‍👩‍👧‍👦 👨‍👩‍👧‍👦");
            insert.executeBatch();
        }
        final JSONObject report = new JSONObject();
        YearbookChatStats.append(db, prefix, actor, END, report, () -> false);
        expect(report, "messages", 330);
        expect(report, "chatHour", 12);
        expect(report, "chatDays", 3);
        expect(report, "chatLateAt", late);
        final var top = report.getJSONArray("chatPhrases");
        if (top.length() != 3) throw new AssertionError("只展示前三句");
        hit(top.getJSONObject(0), "下班了吗？", 3);
        hit(top.getJSONObject(1), "早上好", 2);
        hit(top.getJSONObject(2), "摸鱼", 2);
        hit(report.getJSONObject("chatEmoji"), "😂", 3);
        final var budgetChecks = new AtomicInteger();
        final var timedOut = new JSONObject();
        YearbookChatStats.append(db, prefix, actor, END, timedOut, () -> budgetChecks.incrementAndGet() > 300);
        expect(timedOut, "messages", 330);
        expect(timedOut, "chatHour", 12);
        expect(timedOut, "chatDays", 3);
        if (timedOut.length() != 3) throw new AssertionError("超时不能返回部分聊天亮点");
        final var expiring = YearbookStatsService.snapshot(db, prefix, actor, END, System.currentTimeMillis());
        expect(expiring, "messages", 330);
        expect(expiring, "chatDays", 3);
        expect(expiring, "chatHour", 12);
        if (expiring.has("chatPhrases") || expiring.has("chatEmoji") || expiring.has("chatLateAt")) {
            throw new AssertionError("租约剩余不足时不能扫描聊天亮点");
        }
        final JSONObject early = new JSONObject();
        YearbookChatStats.append(db, prefix, actor, late, early, () -> false);
        hit(early.getJSONArray("chatPhrases").getJSONObject(0), "早上好", 2);
        expect(early, "chatLateAt", FIRST + 3);
        final JSONObject single = new JSONObject();
        YearbookChatStats.append(db, prefix, "569", END, single, () -> false);
        if (single.has("chatPhrases")) throw new AssertionError("只说过一次的不是口头禅");
        hit(single.getJSONObject("chatEmoji"), ":huaji:", 1);
        expect(single, "chatLateAt", midnight + 22 * hour + 1);
        final JSONObject day = new JSONObject();
        YearbookChatStats.append(db, prefix, "570", END, day, () -> false);
        if (day.has("chatLateAt")) throw new AssertionError("早上六点不算夜间");
        hit(day.getJSONObject("chatEmoji"), "👨‍👩‍👧‍👦", 2);
    }

    private static void message(final PreparedStatement insert, final long id, final String user,
                                final Object body) throws SQLException {
        insert.setString(1, Long.toString(id));
        insert.setString(2, new JSONObject().put("userOId", Long.parseLong(user)).put("content", body).toString());
        insert.addBatch();
    }

    private static void hit(final JSONObject hit, final String text, final int count) {
        if (!text.equals(hit.getString("text")) || hit.length() != 2) throw new AssertionError("发言或表情排序异常");
        expect(hit, "count", count);
    }

    private static void check(final Connection db, final String prefix, final boolean chat) throws SQLException {
        final JSONObject year = YearbookStatsService.snapshot(db, prefix, USER, END, Long.MAX_VALUE);
        expect(year, "joinedAt", Long.parseLong(USER));
        expect(year, "activeDays", 3);
        expect(year, "longestStreak", 2);
        expect(year, "checkins", 2);
        for (final String key : new String[]{"articles", "comments", "repliesReceived", "breezemoons", "reads", "reactions",
                "packetsSent", "petTrips", "parkingTrips", "partnerTrades", "cultivationDays"}) {
            expect(year, key, 1);
        }
        final JSONObject early = YearbookStatsService.snapshot(db, prefix, USER, FIRST + 86400000, Long.MAX_VALUE);
        expect(early, "activeDays", 1);
        expect(early, "checkins", 1);
        expect(early, "cultivationDays", 0);
        final JSONObject empty = YearbookStatsService.snapshot(db, prefix, "3", END, Long.MAX_VALUE);
        if (empty.has("joinedAt") || empty.has("chatHour")) throw new AssertionError("无法判断的日期或时段");
        for (final String name : empty.keySet()) expect(empty, name, 0);
        if (chat) {
            expect(year, "chatDays", 3);
            expect(year, "chatHour", 1);
            expect(year, "messages", 4);
            expect(early, "messages", 2);
        } else if (year.has("chatDays") || year.has("chatHour") || year.has("messages")) {
            throw new AssertionError("无可用索引时不能推测聊天统计");
        }
    }

    private static void expect(final JSONObject result, final String name, final long expected) {
        if (result.getLong(name) != expected) throw new AssertionError("统计不符 " + name);
    }

    private static void execute(final Statement sql, final String prefix, final String batch) throws SQLException {
        for (String part : batch.replaceAll("(?m)^--.*$", "").replace("symphony_", prefix + "_").split(";")) {
            if (!part.isBlank()) sql.execute(part);
        }
    }

    private static void fixtures(final Statement sql, final String prefix) throws SQLException {
        execute(sql, prefix, """
                CREATE TEMPORARY TABLE symphony_user(oId VARCHAR(19) PRIMARY KEY, userStatus INT);
                INSERT INTO symphony_user VALUES ('1630000000000',0), ('2',0), ('4',4);
                CREATE TEMPORARY TABLE symphony_liveness(livenessUserId VARCHAR(19), livenessDate VARCHAR(8),
                    livenessActivity INT, livenessArticle INT, livenessComment INT, livenessPV INT, livenessReward INT,
                    livenessThank INT, livenessVote INT, livenessAcceptAnswer INT);
                INSERT INTO symphony_liveness VALUES
                    ('1630000000000','20251231',1,0,0,0,0,0,0,0), ('1630000000000','20260101',0,0,0,1,0,0,0,0),
                    ('1630000000000','20260102',0,0,0,0,0,1,0,0), ('1630000000000','20260103',0,0,0,0,0,0,0,0),
                    ('1630000000000','20260104',1,0,0,0,0,0,0,0), ('2','20260103',1,0,0,0,0,0,0,0);
                CREATE TEMPORARY TABLE symphony_pointtransfer(fromId VARCHAR(19),toId VARCHAR(19),type INT,time BIGINT);
                INSERT INTO symphony_pointtransfer VALUES
                    ('sys','1630000000000',8,1767196799999), ('sys','1630000000000',8,1767196800000),
                    ('sys','1630000000000',8,1767283199999), ('sys','1630000000000',8,1767283200000),
                    ('sys','1630000000000',11,1798732799999), ('sys','1630000000000',8,1798732800000);
                CREATE TEMPORARY TABLE symphony_article(oId VARCHAR(19) PRIMARY KEY,articleAuthorId VARCHAR(19),
                    articleStatus INT,articleAnonymous INT,articleShowInList INT,articleType INT,articleCreateTime BIGINT,articleTags VARCHAR(20));
                INSERT INTO symphony_article VALUES ('a','1630000000000',0,0,1,0,1767196800000,'test'),
                    ('b','1630000000000',0,1,1,0,1767196800000,'test'), ('c','1630000000000',0,0,1,1,1767196800000,'test'),
                    ('d','1630000000000',0,0,1,0,1767196799999,'test');
                CREATE TEMPORARY TABLE symphony_comment(commentOnArticleId VARCHAR(19),commentAuthorId VARCHAR(19),
                    commentAnonymous INT,commentVisible INT,commentStatus INT,commentCreateTime BIGINT);
                INSERT INTO symphony_comment VALUES ('a','1630000000000',0,0,0,1767196800000),
                    ('a','1630000000000',1,0,0,1767196800000), ('b','2',0,0,0,1767196800000), ('c','2',0,0,0,1767196800000),
                    ('a','2',0,1,0,1767196800000), ('d','2',0,0,0,1767196800000), ('a','4',0,0,0,1767196800000);
                CREATE TEMPORARY TABLE symphony_breezemoon(breezemoonAuthorId VARCHAR(19),breezemoonStatus INT,breezemoonCreated BIGINT);
                INSERT INTO symphony_breezemoon VALUES ('1630000000000',0,1767196800000),('1630000000000',1,1767196800000);
                CREATE TEMPORARY TABLE symphony_article_long_read_user(userId VARCHAR(19),articleId VARCHAR(19),firstReadAt BIGINT);
                INSERT INTO symphony_article_long_read_user VALUES ('1630000000000','a',1767196800000),('1630000000000','a',1798732799999);
                CREATE TEMPORARY TABLE symphony_reaction(reactionUserId VARCHAR(19),reactionCreatedTime BIGINT);
                INSERT INTO symphony_reaction VALUES ('1630000000000',1767196800000),('2',1767196800000);
                CREATE TEMPORARY TABLE symphony_chat_red_packet(senderId VARCHAR(19),createdAt BIGINT);
                INSERT INTO symphony_chat_red_packet VALUES ('1630000000000',1798732799999),('1630000000000',1798732800000);
                CREATE TEMPORARY TABLE symphony_pet_activity(userId VARCHAR(19),kind VARCHAR(10),claimedAt BIGINT);
                INSERT INTO symphony_pet_activity VALUES ('1630000000000','outing',0),('1630000000000','outing',1767196800000),
                    ('1630000000000','work',1767196800000);
                CREATE TEMPORARY TABLE symphony_parking_session(driverId VARCHAR(19),startedAt BIGINT);
                INSERT INTO symphony_parking_session VALUES ('1630000000000',1767196800000);
                CREATE TEMPORARY TABLE symphony_partner_trade(peer VARCHAR(19),createdAt BIGINT);
                INSERT INTO symphony_partner_trade VALUES ('1630000000000',1767196800000);
                CREATE TEMPORARY TABLE symphony_cultivation_daily(oId VARCHAR(64) PRIMARY KEY,`normal` INT,elite INT,explore INT);
                INSERT INTO symphony_cultivation_daily VALUES ('2026-01-01:1630000000000',0,0,0),
                    ('2026-12-31:1630000000000',0,2,1), ('2026-01-02:2',1,0,0);
                INSERT INTO symphony_chat_room VALUES ('1767196799999','{"userOId":"1630000000000"}'),
                    ('1767196800000','{"userOId":"1630000000000"}'), ('1767200400000','{"userOId":1630000000000}'),
                    ('1767200400001','invalid'), ('1767200400002','{"userOId":"2"}'), ('1767286800000','{"userOId":"1630000000000"}'),
                    ('1798732799999','{"userOId":"1630000000000"}'), ('1798732800000','{"userOId":"1630000000000"}');
                """);
    }
}
