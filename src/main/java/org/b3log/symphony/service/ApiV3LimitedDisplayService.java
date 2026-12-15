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

import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.LimitedAppearanceRepository;
import org.json.JSONObject;

import static org.b3log.symphony.model.LimitedAppearance.*;

/** 只读已佩戴外观，不将购买、基金或管理链路引入公开资料与消息投影。 */
@Service
public class ApiV3LimitedDisplayService {
    @Inject
    private LimitedAppearanceRepository items;

    /** 发消息时调用方已锁本人行，使用当前读，防止同一事务的旧快照带回已卸下的外观。 */
    public JSONObject display(final String actor, final long now, final boolean chat) throws RepositoryException {
        final String sql = "SELECT productId,expiresAt FROM `" + items.getName()
                + "` WHERE userId=? AND equipped=1 AND expiresAt>? AND oId IN (?,?,?)"
                + (chat ? " FOR UPDATE" : "");
        final JSONObject result = new JSONObject();
        for (final var item : items.select(sql, actor, now, NIGHT_VOYAGE.rowId(actor),
                MOONRISE.rowId(actor), AQUARIUM.rowId(actor))) {
            final String product = item.getString("productId");
            if (MOONRISE.id.equals(product)) {
                result.put("moonrise", true);
            } else if (NIGHT_VOYAGE.id.equals(product)) {
                if (chat) result.put("nightVoyage", true);
                else result.put("nightVoyageUntil", item.getLong("expiresAt"));
            } else if (!chat && AQUARIUM.id.equals(product)) {
                result.put("aquariumUntil", item.getLong("expiresAt"));
            }
        }
        if (!chat && !result.isEmpty()) result.put("serverNow", now);
        return result;
    }
}
