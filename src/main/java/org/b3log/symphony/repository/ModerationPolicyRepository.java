package org.b3log.symphony.repository;

import java.util.List;
import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

@Repository
public class ModerationPolicyRepository extends AbstractRepository {
    public ModerationPolicyRepository() { super("moderation_policy"); }

    public JSONObject latest(final boolean lock) throws RepositoryException {
        final var rows = select("SELECT revision,rules FROM " + getName() + " ORDER BY revision DESC LIMIT 1" + (lock ? " FOR UPDATE" : ""));
        if (rows.isEmpty()) throw new IllegalStateException("缺少审核规则初始版本，请执行迁移");
        return rows.getFirst();
    }

    public void lockBaseline() throws RepositoryException {
        if (select("SELECT revision FROM " + getName() + " WHERE revision=? FOR UPDATE", 0).isEmpty()) {
            throw new IllegalStateException("缺少审核规则初始版本，请执行迁移");
        }
    }

    public JSONObject revision(final long revision) throws RepositoryException {
        final var rows = select("SELECT revision,rules FROM " + getName() + " WHERE revision=?", revision);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public List<JSONObject> history(final int size) throws RepositoryException {
        return select("SELECT revision,actorId,createdAt,restoredFrom FROM " + getName() + " ORDER BY revision DESC LIMIT ?", size);
    }

    public void append(final long revision, final String rules, final String actor, final long restoredFrom) throws RepositoryException {
        ApiV3TransactionStatements.execute("INSERT INTO " + getName() + " (oId,revision,rules,actorId,createdAt,restoredFrom) VALUES (?,?,?,?,?,?)",
                Long.toString(revision), revision, rules, actor, System.currentTimeMillis(), restoredFrom);
    }
}
