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
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.CultivationPortraitRepository;
import org.b3log.symphony.repository.CultivationWorldMonsterRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.b3log.symphony.repository.UserChatAppearanceRepository;
import org.b3log.symphony.repository.PetActivityRepository;
import org.b3log.symphony.repository.PartnerMemberRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.PartnerTransactions;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@Service
public class ChatGameStatusService {
    @Inject private ApiV3RequestRepository requests;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private UserRepository users;
    @Inject private ParkingGarageRepository garages;
    @Inject private PartnerMemberRepository members;
    @Inject private PartnerOperationsService operations;
    @Inject private CultivationPlayerRepository cultivation;
    @Inject private CultivationPortraitRepository portraits;
    @Inject private CultivationWorldMonsterRepository monsters;
    @Inject private UserPetRepository pets;
    @Inject private PetActivityRepository petActivities;
    @Inject private UserChatAppearanceRepository appearances;

    static List<String> ids(final String raw) {
        if (raw == null || raw.length() > 999) throw ApiV3Requests.invalid();
        final var ids = raw.split(",", -1);
        if (ids.length > 50) throw ApiV3Requests.invalid();
        for (final String id : ids) {
            if (!id.matches("[1-9][0-9]{0,18}")) throw ApiV3Requests.invalid();
        }
        return Arrays.stream(ids).distinct().toList();
    }

    public JSONObject list(final JSONObject identity, final String rawIds) throws RepositoryException {
        // 复用游戏名片的第一方权限；仅从公开状态投影，不触发停车访问或搭班结算。
        return list(ids(rawIds), () -> proofs.authorizePartnerInCurrentTransaction(identity, "profile.read"));
    }

    public JSONObject listForSession(final JSONObject cookieUser, final String rawIds) throws RepositoryException {
        if (cookieUser == null) throw new ApiV3Requests.ApiException(401, "unauthorized", "请先登录");
        final String actor = cookieUser.optString("oId");
        return list(ids(rawIds), () -> {
            // 旧站凭据由页面会话校验，再按当前账号状态读取同一份公开摘要。
            if (users.select("SELECT oId FROM " + users.getName() + " WHERE oId=? AND userStatus=0", actor).isEmpty()) {
                throw ApiV3Requests.forbidden();
            }
        });
    }

    @FunctionalInterface
    private interface ViewerCheck {
        void verify() throws RepositoryException;
    }

    private JSONObject list(final List<String> ids, final ViewerCheck viewer) throws RepositoryException {
        final var tx = PartnerTransactions.begin(requests::beginTransaction);
        try {
            viewer.verify();
            final String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
            final String uid = "u.oId COLLATE utf8mb4_0900_ai_ci";
            final var rows = users.select("""
                    SELECT u.oId, appearance.gameDisplay, g.occupant, p.holder, p.price, s.realm, s.xp, s.ascended, s.hunting, s.meditating,
                           s.tripRegion, s.oldRegion, s.tripPath, s.tripPet, s.tripSpecies, s.fightRegion, s.fightGeneration, s.fightUntil,
                           s.outfit, s.dye, s.relic, JSON_UNQUOTE(s.doll) AS savedLook, style.variant AS portraitVariant,
                           m.generation AS liveGeneration, m.hp AS bossHp,
                           JSON_UNQUOTE(JSON_EXTRACT(IF(JSON_VALID(m.damageJson),m.damageJson,NULL),
                                        CONCAT('$."',u.oId,'".practicePet.id'))) AS bossPet,
                           JSON_UNQUOTE(JSON_EXTRACT(IF(JSON_VALID(m.damageJson),m.damageJson,NULL),
                                        CONCAT('$."',u.oId,'".practicePet.species'))) AS bossSpecies,
                           pet.oId AS homePet, pet.speciesId AS homeSpecies, pet.name AS homeName
                    FROM %s u
                    LEFT JOIN %s appearance ON appearance.oId=u.oId COLLATE utf8mb4_bin
                    LEFT JOIN %s g ON g.oId=%s
                    LEFT JOIN %s p ON p.oId=%s AND p.joined=1
                    LEFT JOIN %s c ON c.oId=%s
                    LEFT JOIN %s style ON style.oId=c.oId
                    LEFT JOIN JSON_TABLE(IF(JSON_VALID(c.stateJson), c.stateJson, '{}'), '$' COLUMNS(
                        realm INT PATH '$.realm', xp BIGINT PATH '$.xp', ascended TINYINT PATH '$.ascended',
                        hunting TINYINT PATH '$.hunting', meditating TINYINT PATH '$.meditating',
                        tripRegion INT PATH '$.expedition.region', oldRegion INT PATH '$.worldRegion',
                        tripPath VARCHAR(16) PATH '$.expedition.path', tripPet VARCHAR(64) PATH '$.expedition.companion.id',
                        tripSpecies VARCHAR(32) PATH '$.expedition.companion.species',
                        fightRegion INT PATH '$.worldFight.region', fightGeneration INT PATH '$.worldFight.generation',
                        fightTarget VARCHAR(16) PATH '$.worldFight.target', fightUntil BIGINT PATH '$.worldFight.until',
                        doll JSON PATH '$.gear.paperDoll', outfit VARCHAR(64) PATH '$.gear.equipped.outfit',
                        dye VARCHAR(64) PATH '$.gear.equipped.dye', relic VARCHAR(64) PATH '$.gear.equipped.relic'
                    )) s ON TRUE
                    LEFT JOIN %s m ON s.fightTarget='elite' AND m.oId=CONCAT(s.fightRegion,':elite')
                    LEFT JOIN %s pet ON c.oId IS NOT NULL AND pet.userId=u.oId COLLATE utf8mb4_bin
                    WHERE u.userStatus=0 AND u.oId IN (%s)
                    AND (g.oId IS NOT NULL OR p.oId IS NOT NULL OR c.oId IS NOT NULL OR appearance.gameDisplay IS NOT NULL AND appearance.gameDisplay!='')
                    """.formatted(users.getName(), appearances.getName(), garages.getName(), uid, members.getName(), uid, cultivation.getName(),
                    uid, portraits.getName(), monsters.getName(), pets.getName(), placeholders), ids.toArray());
            final var partners = rows.stream().filter(row -> !row.isNull("holder"))
                    .map(row -> row.getString("oId")).toList();
            final var transfers = operations.effectiveTransfers(partners);
            final var list = new JSONArray();
            final long now = System.currentTimeMillis();
            final var petOwners = rows.stream().filter(row -> "pet".equals(row.optString("gameDisplay")))
                    .map(row -> row.getString("oId")).toList();
            final var currentPets = ChatPetStatusQuery.read(pets, petActivities, petOwners, now);
            for (final var row : rows) {
                final String id = row.getString("oId");
                final var entry = new JSONObject().put("userId", id);
                ChatGameDisplayService.addStoredSelection(entry, row);
                entry.put("petStatus", ChatPetStatusQuery.current(currentPets.get(id)));
                if (!row.isNull("occupant")) entry.put("parkingFree", row.getString("occupant").isEmpty());
                if (!row.isNull("holder")) {
                    entry.put("partner", new JSONObject().put("full", PartnerService.quote(row) > 200)
                            .put("displayValue", PartnerOperationsService.displayValue(transfers.getOrDefault(id, 0L))));
                }
                final JSONObject profile = ChatCultivationProfile.from(row, now);
                if (profile != null) entry.put("cultivation", profile);
                if (entry.length() > 1) list.put(entry);
            }
            tx.commit();
            return new JSONObject().put("list", list);
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }
}
