package org.b3log.symphony.repository;

import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

@Repository
public class ModerationPresetSettingsRepository extends AbstractRepository {
    public ModerationPresetSettingsRepository() { super("moderation_preset_settings"); }

    public JSONObject bindings(final long revision) throws RepositoryException {
        final var rows = select("SELECT bindings FROM " + getName() + " WHERE oId=?", Long.toString(revision));
        if (rows.isEmpty()) throw new IllegalStateException("缺少审核预设绑定，请执行迁移");
        return new JSONObject(rows.getFirst().getString("bindings"));
    }

    public void append(final long revision, final JSONObject bindings) throws RepositoryException {
        ApiV3TransactionStatements.execute("INSERT INTO " + getName() + " (oId,bindings) VALUES (?,?)",
                Long.toString(revision), bindings.toString());
    }
}
