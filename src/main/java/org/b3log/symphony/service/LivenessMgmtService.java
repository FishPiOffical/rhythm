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

import org.apache.commons.lang.time.DateFormatUtils;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Liveness;
import org.b3log.symphony.repository.LivenessRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.Symphonys;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;
import java.util.Set;

/**
 * Liveness management service.
 *
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @version 1.0.0.1, Jun 12, 2018
 * @since 1.4.0
 */
@Service
public class LivenessMgmtService {

    /**
     * Logger.
     */
    private static final Logger LOGGER = LogManager.getLogger(LivenessMgmtService.class);

    /**
     * Liveness repository.
     */
    @Inject
    private LivenessRepository livenessRepository;

    /**
     * Activity query service.
     */
    @Inject
    private ActivityQueryService activityQueryService;

    @Inject private BagMgmtService bags;

    private static final Set<String> COMMUNITY = Set.of(Liveness.LIVENESS_ACTIVITY, Liveness.LIVENESS_ARTICLE,
            Liveness.LIVENESS_COMMENT, Liveness.LIVENESS_REWARD, Liveness.LIVENESS_THANK,
            Liveness.LIVENESS_VOTE, Liveness.LIVENESS_ACCEPT_ANSWER);

    public void incLiveness(final String userId, final String field) {
        if (!COMMUNITY.contains(field)) throw new IllegalArgumentException("未知活跃类型");
        recordCommunity(userId, field, null);
    }

    public void articleViewed(final String actor, final String articleId) {
        recordCommunity(actor, Liveness.LIVENESS_PV, articleId);
    }

    /** 旧站页面和社区写入后的回调独立提交，计分失败不得回滚已经发表的文章或中断阅读。 */
    private void recordCommunity(final String actor, final String field, final String articleId) {
        try {
            if (livenessRepository.hasTransactionBegun()) throw new IllegalStateException("社区计分必须在原操作提交后进行");
            final var tx = ApiV3Transactions.strict(livenessRepository.beginTransaction());
            try {
                if (articleId != null) {
                    articleViewedInCurrentTransaction(actor, articleId);
                } else {
                    livenessRepository.record(actor, Liveness.date(System.currentTimeMillis()), row -> {
                        row.put(field, row.optInt(field) + 1);
                        return true;
                    });
                }
                tx.commit();
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "记录社区活跃度失败，类型 " + field, e);
        }
    }

    /** 新旧站共用每日五篇额度，重载、换端和不同请求编号均不能重复累加。 */
    public void articleViewedInCurrentTransaction(final String actor, final String articleId) throws RepositoryException {
        if (articleId == null || !articleId.matches("[0-9]{1,32}")) throw new IllegalArgumentException("文章编号无效");
        final String date = Liveness.date(System.currentTimeMillis());
        // 日记录只保存五个按用户、日期隔离的摘要，不再额外复制阅读原文或文章列表。
        final String hash;
        try {
            final byte[] bytes = (actor + ":" + date + ":" + articleId).getBytes(StandardCharsets.UTF_8);
            hash = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        livenessRepository.record(actor, date, row -> {
            final int count = row.optInt(Liveness.LIVENESS_PV);
            final String seen = row.optString(Liveness.VIEW_HASHES);
            if (count >= Liveness.VIEW_LIMIT || seen.contains(hash)) return false;
            row.put(Liveness.LIVENESS_PV, count + 1);
            row.put(Liveness.VIEW_HASHES, seen.isEmpty() ? hash : seen + "," + hash);
            return true;
        });
    }

    /** 发卡和记录已发在同一事务内完成。重启、多节点扫描和失败重试均检查当天的持久标记。 */
    void awardCard(final String actor, final String date) throws RepositoryException {
        final var tx = ApiV3Transactions.strict(livenessRepository.beginTransaction());
        try {
            final var day = livenessRepository.lockDay(actor, date);
            if (day != null && day.optInt(Liveness.GIFT_SENT, -1) == 0
                    && Liveness.calcPoint(day) >= Symphonys.ACTIVITY_YESTERDAY_REWARD_MAX) {
                if (bags.adjustInCurrentTransaction(actor, "checkin1day", 1, Integer.MAX_VALUE) != 0)
                    throw new RepositoryException("满活免签卡未发放");
                livenessRepository.update(day.getString(Keys.OBJECT_ID), day.put(Liveness.GIFT_SENT, 1), Liveness.GIFT_SENT);
            }
            tx.commit();
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public void checkLiveness() {
        final ActivityMgmtService activities = BeanManager.getInstance().getReference(ActivityMgmtService.class);
        final String date = Liveness.date(System.currentTimeMillis());
        try {
            // 直接使用当天记录算分，不再为每位用户重复读取资料和整条活跃记录。
            for (final JSONObject row : livenessRepository.getByDate(date)) {
                final String actor = row.getString(Liveness.LIVENESS_USER_ID);
                final int points = Liveness.calcPoint(row);
                if (Liveness.percent(points) < Symphonys.ACTIVITY_AUTO_CHECKIN_LIVENESS_THRESHOLD) continue;
                if (!date.equals(Liveness.date(System.currentTimeMillis()))) break;
                try {
                    if (!activityQueryService.isCheckedinToday(actor)) activities.dailyCheckin(actor);
                    if (points >= Symphonys.ACTIVITY_YESTERDAY_REWARD_MAX && row.optInt(Liveness.GIFT_SENT, -1) == 0)
                        awardCard(actor, date);
                } catch (final Exception error) {
                    LOGGER.log(Level.ERROR, "处理每日签到或满活奖励失败", error);
                }
            }
        } catch (final RepositoryException e) {
            LOGGER.log(Level.ERROR, "读取每日活跃记录失败", e);
        }
    }

    public void autoCheckin() {
        final String date = DateFormatUtils.format(System.currentTimeMillis(), "HHmm");
        int numDate = Integer.parseInt(date);
        if (numDate >= 0 && numDate <= 5) {
            // 自动签到
            final BeanManager beanManager = BeanManager.getInstance();
            final ActivityMgmtService activityMgmtService = beanManager.getReference(ActivityMgmtService.class);
            final CloudService cloudService = beanManager.getReference(CloudService.class);
            List<JSONObject> bags = cloudService.getBags();
            for (JSONObject i : bags) {
                JSONObject bag = new JSONObject(i.optString("data"));
                if (bag.has("sysCheckinRemain") && bag.optInt("sysCheckinRemain") > 0) {
                    String userId = i.optString("userId");
                    if (!activityQueryService.isCheckedinToday(userId)) {
                        activityMgmtService.dailyCheckin(userId);
                        cloudService.putBag(userId, "sysCheckinRemain", -1, Integer.MAX_VALUE);
                    }
                }
            }
        }
    }
}
