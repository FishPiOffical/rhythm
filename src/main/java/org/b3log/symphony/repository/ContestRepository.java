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
package org.b3log.symphony.repository;

import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 四张表构成一个评选。写操作在同一事务内先锁活动，再锁其下的投稿或选票。 */
@Repository
public class ContestRepository extends AbstractRepository {
    @Inject private UserRepository users;
    @Inject private LivenessRepository liveness;

    private static final String RULES = "oId,title,description,format,groupSize,maxChoices,minReviews,"
            + "accountDays,activeDays,extensionDays,extended,award,winners,createdAt,submitUntil,voteFrom,voteUntil,publishedAt";
    private static final String ENTRY = "oId,authorId,title,content,imageUrl,status,reason,version";
    private static final String BALLOT = "oId,voterId,status,version,entryIds,choices,drawnAt,votedAt,"
            + "reason,appeal,appealResolved,voidedAt,flags";

    public ContestRepository() {
        super("contest");
    }

    private String campaign() { return "`" + getName() + "`"; }
    private String entries() { return "`" + getName() + "_entry`"; }
    private String ballots() { return "`" + getName() + "_ballot`"; }
    private String audit() { return "`" + getName() + "_audit`"; }

    private JSONObject one(final String sql, final Object... args) throws RepositoryException {
        final var rows = select(sql, args);
        if (rows.size() > 1) throw new IllegalStateException("评选数据重复");
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private void change(final String sql, final Object... args) throws RepositoryException {
        if (ApiV3TransactionStatements.execute(sql, args) != 1) throw new IllegalStateException("评选记录写入失败");
    }

    public JSONObject actor(final String id) throws RepositoryException {
        return one("SELECT userRole,userStatus FROM `" + users.getName() + "` WHERE oId=? FOR UPDATE", id);
    }

    public JSONObject contest(final String id, final boolean lock) throws RepositoryException {
        return one("SELECT " + RULES + ",eligibleCount,resultJson FROM " + campaign()
                + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""), id);
    }

    public List<JSONObject> list(final String phase, final long now, final int offset, final int size)
            throws RepositoryException {
        // 取一页和总数使用同一时间点，避免翻页时刚好跨过投票开始或截止时间。
        final String sql = "SELECT " + RULES + " FROM " + campaign() + filter()
                + " ORDER BY createdAt DESC,oId DESC LIMIT ?,?";
        return select(sql, now, now, now, phase, phase, offset, size);
    }

    public long count(final String phase, final long now) throws RepositoryException {
        return one("SELECT COUNT(*) AS n FROM " + campaign() + filter(),
                now, now, now, phase, phase).getLong("n");
    }

    private String filter() {
        return " WHERE (CASE WHEN publishedAt>0 THEN 'PUBLISHED' WHEN submitUntil>? THEN 'SUBMIT'"
                + " WHEN voteFrom>? THEN 'REVIEW' WHEN voteUntil>? THEN 'VOTING' ELSE 'VERIFY' END=? OR ?='ALL')";
    }

    public void create(final String id, final String actor, final JSONObject config, final long now)
            throws RepositoryException {
        change("INSERT INTO " + campaign() + " (" + RULES + ",creatorId,resultJson,eligibleCount)"
                        + " VALUES (?,?,?,?,?,?,?,?,?, ?,0,?,?, ?,?,?,?,0,?,'{}',0)",
                id, config.getString("title"), config.getString("description"), config.getString("format"),
                config.getInt("groupSize"), config.getInt("maxChoices"), config.getInt("minReviews"),
                config.getInt("accountDays"), config.getInt("activeDays"), config.getInt("extensionDays"),
                config.getString("award"), config.getInt("winners"), now, config.getLong("submitUntil"),
                config.getLong("voteFrom"), config.getLong("voteUntil"), actor);
        final int eligible = freeze(id, config, now);
        if (eligible > 0) change("UPDATE " + campaign() + " SET eligibleCount=? WHERE oId=?", eligible, id);
    }

    /** 活跃度按日表的实际活动项统计。历史分数字段可能为零，公告当天不参与统计。 */
    private int freeze(final String id, final JSONObject config, final long now) throws RepositoryException {
        final var today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate();
        final long cutoff = now - config.getInt("accountDays") * 86_400_000L;
        final int days = config.getInt("activeDays");
        final String sql = "INSERT INTO " + ballots() + " (oId,contestId,voterId,status,version,entryIds,choices,"
                + "drawnAt,votedAt,reason,appeal,appealResolved,voidedAt,flags)"
                + " SELECT CONCAT(?,':',u.oId),?,u.oId,'READY',0,'[]','[]',0,0,'','',0,0,'[]'"
                + " FROM `" + users.getName() + "` u"
                + (days == 0 ? "" : " JOIN (SELECT livenessUserId FROM `" + liveness.getName() + "`"
                + " WHERE livenessDate>=? AND livenessDate<? AND (livenessActivity>0 OR livenessArticle>0"
                + " OR livenessComment>0 OR livenessPV>0 OR livenessReward>0 OR livenessThank>0"
                + " OR livenessVote>0 OR livenessAcceptAnswer>0) GROUP BY livenessUserId"
                + " HAVING COUNT(DISTINCT livenessDate)>=?) a ON a.livenessUserId=u.oId")
                + " WHERE u.userStatus=0 AND u.oId REGEXP '^[0-9]{13}$' AND u.oId<=?";
        if (days == 0) return ApiV3TransactionStatements.execute(sql, id, id, String.valueOf(cutoff));
        return ApiV3TransactionStatements.execute(sql, id, id, today.minusDays(30).format(DateTimeFormatter.BASIC_ISO_DATE),
                today.format(DateTimeFormatter.BASIC_ISO_DATE), days, String.valueOf(cutoff));
    }

    public JSONObject myEntry(final String id, final String user, final boolean lock) throws RepositoryException {
        return one("SELECT " + ENTRY + " FROM " + entries() + " WHERE contestId=? AND authorId=?"
                + (lock ? " FOR UPDATE" : ""), id, user);
    }

    public JSONObject entry(final String id, final String entryId) throws RepositoryException {
        return one("SELECT " + ENTRY + " FROM " + entries() + " WHERE contestId=? AND oId=? FOR UPDATE", id, entryId);
    }

    public List<JSONObject> candidates(final String id) throws RepositoryException {
        return select("SELECT oId,authorId FROM " + entries()
                + " WHERE contestId=? AND status='APPROVED' ORDER BY oId FOR UPDATE", id);
    }

    /** 开票前的匿名展览只读当前过审稿件。改稿会恢复待审，不读取作者或评审记录。 */
    public List<JSONObject> showcase(final String id) throws RepositoryException {
        return select("SELECT title,content,imageUrl FROM " + entries()
                + " WHERE contestId=? AND status='APPROVED' ORDER BY oId", id);
    }

    public List<JSONObject> works(final String id, final List<String> group, final boolean published)
            throws RepositoryException {
        if (group.isEmpty()) return List.of();
        final String slots = String.join(",", java.util.Collections.nCopies(group.size(), "?"));
        final var args = new java.util.ArrayList<String>();
        args.add(id);
        args.addAll(group);
        // 盲选不联查作者，只有读取已揭榜的汇总时才取公开署名。
        return select("SELECT e.oId,e.title,e.content,e.imageUrl"
                + (published ? ",COALESCE(u.userName,'') AS authorName" : "")
                + " FROM " + entries() + " e"
                + (published ? " LEFT JOIN `" + users.getName() + "` u ON u.oId=e.authorId" : "")
                + " WHERE e.contestId=? AND e.status='APPROVED' AND e.oId IN (" + slots + ")", args.toArray());
    }

    public void addEntry(final String id, final String author, final JSONObject work, final long now)
            throws RepositoryException {
        change("INSERT INTO " + entries() + " (oId,contestId,authorId,title,content,imageUrl,status,reason,version,updatedAt)"
                        + " VALUES (?,?,?,?,?,?,?,'',1,?)",
                Ids.genTimeMillisId(), id, author, work.getString("title"), work.optString("content"),
                work.optString("imageUrl"), author.isEmpty() ? "APPROVED" : "PENDING", now);
    }

    public void editEntry(final String id, final String entryId, final JSONObject work, final long now)
            throws RepositoryException {
        change("UPDATE " + entries() + " SET title=?,content=?,imageUrl=?,status='PENDING',reason='',"
                        + "version=version+1,updatedAt=? WHERE contestId=? AND oId=?",
                work.getString("title"), work.getString("content"), work.getString("imageUrl"), now, id, entryId);
    }

    public void review(final String id, final String entryId, final String status, final String reason, final long now)
            throws RepositoryException {
        change("UPDATE " + entries() + " SET status=?,reason=?,version=version+1,updatedAt=? WHERE contestId=? AND oId=?",
                status, reason, now, id, entryId);
    }

    public JSONObject ballot(final String id, final String user, final boolean lock) throws RepositoryException {
        return one("SELECT " + BALLOT + " FROM " + ballots() + " WHERE contestId=? AND voterId=?"
                + (lock ? " FOR UPDATE" : ""), id, user);
    }

    public JSONObject reviewBallot(final String id, final String ballotId) throws RepositoryException {
        return one("SELECT " + BALLOT + " FROM " + ballots() + " WHERE contestId=? AND oId=? FOR UPDATE", id, ballotId);
    }

    public List<JSONObject> assignments(final String id) throws RepositoryException {
        return select("SELECT entryIds,status,drawnAt FROM " + ballots()
                + " WHERE contestId=? AND drawnAt>0 AND status IN ('VOTED','DRAWN') FOR UPDATE", id);
    }

    public List<JSONObject> settlementBallots(final String id) throws RepositoryException {
        return select("SELECT entryIds,choices,status,drawnAt,voterId,voidedAt,appeal,appealResolved FROM "
                + ballots() + " WHERE contestId=? AND drawnAt>0 FOR UPDATE", id);
    }

    public void assign(final String ballotId, final String ids, final long now) throws RepositoryException {
        change("UPDATE " + ballots() + " SET status='DRAWN',entryIds=?,drawnAt=?,version=version+1"
                + " WHERE oId=? AND status='READY'", ids, now, ballotId);
    }

    public void vote(final String ballotId, final String choices, final String status, final String flags,
                     final long now) throws RepositoryException {
        change("UPDATE " + ballots() + " SET choices=?,status=?,flags=?,votedAt=?,version=version+1 WHERE oId=?",
                choices, status, flags, now, ballotId);
    }

    public void moderate(final String ballotId, final String status, final String reason, final boolean resolved,
                         final long voidedAt) throws RepositoryException {
        change("UPDATE " + ballots() + " SET status=?,reason=?,appealResolved=?,voidedAt=?,version=version+1 WHERE oId=?",
                status, reason, resolved ? 1 : 0, voidedAt, ballotId);
    }

    public void appeal(final String ballotId, final String reason) throws RepositoryException {
        change("UPDATE " + ballots() + " SET appeal=?,version=version+1 WHERE oId=? AND appeal=''", reason, ballotId);
    }

    public void extend(final String id, final long until) throws RepositoryException {
        change("UPDATE " + campaign() + " SET voteUntil=?,extended=1 WHERE oId=? AND extended=0", until, id);
    }

    public void publish(final String id, final String results, final long now) throws RepositoryException {
        change("UPDATE " + campaign() + " SET publishedAt=?,resultJson=? WHERE oId=? AND publishedAt=0", now, results, id);
    }

    public void record(final String id, final String operator, final String action, final String target,
                       final String reason, final long now) throws RepositoryException {
        change("INSERT INTO " + audit() + " (oId,contestId,operatorId,action,targetId,reason,`at`) VALUES (?,?,?,?,?,?,?)",
                Ids.genTimeMillisId(), id, operator, action, target, reason, now);
    }

    public int approved(final String id) throws RepositoryException {
        return one("SELECT COUNT(*) AS n FROM " + entries() + " WHERE contestId=? AND status='APPROVED'", id).getInt("n");
    }

    public long sectionCount(final String id, final String section) throws RepositoryException {
        final String source = switch (section) {
            case "entries" -> entries();
            case "ballots" -> ballots();
            case "audit" -> audit();
            default -> throw new IllegalArgumentException("无效的管理分区");
        };
        return one("SELECT COUNT(*) AS n FROM " + source + " WHERE contestId=?"
                + ("ballots".equals(section) ? " AND drawnAt>0" : ""), id).getLong("n");
    }

    public List<JSONObject> section(final String id, final String section, final int offset, final int size)
            throws RepositoryException {
        final String user = "`" + users.getName() + "`";
        final String sql = switch (section) {
            case "entries" -> "SELECT e.oId,e.title,e.content,e.imageUrl,e.status,e.reason,e.version,"
                    + "COALESCE(u.userName,'') AS authorName FROM " + entries() + " e LEFT JOIN " + user
                    + " u ON u.oId=e.authorId WHERE e.contestId=? ORDER BY e.updatedAt DESC,e.oId DESC";
            case "ballots" -> "SELECT b.oId,b.status,b.flags,b.reason,b.appeal,b.appealResolved,b.version,"
                    + "COALESCE(u.userName,'') AS voterName FROM " + ballots() + " b LEFT JOIN " + user
                    + " u ON u.oId=b.voterId WHERE b.contestId=? AND b.drawnAt>0"
                    + " ORDER BY (b.appeal<>'' AND b.appealResolved=0) DESC,(b.flags<>'[]') DESC,b.votedAt DESC,b.oId";
            case "audit" -> "SELECT a.`at`,a.action,a.targetId,a.reason,COALESCE(u.userName,'') AS operatorName"
                    + " FROM " + audit() + " a LEFT JOIN " + user
                    + " u ON u.oId=a.operatorId WHERE a.contestId=? ORDER BY a.`at` DESC,a.oId DESC";
            default -> throw new IllegalArgumentException("无效的管理分区");
        };
        return select(sql + " LIMIT ?,?", id, offset, size);
    }
}
