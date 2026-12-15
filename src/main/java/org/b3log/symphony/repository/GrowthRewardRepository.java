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

import org.b3log.latke.repository.AbstractRepository;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.symphony.model.GrowthReward;
import org.b3log.symphony.model.GrowthReward.Step;
import org.b3log.symphony.model.ProfessionEventEffect;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.List;

/** 新人和账号周各用一条确定主键。业务事务只登记，独立结算事务按行锁发奖。 */
@Repository
public class GrowthRewardRepository extends AbstractRepository {
    public GrowthRewardRepository() {
        super("growth_reward");
    }

    protected int updateTask(final String sql, final Object... args) throws RepositoryException {
        return ApiV3TransactionStatements.execute(sql, args);
    }

    public void register(final String user, final String referral, final String generator, final long now)
            throws RepositoryException {
        final int rows = updateTask("INSERT INTO `" + getName()
                        + "` (oId,userId,startedAt,referralId,generatorId,weekStart,readyMask,grantedMask,nextCheckAt)"
                        + " VALUES (?,?,?,?,?,'',0,0,?)",
                GrowthReward.newcomerKey(user), user, now, referral, generator, now);
        if (rows != 1) throw new RepositoryException("新人任务登记失败");
    }

    /** 只唤醒首次达标的新人，老用户不补建记录，完成后再编辑也不重发。 */
    public void complete(final String actor, final Step step) throws RepositoryException {
        updateTask("UPDATE `" + getName()
                        + "` SET readyMask=readyMask | ?,nextCheckAt=? WHERE oId=? AND (readyMask & ?)=0",
                step.bit, System.currentTimeMillis(), GrowthReward.newcomerKey(actor), step.bit);
    }

    /** 只处理本次确认生效的正经验，跨职业按账号和北京时间的自然日合并。 */
    public void contribution(final JSONObject effect, final long now) throws RepositoryException {
        if (!GrowthReward.contributes(effect)) return;
        final long time = effect.getLong(ProfessionEventEffect.OCCURRED_AT);
        final var launch = select("SELECT startedAt FROM `" + getName() + "` WHERE oId='launch'");
        if (launch.isEmpty()) throw new RepositoryException("缺少职业周任务启用时间");
        if (time < launch.getFirst().getLong("startedAt") || time > now) return;
        final String actor = effect.getString(ProfessionEventEffect.USER_ID);
        final LocalDate date = GrowthReward.date(time);
        final LocalDate monday = GrowthReward.monday(date);
        final int day = GrowthReward.dayBit(date);
        // 先根据合并后的日期判断是否唤醒，再写日期。后续贡献只增加进度，不覆盖结算状态。
        updateTask("INSERT INTO `" + getName()
                        + "` (oId,userId,startedAt,referralId,generatorId,weekStart,readyMask,grantedMask,nextCheckAt)"
                        + " VALUES (?,?,?,'','',?,?,0,0) ON DUPLICATE KEY UPDATE"
                        + " nextCheckAt=IF(grantedMask=0 AND nextCheckAt=0 AND BIT_COUNT(readyMask | ?)>=?, ?, nextCheckAt),"
                        + " readyMask=readyMask | ?",
                GrowthReward.weekKey(actor, monday), actor, time, monday.toString(), day, day,
                GrowthReward.WEEKLY_TARGET, now, day);
    }

    public List<JSONObject> due(final long now) throws RepositoryException {
        return select("SELECT * FROM `" + getName()
                + "` WHERE nextCheckAt>0 AND nextCheckAt<=? ORDER BY nextCheckAt,oId LIMIT 48", now);
    }

    public JSONObject read(final String id, final boolean lock) throws RepositoryException {
        final var rows = select("SELECT * FROM `" + getName() + "` WHERE oId=?" + (lock ? " FOR UPDATE" : ""), id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public void save(final String id, final int ready, final int granted, final long next) throws RepositoryException {
        final int changed = updateTask("UPDATE `" + getName()
                + "` SET readyMask=?,grantedMask=?,nextCheckAt=? WHERE oId=?", ready, granted, next, id);
        if (changed != 1) throw new RepositoryException("成长任务状态保存失败");
    }

    public void retry(final String id, final long scheduled, final long next) throws RepositoryException {
        updateTask("UPDATE `" + getName()
                + "` SET nextCheckAt=? WHERE oId=? AND nextCheckAt=?", next, id, scheduled);
    }
}
