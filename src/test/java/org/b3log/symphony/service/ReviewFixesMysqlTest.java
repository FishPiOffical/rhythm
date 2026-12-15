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
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.jdbc.JdbcRepository;
import org.b3log.latke.repository.jdbc.util.Connections;
import org.b3log.symphony.repository.ArticleRepository;
import org.b3log.symphony.repository.NotificationMailRepository;
import org.b3log.symphony.repository.NotificationRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.model.Notification;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;
import org.testng.Assert;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;

public final class ReviewFixesMysqlTest {
    public static void main(final String[] args) throws Exception {
        if (args.length != 1 || !args[0].matches("[1-9][0-9]{0,4}") || Integer.parseInt(args[0]) < 1024)
            throw new IllegalArgumentException("请指定本机隔离实例端口");
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "MYSQL");
        props.setProperty("jdbc.tablePrefix", "symphony");
        props.setProperty("jdbc.driver", "com.mysql.cj.jdbc.Driver");
        props.setProperty("jdbc.username", "root");
        props.setProperty("jdbc.password", "");
        props.setProperty("jdbc.URL", "jdbc:mysql://127.0.0.1:" + args[0] + "/review_fixes_fixture");
        props.setProperty("jdbc.minConnCnt", "1");
        props.setProperty("jdbc.maxConnCnt", "4");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
        Latkes.setRuntimeMode(Latkes.RuntimeMode.PRODUCTION);
        try (var db = Connections.getConnection(); var sql = db.createStatement()) {
            db.setAutoCommit(true);
            sql.execute("CREATE TABLE symphony_user(oId VARCHAR(19) PRIMARY KEY,userStatus INT,userEmail VARCHAR(255),userName VARCHAR(32),userNickname VARCHAR(32),userAvatarURL VARCHAR(255))");
            sql.execute("CREATE TABLE symphony_notification(oId VARCHAR(19) PRIMARY KEY,userId VARCHAR(19),hasRead BOOLEAN,dataType INT)");
            sql.execute("CREATE TABLE symphony_article(oId VARCHAR(19) PRIMARY KEY,articleAuthorId VARCHAR(19),articleStatus INT,articleType INT,articleAnonymous INT,articleAnonymousView INT,articleShowInList INT,articleTags VARCHAR(255),articleViewCount INT,KEY idx_article_author_status_show_oid(articleAuthorId,articleStatus,articleShowInList,oId))");
            migrate(sql, "20261215_notification_mail.sql");
            migrate(sql, "20261215_notification_mail_retry.sql");
            migrate(sql, "20261215_notification_mail_retry.sql");
            mail(sql);
            ranking(sql);
        } finally {
            ApiV3Transactions.releaseThreadResources();
            Connections.shutdownConnectionPool();
        }
    }

    private static void mail(final Statement sql) throws Exception {
        final String address = "reader@example.com";
        final String addressHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(address.getBytes(StandardCharsets.UTF_8)));
        final long noticeAt = System.currentTimeMillis() - 180_000;
        sql.execute("INSERT INTO symphony_user VALUES ('123',0,'reader@example.com','reader','Reader','')");
        sql.execute("INSERT INTO symphony_notification VALUES ('" + noticeAt + "','123',0," + Notification.DATA_TYPE_C_REPLY + ")");
        sql.execute("INSERT INTO symphony_notification_mail(oId,verifiedHash,choiceMask,checkedThrough,nextCheckAt) VALUES ('123','"
                + addressHash + "',1," + (noticeAt - 1) + ",1)");
        final MailAttempt first = mailWorker(false), restarted = mailWorker(true);
        first.sendDue();
        assertNoThreadConnection();
        Assert.assertEquals(first.attempts, 1);
        Assert.assertEquals(value(sql, "checkedThrough"), noticeAt - 1);
        final long pending = value(sql, "pendingThrough");
        Assert.assertTrue(pending >= noticeAt);
        restarted.sendDue();
        assertNoThreadConnection();
        Assert.assertEquals(restarted.attempts, 0);
        sql.execute("UPDATE symphony_notification_mail SET nextCheckAt=1");
        restarted.sendDue();
        Assert.assertEquals(restarted.attempts, 1);
        Assert.assertEquals(value(sql, "checkedThrough"), pending);
        Assert.assertEquals(value(sql, "pendingThrough"), 0L);
        sql.execute("UPDATE symphony_notification_mail SET nextCheckAt=1");
        restarted.sendDue();
        Assert.assertEquals(restarted.attempts, 1);
        System.out.println("PASS: durable retry, lease, acknowledged cursor, empty scan");
    }

    private static void assertNoThreadConnection() throws Exception {
        final var field = JdbcRepository.class.getDeclaredField("CONN");
        field.setAccessible(true);
        Assert.assertNull(((ThreadLocal<?>) field.get(null)).get());
        Assert.assertNull(JdbcRepository.TX.get());
    }

    private static void ranking(final Statement sql) throws Exception {
        sql.execute("INSERT INTO symphony_article VALUES ('1','123',0,0,0,0,1,'生活',90),('2','123',0,0,0,0,1,'生活',10)");
        final var service = new ApiV3RankingQueryService();
        final var tracked = new RankedArticles();
        inject(service, ApiV3RankingQueryService.class, "articles", tracked);
        inject(service, ApiV3RankingQueryService.class, "petOwners", new UserRepository());
        inject(service, ApiV3RankingQueryService.class, "dto", new ApiV3ContentDtoService() {
            @Override public JSONObject author(final JSONObject user, final boolean anonymous) { return new JSONObject(); }
        });
        Assert.assertEquals(service.ranking("articleViews", "", 1, 10).getJSONArray("list").length(), 1);
        sql.execute("UPDATE symphony_article SET articleAnonymous=1 WHERE oId='1'");
        final var current = service.ranking("articleViews", "", 1, 10).getJSONArray("list").getJSONObject(0).getJSONObject("metrics");
        Assert.assertEquals(current.getLong("views"), 10L);
        Assert.assertEquals(current.getLong("articleCount"), 1L);
        sql.execute("UPDATE symphony_user SET userStatus=1 WHERE oId='123'");
        Assert.assertTrue(service.ranking("articleViews", "", 1, 10).getJSONArray("list").isEmpty());
        Assert.assertEquals(tracked.fullQueries, 1);
        Assert.assertEquals(tracked.restrictedQueries, 2);
        System.out.println("候选作者查询计划: " + tracked.plan);
        System.out.println("PASS: bounded reranking checks current article and author visibility");
    }

    private static MailAttempt mailWorker(final boolean accepted) throws Exception {
        final var worker = new MailAttempt(accepted);
        inject(worker, NotificationMailService.class, "prefs", new NotificationMailRepository());
        inject(worker, NotificationMailService.class, "users", new UserRepository());
        inject(worker, NotificationMailService.class, "notices", new NotificationRepository());
        return worker;
    }

    private static final class MailAttempt extends NotificationMailService {
        private final boolean accepted;
        private int attempts;

        private MailAttempt(final boolean accepted) { this.accepted = accepted; }

        @Override boolean sendReminder(final String address) {
            Assert.assertNull(JdbcRepository.TX.get());
            Assert.assertEquals(address, "reader@example.com");
            attempts++;
            return accepted;
        }
    }

    private static final class RankedArticles extends ArticleRepository {
        private int fullQueries;
        private int restrictedQueries;
        private List<JSONObject> plan;

        @Override public List<JSONObject> select(final String sql, final Object... parameters) throws RepositoryException {
            if (sql.contains("articleAuthorId IN (?)")) {
                restrictedQueries++;
                if (plan == null) plan = super.select("EXPLAIN " + sql, parameters);
            }
            else fullQueries++;
            return super.select(sql, parameters);
        }
    }

    private static void migrate(final Statement sql, final String name) throws Exception {
        for (final String statement : Files.readString(Path.of("sql", name)).replaceAll("(?m)^--.*$", "").split(";")) {
            if (!statement.isBlank()) sql.execute(statement);
        }
    }

    private static long value(final Statement sql, final String column) throws Exception {
        try (var row = sql.executeQuery("SELECT " + column + " FROM symphony_notification_mail WHERE oId='123'")) {
            Assert.assertTrue(row.next());
            return row.getLong(1);
        }
    }

    private static void inject(final Object target, final Class<?> type, final String name, final Object value) throws Exception {
        final var field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
