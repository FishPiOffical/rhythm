package org.b3log.symphony.repository;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.latke.Latkes;
import org.b3log.latke.repository.jdbc.JdbcRepository;
import org.b3log.latke.repository.jdbc.util.Connections;
import org.b3log.symphony.censor.ModerationPolicy.Action;
import org.b3log.symphony.censor.ModerationPolicy.Scene;
import org.b3log.symphony.censor.TextModerationSignal;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

@Repository
public class ModerationAuditRepository extends AbstractRepository {
    private static final String LIST_FIELDS = "oId,scene,suggestion,category,failure,decision,createdAt,summary,submitterId";
    private static final String DETAILS = LIST_FIELDS + ",policyRevision,targetId,articleId,paragraphId,reviewId,summaryFields";

    public ModerationAuditRepository() { super("moderation_audit"); }

    protected Connection auditConnection() throws SQLException {
        final var transaction = JdbcRepository.TX.get();
        if (transaction == null || !transaction.isActive()) return Connections.getConnection();
        final var connection = DriverManager.getConnection(Latkes.getLocalProperty("jdbc.URL"),
                Latkes.getLocalProperty("jdbc.username"), Latkes.getLocalProperty("jdbc.password"));
        try {
            connection.setAutoCommit(false);
            return connection;
        } catch (final SQLException failure) {
            try { connection.close(); } catch (final SQLException close) { failure.addSuppressed(close); }
            throw failure;
        }
    }

    public void record(final String id, final Scene scene, final TextModerationSignal signal, final Action decision,
                       final long policyRevision, final long now, final String submitterId, final String summary,
                       final String summaryFields) throws RepositoryException {
        try (final var connection = auditConnection()) {
            try (final var statement = connection.prepareStatement("INSERT INTO " + getName()
                    + " (oId,scene,suggestion,category,failure,decision,policyRevision,createdAt,summary,submitterId,summaryFields)"
                    + " VALUES (?,?,?,?,?,?,?,?,?,?,?)")) {
                statement.setString(1, id);
                statement.setString(2, scene.name());
                statement.setString(3, signal.suggestion().name());
                statement.setString(4, signal.category().name());
                statement.setString(5, signal.failure().name());
                statement.setString(6, decision.name());
                statement.setLong(7, policyRevision);
                statement.setLong(8, now);
                statement.setString(9, summary);
                statement.setString(10, submitterId);
                statement.setString(11, summaryFields.isEmpty() ? null : summaryFields);
                if (statement.executeUpdate() != 1) throw new SQLException("审核日志未写入");
                connection.commit();
            } catch (final SQLException | RuntimeException failure) {
                try { connection.rollback(); } catch (final SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        } catch (final SQLException failure) {
            throw new RepositoryException(failure);
        }
    }

    public void link(final String auditId, final String targetId, final String articleId, final String paragraphId,
                     final String reviewId) throws RepositoryException {
        final int updated = ApiV3TransactionStatements.execute("UPDATE " + getName()
                + " SET targetId=?,articleId=?,paragraphId=?,reviewId=? WHERE oId=?", targetId, articleId, paragraphId, reviewId, auditId);
        if (updated != 1) throw new RepositoryException("审核日志关联未写入");
    }

    public List<JSONObject> list(final String scene, final String suggestion, final boolean failed, final String decision,
                                 final long from, final long until, final long beforeTime, final String beforeId,
                                 final int limit) throws RepositoryException {
        final var query = new StringBuilder("SELECT " + LIST_FIELDS + " FROM " + getName() + " WHERE 1=1");
        final List<Object> arguments = new ArrayList<>();
        if (!scene.isEmpty()) { query.append(" AND scene=?"); arguments.add(scene); }
        if (failed) query.append(" AND failure NOT IN ('NONE','EMPTY_INPUT')");
        else if ("SKIPPED".equals(suggestion)) query.append(" AND failure='EMPTY_INPUT'");
        else if (!suggestion.isEmpty()) { query.append(" AND failure='NONE' AND suggestion=?"); arguments.add(suggestion); }
        if (!decision.isEmpty()) { query.append(" AND decision=?"); arguments.add(decision); }
        if (from >= 0) { query.append(" AND createdAt>=?"); arguments.add(from); }
        if (until >= 0) { query.append(" AND createdAt<?"); arguments.add(until); }
        if (!beforeId.isEmpty()) {
            query.append(" AND (createdAt<? OR (createdAt=? AND oId<?))");
            arguments.add(beforeTime);
            arguments.add(beforeTime);
            arguments.add(beforeId);
        }
        arguments.add(limit);
        return select(query.append(" ORDER BY createdAt DESC,oId DESC LIMIT ?").toString(), arguments.toArray());
    }

    public JSONObject find(final String id) throws RepositoryException {
        final var rows = select("SELECT " + DETAILS + " FROM " + getName() + " WHERE oId=?", id);
        return rows.isEmpty() ? null : rows.getFirst();
    }
}
