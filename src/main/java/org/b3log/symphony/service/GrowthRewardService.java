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
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.GrowthReward;
import org.b3log.symphony.model.GrowthReward.Step;
import org.b3log.symphony.model.Liveness;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.GrowthRewardRepository;
import org.b3log.symphony.repository.LivenessRepository;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/** 只读进度与后台结算共用达标口径。进度 GET 不领取、不触发结算。 */
@Service
public class GrowthRewardService {
    private static final Logger LOGGER = LogManager.getLogger(GrowthRewardService.class);
    private static final long RETRY = TimeUnit.MINUTES.toMillis(5);
    @Inject private GrowthRewardRepository rewards;
    @Inject private LivenessRepository liveness;
    @Inject private UserRepository users;
    @Inject private PointtransferMgmtService points;
    @Inject private PointtransferRedcRepository indexes;
    @Inject private NotificationMgmtService notifications;

    public JSONObject progress(final String actor) throws RepositoryException {
        final long now = System.currentTimeMillis();
        final LocalDate monday = GrowthReward.monday(GrowthReward.date(now));
        final JSONObject newcomer = rewards.read(GrowthReward.newcomerKey(actor), false);
        final JSONObject weekly = rewards.read(GrowthReward.weekKey(actor, monday), false);
        return GrowthReward.progress(newcomer, newcomer == null ? 0 : activeDays(newcomer, now), monday, weekly);
    }

    /** 日表可能不保存总分。按真实计分逐日去重，达到最后一档后不再扫描。 */
    int activeDays(final JSONObject task, final long now) throws RepositoryException {
        if (Step.ACTIVE_7.has(task.getInt("readyMask"))) return 7;
        final String today = GrowthReward.date(now).format(DateTimeFormatter.BASIC_ISO_DATE);
        String after = GrowthReward.date(task.getLong("startedAt")).minusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE);
        int days = 0;
        while (after.compareTo(today) < 0) {
            final var rows = liveness.select("SELECT * FROM `" + liveness.getName()
                    + "` WHERE livenessUserId=? AND livenessDate>? AND livenessDate<=? ORDER BY livenessDate,oId LIMIT 64",
                    task.getString("userId"), after, today);
            // 与领取接口一致，历史重复的日期只认主键最小的记录。
            for (final var day : rows) {
                final String date = day.getString("livenessDate");
                if (date.equals(after)) continue;
                after = date;
                if (Liveness.calcPoint(day) > 0 && ++days == 7) return days;
            }
            if (rows.size() < 64) break;
        }
        return Math.max(days, Step.ACTIVE_3.has(task.getInt("readyMask")) ? 3 : 0);
    }

    /** 每条任务独立提交，持久化下次检查时间，单条故障不能阻塞整批。 */
    public void tick() throws RepositoryException {
        for (final JSONObject candidate : rewards.due(System.currentTimeMillis())) {
            try {
                settle(candidate);
            } catch (final Exception failure) {
                LOGGER.warn("成长任务结算失败，将重试 [{}]", failure.getClass().getSimpleName());
                final Transaction tx = ApiV3Transactions.strict(rewards.beginTransaction());
                try {
                    rewards.retry(candidate.getString("oId"), candidate.getLong("nextCheckAt"),
                            System.currentTimeMillis() + RETRY);
                    tx.commit();
                } finally {
                    if (tx.isActive()) tx.rollback();
                }
            }
        }
    }

    private static List<String> recipients(final JSONObject task) {
        final var destinations = new TreeSet<String>();
        destinations.add(task.getString("userId"));
        for (final String field : List.of("referralId", "generatorId")) {
            final String other = task.getString(field);
            if (!other.isBlank()) destinations.add(other);
        }
        return List.copyOf(destinations);
    }

    void settle(final JSONObject candidate) throws Exception {
        final List<String> destinations = recipients(candidate);
        final Set<String> refresh = new HashSet<>();
        points.executeWithTransferLocks(Pointtransfer.ID_C_SYS, destinations, () -> {
            try (var caches = ArticlePublicationCaches.open(rewards::hasTransactionBegun)) {
                final Transaction tx = ApiV3Transactions.strict(rewards.beginTransaction());
                try {
                    final Set<String> valid = new HashSet<>();
                    for (final String recipient : destinations) {
                        final var user = users.getForUpdate(recipient);
                        if (user != null && user.optInt(UserExt.USER_STATUS, -1) == UserExt.USER_STATUS_C_VALID) {
                            valid.add(recipient);
                        }
                    }
                    final JSONObject task = rewards.read(candidate.getString("oId"), true);
                    final long now = System.currentTimeMillis();
                    if (task != null && task.getLong("nextCheckAt") > 0 && task.getLong("nextCheckAt") <= now) {
                        if (!destinations.equals(recipients(task))) throw new IllegalStateException("任务受益人已变化");
                        if (!valid.contains(task.getString("userId"))) {
                            rewards.retry(task.getString("oId"), task.getLong("nextCheckAt"), now + TimeUnit.DAYS.toMillis(1));
                        } else if (task.getString("weekStart").isEmpty()) {
                            newcomer(task, valid, refresh, now);
                        } else {
                            weekly(task, refresh, now);
                        }
                    }
                    tx.commit();
                } finally {
                    if (tx.isActive()) tx.rollback();
                }
            }
            return null;
        });
        for (final String recipient : refresh) {
            try {
                notifications.publishRefreshNotification(recipient);
            } catch (final RuntimeException ex) {
                LOGGER.warn("成长奖励已入账，通知刷新暂不可用");
            }
        }
    }

    private void newcomer(final JSONObject task, final Set<String> valid, final Set<String> refresh, final long now)
            throws RepositoryException {
        final String actor = task.getString("userId");
        final int ready = GrowthReward.ready(task.getInt("readyMask"), activeDays(task, now));
        int granted = task.getInt("grantedMask");
        for (final Step step : Step.values()) {
            if (!step.has(ready) || step.has(granted)) continue;
            pay(actor, Pointtransfer.TRANSFER_TYPE_C_NEWCOMER_REWARD, step.amount, step.code,
                    step.label, "growth." + step.code, now, refresh);
            granted |= step.bit;
        }
        final String referral = task.getString("referralId");
        final String generator = task.getString("generatorId");
        // 旧邀请榜与个人统计分别读取类型 6 和 25，每种资格只产生一条原类型流水。
        if (Step.ACTIVE_3.has(ready)) {
            if (valid.contains(referral) && (granted & GrowthReward.REFERRAL_PAID) == 0) {
                pay(referral, Pointtransfer.TRANSFER_TYPE_C_INVITE_REGISTER, Pointtransfer.TRANSFER_SUM_C_INVITE_REGISTER,
                        actor, "邀请链接活跃奖励", "growth.referral", now, refresh);
                granted |= GrowthReward.REFERRAL_PAID;
            }
            if (valid.contains(generator) && (granted & GrowthReward.CODE_PAID) == 0) {
                pay(generator, Pointtransfer.TRANSFER_TYPE_C_INVITECODE_USED, Pointtransfer.TRANSFER_SUM_C_INVITECODE_USED,
                        actor, "邀请码活跃奖励", "growth.invitecode", now, refresh);
                granted |= GrowthReward.CODE_PAID;
            }
        }
        final boolean invitationPending = (!referral.isEmpty() && (granted & GrowthReward.REFERRAL_PAID) == 0)
                || (!generator.isEmpty() && (granted & GrowthReward.CODE_PAID) == 0);
        // 满七天后不轮询资料和内容，后续首次达标会在业务事务内重新唤醒。
        final long next = Step.ACTIVE_7.has(granted)
                ? (invitationPending ? now + TimeUnit.DAYS.toMillis(1) : 0)
                : now + (now - task.getLong("startedAt") < TimeUnit.DAYS.toMillis(14)
                        ? TimeUnit.MINUTES.toMillis(15) : TimeUnit.HOURS.toMillis(3));
        rewards.save(task.getString("oId"), ready, granted, next);
    }

    private void weekly(final JSONObject task, final Set<String> refresh, final long now) throws RepositoryException {
        final int days = task.getInt("readyMask");
        if (Integer.bitCount(days) < GrowthReward.WEEKLY_TARGET) throw new IllegalStateException("贡献天数不足");
        if (task.getInt("grantedMask") == 0) {
            pay(task.getString("userId"), Pointtransfer.TRANSFER_TYPE_C_PROFESSION_WEEKLY, GrowthReward.WEEKLY_AMOUNT,
                    task.getString("weekStart"), "职业每周贡献奖励", "growth.profession.week", now, refresh);
        }
        rewards.save(task.getString("oId"), days, GrowthReward.WEEKLY_PAID, 0);
    }

    private void pay(final String recipient, final int type, final int amount, final String data,
                     final String memo, final String scene, final long now, final Set<String> refresh)
            throws RepositoryException {
        final String id = points.transferInCurrentTransaction(Pointtransfer.ID_C_SYS, recipient, type, amount,
                data, now, memo, PointtransferSource.internal(scene), false);
        if (id == null || id.isBlank()) throw new IllegalStateException("成长奖励转账失败");
        // 索引随流水一同提交，任务出队后无需另行修复异步索引。
        for (final String account : List.of(Pointtransfer.ID_C_SYS, recipient)) {
            indexes.add(new JSONObject().put("userId", account).put("rawId", id));
        }
        notifications.addPointTransferNotificationInCurrentTransaction(recipient, id);
        refresh.add(recipient);
    }
}
