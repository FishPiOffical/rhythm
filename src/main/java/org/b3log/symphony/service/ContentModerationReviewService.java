package org.b3log.symphony.service;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.model.User;
import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.Breezemoon;
import org.b3log.symphony.model.Comment;
import org.b3log.symphony.model.Option;
import org.b3log.symphony.model.Role;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.ArticleRepository;
import org.b3log.symphony.repository.BreezemoonRepository;
import org.b3log.symphony.repository.CommentRepository;
import org.b3log.symphony.repository.ContentModerationRepository;
import org.b3log.symphony.repository.OptionRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.service.ContentModerationQueue.Scene;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.b3log.symphony.util.Symphonys;
import org.json.JSONObject;

@Service
public class ContentModerationReviewService {
    @Inject private ContentModerationRepository queue;
    @Inject private ArticleRepository articles;
    @Inject private CommentRepository comments;
    @Inject private BreezemoonRepository breezemoons;
    @Inject private OptionRepository options;
    @Inject private UserRepository users;
    @Inject private SearchMgmtService search;
    @Inject private ApiV3RealtimeService realtime;

    public void requireAdmin(final String actor, final boolean lock) throws RepositoryException {
        final var rows = users.select("SELECT userRole,userStatus FROM " + users.getName()
                + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""), actor);
        if (rows.size() != 1 || !Role.ROLE_ID_C_ADMIN.equals(rows.getFirst().optString(User.USER_ROLE))
                || rows.getFirst().optInt(UserExt.USER_STATUS, -1) != UserExt.USER_STATUS_C_VALID)
            throw ApiV3Requests.forbidden();
    }

    public Page list(final String status, final String scene, final String reason, final long offset, final int size)
            throws RepositoryException {
        final var rows = queue.list(status, scene, reason, offset, size + 1);
        return new Page(listDetails(rows.subList(0, Math.min(rows.size(), size))), rows.size() > size);
    }

    public record Page(List<Detail> entries, boolean hasNext) { }
    public record Detail(JSONObject entry, JSONObject content) { }

    List<Detail> listDetails(final List<JSONObject> entries) throws RepositoryException {
        final Map<Scene, Set<String>> idsByScene = new EnumMap<>(Scene.class);
        for (final var entry : entries) {
            if ("stale".equals(entry.getString("status"))) continue;
            final Scene scene = contentScene(entry);
            idsByScene.computeIfAbsent(scene, ignored -> new LinkedHashSet<>()).add(entry.getString("targetId"));
        }
        final Map<Scene, Map<String, JSONObject>> contentByScene = new EnumMap<>(Scene.class);
        for (final var group : idsByScene.entrySet()) {
            final Scene scene = group.getKey();
            final AbstractRepository repository = switch (scene) {
                case ARTICLE -> articles;
                case COMMENT, PARAGRAPH -> comments;
                case BREEZEMOON -> breezemoons;
            };
            final var ids = group.getValue();
            final String columns = String.join(",", scene.fields());
            final String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
            final Map<String, JSONObject> content = new HashMap<>();
            for (final var row : repository.select("SELECT oId," + columns + " FROM " + repository.getName()
                    + " WHERE oId IN (" + placeholders + ")", ids.toArray())) {
                content.put(row.getString("oId"), row);
            }
            contentByScene.put(scene, content);
        }
        return entries.stream().map(entry -> {
            final Scene scene = Scene.valueOf(entry.getString("scene"));
            final var row = contentByScene.getOrDefault(contentScene(entry), Map.of()).get(entry.getString("targetId"));
            final boolean current = !"stale".equals(entry.getString("status")) && matches(scene, entry, row);
            return new Detail(entry, current ? row : null);
        }).toList();
    }

    private static Scene contentScene(final JSONObject entry) {
        final Scene scene = Scene.valueOf(entry.getString("scene"));
        return scene == Scene.PARAGRAPH ? Scene.COMMENT : scene;
    }

    public Detail detail(final String id) throws RepositoryException {
        final var entry = queue.find(id, false);
        if (entry == null) throw ApiV3Requests.notFound();
        final var scene = Scene.valueOf(entry.getString("scene"));
        final var content = load(scene, entry.getString("targetId"), false);
        return new Detail(entry, matches(scene, entry, content) ? content : null);
    }

    public String review(final String actor, final String id, final boolean takeDown) throws RepositoryException {
        final var before = queue.find(id, false);
        if (before == null) throw ApiV3Requests.notFound();
        final var scene = Scene.valueOf(before.getString("scene"));
        final var target = before.getString("targetId");
        String result;
        JSONObject removed = null;
        try (final var scope = ArticlePublicationCaches.open(queue::hasTransactionBegun)) {
            final var tx = ApiV3Transactions.strict(queue.beginTransaction());
            try {
                if (scene != Scene.BREEZEMOON && options.getForUpdate(Option.ID_C_STATISTIC_ARTICLE_COUNT) == null)
                    throw new IllegalStateException("缺少文章统计配置项");
                requireAdmin(actor, true);
                final var content = load(scene, target, true);
                final var entry = queue.find(id, true);
                if (entry == null || !"pending".equals(entry.optString("status")))
                    throw new ApiV3Exception(409, "review_changed", "待办状态已变更，请刷新");
                if (!matches(scene, entry, content)) {
                    result = "stale";
                } else if (takeDown) {
                    takeDown(scene, target, content);
                    removed = content;
                    result = "removed";
                } else {
                    result = "approved";
                }
                queue.update(id, new JSONObject().put("status", result).put("reviewerId", actor)
                        .put("reviewedAt", System.currentTimeMillis()), "status", "reviewerId", "reviewedAt");
                tx.commit();
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        }
        if (removed != null && scene == Scene.ARTICLE) {
            final var document = new JSONObject().put("oId", target);
            if (Symphonys.ALGOLIA_ENABLED) search.removeAlgoliaDocument(document);
            if (Symphonys.ES_ENABLED) search.removeESDocument(document, Article.ARTICLE);
        }
        if (removed != null && scene == Scene.BREEZEMOON) realtime.markBreezemoonsChanged();
        return result;
    }

    private JSONObject load(final Scene scene, final String id, final boolean lock) throws RepositoryException {
        return switch (scene) {
            case ARTICLE -> lock ? articles.getForUpdate(id) : articles.get(id);
            case COMMENT, PARAGRAPH -> lock ? comments.getForUpdate(id) : comments.get(id);
            case BREEZEMOON -> lock ? breezemoons.getForUpdate(id) : breezemoons.get(id);
        };
    }

    static boolean matches(final Scene scene, final JSONObject entry, final JSONObject row) {
        return row != null && entry.getString("fingerprint").equals(ContentModerationQueue.fingerprint(scene, row));
    }

    private void takeDown(final Scene scene, final String id, final JSONObject row) throws RepositoryException {
        switch (scene) {
            case ARTICLE -> articles.update(id, row.put(Article.ARTICLE_STATUS, Article.ARTICLE_STATUS_C_INVALID), Article.ARTICLE_STATUS);
            case COMMENT, PARAGRAPH -> comments.update(id, row.put(Comment.COMMENT_STATUS, Comment.COMMENT_STATUS_C_INVALID), Comment.COMMENT_STATUS);
            case BREEZEMOON -> breezemoons.update(id, row.put(Breezemoon.BREEZEMOON_STATUS, Breezemoon.BREEZEMOON_STATUS_C_INVALID), Breezemoon.BREEZEMOON_STATUS);
        }
    }
}
