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
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.repository.jdbc.JdbcRepository;
import org.b3log.symphony.repository.AccountCredentialStateRepository;
import org.b3log.symphony.repository.ApiV3ClientRepository;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.ApiV3TokenRepository;
import org.b3log.symphony.repository.ContestRepository;
import org.b3log.symphony.repository.LivenessRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.service.ContestService.Actor;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONArray;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * 在项目根目录以 TestNG 和 sqlite-jdbc 运行。仅使用进程内临时库，实际执行评选 SQL、鉴权、幂等和严格提交。
 * SQLite 没有 MySQL 行锁，这些用例验证串行状态与事务原子性，不验证并发锁行为。
 */
public class ContestServiceTest {
    private static final long START = 1_790_000_000_000L;
    private static final long DAY = 86_400_000L;
    private static final long OPEN = START + 2 * DAY;
    private static final long END = OPEN + 3 * DAY;
    private static final Actor ADMIN = new Actor("1600000000001", null);
    private static final Actor A = new Actor("1600000000002", null);
    private static final Actor B = new Actor("1600000000003", null);
    private static final Actor C = new Actor("1600000000004", null);
    private static final Actor INACTIVE = new Actor("1600000000005", null);
    private static final Actor YOUNG = new Actor(String.valueOf(START - 30 * DAY + 1), null);
    private static final Actor WEB = new Actor(A.id(), new JSONObject().put("user", new JSONObject().put("oId", A.id()))
            .put("tokenId", "1").put("clientId", "website_v3").put("scope", "profile.read settings.write"));

    private String url;
    private Connection observer;
    private ContestService service;
    private long clock;
    private boolean menuAdmin;
    private boolean rejectCommit;

    @BeforeMethod
    public void setup() throws Exception {
        Class.forName("org.sqlite.JDBC");
        clock = START;
        menuAdmin = true;
        rejectCommit = false;
        url = "jdbc:sqlite:file:contest-" + UUID.randomUUID() + "?mode=memory&cache=shared";
        observer = DriverManager.getConnection(url);
        schema();
        // 仅在构造仓库期间禁用框架的真实连接池。测试结束前不保留修改过的全局配置。
        synchronized (Latkes.class) {
            final var local = Latkes.class.getDeclaredField("localProps");
            final var base = Latkes.class.getDeclaredField("latkeProps");
            local.setAccessible(true);
            base.setAccessible(true);
            final Object oldLocal = local.get(null);
            final Object oldBase = base.get(null);
            final Properties props = new Properties();
            props.setProperty("runtimeDatabase", "NONE");
            props.setProperty("jdbc.tablePrefix", "symphony");
            try {
                local.set(null, props);
                base.set(null, props);
                assertNull(JdbcRepository.TX.get());
                wire();
            } finally {
                local.set(null, oldLocal);
                base.set(null, oldBase);
            }
        }
    }

    @AfterMethod(alwaysRun = true)
    public void close() throws Exception {
        if (observer == null) return;
        try {
            assertNull(JdbcRepository.TX.get(), "业务返回后不能残留活动事务");
        } finally {
            if (active()) JdbcRepository.TX.get().rollback();
            observer.close();
            observer = null;
        }
    }

    private void schema() throws Exception {
        // 直接读取本次迁移，保留列、非空、主键和唯一约束，仅去掉 MySQL 表选项和普通索引。
        final String migration = Files.readString(Path.of("sql/20261214_official_contests.sql"));
        final var ddl = Pattern.compile("(?s)CREATE TABLE IF NOT EXISTS .*?\\) ENGINE=").matcher(migration);
        int tables = 0;
        while (ddl.find()) {
            final String statement = ddl.group().replace(" ENGINE=", "")
                    .replaceAll("(?m)^ +KEY [^\\n]*", "").replaceAll("UNIQUE KEY [^ ]+ ", "UNIQUE ")
                    .replaceAll(",\\s*\\)$", ")");
            sql(statement);
            tables++;
        }
        assertEquals(tables, 4);
        sql("CREATE TABLE users(oId TEXT PRIMARY KEY,userName TEXT,userRole TEXT,userStatus INT,"
                + "userPassword TEXT DEFAULT '',secret2fa TEXT DEFAULT '')");
        sql("CREATE TABLE activity(livenessUserId TEXT,livenessDate TEXT,livenessActivity INT,"
                + "livenessArticle INT,livenessComment INT,livenessPV INT,livenessReward INT,livenessThank INT,"
                + "livenessVote INT,livenessAcceptAnswer INT)");
        sql("CREATE TABLE receipts(oId TEXT PRIMARY KEY,requestHash TEXT,responseJson TEXT,userId TEXT,operation TEXT,createdAt INT)");
        sql("CREATE TABLE clients(clientId TEXT PRIMARY KEY,status INT,scope TEXT)");
        sql("CREATE TABLE tokens(oId TEXT PRIMARY KEY,userId TEXT,clientId TEXT,tokenType TEXT,state INT,expiresAt INT,scope TEXT)");
        sql("CREATE TABLE states(oId TEXT PRIMARY KEY,credentialEpoch INT)");
        sql("INSERT INTO clients VALUES('website_v3',0,'profile.read settings.write')");
        sql("INSERT INTO tokens VALUES('1',?,'website_v3','access',0,?,'profile.read settings.write')", A.id(), END + 10 * DAY);
        for (final Actor user : List.of(ADMIN, A, B, C, INACTIVE, YOUNG)) {
            sql("INSERT INTO users(oId,userName,userRole,userStatus) VALUES(?,?,?,0)",
                    user.id(), "user" + user.id(), user == ADMIN ? "adminRole" : "defaultRole");
            activity(user, 30);
            activity(user, user == INACTIVE ? 0 : 1);
        }
        activity(INACTIVE, 31);
        activity(INACTIVE, 30);
    }

    private void activity(final Actor user, final int daysAgo) throws SQLException {
        final var date = Instant.ofEpochMilli(START).atZone(ZoneId.systemDefault()).toLocalDate().minusDays(daysAgo);
        sql("INSERT INTO activity(livenessUserId,livenessDate,livenessPV) VALUES(?,?,1)",
                user.id(), date.format(DateTimeFormatter.BASIC_ISO_DATE));
    }

    private static void inject(final Object target, final Class<?> type, final String field, final Object value)
            throws ReflectiveOperationException {
        final var property = type.getDeclaredField(field);
        property.setAccessible(true);
        property.set(target, value);
    }

    private void wire() throws ReflectiveOperationException {
        service = new ContestService() {
            @Override protected long now() { return clock; }
        };
        final var users = new UserRepository() {
            @Override public String getName() { return "users"; }
            @Override public boolean hasTransactionBegun() { return active(); }
            @Override public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                return rows(query, args);
            }
        };
        final var repository = new ContestRepository() {
            @Override public String getName() { return "symphony_contest"; }
            @Override public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                return rows(query, args);
            }
        };
        inject(repository, ContestRepository.class, "users", users);
        inject(repository, ContestRepository.class, "liveness", new LivenessRepository() {
            @Override public String getName() { return "activity"; }
        });
        inject(service, ContestService.class, "repository", repository);
        inject(service, ContestService.class, "requests", new ApiV3RequestRepository() {
            @Override public String getName() { return "receipts"; }
            @Override public boolean hasTransactionBegun() { return active(); }
            @Override public Transaction beginTransaction() { return begin(); }
            @Override public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                return rows(query, args);
            }
            @Override public String add(final JSONObject row) throws RepositoryException {
                assertEquals(ApiV3TransactionStatements.execute("INSERT INTO receipts VALUES(?,?,?,?,?,?)",
                        row.getString("oId"), row.getString("requestHash"), row.getString("responseJson"),
                        row.getString("userId"), row.getString("operation"), row.getLong("createdAt")), 1);
                return row.getString("oId");
            }
            @Override public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                assertEquals(ApiV3TransactionStatements.execute("UPDATE receipts SET responseJson=? WHERE oId=?",
                        row.getString("responseJson"), id), 1);
            }
        });
        inject(service, ContestService.class, "roles", new RoleQueryService() {
            @Override public Set<String> getPermissions(final String roleId) {
                return menuAdmin ? Set.of("menuAdmin") : Set.of();
            }
        });
        final var proofs = new ApiV3SecurityProofService() {
            @Override protected long now() { return clock; }
        };
        inject(proofs, ApiV3SecurityProofService.class, "users", users);
        inject(proofs, ApiV3SecurityProofService.class, "clients", new ApiV3ClientRepository() {
            @Override public String getName() { return "clients"; }
            @Override public boolean hasTransactionBegun() { return active(); }
            @Override public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                return rows(query, args);
            }
        });
        inject(proofs, ApiV3SecurityProofService.class, "tokens", new ApiV3TokenRepository() {
            @Override public String getName() { return "tokens"; }
            @Override public boolean hasTransactionBegun() { return active(); }
            @Override public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                return rows(query, args);
            }
        });
        final var states = new AccountCredentialStateRepository() {
            @Override public String getName() { return "states"; }
            @Override public boolean hasTransactionBegun() { return active(); }
            @Override public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                return rows(query, args);
            }
        };
        inject(states, AccountCredentialStateRepository.class, "users", users);
        inject(proofs, ApiV3SecurityProofService.class, "states", states);
        inject(service, ContestService.class, "proofs", proofs);
    }

    private boolean active() {
        return JdbcRepository.TX.get() != null && JdbcRepository.TX.get().isActive();
    }

    private Transaction begin() {
        assertFalse(active(), "禁止嵌套根事务");
        try {
            final Connection real = DriverManager.getConnection(url);
            real.setAutoCommit(false);
            final Connection writer = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        if ("commit".equals(method.getName()) && rejectCommit) throw new SQLException("测试提交失败");
                        if ("prepareStatement".equals(method.getName())) {
                            args[0] = ((String) args[0]).replace(" FOR UPDATE", "").replace(" FOR SHARE", "")
                                    .replace("CONCAT(?,':',u.oId)", "(? || ':' || u.oId)")
                                    .replace("u.oId REGEXP '^[0-9]{13}$'", "(length(u.oId)=13 AND u.oId NOT GLOB '*[^0-9]*')");
                        }
                        try {
                            return method.invoke(real, args);
                        } catch (final InvocationTargetException error) {
                            throw error.getCause();
                        }
                    });
            return ApiV3Transactions.strict(ApiV3CommitFailureTest.transaction(writer));
        } catch (final Exception error) {
            throw new IllegalStateException(error);
        }
    }

    private List<JSONObject> rows(final String query, final Object... args) throws RepositoryException {
        assertTrue(active(), "查询必须使用本次事务的连接");
        try (final var stmt = JdbcRepository.TX.get().getConnection().prepareStatement(query)) {
            for (int i = 0; i < args.length; i++) stmt.setObject(i + 1, args[i]);
            try (final var rs = stmt.executeQuery()) {
                final var result = new ArrayList<JSONObject>();
                while (rs.next()) {
                    final var row = new JSONObject();
                    for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                        row.put(rs.getMetaData().getColumnLabel(i), rs.getObject(i));
                    }
                    result.add(row);
                }
                return result;
            }
        } catch (final SQLException failure) {
            throw new RepositoryException(failure);
        }
    }

    private void sql(final String query, final Object... args) throws SQLException {
        try (final var stmt = observer.prepareStatement(query)) {
            for (int i = 0; i < args.length; i++) stmt.setObject(i + 1, args[i]);
            stmt.executeUpdate();
        }
    }

    private int count(final String table) throws SQLException {
        try (final var stmt = observer.createStatement(); final var rs = stmt.executeQuery("SELECT COUNT(*) FROM " + table)) {
            assertTrue(rs.next());
            return rs.getInt(1);
        }
    }

    private static void error(final int status, final Assert.ThrowingRunnable action) {
        assertEquals(expectThrows(ApiV3Exception.class, action).status, status);
        assertNull(JdbcRepository.TX.get());
    }

    private static JSONObject config(final String format) {
        final var body = new JSONObject().put("title", "年度评选").put("description", "选择一件作品")
                .put("format", format).put("groupSize", 2).put("maxChoices", 1).put("minReviews", 1)
                .put("accountDays", 30).put("activeDays", 2).put("extensionDays", 1)
                .put("submitUntil", START + DAY).put("voteFrom", OPEN).put("voteUntil", END);
        if ("OPTION".equals(format)) body.put("submitUntil", 0).put("options", new JSONArray(List.of("星", "月")));
        return body;
    }

    private String create(final JSONObject body) throws Exception {
        return service.write(ADMIN, "", "create", "create", body).getString("id");
    }

    private JSONObject ballot(final Actor actor, final String id) throws Exception {
        return service.detail(actor, id).getJSONObject("ballot");
    }

    private static JSONObject vote(final int version, final Integer... positions) {
        return new JSONObject().put("version", version).put("choices", new JSONArray(List.of(positions)));
    }

    private JSONObject submit(final Actor actor, final String id, final String title) throws Exception {
        final var work = new JSONObject().put("title", title).put("content", "投稿正文").put("version", 0);
        service.write(actor, id, "entry", "submit", work);
        final var entry = service.detail(actor, id).getJSONObject("myEntry");
        assertEquals(entry.getString("status"), "PENDING");
        assertFalse(entry.has("authorName"));
        return new JSONObject().put("entryId", entry.getString("id")).put("version", entry.getInt("version"))
                .put("approve", true);
    }

    private static JSONObject moderation(final String id, final Actor actor, final int version, final boolean voided) {
        return new JSONObject().put("ballotId", id + ":" + actor.id()).put("version", version)
                .put("voided", voided).put("reason", "已核对证据");
    }

    @Test
    public void onlyValidContestRulesMayCreateAnEligibilitySnapshot() throws Exception {
        for (final JSONObject body : List.of(
                config("OPTION").put("options", new JSONArray(List.of("星", " 星 "))),
                config("OPTION").put("options", new JSONArray(List.of("星", 1))),
                config("OPTION").put("groupSize", 3),
                config("TEXT").put("options", new JSONArray()),
                config("TEXT").put("voteFrom", START + DAY),
                config("IMAGE").put("submitUntil", START),
                config("MIXED").put("voteUntil", OPEN),
                config("TEXT").put("minReviews", 0),
                config("TEXT").put("maxChoices", 2),
                config("TEXT").put("groupSize", 2.5),
                config("TEXT").put("accountDays", "30"),
                config("TEXT").put("activeDays", 31),
                config("TEXT").put("eligibleCount", 100))) {
            error(422, () -> create(body));
            assertNoCreation();
        }
        assertFalse(create(config("TEXT")).isBlank());
    }

    @Test
    public void imageAndMixedSubmissionsKeepOnlyThePublicNumberedImagePath() throws Exception {
        final String prefix = "https://file.fishpi.cn/";
        final String path = "2026/12/01/123.png";
        final String canonical = prefix + "f/" + path;
        final var image = new JSONObject().put("title", "摄影作品").put("version", 0)
                .put("imageUrl", prefix + "demo-name/files/" + path);
        assertEquals(ContestInputs.submission(image, "IMAGE").getString("imageUrl"), canonical);
        error(422, () -> ContestInputs.submission(image, "TEXT"));
        error(422, () -> ContestInputs.submission(image, "MIXED"));
        error(422, () -> ContestInputs.submission(image, "OPTION"));
        final String id = create(config("MIXED"));
        final var mixed = image.put("content", "第一段\n第二段");
        for (final String bad : List.of("", prefix + "avatar.png", canonical + "?ref=abc", canonical + "#abc",
                canonical.replace("123", "0"), canonical.replace("png", "svg"), canonical.replace("https", "http"),
                canonical.replace("fishpi.cn", "fishpi.cn.example.org"), canonical.replace("/f/", "/../f/"),
                canonical.replace("file.", "test@file."))) {
            error(422, () -> service.write(A, id, "entry", "submit", new JSONObject(mixed.toString()).put("imageUrl", bad)));
        }
        error(422, () -> service.write(A, id, "entry", "submit", new JSONObject(mixed.toString()).put("authorId", B.id())));
        assertTrue(service.detail(A, id).isNull("myEntry"));
        service.write(A, id, "entry", "submit", mixed);
        final var saved = service.detail(A, id).getJSONObject("myEntry");
        assertEquals(saved.getString("imageUrl"), canonical);
        assertEquals(saved.getString("content"), mixed.getString("content"));
        assertEquals(service.manage(ADMIN, id, "entries", 1).getJSONArray("list")
                .getJSONObject(0).getString("imageUrl"), canonical);
    }

    @Test
    public void eligibilityIsFrozenOnAnnouncementAndManagementPermissionsAreRechecked() throws Exception {
        final var body = config("OPTION");
        error(403, () -> service.write(A, "", "create", "create", body));
        final String id = create(body);
        assertEquals(service.list(B, 1, "REVIEW").getJSONObject("pagination").getInt("total"), 1);
        final var info = service.manage(ADMIN, id, "entries", 1);
        assertEquals(info.getInt("eligibleCount"), 4);
        assertEquals(info.getInt("approvedCount"), 2);
        assertEquals(info.getInt("requiredBallots"), 1);
        error(403, () -> service.manage(A, id, "ballots", 1));
        menuAdmin = false;
        error(403, () -> create(body));
        menuAdmin = true;
        assertEquals(create(body), id);
        assertEquals(count("symphony_contest"), 1);
        assertEquals(count("symphony_contest_audit"), 1);

        // 活动发布后新增活跃记录、账号满 30 天或清理历史活跃记录，都不改变本场资格。
        sql("DELETE FROM activity WHERE livenessUserId=?", A.id());
        activity(INACTIVE, 1);
        clock = OPEN;
        assertTrue(service.detail(A, id).getBoolean("eligible"));
        for (final Actor actor : List.of(YOUNG, INACTIVE)) {
            assertFalse(service.detail(actor, id).getBoolean("eligible"));
            error(403, () -> service.write(actor, id, "draw", "draw", new JSONObject()));
        }
        service.write(A, id, "draw", "draw", new JSONObject());
        sql("UPDATE users SET userStatus=4 WHERE oId=?", A.id());
        error(403, () -> service.write(A, id, "draw", "draw", new JSONObject()));
        error(403, () -> service.detail(A, id));
    }

    @Test
    public void showcaseIsAnonymousAndFollowsCurrentApprovalUntilVoting() throws Exception {
        final String id = create(config("TEXT"));
        final var first = submit(A, id, "春");
        final var rejected = submit(B, id, "未通过");
        service.write(ADMIN, id, "review", "reject", rejected.put("approve", false).put("reason", "请修改"));
        assertEquals(service.detail(WEB, id).getJSONArray("showcase").length(), 0);
        service.write(ADMIN, id, "review", "approve", first);
        final int before = count("symphony_contest_ballot");
        final var read = service.detail(YOUNG, id);
        assertFalse(read.getBoolean("eligible"));
        assertTrue(read.isNull("ballot"));
        final var works = read.getJSONArray("showcase");
        assertEquals(works.length(), 1);
        assertEquals(works.getJSONObject(0).keySet(), Set.of("title", "content", "imageUrl"));
        assertEquals(works.getJSONObject(0).getString("title"), "春");
        assertTrue(service.detail(WEB, id).getJSONArray("showcase").similar(works));
        assertEquals(count("symphony_contest_ballot"), before);
        final int version = service.detail(A, id).getJSONObject("myEntry").getInt("version");
        service.write(A, id, "entry", "edit", new JSONObject().put("title", "春").put("content", "新稿").put("version", version));
        assertEquals(service.detail(C, id).getJSONArray("showcase").length(), 0);
        first.put("version", service.detail(A, id).getJSONObject("myEntry").getInt("version"));
        clock = START + DAY;
        service.write(ADMIN, id, "review", "approve-again", first);
        assertEquals(service.detail(C, id).getJSONArray("showcase").getJSONObject(0).getString("content"), "新稿");
        clock = OPEN;
        assertFalse(service.detail(C, id).has("showcase"));
        clock = END;
        assertFalse(service.detail(C, id).has("showcase"));
    }

    @Test
    public void organizerOptionsAreNotPreviewed() throws Exception {
        assertFalse(service.detail(WEB, create(config("OPTION"))).has("showcase"));
    }

    @Test
    public void frozenBlindGroupExcludesSelfAndRejectedWorkAcrossCookieAndV3() throws Exception {
        final String id = create(config("TEXT"));
        final var mine = submit(A, id, "自己的文章");
        final var other = submit(B, id, "春");
        final var third = submit(C, id, "秋");
        final var admin = submit(ADMIN, id, "未通过的文章");
        error(403, () -> service.write(ADMIN, id, "review", "self", admin));
        service.write(ADMIN, id, "review", "approve-a", mine);
        service.write(ADMIN, id, "review", "approve-b", other);
        service.write(ADMIN, id, "review", "reject-c", third.put("approve", false).put("reason", "请补充正文"));
        final var rejected = service.detail(C, id).getJSONObject("myEntry");
        assertEquals(rejected.getString("status"), "REJECTED");
        final var edit = new JSONObject().put("title", "秋").put("content", "新正文").put("version", rejected.getInt("version"));
        service.write(C, id, "entry", "update", edit);
        error(409, () -> service.write(C, id, "entry", "stale", edit));
        third.put("approve", true).put("version", service.detail(C, id).getJSONObject("myEntry").getInt("version"));
        clock = START + DAY;
        service.write(ADMIN, id, "review", "approve-c", third);
        error(409, () -> service.write(A, id, "draw", "early", new JSONObject()));
        clock = OPEN;
        error(409, () -> service.write(ADMIN, id, "review", "late", other));
        service.write(A, id, "draw", "cookie", new JSONObject());
        final JSONObject first = ballot(A, id);
        final JSONArray items = first.getJSONArray("items");
        assertEquals(items.length(), 2);
        assertEquals(Set.of(items.getJSONObject(0).getString("title"), items.getJSONObject(1).getString("title")),
                Set.of("春", "秋"));
        for (int i = 0; i < 2; i++) assertEquals(items.getJSONObject(i).keySet(), Set.of("title", "content", "imageUrl"));
        clock += DAY;
        service.write(WEB, id, "draw", "web", new JSONObject());
        assertTrue(first.similar(ballot(WEB, id)));
        assertEquals(service.manage(ADMIN, id, "ballots", 1).getJSONArray("list").length(), 1);
        sql("UPDATE tokens SET scope='profile.read'");
        assertTrue(first.similar(ballot(WEB, id)));
        error(403, () -> service.write(WEB, id, "draw", "web", new JSONObject()));
        sql("UPDATE tokens SET state=1");
        error(403, () -> service.detail(WEB, id));
    }

    @Test
    public void latestVoteOnlyAndNoChoiceDisclosedToModeratorsOrInReceipts() throws Exception {
        final String id = create(config("OPTION"));
        clock = OPEN;
        service.write(WEB, id, "draw", "draw", new JSONObject());
        service.write(B, id, "draw", "draw", new JSONObject());
        final var choice = vote(1, 0);
        final var first = service.write(A, id, "ballot", "first", choice);
        assertEquals(first.keySet(), Set.of("id"));
        assertTrue(first.similar(service.write(WEB, id, "ballot", "first", choice)));
        error(409, () -> service.write(A, id, "ballot", "first", vote(1, 1)));
        error(409, () -> service.write(WEB, id, "ballot", "stale", vote(1, 1)));
        error(422, () -> service.write(A, id, "ballot", "bad", vote(2, 0, 1)));
        final String expected = ballot(A, id).getJSONArray("items").getJSONObject(1).getString("title");
        service.write(WEB, id, "ballot", "change", vote(2, 1));
        service.write(B, id, "ballot", "first", vote(1, 0));
        service.write(B, id, "ballot", "withdraw", vote(2));
        assertEquals(ballot(B, id).getString("status"), "ABSTAIN");
        final var managed = service.manage(ADMIN, id, "ballots", 1).getJSONArray("list");
        assertEquals(managed.length(), 2);
        for (int i = 0; i < managed.length(); i++) {
            assertEquals(managed.getJSONObject(i).keySet(), Set.of("id", "voterName", "status", "flags",
                    "reason", "appeal", "appealResolved", "version"));
        }
        clock = END;
        error(409, () -> service.write(A, id, "ballot", "late", vote(3, 0)));
        assertFalse(ballot(WEB, id).has("choices"));
        assertTrue(service.detail(A, id).isNull("results"));
        final var settled = service.write(ADMIN, id, "settle", "end", new JSONObject());
        assertFalse(settled.getBoolean("extended"));
        assertTrue(settled.similar(service.write(ADMIN, id, "settle", "end", new JSONObject())));
        assertEquals(count("symphony_contest_audit"), 2);
        final var results = service.detail(C, id).getJSONObject("results");
        assertEquals(results.getInt("validBallots"), 1);
        assertTrue(results.getBoolean("ranked"));
        final var winner = results.getJSONArray("items").getJSONObject(0);
        assertTrue(winner.getBoolean("winner"));
        assertEquals(winner.getString("title"), expected);
        assertEquals(winner.getInt("supports"), 1);
        assertEquals(winner.getInt("reviews"), 1);
        assertEquals(results.getJSONArray("items").getJSONObject(1).getInt("supports"), 0);
    }

    @Test
    public void appealBlocksSettlementUntilReviewedAndRestorationCountsOriginalVote() throws Exception {
        final String id = create(config("OPTION"));
        clock = OPEN;
        for (final var actor : List.of(A, ADMIN)) {
            service.write(actor, id, "draw", "draw", new JSONObject());
            service.write(actor, id, "ballot", "vote", vote(1, 0));
        }
        error(403, () -> service.write(ADMIN, id, "moderate", "self", moderation(id, ADMIN, 2, true)));
        clock = END;
        service.write(ADMIN, id, "moderate", "void", moderation(id, A, 2, true));
        assertEquals(ballot(A, id).getString("status"), "VOID");
        error(409, () -> service.write(ADMIN, id, "settle", "end", new JSONObject()));
        final var appeal = new JSONObject().put("reason", "请复核");
        service.write(WEB, id, "appeal", "appeal", appeal);
        error(409, () -> service.write(A, id, "appeal", "second", appeal));
        clock += 2 * DAY;
        error(409, () -> service.write(ADMIN, id, "settle", "end", new JSONObject()));
        service.write(ADMIN, id, "moderate", "restore", moderation(id, A, 4, false));
        assertTrue(ballot(A, id).getBoolean("appealResolved"));
        assertEquals(ballot(A, id).getString("status"), "VOTED");
        service.write(ADMIN, id, "settle", "end", new JSONObject());
        assertEquals(service.detail(C, id).getJSONObject("results").getInt("validBallots"), 2);
    }

    @Test
    public void upholdingAppealExcludesVoteAndShortfallExtendsOnlyOnce() throws Exception {
        final String id = create(config("OPTION"));
        clock = OPEN;
        service.write(A, id, "draw", "draw", new JSONObject());
        service.write(A, id, "ballot", "vote", vote(1, 0));
        service.write(ADMIN, id, "moderate", "void", moderation(id, A, 2, true));
        service.write(A, id, "appeal", "appeal", new JSONObject().put("reason", "请复核"));
        service.write(ADMIN, id, "moderate", "uphold", moderation(id, A, 4, true));
        assertTrue(ballot(A, id).getBoolean("appealResolved"));
        assertFalse(ballot(A, id).has("items"));
        error(409, () -> service.write(A, id, "draw", "again", new JSONObject()));
        clock = END + DAY;
        assertTrue(service.write(ADMIN, id, "settle", "extend", new JSONObject()).getBoolean("extended"));
        final var contest = service.detail(C, id).getJSONObject("contest");
        assertEquals(contest.getString("phase"), "VOTING");
        assertEquals(contest.getLong("voteUntil"), clock + DAY);
        clock += DAY;
        assertFalse(service.write(ADMIN, id, "settle", "finish", new JSONObject()).getBoolean("extended"));
        final var results = service.detail(C, id).getJSONObject("results");
        assertEquals(results.getInt("validBallots"), 0);
        assertFalse(results.getBoolean("ranked"));
        for (final Object row : results.getJSONArray("items")) {
            assertFalse(((JSONObject) row).getBoolean("winner"));
            assertEquals(((JSONObject) row).getInt("rank"), 0);
        }
    }

    @Test
    public void failedVoteChangeKeepsTheOriginalBallotAndCanRetryAcrossSites() throws Exception {
        final String id = create(config("OPTION"));
        clock = OPEN;
        service.write(A, id, "draw", "draw", new JSONObject());
        service.write(A, id, "ballot", "first", vote(1, 0));
        final JSONObject original = ballot(A, id);
        final var change = vote(2, 1);
        final int before = count("receipts");
        sql("CREATE TRIGGER fail_receipt BEFORE UPDATE ON receipts BEGIN SELECT RAISE(ABORT, 'injected'); END");
        expectThrows(RepositoryException.class, () -> service.write(WEB, id, "ballot", "change", change));
        sql("DROP TRIGGER fail_receipt");
        assertTrue(original.similar(ballot(WEB, id)));
        assertEquals(count("receipts"), before);
        final JSONObject receipt = service.write(A, id, "ballot", "change", change);
        assertTrue(receipt.similar(service.write(WEB, id, "ballot", "change", change)));
        assertEquals(ballot(A, id).getInt("version"), 3);
        assertEquals(ballot(A, id).getJSONArray("choices").getInt(0), 1);
        assertEquals(count("receipts"), before + 1);
    }

    @Test
    public void creationRollsBackEligibilityWorksAndReceiptOnAuditReceiptAndCommitFailure() throws Exception {
        final var body = config("OPTION");
        for (final String point : List.of("INSERT ON symphony_contest_audit", "UPDATE ON receipts")) {
            sql("CREATE TRIGGER reject_write BEFORE " + point + " BEGIN SELECT RAISE(ABORT, 'injected'); END");
            expectThrows(RepositoryException.class, () -> create(body));
            sql("DROP TRIGGER reject_write");
            assertNoCreation();
        }
        rejectCommit = true;
        final var failure = expectThrows(IllegalStateException.class, () -> create(body));
        assertTrue(failure.getCause() instanceof SQLException);
        rejectCommit = false;
        assertNoCreation();
        assertEquals(create(body), create(body));
        assertEquals(count("symphony_contest"), 1);
        assertEquals(count("symphony_contest_ballot"), 4);
        assertEquals(count("symphony_contest_entry"), 2);
        assertEquals(count("symphony_contest_audit"), 1);
        assertEquals(count("receipts"), 1);
    }

    private void assertNoCreation() throws SQLException {
        assertNull(JdbcRepository.TX.get());
        for (final String table : List.of("symphony_contest", "symphony_contest_ballot", "symphony_contest_entry",
                "symphony_contest_audit", "receipts")) {
            assertEquals(count(table), 0, table);
        }
    }
}
