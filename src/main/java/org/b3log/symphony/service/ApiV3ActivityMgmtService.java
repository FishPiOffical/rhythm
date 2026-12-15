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

import org.b3log.latke.Keys;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.b3log.symphony.util.LivenessRewardClaim;
import org.json.JSONObject;

@Service
public class ApiV3ActivityMgmtService {
    @Inject
    private LivenessRewardMgmtService rewards;
    @Inject
    private ApiV3IdempotencyMgmtService idempotency;

    @Inject private ApiV3ContentQueryService visibility;
    @Inject private LivenessMgmtService liveness;

    /** 读取详情和预取始终只读。登记阅读时在幂等事务内重新核验账号和文章，客户端不能指定分值。 */
    public JSONObject articleView(final JSONObject viewer, final String id, final String key) throws Exception {
        if (id == null || !id.matches("[0-9]{1,32}")) throw ApiV3WriteInputs.invalid();
        final String actor = viewer.getString(Keys.OBJECT_ID);
        final JSONObject input = new JSONObject().put("articleId", id);
        return idempotency.execute(actor, "activity.article-view", key, input, () -> {
            final var article = visibility.viewableArticle(id, viewer);
            if (article == null || !id.equals(article.optString(Keys.OBJECT_ID))) throw ApiV3Requests.notFound();
            liveness.articleViewedInCurrentTransaction(actor, id);
            return input;
        });
    }

    public JSONObject status(final String actor) throws Exception {
        return rewards.status(actor);
    }

    public JSONObject claim(final String actor, final String key) throws Exception {
        return claim(actor, key, null);
    }

    public JSONObject claim(final String actor, final String key, final String expectedDate) throws Exception {
        if (expectedDate != null && !LivenessRewardClaim.validExpectedDate(expectedDate))
            throw new ApiV3Exception(422, "invalid_request", "奖励日期不合法");
        final JSONObject normalized = new JSONObject();
        if (expectedDate != null) normalized.put("expectedDate", expectedDate);
        return rewards.withTransferLock(actor, () -> {
            final LivenessRewardClaim.Result[] committed = new LivenessRewardClaim.Result[1];
            final var execution = idempotency.executeWithOutcome(actor, "activity.yesterday-reward", key, normalized, () -> {
                try {
                    committed[0] = rewards.claimInCurrentTransaction(actor, expectedDate);
                    return committed[0].dto();
                } catch (final LivenessRewardClaim.DateChanged e) {
                    throw new ApiV3Exception(409, "reward_date_changed", "奖励日期已变化，请重新读取后决定");
                } catch (final LivenessRewardClaim.Unavailable e) {
                    throw new ApiV3Exception(409, "reward_unavailable", "当前没有可领取的昨日活跃度奖励");
                }
            });
            // 仅本次实际领取成功才执行提交后操作，重放回执不重复执行。
            if (execution.applied())
                rewards.afterCommit(actor, committed[0]);
            return execution.result();
        });
    }
}
