package org.b3log.symphony.repository;

import java.util.List;
import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

@Repository
public class ModerationPresetRepository extends AbstractRepository {
    public ModerationPresetRepository() { super("moderation_preset"); }

    public List<JSONObject> allLatest() throws RepositoryException {
        final String table = getName();
        return select("SELECT p.presetKey,p.revision,p.presetName,p.rules FROM " + table + " p JOIN "
                + "(SELECT presetKey,MAX(revision) revision FROM " + table + " GROUP BY presetKey) latest"
                + " ON latest.presetKey=p.presetKey AND latest.revision=p.revision ORDER BY p.presetKey");
    }

    public JSONObject latest(final String key) throws RepositoryException {
        final var rows = select("SELECT presetKey,revision,presetName,rules FROM " + getName()
                + " WHERE presetKey=? ORDER BY revision DESC LIMIT 1", key);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public JSONObject find(final String key, final long revision) throws RepositoryException {
        final var rows = select("SELECT presetKey,revision,presetName,rules FROM " + getName() + " WHERE presetKey=? AND revision=?", key, revision);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public void append(final String id, final String key, final long revision, final String name, final String rules, final String actor)
            throws RepositoryException {
        ApiV3TransactionStatements.execute("INSERT INTO " + getName() + " (oId,presetKey,revision,presetName,rules,actorId,createdAt) VALUES (?,?,?,?,?,?,?)",
                id, key, revision, name, rules, actor, System.currentTimeMillis());
    }
}
