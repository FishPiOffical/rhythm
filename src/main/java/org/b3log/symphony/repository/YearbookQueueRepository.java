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
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

/** 年报只存本人快照和排队信息。调度行由迁移脚本建立，所有节点共用同一把短锁。 */
@Repository
public class YearbookQueueRepository extends AbstractRepository {
    @Inject private UserRepository users;

    public YearbookQueueRepository() {
        super("yearbook_queue");
    }

    private String table() {
        return "`" + getName() + "`";
    }

    public long dispatcher(final boolean lock) throws RepositoryException {
        final var rows = select("SELECT leaseUntil FROM " + table()
                + " WHERE oId='dispatcher' AND stage=-1" + (lock ? " FOR UPDATE" : ""));
        if (rows.isEmpty()) throw new RepositoryException("请先完成年报队列迁移");
        return rows.getFirst().getLong("leaseUntil");
    }

    public void reserve(final int year, final String actor, final long now, final long dueAt) throws RepositoryException {
        // 不同幂等键也只入队一次，原预约顺序、失败退避和已经生成的年报都不变。
        ApiV3TransactionStatements.execute("INSERT INTO " + table()
                        + " (oId,reportYear,userId,requestedAt,stage,dueAt,attempts,leaseUntil,asOf,reportJson)"
                        + " VALUES (?,?,?,?,0,?,0,0,0,'') ON DUPLICATE KEY UPDATE oId=oId",
                year + ":" + actor, year, actor, now, dueAt);
    }

    public JSONObject snapshot(final int year, final String actor, final boolean opened, final boolean lock)
            throws RepositoryException {
        // 并发预约的后到者在写事务内读取已锁定的最新版本，避免读到事务开始时的旧快照。
        final var rows = select("SELECT asOf" + (opened ? ",reportJson" : "") + " FROM " + table()
                + " WHERE reportYear=? AND userId=?" + (lock ? " FOR UPDATE" : ""), year, actor);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public JSONObject nextDue(final int year, final int stage, final long now) throws RepositoryException {
        final var rows = select("SELECT /*+ MAX_EXECUTION_TIME(400) */ q.oId,q.userId,q.attempts FROM " + table()
                + " q STRAIGHT_JOIN `" + users.getName() + "` u ON u.oId=q.userId"
                + " WHERE q.reportYear=? AND q.stage=? AND q.dueAt<=? AND u.userStatus=?"
                + " ORDER BY q.dueAt,q.requestedAt,q.oId LIMIT 1", year, stage, now, UserExt.USER_STATUS_C_VALID);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public void acquire(final String id, final String leaseId, final long leaseUntil, final long retryAt) throws RepositoryException {
        ApiV3TransactionStatements.execute("UPDATE " + table() + " SET leaseUntil=?,leaseId=? WHERE oId='dispatcher'", leaseUntil, leaseId);
        // 领取时先安排重试。中途重启也能在租约到期后自动恢复，不需要重置任务。
        if (ApiV3TransactionStatements.execute("UPDATE " + table() +
                " SET attempts=attempts+1,dueAt=? WHERE oId=?", retryAt, id) != 1) {
            throw new RepositoryException("年报任务不存在");
        }
    }

    public boolean release(final String leaseId) throws RepositoryException {
        return ApiV3TransactionStatements.execute("UPDATE " + table()
                + " SET leaseUntil=0,leaseId='' WHERE oId='dispatcher' AND leaseId=?", leaseId) == 1;
    }

    public void save(final String id, final long asOf, final long endAt, final String report) throws RepositoryException {
        if (ApiV3TransactionStatements.execute("UPDATE " + table()
                        + " SET stage=?,dueAt=?,attempts=0,asOf=?,reportJson=? WHERE oId=? AND asOf<?",
                asOf == endAt ? 2 : 1, endAt, asOf, report, id, asOf) != 1) {
            throw new RepositoryException("年报快照未更新");
        }
    }
}
