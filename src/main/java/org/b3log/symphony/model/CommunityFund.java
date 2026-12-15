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
package org.b3log.symphony.model;

import org.json.JSONObject;

/** 所有分配均按累计实收计算。各项向下取整，尚不满整分的余数留待下次分配。 */
public record CommunityFund(long received, long taskPaid, long rewardPaid) {
    public CommunityFund {
        if (received < 0 || received > 9_007_199_254_740_991L || taskPaid < 0 || rewardPaid < 0
                || taskPaid > received * 3 / 10 || rewardPaid > received / 5) {
            throw new IllegalStateException("Invalid community fund balance");
        }
    }

    public CommunityFund collect(final int amount) {
        if (amount <= 0) throw new IllegalArgumentException();
        return new CommunityFund(Math.addExact(received, amount), taskPaid, rewardPaid);
    }

    public long available(final boolean task) {
        return task ? received * 3 / 10 - taskPaid : received / 5 - rewardPaid;
    }

    public CommunityFund pay(final boolean task, final int amount) {
        if (amount <= 0 || amount > available(task)) throw new IllegalArgumentException();
        return new CommunityFund(received, taskPaid + (task ? amount : 0), rewardPaid + (task ? 0 : amount));
    }

    public JSONObject summary() {
        final long burned = received / 2;
        return new JSONObject().put("received", received).put("burned", burned)
                .put("pending", received - burned - received * 3 / 10 - received / 5)
                .put("taskPaid", taskPaid).put("taskAvailable", available(true))
                .put("rewardPaid", rewardPaid).put("rewardAvailable", available(false));
    }
}
