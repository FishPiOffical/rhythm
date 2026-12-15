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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.b3log.latke.Keys;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.*;
import org.b3log.latke.repository.annotation.Repository;
import org.b3log.symphony.model.Liveness;
import org.json.JSONObject;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

/**
 * Liveness repository.
 *
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @version 1.1.0.0, Feb 27, 2019
 * @since 1.4.0
 */
@Repository
public class LivenessRepository extends AbstractRepository {
    @Inject private UserRepository users;

    // 仅经典站公共模板的进度提示可短暂复用。签到、奖励、即时进度都直接读当天记录。
    private final Cache<String, Float> percentages = Caffeine.newBuilder()
            .maximumSize(2000).expireAfterWrite(Duration.ofSeconds(30)).build();


    /**
     * Public constructor.
     */
    public LivenessRepository() {
        super(Liveness.LIVENESS);
    }

    /**
     * Remove liveness by the specified user id.
     *
     * @param userId the specified user id
     * @throws RepositoryException repository exception
     */
    public void removeByUserId(final String userId) throws RepositoryException {
        percentages.invalidate(Liveness.date(System.currentTimeMillis()) + ":" + userId);
        remove(new Query().setFilter(new PropertyFilter(Liveness.LIVENESS_USER_ID, FilterOperator.EQUAL, userId)));
    }

    /**
     * Gets a liveness by the specified user id and date.
     *
     * @param userId the specified user id
     * @param date   the specified date
     * @return a liveness, {@code null} if not found
     * @throws RepositoryException repository exception
     */
    public JSONObject getByUserAndDate(final String userId, final String date) throws RepositoryException {
        return day(userId, date, false);
    }

    public float cachedPercent(final String actor, final String date) throws RepositoryException {
        final String key = date + ":" + actor;
        final Float cached = percentages.getIfPresent(key);
        if (cached != null) return cached;
        final JSONObject row = getByUserAndDate(actor, date);
        final float result = row == null ? 0 : (float) Liveness.percent(Liveness.calcPoint(row));
        if (!hasTransactionBegun()) percentages.put(key, result);
        return result;
    }

    private JSONObject day(final String actor, final String date, final boolean lock) throws RepositoryException {
        // 历史库可能有重复日记录。读取和领取始终选同一行，不能把重复行积分相加。
        final var rows = select("SELECT * FROM `" + getName()
                + "` WHERE livenessUserId=? AND livenessDate=? ORDER BY oId LIMIT 1" + (lock ? " FOR UPDATE" : ""),
                actor, date);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public JSONObject lockDay(final String actor, final String date) throws RepositoryException {
        if (!hasTransactionBegun()) throw new IllegalStateException("记录活跃度需要原业务事务");
        // 首次计分时还没有日记录，先锁账号以串行化建行。已持有账号锁的游戏沿用原事务。
        if (users.select("SELECT oId FROM `" + users.getName() + "` WHERE oId=? FOR UPDATE", actor).isEmpty())
            throw new RepositoryException("活跃度账号不存在");
        return day(actor, date, true);
    }

    public void record(final String actor, final String date, final Predicate<JSONObject> change)
            throws RepositoryException {
        JSONObject row = lockDay(actor, date);
        final boolean creating = row == null;
        if (creating) {
            row = new JSONObject().put(Liveness.LIVENESS_USER_ID, actor).put(Liveness.LIVENESS_DATE, date)
                    .put(Liveness.LIVENESS_ACTIVITY, 0).put(Liveness.LIVENESS_ARTICLE, 0)
                    .put(Liveness.LIVENESS_COMMENT, 0).put(Liveness.LIVENESS_PV, 0)
                    .put(Liveness.LIVENESS_REWARD, 0).put(Liveness.LIVENESS_THANK, 0)
                    .put(Liveness.LIVENESS_VOTE, 0).put(Liveness.LIVENESS_ACCEPT_ANSWER, 0)
                    .put(Liveness.GAME_MASK, 0).put(Liveness.VIEW_HASHES, "").put(Liveness.GIFT_SENT, 0);
        } else if (row.optInt(Liveness.GIFT_SENT, -1) < 0) {
            // 上线前已经满活的记录沿用旧启动逻辑，避免为同一天补发第二张卡。
            row.put(Liveness.GIFT_SENT, Liveness.percent(Liveness.calcPoint(row)) >= 100 ? 1 : 0);
        }
        if (!change.test(row)) return;
        row.put(Liveness.LIVENESS_POINT, Liveness.calcPoint(row));
        if (creating) add(row);
        else update(row.getString(Keys.OBJECT_ID), row);
        // 这里只失效，不能在外层游戏或幂等回执提交前公开未提交的进度。
        percentages.invalidate(date + ":" + actor);
    }

    public List<JSONObject> getByDate(final String date) throws RepositoryException {
        final Query query = new Query().setFilter(
                new PropertyFilter(Liveness.LIVENESS_DATE, FilterOperator.EQUAL, date)
        );
        return getList(query);
    }
}
