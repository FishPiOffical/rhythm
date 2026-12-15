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
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.repository.UserChatAppearanceRepository;
import org.b3log.symphony.repository.MembershipRepository;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.util.*;
import org.json.JSONObject;

import java.util.Set;

/**
 * 通过锁定当前账号行串行处理个人外观设置与发送消息时的外观快照。
 */
@Service
public class ApiV3ChatAppearanceService {
    @Inject
    private UserRepository users;
    @Inject
    private UserChatAppearanceRepository appearances;
    @Inject
    private MembershipRepository memberships;
    @Inject
    private ApiV3RequestRepository requests;
    @Inject
    private ApiV3SecurityProofService proofs;

    @Inject
    private ApiV3AppearanceShopService shop;
    @Inject
    private ApiV3LimitedDisplayService limitedDisplay;
    @Inject
    private ApiV3BubbleStyleService bubbles;

    protected long now() {
        return System.currentTimeMillis();
    }

    public JSONObject read(JSONObject identity) {
        Transaction tx = null;
        try {
            tx = begin();
            final String actor = actor(identity);
            authorize(identity, "profile.read");
            final JSONObject value = choice(actor);
            final JSONObject result = effective(actor, value, true, Set.of(), false);
            tx.commit();
            return result;
        } catch (ApiV3Exception e) {
            throw e;
        } catch (Exception e) {
            throw unavailable();
        } finally {
            if (tx != null && tx.isActive())
                tx.rollback();
        }
    }

    public JSONObject update(JSONObject identity, JSONObject body, String key) {
        final JSONObject input = ApiV3ChatAppearance.input(body);
        final String actor = actor(identity);
        try {
            final ApiV3MutationStore guarded = new ApiV3MutationStore() {
                public Transaction beginTransaction() {
                    return begin();
                }

                public boolean hasTransactionBegun() {
                    return requests.hasTransactionBegun();
                }

                public JSONObject getForUpdate(String id) throws RepositoryException {
                    authorize(identity, "settings.write");
                    return requests.getForUpdate(id);
                }

                public String add(JSONObject row) throws RepositoryException {
                    return requests.add(row);
                }

                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    requests.update(id, row, fields);
                }
            };
            return ApiV3IdempotencyMgmtService.runAtomic(guarded, actor, "chat.appearance", key, input, () -> {
                final JSONObject stored = storedChoice(actor);
                final JSONObject previous = selection(stored);
                // 旧客户端仍只写气泡和头像框，红包单项保存也须保留原有装备。
                final JSONObject value = new JSONObject(previous.toString());
                for (String field : input.keySet()) value.put(field, input.get(field));
                upgradeSakuraSelection(value);
                final JSONObject result = effective(actor, value, true, input.keySet(), value.getString("bubbleId").equals(previous.getString("bubbleId")));
                value.put("updatedAt", now());
                if (stored == null) appearances.add(new JSONObject(value.toString()).put("oId", actor));
                else appearances.update(actor, value, "bubbleId", "frameId", "redPacketSkinId", "version", "updatedAt");
                return result;
            });
        } catch (ApiV3Exception e) {
            throw e;
        } catch (Exception e) {
            throw unavailable();
        }
    }

    /**
     * 仅在消息发送方的根事务中调用，以数据库中的设置生成外观快照。
     */
    public JSONObject snapshotInCurrentTransaction(String actor) throws RepositoryException {
        return snapshotInCurrentTransaction(actor, false);
    }

    public JSONObject snapshotInCurrentTransaction(String actor, boolean includeRedPacketSkin) throws RepositoryException {
        if (!users.hasTransactionBegun() || !appearances.hasTransactionBegun())
            throw new IllegalStateException("chat appearance snapshot transaction required");
        final JSONObject owner = users.getForUpdate(actor);
        if (owner == null || owner.optInt(UserExt.USER_STATUS, -1) != UserExt.USER_STATUS_C_VALID)
            throw ApiV3Requests.notFound();
        final JSONObject value = choice(actor);
        final JSONObject snapshot = effective(actor, value, includeRedPacketSkin, Set.of(), false);
        final JSONObject limited = limitedDisplay.display(actor, now(), true);
        for (final String field : limited.keySet()) snapshot.put(field, limited.get(field));
        return snapshot;
    }

    private static boolean paid(JSONObject value) {
        return ApiV3AppearanceCatalog.style("bubble", value.optString("bubbleId")) != null
                || ApiV3AppearanceCatalog.style("frame", value.optString("frameId")) != null
                || !"classic".equals(ApiV3AppearanceCatalog.redPacketSkin(value.opt("redPacketSkinId")));
    }

    private JSONObject effective(String actor, JSONObject value, boolean includeRedPacketSkin, Set<String> requested, boolean retainingBubble) throws RepositoryException {
        final boolean allowed = !ApiV3ChatAppearance.premium(value) || vip(actor);
        if (!allowed && requested.contains("bubbleId")) throw new ApiV3Exception(403, "membership_required", "该外观需要有效会员");
        final JSONObject result = ApiV3ChatAppearance.effective(value, allowed);
        if (includeRedPacketSkin) result.put("redPacketSkinId", ApiV3AppearanceCatalog.redPacketSkin(value.opt("redPacketSkinId")));
        custom(actor, value, result, requested.contains("bubbleId"), retainingBubble);
        return paid(result) ? shop.effective(actor, result, requested) : result;
    }

    private void custom(String actor, JSONObject value, JSONObject result, boolean equip, boolean retaining) throws RepositoryException {
        final String id = value.optString("bubbleId");
        if (!ApiV3BubbleStyle.customId(id)) return;
        final var published = bubbles.published(id, equip);
        if (published == null || equip && !retaining && !published.active() && !"points".equals(published.access())) {
            if (equip) throw new ApiV3Exception(409, "bubble_unavailable", "该气泡未发布或已下架");
            return;
        }
        final boolean allowed = switch (published.access()) {
            case "free" -> true;
            case "vip" -> vip(actor);
            case "points" -> shop.owns(actor, id, now());
            default -> false;
        };
        if (!allowed) {
            if (equip) throw new ApiV3Exception(403, "vip".equals(published.access()) ? "membership_required" : "appearance_required",
                    "vip".equals(published.access()) ? "该气泡需要有效会员" : "请先购买或续期该气泡");
            return;
        }
        result.put("bubbleId", id).put("bubbleRevision", published.revision()).put("bubbleStyle", published.style());
    }

    private JSONObject choice(String actor) throws RepositoryException {
        return selection(storedChoice(actor));
    }

    private JSONObject storedChoice(String actor) throws RepositoryException {
        final var rows = appearances.select("SELECT bubbleId,frameId,redPacketSkinId,version FROM `" + appearances.getName() + "` WHERE oId=? FOR UPDATE", actor);
        if (rows.size() > 1) throw unavailable();
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private static JSONObject selection(JSONObject stored) {
        if (stored == null) return ApiV3ChatAppearance.defaults().put("redPacketSkinId", "classic");
        final JSONObject result = ApiV3ChatAppearance.publicSnapshot(stored);
        result.put("redPacketSkinId", stored.optInt("version") == 1 ? ApiV3AppearanceCatalog.redPacketSkin(stored.opt("redPacketSkinId")) : "classic");
        upgradeSakuraSelection(result);
        if (stored.optInt("version") == 1 && ApiV3BubbleStyle.customId(stored.optString("bubbleId")))
            result.put("bubbleId", stored.getString("bubbleId"));
        return result;
    }

    /** 仅转换当前装备，既有商品权益和消息历史的旧样式标识保持原样。 */
    private static void upgradeSakuraSelection(JSONObject selection) {
        for (final String field : new String[]{"bubbleId", "frameId"}) {
            if (ApiV3AppearanceCatalog.LEGACY_SAKURA.equals(selection.optString(field))) {
                selection.put(field, ApiV3AppearanceCatalog.SAKURA_LETTER);
            }
        }
    }

    private boolean vip(String actor) throws RepositoryException {
        return hasActiveMembership(memberships, actor, now());
    }

    static boolean hasActiveMembership(MembershipRepository memberships, String actor, long time) throws RepositoryException {
        final var rows = memberships.select("SELECT state,expiresAt FROM `" + memberships.getName() + "` WHERE userId=? LIMIT 2 FOR UPDATE", actor);
        if (rows.size() > 1)
            throw unavailable();
        if (rows.isEmpty())
            return false;
        final var value = rows.getFirst();
        if (!(value.opt("state") instanceof Number state) || !(value.opt("expiresAt") instanceof Number expiry) || expiry.longValue() < 0)
            throw unavailable();
        return state.intValue() == 1 && (expiry.longValue() == 0 || expiry.longValue() > time);
    }

    private void authorize(JSONObject identity, String scope) throws RepositoryException {
        if (!actor(identity).equals(proofs.authorizeFirstPartyInCurrentTransaction(identity, scope).optString("oId")))
            throw ApiV3Requests.forbidden();
    }

    private Transaction begin() {
        if (requests.hasTransactionBegun())
            throw new IllegalStateException("chat appearance root required");
        return ApiV3Transactions.strict(requests.beginTransaction());
    }

    private static String actor(JSONObject identity) {
        final JSONObject user = identity == null ? null : identity.optJSONObject("user");
        final String actor = user == null ? "" : user.optString("oId");
        if (!actor.matches("[1-9][0-9]{0,18}"))
            throw ApiV3Requests.forbidden();
        return actor;
    }

    private static ApiV3Exception unavailable() {
        return new ApiV3Exception(503, "temporarily_unavailable", "聊天外观暂不可用");
    }
}
