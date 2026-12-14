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
package org.b3log.symphony.cache;

import org.b3log.latke.cache.Cache;
import org.b3log.latke.cache.CacheFactory;
import org.b3log.latke.ioc.Singleton;
import org.b3log.symphony.model.Membership;
import org.b3log.symphony.util.JSONs;
import org.b3log.symphony.util.MembershipStyleCache;
import org.json.JSONObject;

/**
 * Membership status cache (keyed by userId).
 */
@Singleton
public class MembershipCache {

    /**
     * Cache name.
     */
    private static final String CACHE_NAME = "membership_status";

    /**
     * Membership cache.
     */
    private static final Cache CACHE = CacheFactory.getCache(CACHE_NAME);

    /**
     * Gets cached active membership by userId.
     *
     * @param userId user id
     * @return membership JSON, or null if not found
     */
    public JSONObject get(final String userId) {
        final JSONObject membership = CACHE.get(userId);
        if (null == membership) {
            return null;
        }
        return JSONs.clone(membership);
    }

    /** 仅供写入成功后调用。并发读取可能已经预热新值，不能靠单人缓存的内容判断是否失效。 */
    public void put(final JSONObject membership) {
        MembershipStyleCache.invalidate();
        warm(membership);
    }

    /** 从当前查询结果预热单人缓存，避免普通读取使全站昵称快照失效。 */
    public void warm(final JSONObject membership) {
        if (membership == null) return;
        final String userId = membership.optString(Membership.USER_ID);
        if (!userId.isEmpty()) CACHE.put(userId, JSONs.clone(membership));
    }

    /** 自然到期由快照自身的最近到期时间处理，读取旧记录时只清除单人缓存。 */
    public void evictExpired(final String userId) {
        CACHE.remove(userId);
    }

    /**
     * Removes cached membership by userId.
     *
     * @param userId user id
     */
    public void remove(final String userId) {
        MembershipStyleCache.invalidate();
        CACHE.remove(userId);
    }
}