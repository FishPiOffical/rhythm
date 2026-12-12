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
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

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
                sql.execute("DROP TEMPORARY TABLE " + prefix + "_parking_session");
                try {
                    YearbookStatsService.snapshot(db, prefix, USER, END);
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

    private static void check(final Connection db, final String prefix, final boolean chat) throws SQLException {
        final JSONObject year = YearbookStatsService.snapshot(db, prefix, USER, END);
        expect(year, "joinedAt", Long.parseLong(USER));
        expect(year, "activeDays", 3);
        expect(year, "longestStreak", 2);
        expect(year, "checkins", 2);
        for (final String key : new String[]{"articles", "comments", "repliesReceived", "breezemoons", "reads", "reactions",
                "packetsSent", "petTrips", "parkingTrips", "partnerTrades", "cultivationDays"}) {
            expect(year, key, 1);
        }
        final JSONObject early = YearbookStatsService.snapshot(db, prefix, USER, FIRST + 86400000);
        expect(early, "activeDays", 1);
        expect(early, "checkins", 1);
        expect(early, "cultivationDays", 0);
        final JSONObject empty = YearbookStatsService.snapshot(db, prefix, "3", END);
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
