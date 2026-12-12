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
import org.b3log.latke.repository.jdbc.util.Connections;
import org.b3log.latke.repository.jdbc.util.FieldDefinition;
import org.b3log.latke.repository.jdbc.util.JdbcRepositories;
import org.b3log.latke.repository.jdbc.util.RepositoryDefinition;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.repository.YearbookQueueRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import static org.b3log.symphony.service.YearbookQueueService.*;

/** 本机一次性 MySQL 8。实际执行迁移、Latke 事务和队列 SQL，年报统计用可控结果单独验证调度。 */
public final class YearbookQueueMysqlTest {
    private static final String PREFIX = "yq_" + UUID.randomUUID().toString().replace("-", "");
    private static long time = BOOKING_AT - 1;

    public static void main(final String[] args) throws Exception {
        if (args.length != 1 || !args[0].matches("[1-9][0-9]{0,4}")) {
            throw new IllegalArgumentException("请指定本机隔离测试库端口");
        }
        configure(args[0]);
        try (var db = Connections.getConnection(); var sql = db.createStatement()) {
            db.setAutoCommit(true);
            sql.execute("CREATE TABLE " + PREFIX + "_user(oId VARCHAR(19) PRIMARY KEY, userStatus INT NOT NULL)");
            try {
                sql.execute("INSERT INTO " + PREFIX + "_user VALUES ('1',0),('2',0),('3',0),('4',0),('5',0),('6',4)");
                migrate(sql);
                verify(sql);
                System.out.println("年报预约与队列 MySQL 回归通过");
            } finally {
                sql.execute("DROP TABLE IF EXISTS " + PREFIX + "_yearbook_queue," + PREFIX + "_user");
            }
        } finally {
            ApiV3Transactions.releaseThreadResources();
            Connections.shutdownConnectionPool();
        }
    }

    private static void verify(final Statement sql) throws Exception {
        final var a = new Worker();
        final var b = new Worker();
        check(!idle(List.of()) && !idle(List.of(new JSONObject())));
        check(!idle(List.of(new JSONObject().put("Variable_name", "Threads_running").put("Value", "5"))));
        check(retryDelay(0) == 60_000 && retryDelay(1) == 120_000 && retryDelay(100) == 3_600_000);
        expect("upcoming", a.reserve("1"));
        time = BOOKING_AT;
        expect("available", a.status("1"));
        for (final var response : together(() -> a.reserve("1"), () -> b.reserve("1"))) expect("reserved", response);
        migrate(sql);
        try (var result = sql.executeQuery("SELECT COUNT(*) FROM " + PREFIX + "_yearbook_queue")) {
            check(result.next() && result.getInt(1) == 2); // 一条调度行和一个账号
        }
        time = BUILD_AT - 1;
        a.tick();
        check(a.generated == 0);
        time = BUILD_AT;
        check(a.claim(System.nanoTime() - 3_000_000_000L) == null);
        // 测试连接池上限 16，已有一条连接用于准备数据，借到半满时不再领取。
        final var busy = new ArrayList<java.sql.Connection>();
        try {
            for (int i = 0; i < 7; i++) busy.add(Connections.getConnection());
            check(a.claim(System.nanoTime()) == null);
        } finally {
            for (var conn : busy) conn.close();
        }
        final var jobs = together(() -> a.claim(System.nanoTime()), () -> b.claim(System.nanoTime()));
        check((jobs.getFirst() == null) != (jobs.getLast() == null));
        final Job lost = jobs.getFirst() != null ? jobs.getFirst() : jobs.getLast();
        // 领取后进程退出。租约到期后另一个节点接手，迟到的结果既不能写回，也不能释放新租约。
        time = lost.leaseUntil();
        final Job replacement = b.claim(System.nanoTime());
        check(replacement != null && !a.finish(lost, "{}") && a.claim(System.nanoTime()) == null);
        check(b.finish(replacement, "{\"articles\":1}"));
        time = OPENS_AT - 1;
        expect("reserved", a.status("1"));
        time = OPENS_AT;
        expect("ready", a.reserve("1"));
        expect("available", a.status("2"));
        expect("queued", a.reserve("2"));
        time = END_AT - 1;
        final Job crossYear = a.claim(System.nanoTime());
        check(crossYear.asOf() == time);
        time = END_AT;
        check(a.finish(crossYear, "{\"articles\":2}"));
        check(a.status("2").getLong("asOf") == END_AT - 1);
        // 元旦先处理新用户，已有快照补齐失败时仍可读，不给已停用账号生成。
        for (String actor : List.of("3", "4", "5", "6")) expect("queued", a.reserve(actor));
        a.tick();
        check(a.generated == 3);
        for (String actor : List.of("3", "4", "5")) check(a.status(actor).getLong("asOf") == END_AT);
        expect("queued", a.status("6"));
        a.fail = true;
        a.tick();
        check(a.status("1").getJSONObject("report").getInt("articles") == 1);
        check(a.status("1").getLong("asOf") == replacement.asOf());
        a.fail = false;
        a.tick();
        check(a.status("1").getLong("asOf") == replacement.asOf());
        check(a.status("2").getLong("asOf") == END_AT);
        time += 60_000;
        a.tick();
        check(a.status("1").getLong("asOf") == END_AT);
        check(a.claim(System.nanoTime()) == null);
        sql.execute("DELETE FROM " + PREFIX + "_yearbook_queue WHERE oId='dispatcher'");
        try {
            a.reserve("7");
            throw new AssertionError("未完成迁移时不能接受预约");
        } catch (final RepositoryException expected) {
            check(expected.getMessage().contains("年报队列迁移"));
        }
    }

    private static final class Worker extends YearbookQueueService {
        final YearbookQueueRepository store = new YearbookQueueRepository();
        int generated;
        boolean fail;

        Worker() throws Exception {
            inject(store, "users", new UserRepository());
            inject(this, "queue", store);
            inject(this, "stats", new YearbookStatsService() {
                @Override public JSONObject generate(final String userId, final long asOf, final long leaseUntil) throws SQLException {
                    check(!store.hasTransactionBegun());
                    if (fail) throw new SQLException("模拟统计失败");
                    generated++;
                    return new JSONObject().put("articles", 10);
                }
            });
        }

        @Override long now() { return time; }

        @Override public JSONObject status(final String actor) throws RepositoryException {
            try {
                return super.status(actor);
            } finally {
                ApiV3Transactions.releaseThreadResources();
            }
        }

        JSONObject reserve(final String actor) throws RepositoryException {
            final var tx = ApiV3Transactions.strict(store.beginTransaction());
            try {
                final var response = request(actor);
                tx.commit();
                return response;
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        }
    }

    private static <T> List<T> together(final Callable<T> left, final Callable<T> right) throws Exception {
        final var start = new CyclicBarrier(2);
        try (var threads = Executors.newFixedThreadPool(2)) {
            final var a = threads.submit(() -> { start.await(); return left.call(); });
            final var b = threads.submit(() -> { start.await(); return right.call(); });
            return java.util.Arrays.asList(a.get(), b.get());
        }
    }

    private static void migrate(final Statement sql) throws Exception {
        final var migration = Files.readString(Path.of("sql/20261212_yearbook_queue.sql"));
        for (String part : migration.replaceAll("(?m)^--.*$", "").replace("symphony_", PREFIX + "_").split(";")) {
            if (!part.isBlank()) sql.execute(part);
        }
    }

    private static void configure(final String port) throws Exception {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "MYSQL");
        props.setProperty("jdbc.tablePrefix", PREFIX);
        props.setProperty("jdbc.driver", "com.mysql.cj.jdbc.Driver");
        props.setProperty("jdbc.username", System.getenv("YEARBOOK_TEST_USER"));
        props.setProperty("jdbc.password", System.getenv("YEARBOOK_TEST_PASSWORD"));
        props.setProperty("jdbc.URL", "jdbc:mysql://127.0.0.1:" + port + "/yr_stats_fixture");
        props.setProperty("jdbc.minConnCnt", "1");
        props.setProperty("jdbc.maxConnCnt", "16");
        props.setProperty("jdbc.transactionIsolation", "REPEATABLE_READ");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
        Latkes.setRuntimeMode(Latkes.RuntimeMode.PRODUCTION);
        final var schema = new JSONObject(Files.readString(Path.of("src/main/resources/repository.json")));
        final var keys = new ArrayList<FieldDefinition>();
        for (Object item : schema.getJSONArray("repositories")) {
            final var repo = (JSONObject) item;
            if (!repo.getString("name").equals("yearbook_queue")) continue;
            for (Object key : repo.getJSONArray("keys")) {
                final var field = new FieldDefinition();
                field.setType(((JSONObject) key).getString("type"));
                field.setName(((JSONObject) key).getString("name"));
                keys.add(field);
            }
        }
        check(!keys.isEmpty());
        final var definition = new RepositoryDefinition();
        definition.setName(PREFIX + "_yearbook_queue");
        definition.setKeys(keys);
        JdbcRepositories.setRepositoryDefinitions(List.of(definition));
    }

    private static void inject(final Object instance, final String name, final Object value) throws Exception {
        final var owner = instance instanceof Worker ? YearbookQueueService.class : instance.getClass();
        final var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static void expect(final String expected, final JSONObject result) {
        check(expected.equals(result.getString("state")));
        check(expected.equals("ready") == result.has("report"));
        check(expected.equals("ready") == result.has("asOf"));
    }

    private static void check(final boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
