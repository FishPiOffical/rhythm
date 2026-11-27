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
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3MutationStore;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;

@Service
public class CultivationService {
    private static final Set<String> PERSONAL_ACTIONS = Set.of(
            "refine", "synthesize", "use", "breakthrough", "autoheal", "hunt", "rubbing");
    private static final int RECENT_LIMIT = 20;
    @Inject private ApiV3RequestRepository requests;
    @Inject private CultivationPlayerRepository players;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private CultivationWorldService world;

    public JSONObject catalog(final JSONObject identity) throws Exception {
        final Transaction tx = requests.beginTransaction();
        try {
            proofs.authorizePartnerInCurrentTransaction(identity, "profile.read");
            final JSONObject catalog = CultivationRules.catalog().put("world", world.catalog());
            tx.commit();
            return catalog;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public JSONObject state(final JSONObject identity) throws Exception {
        final Transaction tx = requests.beginTransaction();
        try {
            final String actor = proofs.authorizePartnerInCurrentTransaction(identity, "profile.read").getString("oId");
            final long now = System.currentTimeMillis();
            final JSONObject player = settledPlayer(actor, now);
            final JSONObject view = CultivationRules.view(player, now).put("world", world.view(actor, player, now))
                    .put("recent", player.getJSONArray("recent")).put("serverNow", now);
            save(actor, player);
            final JSONArray recent = view.getJSONArray("recent");
            for (int i = 0; i < recent.length(); i++) {
                CultivationRules.presentReceipt(recent.getJSONObject(i).getJSONObject("result"));
            }
            tx.commit();
            return view;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    /** 本人授权已经锁住用户行。首次进入与后续离线结算采用同一锁序。 */
    private JSONObject settledPlayer(final String actor, final long now) throws Exception {
        final var rows = players.select("SELECT stateJson FROM `" + players.getName() + "` WHERE oId=? FOR UPDATE", actor);
        final JSONObject player;
        if (rows.isEmpty()) {
            player = CultivationRules.initial(now).put("recent", new JSONArray());
            players.add(new JSONObject().put("oId", actor).put("stateJson", player.toString()));
        } else {
            player = new JSONObject(rows.getFirst().getString("stateJson"));
            CultivationRules.migrateEconomy(player);
        }
        final JSONObject settlement = CultivationRules.settle(player, now);
        if (settlement.optInt("encounters") > 0) {
            settlement.put("at", now).put("message", "巡猎遇到 " + settlement.getInt("encounters")
                    + " 只普通魔兽，发现 " + settlement.getInt("herbVeins") + " 处药脉，额外抽取 "
                    + settlement.getInt("extraDraws") + " 次");
            record(player, settlement);
        }
        world.settle(actor, player, now);
        return player;
    }

    private void save(final String actor, final JSONObject player) throws RepositoryException {
        players.update(actor, new JSONObject().put("stateJson", player.toString()), "stateJson");
    }

    public JSONObject command(final JSONObject identity, final String action, final String key, final JSONObject input)
            throws Exception {
        if (!PERSONAL_ACTIONS.contains(action) && !world.supports(action)) throw ApiV3Requests.notFound();
        if (PERSONAL_ACTIONS.contains(action)) validatePersonalInput(action, input);
        if (identity == null || identity.optJSONObject("user") == null) throw ApiV3Requests.forbidden();
        final String actor = identity.getJSONObject("user").getString("oId");
        final JSONObject receipt = ApiV3IdempotencyMgmtService.runAtomic(guarded(identity), actor, "cultivation." + action, key, input, () -> {
            final long now = System.currentTimeMillis();
            final JSONObject player = settledPlayer(actor, now);
            final JSONObject result;
            try {
                result = world.supports(action) ? world.command(actor, player, action, input, now)
                        : CultivationRules.command(player, action, input, now);
            } catch (final IllegalArgumentException conflict) {
                throw new ApiV3Exception(409, "cultivation_unavailable", conflict.getMessage());
            }
            result.put("action", action).put("at", result.optLong("at", now));
            record(player, result);
            save(actor, player);
            return result;
        });
        return CultivationRules.presentReceipt(receipt);
    }

    private static void record(final JSONObject player, final JSONObject receipt) {
        final JSONArray recent = new JSONArray().put(new JSONObject()
                .put("at", receipt.getLong("at")).put("action", receipt.getString("action")).put("result", receipt));
        final JSONArray previous = player.getJSONArray("recent");
        for (int i = 0; i < Math.min(previous.length(), RECENT_LIMIT - 1); i++) recent.put(previous.get(i));
        player.put("recent", recent);
    }

    /** 拒绝把客户端推算的修为、材料数量或成功率作为命令的一部分。 */
    private static void validatePersonalInput(final String action, final JSONObject input) {
        final Set<String> required = switch (action) {
            case "refine", "use" -> Set.of("pill", "grade");
            case "synthesize" -> Set.of("grade");
            case "rubbing" -> Set.of("realm", "ink");
            case "autoheal" -> Set.of("grade", "threshold");
            case "hunt" -> Set.of("active");
            case "breakthrough" -> input.has("guard") ? Set.of("guard", "grade") : Set.of();
            default -> throw ApiV3Requests.notFound();
        };
        for (String field : input.keySet()) {
            if (!"realm".equals(field) && !required.contains(field)) throw ApiV3WriteInputs.invalid();
        }
        if (!input.keySet().containsAll(required)) throw ApiV3WriteInputs.invalid();
        if (input.has("realm")) ApiV3WriteInputs.integer(input, "realm", -1, 0, 8);
        if (input.has("grade")) ApiV3WriteInputs.integer(input, "grade", -1, 0, "synthesize".equals(action) ? 2 : 3);
        if (input.has("threshold")) ApiV3WriteInputs.integer(input, "threshold", -1, 0, 99);
        if (input.has("active")) ApiV3WriteInputs.bool(input, "active", false);
        if (input.has("guard") && !Set.of("guard", "violet").contains(ApiV3WriteInputs.string(input, "guard", 16, false))) {
            throw ApiV3WriteInputs.invalid();
        }
        if (input.has("ink") && !Set.of("plain", "color").contains(ApiV3WriteInputs.string(input, "ink", 8, false))) {
            throw ApiV3WriteInputs.invalid();
        }
        if (input.has("pill")) ApiV3WriteInputs.string(input, "pill", 16, false);
    }

    /** 重放同样校验当前第一方会话；回执、共享奖励和本人资源随同一个事务提交。 */
    private ApiV3MutationStore guarded(final JSONObject identity) {
        return new ApiV3MutationStore() {
            public boolean hasTransactionBegun() { return requests.hasTransactionBegun(); }
            public Transaction beginTransaction() { return requests.beginTransaction(); }
            public JSONObject getForUpdate(final String id) throws RepositoryException {
                proofs.authorizePartnerInCurrentTransaction(identity, "settings.write");
                return requests.getForUpdate(id);
            }
            public String add(final JSONObject row) throws RepositoryException { return requests.add(row); }
            public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                requests.update(id, row, fields);
            }
        };
    }
}
