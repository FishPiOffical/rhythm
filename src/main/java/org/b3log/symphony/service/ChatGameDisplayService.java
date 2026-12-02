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
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.PetActivityRepository;
import org.b3log.symphony.repository.UserChatAppearanceRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3ChatAppearance;
import org.b3log.symphony.util.ApiV3MutationStore;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;

@Service
public class ChatGameDisplayService {
    private static final Set<String> CHOICES = Set.of("pet", "cultivation", "parking", "partner");
    @Inject private UserChatAppearanceRepository appearances;
    @Inject private ApiV3RequestRepository requests;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private UserRepository users;
    @Inject private UserPetRepository pets;
    @Inject private PetActivityRepository activities;

    @FunctionalInterface
    private interface OwnerCheck {
        void verify() throws RepositoryException;
    }

    public JSONObject read(final JSONObject identity) throws RepositoryException {
        return read(actor(identity), () -> proofs.authorizePartnerInCurrentTransaction(identity, "profile.read"));
    }

    public JSONObject update(final JSONObject identity, final JSONObject input, final String key) throws Exception {
        return update(actor(identity), () -> proofs.authorizePartnerInCurrentTransaction(identity, "settings.write"), input, key);
    }

    public JSONObject readForSession(final JSONObject cookieUser) throws RepositoryException {
        final String id = cookieId(cookieUser);
        return read(id, () -> checkCookieAccount(id, false));
    }

    public JSONObject updateForSession(final JSONObject cookieUser, final JSONObject input, final String key) throws Exception {
        final String id = cookieId(cookieUser);
        return update(id, () -> checkCookieAccount(id, true), input, key);
    }

    private JSONObject read(final String id, final OwnerCheck check) throws RepositoryException {
        final var tx = ApiV3Transactions.strict(requests.beginTransaction());
        try {
            check.verify();
            final var rows = appearances.select("SELECT gameDisplay FROM `" + appearances.getName() + "` WHERE oId=?", id);
            final var result = new JSONObject();
            if (!rows.isEmpty()) addStoredSelection(result, rows.getFirst());
            final var pet = ChatPetStatusQuery.read(pets, activities, List.of(id), System.currentTimeMillis()).get(id);
            result.put("petStatus", ChatPetStatusQuery.current(pet));
            tx.commit();
            return result;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    static void addStoredSelection(final JSONObject result, final JSONObject row) {
        final String choice = row.optString("gameDisplay", "");
        if (CHOICES.contains(choice)) result.put("gameDisplay", choice);
    }

    private JSONObject update(final String actor, final OwnerCheck check, final JSONObject input, final String key) throws Exception {
        if (!Set.of("gameDisplay").equals(input.keySet()) || !(input.opt("gameDisplay") instanceof String choice)
                || !CHOICES.contains(choice)) throw ApiV3WriteInputs.invalid();
        final var guarded = new ApiV3MutationStore() {
            public Transaction beginTransaction() { return ApiV3Transactions.strict(requests.beginTransaction()); }
            public boolean hasTransactionBegun() { return requests.hasTransactionBegun(); }
            public JSONObject getForUpdate(String id) throws RepositoryException {
                check.verify();
                return requests.getForUpdate(id);
            }
            public String add(JSONObject row) throws RepositoryException { return requests.add(row); }
            public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                requests.update(id, row, fields);
            }
        };
        return ApiV3IdempotencyMgmtService.runAtomic(guarded, actor, "settings.chat-game-display", key, input, () -> {
            final var rows = appearances.select("SELECT oId FROM `" + appearances.getName() + "` WHERE oId=? FOR UPDATE", actor);
            final var stored = new JSONObject().put("gameDisplay", choice);
            if (rows.isEmpty()) {
                appearances.add(ApiV3ChatAppearance.defaults().put("oId", actor).put("redPacketSkinId", "classic")
                        .put("updatedAt", System.currentTimeMillis()).put("gameDisplay", choice));
            } else {
                appearances.update(actor, stored, "gameDisplay");
            }
            return new JSONObject().put("gameDisplay", choice);
        });
    }

    private static String actor(final JSONObject identity) {
        final var owner = identity == null ? null : identity.optJSONObject("user");
        if (owner == null || !owner.optString("oId").matches("[1-9][0-9]{0,18}")) throw ApiV3Requests.forbidden();
        return owner.getString("oId");
    }

    private static String cookieId(final JSONObject cookieUser) {
        if (cookieUser == null) throw new ApiV3Requests.ApiException(401, "unauthorized", "请先登录");
        if (!cookieUser.optString("oId").matches("[1-9][0-9]{0,18}")) throw ApiV3Requests.forbidden();
        return cookieUser.getString("oId");
    }

    private void checkCookieAccount(final String id, final boolean lock) throws RepositoryException {
        if (users.select("SELECT oId FROM `" + users.getName() + "` WHERE oId=? AND userStatus=0"
                + (lock ? " FOR UPDATE" : ""), id).isEmpty()) throw ApiV3Requests.forbidden();
    }
}
