package org.b3log.symphony.service;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.b3log.latke.Latkes;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.symphony.censor.ModerationPolicy;
import org.b3log.symphony.censor.ModerationPolicy.Action;
import org.b3log.symphony.censor.ModerationPolicy.Scene;
import org.b3log.symphony.censor.ModerationPolicy.SignalKey;
import org.b3log.symphony.censor.PublicationModeration;
import org.b3log.symphony.censor.TextModerationSignal;
import org.b3log.symphony.censor.TextModerationSignal.Category;
import org.b3log.symphony.censor.TextModerationSignal.Suggestion;
import org.b3log.symphony.repository.ModerationPolicyRepository;
import org.b3log.symphony.repository.ModerationPresetRepository;
import org.b3log.symphony.repository.ModerationPresetSettingsRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONObject;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

public class ModerationPolicyTest {
    private static final SignalKey ABUSE = new SignalKey(Suggestion.BLOCK, Category.ABUSE);

    @Test
    public void defaultsMatchEveryPreviouslyUsedDecision() {
        for (final var scene : Scene.values()) {
            for (final var suggestion : Suggestion.values()) {
                for (final var category : Category.values()) {
                    final boolean unavailable = suggestion == Suggestion.UNKNOWN || category == Category.UNKNOWN;
                    final boolean prohibited = List.of(Category.POLITICS, Category.TERRORISM, Category.PORNOGRAPHY,
                            Category.CONTRABAND).contains(category);
                    final Action expected;
                    switch (scene) {
                        case ARTICLE_TITLE, ARTICLE, ARTICLE_REWARD, COMMENT, PARAGRAPH, BREEZEMOON -> {
                            if (!unavailable && suggestion == Suggestion.BLOCK && prohibited) expected = Action.REJECT;
                            else if (!unavailable && suggestion == Suggestion.PASS && !prohibited) expected = Action.PASS;
                            else expected = Action.REVIEW;
                        }
                        case REPEATER, PET_NAME -> expected = unavailable ? Action.RETRY
                                : suggestion == Suggestion.PASS && !prohibited ? Action.PASS : Action.REJECT;
                        default -> expected = prohibited ? Action.REJECT : Action.PASS;
                    }
                    assertEquals(ModerationPolicy.DEFAULT.decide(scene, new SignalKey(suggestion, category)), expected,
                            scene + " " + suggestion + " " + category);
                }
            }
        }
    }

    @Test
    public void draftIsIsolatedAndParagraphUsesItsOwnRule() {
        final var draft = ModerationPolicy.DEFAULT.withScene(Scene.PARAGRAPH, Map.of(ABUSE, Action.REJECT));
        final var restored = ModerationPolicy.fromJson(draft.toJson());
        final var signal = new TextModerationSignal(ABUSE.suggestion(), ABUSE.category(), List.of());
        final var moderation = new PublicationModeration(ignored -> signal, restored);
        assertTrue(moderation.check(PublicationModeration.Part.COMMENT, true, "段评").isBlocked());
        assertFalse(moderation.check(PublicationModeration.Part.COMMENT, false, "评论").isBlocked());
        assertEquals(ModerationPolicy.DEFAULT.decide(Scene.PARAGRAPH, signal), Action.REVIEW);
        expectThrows(IllegalArgumentException.class,
                () -> draft.withScene(Scene.REPEATER, Map.of(ABUSE, Action.REVIEW)));
        expectThrows(IllegalArgumentException.class,
                () -> draft.withScene(Scene.REPEATER, Map.of(ABUSE, Action.RETRY)));
    }

    @Test
    public void savesAppliesAndRestoresPinnedPresetVersions() throws Exception {
        try (final var connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            final var transactionConnection = (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                        if ("close".equals(method.getName())) return null;
                        try {
                            return method.invoke(connection, args);
                        } catch (final InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
            try (final var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE rules (oId TEXT PRIMARY KEY, revision BIGINT UNIQUE, rules TEXT, actorId TEXT, createdAt BIGINT, restoredFrom BIGINT)");
                statement.execute("INSERT INTO rules VALUES ('0',0,'{}','',0,-1)");
                statement.execute("CREATE TABLE presets (oId TEXT PRIMARY KEY,presetKey TEXT,revision BIGINT,presetName TEXT,rules TEXT,actorId TEXT,createdAt BIGINT)");
                statement.execute("CREATE TABLE settings (oId TEXT PRIMARY KEY,bindings TEXT)");
            }
            final var initial = new JSONObject();
            for (final var scene : Scene.values()) initial.put(scene.name(), new JSONObject().put("presetKey", "legacy").put("revision", 0));
            try (final var statement = connection.prepareStatement("INSERT INTO settings VALUES ('0',?)")) {
                statement.setString(1, initial.toString());
                statement.executeUpdate();
            }
            final var config = Latkes.class.getDeclaredField("localProps");
            config.setAccessible(true);
            final Object previous = config.get(null);
            final var props = new Properties();
            props.setProperty("runtimeDatabase", "NONE");
            props.setProperty("jdbc.tablePrefix", "symphony");
            final ModerationPolicyRepository repository;
            final ModerationPresetRepository presets;
            final ModerationPresetSettingsRepository settings;
            try {
                config.set(null, props);
                repository = new ModerationPolicyRepository() {
                    @Override public String getName() { return "rules"; }
                    @Override public Transaction beginTransaction() {
                        try {
                            connection.setAutoCommit(false);
                            return ApiV3CommitFailureTest.transaction(transactionConnection);
                        } catch (final Exception failure) {
                            throw new IllegalStateException(failure);
                        }
                    }
                    @Override public List<JSONObject> select(final String sql, final Object... args) throws RepositoryException {
                        return query(connection, sql, args);
                    }
                };
                presets = new ModerationPresetRepository() {
                    @Override public String getName() { return "presets"; }
                    @Override public List<JSONObject> select(final String sql, final Object... args) throws RepositoryException {
                        return query(connection, sql, args);
                    }
                };
                settings = new ModerationPresetSettingsRepository() {
                    @Override public String getName() { return "settings"; }
                    @Override public List<JSONObject> select(final String sql, final Object... args) throws RepositoryException {
                        return query(connection, sql, args);
                    }
                };
            } finally {
                config.set(null, previous);
            }
            final var service = new ModerationPolicyService();
            inject(service, "repository", repository);
            inject(service, "presets", presets);
            inject(service, "settings", settings);
            inject(service, "reviews", new ContentModerationReviewService() {
                @Override public void requireAdmin(final String actor, final boolean lock) {
                    assertTrue(lock);
                    if (!"42".equals(actor)) throw ApiV3Requests.forbidden();
                }
            });
            final var matrix = new java.util.HashMap<>(ModerationPolicy.DEFAULT.matrix(Scene.REPEATER));
            matrix.put(ABUSE, Action.PASS);
            expectThrows(ApiV3Exception.class, () -> service.savePreset("7", "", 0, "复读测试", matrix));
            final String key = service.savePreset("42", "", 0, "复读测试", matrix);
            assertEquals(service.current().revision(), 0L);
            assertEquals(service.current().policy().decide(Scene.REPEATER, ABUSE), Action.REJECT);
            expectThrows(ApiV3Exception.class, () -> service.applyPreset("42", 0, key, 1, java.util.Set.of(Scene.REPEATER, Scene.COMMENT)));
            assertEquals(service.current().revision(), 0L);
            service.applyPreset("42", 0, key, 1, java.util.Set.of(Scene.REPEATER));
            assertEquals(service.current().revision(), 1L);
            assertEquals(service.current().policy().decide(Scene.REPEATER, ABUSE), Action.PASS);
            assertEquals(service.current().policy().decide(Scene.PET_NAME, ABUSE), Action.REJECT);
            assertEquals(service.bindings(1).get(Scene.PET_NAME), service.bindings(0).get(Scene.PET_NAME));
            service.savePreset("42", key, 1, "复读测试新版", ModerationPolicy.DEFAULT.matrix(Scene.REPEATER));
            assertEquals(service.bindings(1).get(Scene.REPEATER).name(), "复读测试");
            assertEquals(service.current().policy().decide(Scene.REPEATER, ABUSE), Action.PASS);
            expectThrows(ApiV3Exception.class, () -> service.applyPreset("42", 1, key, 1, java.util.Set.of(Scene.REPEATER)));
            expectThrows(ApiV3Exception.class, () -> service.applyPreset("42", 0, key, 2, java.util.Set.of(Scene.REPEATER)));
            service.restore("42", 1, 0);
            assertEquals(service.current().revision(), 2L);
            assertEquals(service.current().policy().decide(Scene.REPEATER, ABUSE), Action.REJECT);
            assertEquals(service.history().getFirst().getLong("restoredFrom"), 0L);
            assertEquals(service.history().getFirst().getString("actorId"), "42");
            assertEquals(service.bindings(2).get(Scene.REPEATER).key(), "legacy");
        }
    }

    private static List<JSONObject> query(final Connection connection, final String sql, final Object... args) throws RepositoryException {
        try (final var statement = connection.prepareStatement(sql.replace(" FOR UPDATE", ""))) {
            for (int index = 0; index < args.length; index++) statement.setObject(index + 1, args[index]);
            try (final var rows = statement.executeQuery()) {
                final var results = new ArrayList<JSONObject>();
                final var meta = rows.getMetaData();
                while (rows.next()) {
                    final var row = new JSONObject();
                    for (int column = 1; column <= meta.getColumnCount(); column++) row.put(meta.getColumnLabel(column), rows.getObject(column));
                    results.add(row);
                }
                return results;
            }
        } catch (final java.sql.SQLException failure) {
            throw new RepositoryException(failure);
        }
    }

    private static void inject(final ModerationPolicyService service, final String name, final Object value) throws Exception {
        final var field = ModerationPolicyService.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
