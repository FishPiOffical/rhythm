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

import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.repository.PetActivityRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.b3log.symphony.util.ApiV3ChatMessageDto;
import org.b3log.symphony.util.ApiV3PetRules;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 发言快照和当前昵称徽记使用相同的在养宠物与公开状态投影。 */
final class ChatPetStatusQuery {
    private ChatPetStatusQuery() {}

    static Map<String, JSONObject> read(final UserPetRepository pets, final PetActivityRepository activities,
                                        final List<String> owners, final long now) throws RepositoryException {
        if (owners.isEmpty()) return Map.of();
        final var placeholders = String.join(",", Collections.nCopies(owners.size(), "?"));
        final var rows = pets.select("SELECT p.userId,p.oId AS petId,p.name,p.speciesId,p.experience,p.activityKind,p.activityEndsAt,a.kind,a.endsAt"
                + " FROM `" + pets.getName() + "` p LEFT JOIN `" + activities.getName()
                + "` a ON a.slotKey=CONCAT('active:',p.userId) AND a.userId=p.userId AND a.petId=p.oId"
                + " WHERE p.userId IN (" + placeholders + ")", owners.toArray());
        final var result = new HashMap<String, JSONObject>();
        for (final var row : rows) {
            final JSONObject pet = status(row, now);
            if (pet != null) result.put(row.getString("userId"), pet);
        }
        return result;
    }

    /** 当前徽记需要能对应到具体在养宠物；历史普通发言仍允许早期的简略快照。 */
    static JSONObject current(final JSONObject snapshot) {
        if (snapshot == null || !snapshot.has("speciesId") || !snapshot.has("level")
                || !snapshot.optString("petId").matches("[1-9][0-9]{0,18}")) return null;
        return snapshot;
    }

    private static JSONObject status(final JSONObject row, final long now) {
        final String state;
        if (!row.optString("kind", "").isEmpty()) {
            state = row.optLong("endsAt") <= now ? "claimable" : row.optString("kind");
        } else {
            state = "rest".equals(row.optString("activityKind")) && row.optLong("activityEndsAt") > now ? "rest" : "idle";
        }
        return ApiV3ChatMessageDto.petStatus(new JSONObject()
                .put("petId", row.optString("petId"))
                .put("name", row.optString("name"))
                .put("speciesId", row.optString("speciesId"))
                .put("state", state)
                .put("level", ApiV3PetRules.level(row.getInt("experience"))));
    }

}
