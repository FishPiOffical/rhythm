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
package org.b3log.symphony.service;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.jdbc.util.Connections;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.YearbookQueueRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** 本人年报的预约与闲时生成。访问页面只读已有快照，预约请求只写队列。 */
@Service
public class YearbookQueueService {
    private static final Logger LOGGER = LogManager.getLogger(YearbookQueueService.class);
    public static final int YEAR = 2026;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    static final long BOOKING_AT = at(YEAR, 12, 13, 0);
    static final long BUILD_AT = at(YEAR, 12, 31, 0);
    static final long OPENS_AT = at(YEAR, 12, 31, 10);
    static final long END_AT = at(YEAR + 1, 1, 1, 0);
    private static final long LEASE_MS = 60_000;
    private static final int BATCH_SIZE = 3;
    private static final long BATCH_NANOS = TimeUnit.SECONDS.toNanos(2);

    @Inject private YearbookQueueRepository queue;
    @Inject private YearbookStatsService stats;
    private long checkAgainAt;

    private static long at(final int year, final int month, final int day, final int hour) {
        return LocalDateTime.of(year, month, day, hour, 0).atZone(ZONE).toInstant().toEpochMilli();
    }

    long now() {
        return System.currentTimeMillis();
    }

    public JSONObject status(final String userId) throws RepositoryException {
        return view(userId, false);
    }

    /** 只在第一方本人授权及幂等事务内调用，由外层同时提交预约与回执。 */
    public JSONObject request(final String userId) throws RepositoryException {
        if (!queue.hasTransactionBegun()) throw new IllegalStateException("年报预约需要外层事务");
        return view(userId, true);
    }

    private JSONObject view(final String userId, final boolean reserve) throws RepositoryException {
        if (userId == null || !userId.matches("[1-9][0-9]{0,18}")) throw new IllegalArgumentException("账号无效");
        final long time = now();
        if (time < BOOKING_AT) return state(time, null);
        queue.dispatcher(false);
        if (reserve) queue.reserve(YEAR, userId, time, Math.max(time, BUILD_AT));
        final var snapshot = queue.snapshot(YEAR, userId, time >= OPENS_AT, reserve);
        if (reserve && snapshot == null) throw new RepositoryException("未能确认年报预约");
        return state(time, snapshot);
    }

    static JSONObject state(final long time, final JSONObject snapshot) {
        final var response = new JSONObject().put("year", YEAR).put("serverTime", time)
                .put("bookingAt", BOOKING_AT).put("opensAt", OPENS_AT).put("endAt", END_AT);
        if (time < BOOKING_AT) return response.put("state", "upcoming");
        if (snapshot == null) return response.put("state", "available");
        if (time < OPENS_AT) return response.put("state", "reserved");
        final long asOf = snapshot.getLong("asOf");
        if (asOf == 0) return response.put("state", "queued");
        if (asOf < BUILD_AT || asOf > Math.min(time, END_AT)) throw new IllegalStateException("年报截止时间无效");
        return response.put("state", "ready").put("asOf", asOf)
                .put("report", new JSONObject(snapshot.getString("reportJson")));
    }

    /** 共享调度池只执行短批次，每个账号前都重新检查负载。空队列延长间隔，异常时暂停探测。 */
    public void tick() {
        if (now() < Math.max(BUILD_AT, checkAgainAt)) return;
        final long started = System.nanoTime();
        try {
            for (int count = 0; count < BATCH_SIZE && System.nanoTime() - started < BATCH_NANOS; count++) {
                final Job job = claim(started);
                if (job == null) {
                    checkAgainAt = now() + 30_000;
                    return;
                }
                if (!generate(job)) return;
            }
        } catch (final Exception e) {
            checkAgainAt = now() + 300_000;
            LOGGER.warn("年报调度暂停，请核对迁移、数据库状态和连接，异常类型 {}", e.getClass().getSimpleName());
        }
    }

    static boolean idle(final List<JSONObject> metrics) {
        if (metrics.size() != 1) return false;
        final JSONObject metric = metrics.getFirst();
        if (!"Threads_running".equalsIgnoreCase(metric.optString("Variable_name"))) return false;
        final int active = metric.optInt("Value", -1);
        return active >= 1 && active <= 4;
    }

    record Job(String id, String userId, long asOf, String leaseId, long leaseUntil) { }

    Job claim(final long started) throws RepositoryException {
        final int active = Connections.getActiveConnectionCount();
        if (active < 0 || active * 2 >= Connections.getMaxConnectionCount()) return null;
        final var tx = ApiV3Transactions.strict(queue.beginTransaction());
        try {
            // 在领取事务的连接上检查 MySQL，统计前释放。指标缺失或连接池繁忙时跳过。
            if (!idle(queue.select("SHOW GLOBAL STATUS LIKE 'Threads_running'"))) return null;
            final long lease = queue.dispatcher(true);
            final long time = now();
            if (time < BUILD_AT || lease > time || System.nanoTime() - started >= BATCH_NANOS) return null;
            // 先做从未生成过的账号，避免元旦补齐任务挤掉刚申请的用户。
            var row = queue.nextDue(YEAR, 0, time);
            if (row == null && time >= END_AT) row = queue.nextDue(YEAR, 1, time);
            if (row == null || System.nanoTime() - started >= BATCH_NANOS) return null;
            final var job = new Job(row.getString("oId"), row.getString("userId"), Math.min(time, END_AT),
                    UUID.randomUUID().toString(), time + LEASE_MS);
            queue.acquire(job.id(), job.leaseId(), job.leaseUntil(), time + retryDelay(row.getInt("attempts")));
            tx.commit();
            return job;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    static long retryDelay(final int attempts) {
        return Math.min(3_600_000, LEASE_MS << Math.min(6, attempts));
    }

    private boolean generate(final Job job) throws RepositoryException {
        // 统计过程不持锁。先保留已发布的旧快照，全年统计成功后再原子替换。
        String report;
        try {
            final var result = stats.generate(job.userId(), job.asOf(), job.leaseUntil());
            if (result == null || result.isEmpty()) throw new IllegalStateException("年报内容为空");
            report = result.toString();
        } catch (final Exception e) {
            LOGGER.warn("年报生成未完成，任务将按退避时间重试，异常类型 {}", e.getClass().getSimpleName());
            report = null;
        }
        return finish(job, report);
    }

    boolean finish(final Job job, final String report) throws RepositoryException {
        final var tx = ApiV3Transactions.strict(queue.beginTransaction());
        try {
            // 过期的工作线程不能发布结果，也不能清掉接替者的租约。发布失败时释放也一起回滚。
            if (now() >= job.leaseUntil() || !queue.release(job.leaseId())) return false;
            if (report != null) queue.save(job.id(), job.asOf(), END_AT, report);
            tx.commit();
            return report != null;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }
}
