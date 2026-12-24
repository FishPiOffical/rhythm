package org.b3log.symphony.service;

import org.apache.commons.codec.digest.DigestUtils;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.censor.PublicationModeration;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.Breezemoon;
import org.b3log.symphony.model.Comment;
import org.b3log.symphony.repository.ContentModerationRepository;
import org.b3log.symphony.repository.ModerationAuditRepository;
import org.json.JSONArray;
import org.json.JSONObject;

@Service
public class ContentModerationQueue {
    public enum Scene {
        ARTICLE, COMMENT, PARAGRAPH, BREEZEMOON;

        public static Scene comment(final JSONObject row) {
            return row.optInt(Comment.COMMENT_TYPE) == Comment.COMMENT_TYPE_C_PARAGRAPH ? PARAGRAPH : COMMENT;
        }

        public String[] fields() {
            return switch (this) {
                case ARTICLE -> new String[] {Article.ARTICLE_AUTHOR_ID, Article.ARTICLE_TYPE, Article.ARTICLE_TITLE,
                        Article.ARTICLE_TAGS, Article.ARTICLE_CONTENT, Article.ARTICLE_REWARD_CONTENT, Article.ARTICLE_STATUS};
                case COMMENT, PARAGRAPH -> new String[] {Comment.COMMENT_AUTHOR_ID, Comment.COMMENT_ON_ARTICLE_ID,
                        Comment.COMMENT_CONTENT, Comment.COMMENT_TYPE, Comment.COMMENT_STATUS, Comment.COMMENT_VISIBLE};
                case BREEZEMOON -> new String[] {Breezemoon.BREEZEMOON_AUTHOR_ID, Breezemoon.BREEZEMOON_CONTENT,
                        Breezemoon.BREEZEMOON_STATUS};
            };
        }
    }

    @Inject private ContentModerationRepository repository;
    @Inject private ModerationAuditRepository audit;

    public static String fingerprint(final Scene scene, final JSONObject row) {
        final var fields = new JSONArray();
        for (final String field : scene.fields()) fields.put(row.optString(field));
        return DigestUtils.sha256Hex(fields.toString());
    }

    public void invalidateChanged(final Scene scene, final String id, final JSONObject previous, final JSONObject current)
            throws RepositoryException {
        if (!fingerprint(scene, previous).equals(fingerprint(scene, current))) repository.supersede(scene.name(), id);
    }

    public void capture(final Scene scene, final String id, final JSONObject row, final JSONObject request,
                        final boolean editing) throws RepositoryException {
        final var moderation = PublicationModeration.from(request);
        if (moderation == null) return;
        if (!repository.hasTransactionBegun()) throw new IllegalStateException("moderation transaction required");
        if (editing) repository.supersede(scene.name(), id);
        final var data = new JSONArray();
        boolean uncertain = false;
        boolean unavailable = false;
        for (final var item : moderation.evidence()) {
            switch (item.decision()) {
                case REJECT -> throw new IllegalStateException("rejected moderation cannot be published");
                case REVIEW -> uncertain = true;
                case UNAVAILABLE -> unavailable = true;
                case PASS -> { }
            }
            data.put(new JSONObject().put("part", item.part().name()).put("suggestion", item.suggestion().name())
                    .put("category", item.category().name()).put("decision", item.decision().name()));
        }
        final String reviewId = uncertain || unavailable ? Ids.genTimeMillisId() : "";
        if (!reviewId.isEmpty()) {
            repository.add(new JSONObject().put("oId", reviewId).put("scene", scene.name()).put("targetId", id)
                    .put("fingerprint", fingerprint(scene, row)).put("reason", unavailable ? "UNAVAILABLE" : "REVIEW")
                    .put("evidence", data.toString()).put("status", "pending").put("createdAt", System.currentTimeMillis())
                    .put("reviewerId", "").put("reviewedAt", 0L));
        }
        final String articleId = scene == Scene.ARTICLE ? id : row.optString(Comment.COMMENT_ON_ARTICLE_ID);
        final String paragraphId = scene == Scene.PARAGRAPH ? row.optString(Comment.COMMENT_PARAGRAPH_ID) : "";
        for (final var item : moderation.evidence()) {
            if (!item.auditId().isEmpty()) audit.link(item.auditId(), id, articleId, paragraphId, reviewId);
        }
    }
}
