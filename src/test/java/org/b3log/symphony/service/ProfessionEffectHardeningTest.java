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
import org.b3log.symphony.model.Article;
import org.b3log.symphony.repository.ArticleRepository;
import org.b3log.symphony.repository.ChatRoomRepository;
import org.b3log.symphony.repository.GrowthRewardRepository;
import org.b3log.symphony.repository.ProfessionContributionIncrement;
import org.b3log.symphony.repository.ProfessionEventEffectRepository;
import org.b3log.symphony.repository.ProfessionSourceEventRepository;
import org.b3log.symphony.repository.UserProfessionContributionRepository;
import org.b3log.symphony.repository.UserProfessionRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class ProfessionEffectHardeningTest {
    private Object previousLatkeProps;
    private Object previousLocalProps;
    private static void inject(final Object target, final String name, final Object value) throws Exception {
        final var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @BeforeClass
    public void initializeLatke() throws Exception {
        final Properties properties = new Properties();
        properties.setProperty("runtimeDatabase", "NONE");
        for (final String name : List.of("latkeProps", "localProps")) {
            final var field = Latkes.class.getDeclaredField(name);
            field.setAccessible(true);
            if ("latkeProps".equals(name)) previousLatkeProps = field.get(null);
            else previousLocalProps = field.get(null);
            field.set(null, properties);
        }
    }

    @AfterClass(alwaysRun = true)
    public void restoreLatke() throws Exception {
        for (final String name : List.of("latkeProps", "localProps")) {
            final var field = Latkes.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, "latkeProps".equals(name) ? previousLatkeProps : previousLocalProps);
        }
    }

    @Test(timeOut = 60000)
    public void notificationFailureDoesNotRetryCommittedEffect() throws Exception {
        for (final String scenario : List.of("notification", "classification", "other", "business", "commit")) {
            final Fixture fixture = new Fixture(scenario);
            fixture.run();
            Assert.assertEquals(fixture.classifications, 1);
            Assert.assertEquals(fixture.unlockedReads, 0);
            if (List.of("classification", "business", "commit").contains(scenario)) {
                Assert.assertEquals(fixture.retries, 1);
                Assert.assertFalse(fixture.committed);
                Assert.assertTrue(fixture.rolledBack);
                Assert.assertEquals(fixture.sends, 0);
                Assert.assertNotEquals(fixture.persistedStatus, "APPLIED");
                if ("classification".equals(scenario)) {
                    Assert.assertEquals(fixture.effect.optString("status"), "PENDING_APPLY");
                    Assert.assertEquals(fixture.effectUpdates, 0);
                    Assert.assertEquals(fixture.contributions, 0);
                }
            } else {
                Assert.assertEquals(fixture.retries, 0);
                Assert.assertTrue(fixture.committed);
                Assert.assertFalse(fixture.rolledBack);
                Assert.assertEquals(fixture.effect.getString("status"), "APPLIED");
                Assert.assertEquals(fixture.persistedStatus, "APPLIED");
                Assert.assertEquals(fixture.contributions, "other".equals(scenario) ? 1 : 0);
                Assert.assertEquals(fixture.weeklyDays, "other".equals(scenario) ? 1 : 0);
                Assert.assertEquals(fixture.sends, "notification".equals(scenario) ? 1 : 0);
            }
        }
    }

    @Test(timeOut = 60000)
    public void notificationErrorPropagatesAfterCommit() throws Exception {
        final Fixture fixture = new Fixture("notificationError");
        try {
            fixture.run();
            Assert.fail("Error must propagate");
        } catch (final InvocationTargetException expected) {
            Assert.assertTrue(expected.getCause() instanceof LinkageError);
        }
        Assert.assertTrue(fixture.committed);
        Assert.assertFalse(fixture.rolledBack);
        Assert.assertEquals(fixture.persistedStatus, "APPLIED");
        Assert.assertEquals(fixture.retries, 0);
        Assert.assertEquals(fixture.sends, 1);
        Assert.assertEquals(fixture.contributions, 0);
    }

    @Test(timeOut = 60000)
    public void repositoryUsesExplicitColumnsAndParameterizedIndexKeys() throws Exception {
        final List<String> statements = new ArrayList<>();
        final List<Object> parameters = new ArrayList<>();
        final ProfessionEventEffectRepository repository = new ProfessionEventEffectRepository() {
            @Override public String getName() { return "symphony_profession_event_effect"; }
            @Override public List<JSONObject> select(final String sql, final Object... args) {
                statements.add(sql); parameters.add(args[0]); return List.of();
            }
        };
        repository.getNonReversalByEventKey("event");
        repository.getNonReversalBySourceEventId("source");
        Assert.assertEquals(parameters, List.of("event", "source"));
        Assert.assertTrue(statements.get(0).endsWith("WHERE `eventKey`=? AND `reversesEffectId`=''"));
        Assert.assertTrue(statements.get(1).endsWith("WHERE `sourceEventId`=? AND `reversesEffectId`=''"));
        for (final String sql : statements) {
            Assert.assertFalse(sql.contains("SELECT *"));
            for (final String column : List.of("oId", "eventKey", "sourceEventId", "bucketId", "bucketKey",
                    "automationRevisionId", "actionCode", "userId", "professionId", "professionRevisionId",
                    "levelSchemeId", "actualExperienceDelta", "beforeExperience", "afterExperience", "status", "createdAt")) {
                Assert.assertTrue(sql.contains("`" + column + "`"), column);
            }
        }
    }

    @Test(timeOut = 60000)
    public void sourceLookupPreservesOriginalEventFilteringAndOrder() throws Exception {
        final List<String> calls = new ArrayList<>();
        final var candidates = List.of(row("3", "event", "source", 20, 2),
                row("2", "event", "source", 10, 1), row("1", "other", "source", 1, 9),
                row("4", "event", "source", 2, 0));
        final ProfessionEventEffectRepository repository = new ProfessionEventEffectRepository() {
            @Override public List<JSONObject> getNonReversalBySourceEventId(final String id) {
                calls.add("source:" + id); return candidates;
            }
            @Override public List<JSONObject> getNonReversalByEventKey(final String key) {
                calls.add("event:" + key); return List.of(row("5", "event", "", 4, 1));
            }
        };
        final var service = new ProfessionAutomationNotificationService();
        inject(service, "effectRepository", repository);
        final Method method = ProfessionAutomationNotificationService.class.getDeclaredMethod("relatedExperienceEffects", JSONObject.class);
        method.setAccessible(true);
        @SuppressWarnings("unchecked") final List<JSONObject> result = (List<JSONObject>) method.invoke(service, row("9", "event", "source", 0, 0));
        Assert.assertEquals(result.stream().map(item -> item.getString("oId")).toList(), List.of("2", "3"));
        @SuppressWarnings("unchecked") final List<JSONObject> fallback = (List<JSONObject>) method.invoke(service, row("9", "event", "", 0, 0));
        Assert.assertEquals(fallback.getFirst().getString("oId"), "5");
        Assert.assertEquals(calls, List.of("source:source", "event:event"));
    }

    @Test(timeOut = 60000)
    public void publicActivityCountsOnlyExperienceChangesAndKeepsLevelHistory() throws Exception {
        final var service = new ApiV3ProfessionPublicQueryService();
        final long now = System.currentTimeMillis();
        final List<JSONObject> effects = new ArrayList<>();
        // 每次发言有通知和经验两项效果。前两次经验变化在同一毫秒，不能按时间去重。
        for (int i = 0; i < 31; i++) {
            final String source = String.valueOf(90 - i);
            final long time = i == 1 ? now : now - i;
            effects.add(activity(source, time, "level-up", 0));
            effects.add(activity(source, time, "experience", i == 1 ? -1 : 1));
        }
        effects.add(activity("50", now - 31, "level-adjust", 0).put("afterLevelCode", "L3"));
        inject(service, "effects", new ProfessionEventEffectRepository() {
            @Override public String getName() { return "effects"; }
            @Override public List<JSONObject> select(final String sql, final Object... args) { return effects; }
        });
        inject(service, "sources", new ProfessionSourceEventRepository() {
            @Override public String getName() { return "sources"; }
            @Override public List<JSONObject> select(final String sql, final Object... args) {
                return List.of(new JSONObject().put("subjectUserId", "1").put("visibilityClass", "PUBLIC")
                        .put("targetType", "chatroom_message").put("targetId", args[0]));
            }
        });
        inject(service, "chats", new ChatRoomRepository() {
            @Override public String getName() { return "chats"; }
            @Override public List<JSONObject> select(final String sql, final Object... args) {
                return List.of(new JSONObject().put("oId", args[0]));
            }
        });
        final Method append = ApiV3ProfessionPublicQueryService.class.getDeclaredMethod("appendActivity",
                JSONObject.class, String.class, JSONObject.class, JSONObject.class, boolean.class, Map.class);
        append.setAccessible(true);
        final var visibility = new JSONObject().put("activityFeed", "PUBLIC").put("levelHistory", "PUBLIC");
        final var reader = new JSONObject().put("oId", "2");
        for (final boolean showExperience : List.of(true, false)) {
            final var result = new JSONObject();
            append.invoke(service, result, "1", visibility, reader, showExperience, new LinkedHashMap<>());
            final var feed = result.getJSONArray("activityFeed");
            Assert.assertEquals(feed.length(), 30);
            for (int i = 0; i < feed.length(); i++) {
                final var item = feed.getJSONObject(i);
                Assert.assertEquals(item.getString("actionCode"), "experience");
                Assert.assertEquals(item.getLong("occurredAt"), i == 1 ? now : now - i);
                Assert.assertEquals(item.has("experienceDelta"), showExperience);
                if (showExperience) Assert.assertEquals(item.getLong("experienceDelta"), i == 1 ? -1L : 1L);
            }
            final var history = result.getJSONArray("levelHistory");
            Assert.assertEquals(history.length(), 1);
            Assert.assertEquals(history.getJSONObject(0).getString("afterLevelCode"), "L3");
        }
    }

    @Test
    public void publicActivityArticleUsesAllSupportedAnonymousViewSettings() throws Exception {
        final var service = new ApiV3ProfessionPublicQueryService();
        final var article = new JSONObject().put(Article.ARTICLE_TYPE, Article.ARTICLE_TYPE_C_NORMAL)
                .put(Article.ARTICLE_STATUS, Article.ARTICLE_STATUS_C_VALID);
        inject(service, "users", new UserRepository());
        inject(service, "articles", new ArticleRepository() {
            @Override public List<JSONObject> select(final String sql, final Object... args) { return List.of(article); }
        });
        final Method visible = ApiV3ProfessionPublicQueryService.class.getDeclaredMethod("articleVisible",
                String.class, JSONObject.class, long[].class, Map.class);
        visible.setAccessible(true);
        for (final int setting : List.of(Article.ARTICLE_ANONYMOUS_VIEW_C_ALLOW, Article.ARTICLE_ANONYMOUS_VIEW_C_USE_GLOBAL,
                Article.ARTICLE_ANONYMOUS_VIEW_C_NOT_ALLOW)) {
            article.put(Article.ARTICLE_ANONYMOUS_VIEW, setting);
            Assert.assertEquals(visible.invoke(service, "1", null, new long[1], new LinkedHashMap<>()),
                    setting != Article.ARTICLE_ANONYMOUS_VIEW_C_NOT_ALLOW);
            Assert.assertEquals(visible.invoke(service, "1", new JSONObject().put("oId", "2"), new long[1], new LinkedHashMap<>()),
                    Boolean.TRUE);
        }
        for (final int setting : List.of(-1, 3)) {
            article.put(Article.ARTICLE_ANONYMOUS_VIEW, setting);
            final var failure = Assert.expectThrows(InvocationTargetException.class,
                    () -> visible.invoke(service, "1", null, new long[1], new LinkedHashMap<>()));
            Assert.assertEquals(((ApiV3Exception) failure.getCause()).status, 503);
        }
    }

    private static JSONObject activity(final String source, final long time, final String action, final long delta) {
        return new JSONObject().put("oId", source + (delta == 0 ? "2" : "1"))
                .put("sourceEventId", source).put("occurredAt", time).put("professionId", "10")
                .put("effectStatus", "APPLIED").put("actionCode", action).put("actualExperienceDelta", delta)
                .put("beforeLevelCode", "L2").put("afterLevelCode", "L2");
    }

    private static JSONObject row(final String id, final String event, final String source, final long created, final long delta) {
        return new JSONObject().put("oId", id).put("eventKey", event).put("sourceEventId", source)
                .put("automationRevisionId", "revision").put("userId", "user")
                .put("createdAt", created).put("actualExperienceDelta", delta);
    }

    private static final class Fixture {
        final String scenario;
        final JSONObject effect = row("1", "event", "source", 1, 10).put("professionId", "profession")
                .put("professionRevisionId", "revision").put("levelSchemeId", "scheme")
                .put("actionCode", "action").put("occurredAt", 1L).put("reversesEffectId", "")
                .put("status", "PENDING_APPLY");
        final JSONObject summary = new JSONObject().put("oId", "2").put("levelSchemeId", "scheme")
                .put("professionRevisionId", "revision").put("totalExperience", 0L)
                .put("currentLevelCode", "L1").put("highestReachedExperience", 0L).put("dataVersion", 0L);
        final ProfessionEffectApplyService service = new ProfessionEffectApplyService();
        boolean committed, rolledBack;
        String persistedStatus = "PENDING_APPLY";
        int retries, sends, contributions, classifications, unlockedReads, effectUpdates, weeklyDays;

        Fixture(final String scenario) throws Exception {
            this.scenario = scenario;
            inject(service, "effectRepository", new ProfessionEventEffectRepository() {
                @Override public JSONObject get(final String id) { unlockedReads++; return effect; }
                @Override public boolean hasTransactionBegun() { return false; }
                @Override public Transaction beginTransaction() {
                    Assert.assertTrue(org.b3log.symphony.util.AccountPairLocks.lock("sys", "user").isHeldByCurrentThread());
                    return new Transaction() {
                        boolean active = true;
                        @Override public void commit() {
                            if ("commit".equals(scenario)) throw new IllegalStateException("commit failure");
                            persistedStatus = effect.getString("status"); committed = true; active = false;
                        }
                        @Override public void rollback() { rolledBack = true; active = false; }
                        @Override public boolean isActive() { return active; }
                    };
                }
                @Override public void update(final String id, final JSONObject value, final String... fields) { effectUpdates++; }
            });
            inject(service, "effectExecutionService", new ProfessionEffectExecutionService() {
                @Override public Claim claim(final String id) { return new Claim(id, 1); }
                @Override public JSONObject lockClaimed(final Claim claim) { return effect; }
                @Override public void recordFailure(final Claim claim, final Exception error) { retries++; }
            });
            inject(service, "notificationService", new ProfessionAutomationNotificationService() {
                @Override public boolean isNotificationEffect(final JSONObject value) throws RepositoryException {
                    classifications++;
                    if ("classification".equals(scenario)) throw new RepositoryException("classification failure");
                    return "notification".equals(scenario) || "notificationError".equals(scenario);
                }
                @Override public void send(final JSONObject value) {
                    Assert.assertTrue(committed, "notification must run after commit");
                    sends++;
                    if ("notificationError".equals(scenario)) throw new LinkageError("notification error");
                    throw new IllegalStateException("notification failure");
                }
            });
            inject(service, "userProfessionRepository", new UserProfessionRepository() {
                @Override public JSONObject getForUpdate(final String userId, final String professionId) { return summary; }
                @Override public void update(final String id, final JSONObject value, final String... fields) { }
            });
            inject(service, "levelResolver", new ProfessionLevelResolver() {
                @Override public JSONObject resolve(final String schemeId, final long experience) { return new JSONObject().put("levelCode", "L1"); }
                @Override public List<JSONObject> crossedLevels(final String schemeId, final long before, final long after) { return List.of(); }
            });
            inject(service, "rewardGrantService", new ProfessionRewardGrantService() {
                @Override public void grantCrossed(final JSONObject value, final List<JSONObject> levels, final long now) {
                    if ("business".equals(scenario)) throw new IllegalStateException("business failure");
                }
            });
            inject(service, "growthRewards", new GrowthRewardRepository() {
                @Override public void contribution(final JSONObject value, final long now) {
                    Assert.assertFalse(committed);
                    Assert.assertEquals(value.getString("status"), "APPLIED");
                    Assert.assertEquals(value.getLong("actualExperienceDelta"), 10L);
                    weeklyDays++;
                }
            });
            inject(service, "contributionRepository", new UserProfessionContributionRepository() {
                @Override public void increment(final ProfessionContributionIncrement increment) { contributions++; }
            });
            inject(service, "privacyMgmtService", new ProfessionPrivacyMgmtService() {
                @Override public void touchProgressInCurrentTransaction(final String userId, final long now) { }
            });
        }

        void run() throws Exception {
            final Method method = ProfessionEffectApplyService.class.getDeclaredMethod("apply", String.class, String.class);
            method.setAccessible(true);
            method.invoke(service, "1", "user");
        }
    }
}
