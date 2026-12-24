package org.b3log.symphony.service;

import static org.testng.Assert.*;

import java.sql.DriverManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import org.b3log.latke.Latkes;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.censor.PublicationModeration;
import org.b3log.symphony.censor.ModerationPolicy.Action;
import org.b3log.symphony.censor.PublicationModeration.Decision;
import org.b3log.symphony.censor.PublicationModeration.Part;
import org.b3log.symphony.censor.TextModerationSignal;
import org.b3log.symphony.censor.TextModerationSignal.Category;
import org.b3log.symphony.censor.TextModerationSignal.Suggestion;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.Comment;
import org.b3log.symphony.repository.ContentModerationRepository;
import org.b3log.symphony.repository.CommentRepository;
import org.b3log.symphony.repository.ModerationAuditRepository;
import org.b3log.symphony.service.ContentModerationQueue.Scene;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;
import org.testng.annotations.Test;

public class ContentModerationTest {
    private static TextModerationSignal signal(final Suggestion suggestion, final Category category) {
        return new TextModerationSignal(suggestion, category, List.of());
    }

    @Test
    public void appliesSitePolicyWithoutChangingProviderSuggestion() {
        assertEquals(PublicationModeration.decide(signal(Suggestion.BLOCK, Category.ABUSE)), Decision.REVIEW);
        assertEquals(PublicationModeration.decide(signal(Suggestion.BLOCK, Category.PORNOGRAPHY)), Decision.REJECT);
        assertEquals(PublicationModeration.decide(signal(Suggestion.REVIEW, Category.PORNOGRAPHY)), Decision.REVIEW);
        assertEquals(PublicationModeration.decide(signal(Suggestion.PASS, Category.PORNOGRAPHY)), Decision.REVIEW);
        assertEquals(PublicationModeration.decide(signal(Suggestion.PASS, Category.NORMAL)), Decision.PASS);
        assertEquals(PublicationModeration.decide(signal(Suggestion.PASS, Category.UNKNOWN)), Decision.UNAVAILABLE);
    }

    @Test
    public void detectsChangesToRewardAndParagraphContentButNotCounters() {
        final var article = new JSONObject().put(Article.ARTICLE_TITLE, "标题").put(Article.ARTICLE_REWARD_CONTENT, "旧付费正文");
        final var entry = new JSONObject().put("fingerprint", ContentModerationQueue.fingerprint(Scene.ARTICLE, article));
        assertTrue(ContentModerationReviewService.matches(Scene.ARTICLE, entry, article.put(Article.ARTICLE_VIEW_CNT, 15)));
        assertFalse(ContentModerationReviewService.matches(Scene.ARTICLE, entry, article.put(Article.ARTICLE_REWARD_CONTENT, "新付费正文")));
        assertFalse(ContentModerationReviewService.matches(Scene.ARTICLE, entry, null));
        final var paragraph = new JSONObject().put(Comment.COMMENT_TYPE, Comment.COMMENT_TYPE_C_PARAGRAPH).put(Comment.COMMENT_CONTENT, "段评");
        assertEquals(Scene.comment(paragraph), Scene.PARAGRAPH);
        entry.put("fingerprint", ContentModerationQueue.fingerprint(Scene.PARAGRAPH, paragraph));
        assertFalse(ContentModerationReviewService.matches(Scene.PARAGRAPH, entry, paragraph.put(Comment.COMMENT_STATUS, Comment.COMMENT_STATUS_C_INVALID)));
    }

    @Test
    public void batchesCommentAndParagraphPreviewsAndChecksTheirVersions() throws Exception {
        final var comment = new JSONObject().put("oId", "1").put(Comment.COMMENT_CONTENT, "当前评论");
        final var paragraph = new JSONObject().put("oId", "2").put(Comment.COMMENT_CONTENT, "新版段评")
                .put(Comment.COMMENT_TYPE, Comment.COMMENT_TYPE_C_PARAGRAPH);
        final var oldParagraph = new JSONObject(paragraph.toString()).put(Comment.COMMENT_CONTENT, "旧版段评");
        final var calls = new AtomicInteger();
        final var config = Latkes.class.getDeclaredField("localProps");
        config.setAccessible(true);
        final Object previousConfig = config.get(null);
        final var fixtureConfig = new Properties();
        fixtureConfig.setProperty("runtimeDatabase", "NONE");
        fixtureConfig.setProperty("jdbc.tablePrefix", "symphony");
        final CommentRepository repository;
        try {
            config.set(null, fixtureConfig);
            repository = new CommentRepository() {
                @Override public List<JSONObject> select(final String sql, final Object... args) {
                    calls.incrementAndGet();
                    assertTrue(sql.contains("WHERE oId IN (?,?)"));
                    assertEquals(List.of(args), List.of("1", "2"));
                    return List.of(comment, paragraph);
                }
            };
        } finally {
            config.set(null, previousConfig);
        }
        final var reviews = new ContentModerationReviewService();
        final var commentsField = ContentModerationReviewService.class.getDeclaredField("comments");
        commentsField.setAccessible(true);
        commentsField.set(reviews, repository);
        final var current = reviewEntry(Scene.COMMENT, "pending", comment);
        final var changed = reviewEntry(Scene.PARAGRAPH, "pending", oldParagraph);
        final var stale = reviewEntry(Scene.BREEZEMOON, "stale", new JSONObject().put("oId", "3"));
        final var entries = reviews.listDetails(List.of(current, changed, stale));
        assertEquals(calls.get(), 1);
        assertSame(entries.get(0).content(), comment);
        assertNull(entries.get(1).content());
        assertNull(entries.get(2).content());
    }

    private static JSONObject reviewEntry(final Scene scene, final String status, final JSONObject content) {
        return new JSONObject().put("scene", scene.name()).put("targetId", content.getString("oId")).put("status", status)
                .put("fingerprint", ContentModerationQueue.fingerprint(scene, content));
    }

    @Test
    public void contentAndReviewCommitOrRollBackTogether() throws Exception {
        try (final var connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            try (final var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE content (id TEXT PRIMARY KEY, body TEXT)");
                statement.execute("CREATE TABLE queue (oId TEXT PRIMARY KEY, scene TEXT, targetId TEXT, status TEXT, reason TEXT, evidence TEXT)");
            }
            final var queue = new ContentModerationQueue();
            final var config = Latkes.class.getDeclaredField("localProps");
            config.setAccessible(true);
            final Object previousConfig = config.get(null);
            final var fixtureConfig = new Properties();
            fixtureConfig.setProperty("runtimeDatabase", "NONE");
            fixtureConfig.setProperty("jdbc.tablePrefix", "symphony");
            final ContentModerationRepository repository;
            try {
                config.set(null, fixtureConfig);
                Class.forName("org.b3log.latke.repository.jdbc.JdbcRepository");
                repository = new ContentModerationRepository() {
                    @Override public String getName() { return "queue"; }
                    @Override public boolean hasTransactionBegun() { return true; }
                    @Override public String add(final JSONObject row) throws RepositoryException {
                        ApiV3TransactionStatements.execute("INSERT INTO queue VALUES(?,?,?,?,?,?)", row.getString("oId"), row.getString("scene"),
                                row.getString("targetId"), row.getString("status"), row.getString("reason"), row.getString("evidence"));
                        return row.getString("oId");
                    }
                };
            } finally {
                config.set(null, previousConfig);
            }
            final var field = ContentModerationQueue.class.getDeclaredField("repository");
            field.setAccessible(true);
            field.set(queue, repository);
            connection.setAutoCommit(false);
            final var tx = ApiV3Transactions.strict(ApiV3CommitFailureTest.transaction(connection));
            try {
                final var request = new JSONObject();
                final var moderation = new PublicationModeration(ignored -> TextModerationSignal.unavailable());
                assertFalse(moderation.check(Part.COMMENT, "示例").isBlocked());
                moderation.attach(request);
                ApiV3TransactionStatements.execute("INSERT INTO content VALUES(?,?)", "123", "旧正文");
                queue.capture(Scene.COMMENT, "123", new JSONObject().put(Comment.COMMENT_CONTENT, "旧正文"), request, false);
                assertEquals(count(connection, "SELECT COUNT(*) FROM queue WHERE status='pending' AND reason='UNAVAILABLE'"), 1);
                connection.commit();

                ApiV3TransactionStatements.execute("UPDATE content SET body=? WHERE id=?", "新正文", "123");
                final var passing = new PublicationModeration(ignored -> signal(Suggestion.PASS, Category.NORMAL));
                passing.check(Part.COMMENT, "新正文");
                passing.attach(request);
                queue.capture(Scene.COMMENT, "123", new JSONObject().put(Comment.COMMENT_CONTENT, "新正文"), request, true);
                assertEquals(count(connection, "SELECT COUNT(*) FROM queue WHERE status='stale'"), 1);
                connection.rollback();
                assertEquals(count(connection, "SELECT COUNT(*) FROM queue WHERE status='pending'"), 1);
                assertEquals(count(connection, "SELECT COUNT(*) FROM content WHERE body='旧正文'"), 1);
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        }
    }

    private static int count(final java.sql.Connection connection, final String sql) throws Exception {
        try (final var statement = connection.createStatement(); final var rows = statement.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getInt(1);
        }
    }

    @Test
    public void auditSurvivesRollbackButOnlyLinksCommittedContent() throws Exception {
        final var path = Files.createTempFile("moderation-audit", ".sqlite");
        final String url = "jdbc:sqlite:" + path;
        final var config = Latkes.class.getDeclaredField("localProps");
        config.setAccessible(true);
        final Object previous = config.get(null);
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("jdbc.tablePrefix", "symphony");
        final ModerationAuditRepository audit;
        try {
            config.set(null, props);
            Class.forName("org.b3log.latke.repository.jdbc.JdbcRepository");
            audit = new ModerationAuditRepository() {
                @Override public String getName() { return "audit"; }
                @Override protected Connection auditConnection() throws SQLException {
                    final var connection = DriverManager.getConnection(url);
                    connection.setAutoCommit(false);
                    return connection;
                }
            };
        } finally { config.set(null, previous); }
        try (final var connection = DriverManager.getConnection(url)) {
            try (final var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE audit (oId TEXT PRIMARY KEY,scene TEXT,suggestion TEXT,category TEXT,failure TEXT,decision TEXT,policyRevision INTEGER,createdAt INTEGER,summary TEXT NOT NULL,submitterId TEXT,summaryFields TEXT,targetId TEXT DEFAULT '',articleId TEXT DEFAULT '',paragraphId TEXT DEFAULT '',reviewId TEXT DEFAULT '')");
            }
            connection.setAutoCommit(false);
            final var tx = ApiV3Transactions.strict(ApiV3CommitFailureTest.transaction(connection));
            try {
                final var source = org.b3log.symphony.censor.ModerationPolicy.Scene.COMMENT;
                audit.record("41", source, signal(Suggestion.PASS, Category.NORMAL), Action.PASS, 3, 1700000000000L, "20", "通过示例", "");
                audit.record("42", source, signal(Suggestion.BLOCK, Category.PORNOGRAPHY), Action.REJECT, 3, 1700000000000L, "21", "拒绝示例", "[{\"label\":\"标题\",\"value\":\"示例\"}]");
                audit.record("43", source, TextModerationSignal.unavailable(TextModerationSignal.Failure.TIMEOUT), Action.REVIEW,
                        3, 1700000000000L, "22", "超时示例", "");
                audit.link("41", "10", "11", "", "");
                connection.commit();
                audit.link("43", "12", "11", "", "13");
                connection.rollback();
                assertEquals(count(connection, "SELECT COUNT(*) FROM audit WHERE targetId='10' AND decision='PASS' AND submitterId='20'"), 1);
                assertEquals(count(connection, "SELECT COUNT(*) FROM audit WHERE targetId='' AND decision='REJECT' AND summary='拒绝示例' AND submitterId='21' AND summaryFields IS NOT NULL"), 1);
                assertEquals(count(connection, "SELECT COUNT(*) FROM audit WHERE targetId='' AND reviewId='' AND failure='TIMEOUT' AND decision='REVIEW'"), 1);
            } finally { if (tx.isActive()) tx.rollback(); }
        } finally { Files.deleteIfExists(path); }
    }

}
