package org.b3log.symphony.repository;

import java.util.ArrayList;
import java.util.List;
import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

@Repository
public class ContentModerationRepository extends AbstractRepository {
    public ContentModerationRepository() { super("content_moderation"); }

    public void supersede(final String scene, final String targetId) throws RepositoryException {
        ApiV3TransactionStatements.execute("UPDATE " + getName()
                + " SET status='stale' WHERE scene=? AND targetId=? AND status='pending'", scene, targetId);
    }

    public JSONObject find(final String id, final boolean lock) throws RepositoryException {
        final var rows = select("SELECT * FROM " + getName() + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""), id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public List<JSONObject> list(final String status, final String scene, final String reason, final long offset, final int size)
            throws RepositoryException {
        final var filters = new StringBuilder(" WHERE status=?");
        final List<Object> args = new ArrayList<>();
        args.add(status);
        if (!scene.isEmpty()) {
            filters.append(" AND scene=?");
            args.add(scene);
        }
        if (!reason.isEmpty()) {
            filters.append(" AND reason=?");
            args.add(reason);
        }
        args.add(offset);
        args.add(size);
        return select("SELECT * FROM " + getName() + filters + " ORDER BY oId DESC LIMIT ?,?", args.toArray());
    }
}
