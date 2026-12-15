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
import org.b3log.latke.util.Ids;
import org.b3log.symphony.model.Liveness;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.repository.CultivationDrawResultRepository;
import org.b3log.symphony.repository.CultivationPriceRepository;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.CultivationPortraitRepository;
import org.b3log.symphony.util.ArticlePublicationCaches;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ApiV3MutationStore;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Set;

@Service
public class CultivationService {
    private static final Set<String> PERSONAL_ACTIONS = Set.of(
            "refine", "synthesize", "use", "breakthrough", "autoheal", "hunt", "rubbing", "meditate", "formation-upgrade", "artifact-convert",
            "path-discipline", "path-oath", "path-refine", "recycle");
    private static final Set<String> EQUIPMENT_ACTIONS = Set.of("gear-buy", "gear-forge", "gear-reforge", "gear-equip", "gear-look", "gear-attune", "gear-engrave");
    private static final Set<String> PAID_ACTIONS = Set.of("gear-buy", "artifact-draw");
    private static final Set<String> ARTIFACT_ACTIONS = Set.of("artifact-draw", "artifact-designate");
    private static final int RECENT_LIMIT = 20;
    @Inject private ApiV3RequestRepository requests;
    @Inject private CultivationPlayerRepository players;
    @Inject private CultivationPortraitRepository portraits;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private CultivationWorldService world;
    @Inject private CultivationJourneyService journey;
    @Inject private CultivationEconomyService economy;
    @Inject private GameLivenessService gameLiveness;
    @Inject private CultivationPriceRepository prices;
    @Inject private CultivationDrawResultRepository drawResults;
    @Inject private PointtransferMgmtService points;
    @Inject private PointtransferRedcRepository transferIndex;
    @Inject private PointtransferRepository transfers;
    @Inject private UserRepository users;

    public JSONObject catalog(final JSONObject identity) throws Exception {
        final Transaction tx = ApiV3Transactions.strict(requests.beginTransaction());
        try {
            proofs.authorizePartnerInCurrentTransaction(identity, "profile.read");
            var quotes = new HashMap<String, JSONObject>();
            for (var row : prices.select("SELECT oId,price,revision FROM `" + prices.getName() + "`")) {
                quotes.put(row.getString("oId"), row);
            }
            final JSONObject catalog = CultivationRules.catalog().put("world", world.catalog())
                    .put("gear", CultivationEquipment.catalog(quotes)).put("journey", journey.catalog())
                    .put("petSpecialties", CultivationPetSpecialty.catalog()).put("artifacts", CultivationArtifacts.catalog());
            tx.commit();
            return catalog;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    /** 衣橱款式是单独的账号偏好。即使尚未进入洞府也可以设置。 */
    public JSONObject portraitStyle(final JSONObject identity) throws Exception {
        final Transaction tx = ApiV3Transactions.strict(requests.beginTransaction());
        try {
            final String actor = proofs.authorizePartnerInCurrentTransaction(identity, "profile.read").getString("oId");
            final JSONObject row = portraits.get(actor);
            final String variant = row == null ? "male" : row.getString("variant");
            if (!"male".equals(variant) && !"female".equals(variant)) {
                throw new IllegalStateException("修仙立绘款式数据异常");
            }
            tx.commit();
            return new JSONObject().put("variant", variant);
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public JSONObject setPortraitStyle(final JSONObject identity, final String key, final JSONObject input) throws Exception {
        CultivationEquipment.inputs(input, "variant");
        final String variant = ApiV3WriteInputs.string(input, "variant", 6, false);
        if (!"male".equals(variant) && !"female".equals(variant)) throw ApiV3WriteInputs.invalid();
        if (identity == null || identity.optJSONObject("user") == null) throw ApiV3Requests.forbidden();
        final String actor = identity.getJSONObject("user").getString("oId");
        final JSONObject style = new JSONObject().put("variant", variant);
        return ApiV3IdempotencyMgmtService.runAtomic(guarded(identity, "settings.write"), actor,
                "cultivation.portrait-style", key, style, () -> {
                    // 在已锁住本账号的事务内保存，回执只含本次确认的款式。
                    if (portraits.get(actor) == null) {
                        portraits.add(new JSONObject().put("oId", actor).put("variant", variant));
                    } else {
                        portraits.update(actor, style, "variant");
                    }
                    return new JSONObject().put("variant", variant);
                });
    }

    public JSONObject state(final JSONObject identity) throws Exception {
        return state(identity, false);
    }

    public JSONObject state(final JSONObject identity, final boolean expandedFaces) throws Exception {
        final Transaction tx = ApiV3Transactions.strict(requests.beginTransaction());
        try {
            final String actor = proofs.authorizePartnerInCurrentTransaction(identity, "profile.read").getString("oId");
            final long now = System.currentTimeMillis();
            final var arrival = settledPlayer(actor, now);
            final JSONObject player = arrival.player(), homePet = arrival.homePet();
            final JSONObject view = CultivationRules.view(player, now).put("world", world.view(actor, player, now, homePet))
                    .put("recent", player.getJSONArray("recent")).put("serverNow", now)
                    .put("artifacts", CultivationArtifacts.view(player, now))
                    .put("gear", CultivationEquipment.view(player, pointBalance(actor))).put("journey", journey.view(actor, player, now));
            save(actor, player);
            final JSONArray recent = view.getJSONArray("recent");
            for (int i = 0; i < recent.length(); i++) {
                CultivationRules.presentReceipt(recent.getJSONObject(i).getJSONObject("result"));
            }
            if (!expandedFaces) {
                CultivationEquipment.projectOriginalFaces(view.getJSONObject("gear"), view.getJSONObject("world").getJSONArray("nearby"));
            }
            tx.commit();
            return view;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    private record Arrival(JSONObject player, JSONObject homePet) {}

    /** 本人授权已经锁住用户行。首次进入与后续离线结算采用同一锁序。 */
    private Arrival settledPlayer(final String actor, final long now) throws Exception {
        JSONObject homePet = world.currentHomeCompanion(actor);
        final var rows = players.select("SELECT stateJson FROM `" + players.getName() + "` WHERE oId=? FOR UPDATE", actor);
        final JSONObject player;
        if (rows.isEmpty()) {
            player = CultivationRules.initial(now).put("recent", new JSONArray());
            players.add(new JSONObject().put("oId", actor).put("stateJson", player.toString()));
            economy.starter(actor, player, now);
        } else {
            player = new JSONObject(rows.getFirst().getString("stateJson"));
            CultivationRules.migrateEconomy(player);
            CultivationRules.restoreRealmDates(player);
            if (CultivationArtifacts.needsDrawMigration(player)) restoreDailyDraws(actor, player, now);
        }
        final long last = player.getLong("lastAt");
        final long end = Math.min(now, last + CultivationRules.DAY);
        final long occupied = world.settleBoss(actor, player, now);
        boolean changedHome = world.settleExpedition(actor, player, Math.max(last, occupied), end, now, homePet,
                at -> settleHunt(actor, player, at));
        settleHunt(actor, player, end);
        // 一次离线最多 24 个有效小时；未结算的间隔不带入下一次读取。
        player.put("lastAt", Math.max(last, now));
        changedHome |= world.settle(actor, player, now);
        // 本批离线事件和首领回执完全结清后，才把最新家园养成用于下一段行程。
        if (changedHome) homePet = world.currentHomeCompanion(actor);
        if (CultivationExpedition.companion(player) != null) player.getJSONObject("expedition").put("companion", homePet);
        journey.settle(actor, player);
        return new Arrival(player, homePet);
    }

    private void restoreDailyDraws(String actor, JSONObject player, long now) throws RepositoryException {
        final long start = CultivationArtifacts.dayStart(now);
        // 旧计数只有全周合计。用同一账号今天已提交的原始扣分记录继承今日用量。
        final var rows = transfers.select("SELECT COUNT(*) AS draws FROM `" + transfers.getName() + "`"
                + " WHERE sourceScene=? AND type=? AND toId=? AND fromId=? AND sum>0 AND time>=? AND time<=?",
                CultivationArtifacts.DRAW_SCENE, Pointtransfer.TRANSFER_TYPE_C_CULTIVATION_PURCHASE,
                Pointtransfer.ID_C_SYS, actor, start, now);
        CultivationArtifacts.restoreDrawsToday(player, start, rows.getFirst().getLong("draws"));
    }

    private void settleHunt(String actor, JSONObject player, long now) throws RepositoryException {
        final JSONObject settlement = CultivationRules.settle(player, now);
        var rewards = settlement.optJSONObject("rewards");
        if (rewards == null) return;
        int hours = settlement.getInt("encounters");
        var collected = rewards.getJSONObject("reagents");
        if (hours == 0 && collected.isEmpty()) return;
        String message = hours > 0 ? "巡猎积累 " + hours + " 小时基础物资，发现 " + settlement.getInt("herbVeins") + " 处药脉" : "";
        if (!collected.isEmpty()) {
            if (!message.isEmpty()) message += "，";
            message += "在" + CultivationRules.mapName(rewards.getInt("reagentRealm")) + "采得灵露 " + collected.optInt("dew");
            if (collected.has("grit")) message += "、灵砂 " + collected.getInt("grit");
        }
        settlement.put("at", now).put("message", message);
        economy.hunt(actor, rewards, now);
        record(player, settlement);
    }

    private void save(final String actor, final JSONObject player) throws RepositoryException {
        players.update(actor, new JSONObject().put("stateJson", player.toString()), "stateJson");
    }

    public JSONObject command(final JSONObject identity, final String action, final String key, final JSONObject input)
            throws Exception {
        if (!PERSONAL_ACTIONS.contains(action) && !world.supports(action) && !EQUIPMENT_ACTIONS.contains(action)
                && !ARTIFACT_ACTIONS.contains(action) && !journey.supports(action))
            throw ApiV3Requests.notFound();
        if (PERSONAL_ACTIONS.contains(action) && !action.equals("recycle")) validatePersonalInput(action, input);
        if (identity == null || identity.optJSONObject("user") == null) throw ApiV3Requests.forbidden();
        final String actor = identity.getJSONObject("user").getString("oId");
        if (PAID_ACTIONS.contains(action)) {
            return points.executeWithTransferLocks(actor, List.of(Pointtransfer.ID_C_SYS), () -> {
                try (var boundary = ArticlePublicationCaches.open(requests::hasTransactionBegun)) {
                    return execute(identity, actor, action, key, input);
                }
            });
        }
        return execute(identity, actor, action, key, input);
    }

    public JSONObject paidReceipt(final JSONObject identity, final String action, final String key) throws Exception {
        boolean coinPurchase = CultivationSupplies.PURCHASE.equals(action) || CultivationAtelierService.PURCHASES.contains(action);
        final boolean hasNoPointTransfer = coinPurchase || action.equals("recycle")
                || action.equals("guild-craft") || action.equals("guild-contribute") || action.equals("guild-publish");
        if (!PAID_ACTIONS.contains(action) && !hasNoPointTransfer) throw ApiV3Requests.notFound();
        if (identity == null || identity.optJSONObject("user") == null) throw ApiV3Requests.forbidden();
        final String actor = identity.getJSONObject("user").getString("oId");
        if (hasNoPointTransfer) return readReceipt(identity, actor, action, key);
        return points.executeWithTransferLocks(actor, List.of(Pointtransfer.ID_C_SYS), () -> readReceipt(identity, actor, action, key));
    }

    private JSONObject readReceipt(JSONObject identity, String actor, String action, String key) throws Exception {
        final JSONObject original = ApiV3IdempotencyMgmtService.readCommitted(guarded(identity, "profile.read"),
                actor, "cultivation." + action, key);
        if (original == null) return new JSONObject().put("status", "not_found");
        if (!action.equals(original.getString("action"))) throw new IllegalStateException("Unexpected receipt action");
        return new JSONObject().put("status", "completed").put("receipt", original);
    }

    private JSONObject execute(JSONObject identity, String actor, String action, String key, JSONObject input) throws Exception {
        final JSONObject receipt = ApiV3IdempotencyMgmtService.runAtomic(guarded(identity, "settings.write"), actor, "cultivation." + action, key, input, () -> {
            final long now = System.currentTimeMillis();
            final var arrival = settledPlayer(actor, now);
            final JSONObject player = arrival.player(), homePet = arrival.homePet();
            final JSONObject result;
            try {
                if (action.equals("hunt")) result = world.configureExpedition(actor, player, input, now, homePet);
                else if (action.equals("gear-buy")) result = buy(actor, player, input, now);
                else if (action.equals("artifact-draw")) result = drawArtifact(actor, player, input, now);
                else if (action.equals("artifact-designate")) result = CultivationMirror.designate(player, input, now);
                else if (EQUIPMENT_ACTIONS.contains(action)) result = CultivationEquipment.command(player, action, input);
                else if (journey.supports(action)) result = journey.command(actor, player, action, input, now);
                else if (world.supports(action)) result = world.command(actor, player, action, input, now, homePet);
                else result = CultivationRules.command(player, action, input, now);
            } catch (final IllegalArgumentException conflict) {
                throw new ApiV3Exception(409, "cultivation_unavailable", conflict.getMessage());
            }
            result.put("action", action).put("at", result.optLong("at", now));
            economy.command(actor, action, player, result, now);
            record(player, result);
            save(actor, player);
            if (earnsLiveness(action, result)) {
                gameLiveness.record(actor, Liveness.GameKind.CULTIVATION, result.getLong("at"));
            }
            return result;
        });
        return CultivationRules.presentReceipt(receipt);
    }

    /** 只看本次成功的主动指令。补算巡猎、切换状态、宗谱补录和无奖励探索不计。 */
    static boolean earnsLiveness(String action, JSONObject result) {
        return switch (action) {
            case "explore" -> result.optBoolean("rewarded");
            case "refine", "guild-craft", "guild-contribute" -> true;
            default -> false;
        };
    }

    private long pointBalance(String actor) throws RepositoryException {
        var row = users.select("SELECT userPoint FROM `" + users.getName() + "` WHERE oId=? FOR UPDATE", actor);
        if (row.size() != 1) throw ApiV3Requests.forbidden();
        return row.getFirst().getLong("userPoint");
    }

    /** 用户行及报价行均已加锁；积分、流水索引、永久持有、回执在同一事务中生效。 */
    private JSONObject buy(String actor, JSONObject player, JSONObject input, long now) throws Exception {
        CultivationEquipment.inputs(input, "item", "revision", "price");
        var item = CultivationEquipment.item(ApiV3WriteInputs.string(input, "item", 32, false));
        int revision = ApiV3WriteInputs.integer(input, "revision", -1, 1, Integer.MAX_VALUE);
        int confirmedPrice = ApiV3WriteInputs.integer(input, "price", -1, 1, Integer.MAX_VALUE);
        CultivationEquipment.requirePurchasable(player, item);
        var rows = prices.select("SELECT price,revision FROM `" + prices.getName() + "` WHERE oId=? FOR UPDATE", item.id);
        if (rows.size() != 1 || rows.getFirst().getInt("price") < 1) throw new IllegalStateException("修仙坊市缺少有效报价");
        var quote = rows.getFirst();
        if (quote.getInt("revision") != revision || quote.getInt("price") != confirmedPrice) throw new ApiV3Exception(409, "quote_changed", "价格已更新，请重新确认");
        int price = quote.getInt("price");
        String purchase = Ids.genTimeMillisId();
        String transfer = spendPoints(actor, price, "修仙坊市兑换" + item.name, "cultivation.gear-buy", purchase, now);
        CultivationEquipment.grantPurchase(player, item);
        return new JSONObject().put("item", item.id).put("paidPoints", price).put("transferId", transfer).put("id", purchase)
                .put("revision", revision).put("message", "已花费 " + price + " 社区积分永久兑换" + item.name);
    }

    private JSONObject drawArtifact(String actor, JSONObject player, JSONObject input, long now) throws Exception {
        var target = CultivationArtifacts.target(input);
        var result = CultivationArtifacts.draw(player, target, now);
        String transferId = spendPoints(actor, CultivationArtifacts.PRICE, "修仙神器抽取·" + target.title,
                CultivationArtifacts.DRAW_SCENE, Ids.genTimeMillisId(), now);
        drawResults.add(new JSONObject().put("oId", transferId).put("artifact", target.id)
                .put("won", result.getBoolean("won") ? 1 : 0));
        return result.put("transferId", transferId);
    }

    private String spendPoints(String actor, int amount, String description, String scene, String ref, long now) throws Exception {
        if (pointBalance(actor) < amount) throw new ApiV3Exception(409, "insufficient_points", "社区积分不足");
        String transfer = points.transferInCurrentTransaction(actor, Pointtransfer.ID_C_SYS,
                Pointtransfer.TRANSFER_TYPE_C_CULTIVATION_PURCHASE, amount, description,
                now, "", new PointtransferSource("", "", scene, ref), false);
        if (transfer == null || transfer.isEmpty()) throw new IllegalStateException("修仙积分消费未完成");
        for (String account : List.of(actor, Pointtransfer.ID_C_SYS))
            transferIndex.add(new JSONObject().put("oId", Ids.genTimeMillisId()).put("userId", account).put("rawId", transfer));
        return transfer;
    }

    private static void record(final JSONObject player, final JSONObject receipt) {
        // 批次明细留在原回执，手记只保留摘要。
        final JSONObject summary = "recycle".equals(receipt.getString("action"))
                ? new JSONObject(receipt, new String[]{"action", "at", "realm", "stones", "message"}) : receipt;
        final JSONArray recent = new JSONArray().put(new JSONObject()
                .put("at", receipt.getLong("at")).put("action", receipt.getString("action")).put("result", summary));
        final JSONArray previous = player.getJSONArray("recent");
        for (int i = 0; i < Math.min(previous.length(), RECENT_LIMIT - 1); i++) recent.put(previous.get(i));
        player.put("recent", recent);
    }

    /** 拒绝把客户端推算的修为、材料数量或成功率作为命令的一部分。 */
    private static void validatePersonalInput(final String action, final JSONObject input) {
        if (action.startsWith("path-")) {
            final String field = switch (action) {
                case "path-discipline" -> "discipline";
                case "path-oath" -> "oath";
                case "path-refine" -> "level";
                default -> throw ApiV3Requests.notFound();
            };
            if (!input.keySet().equals(Set.of(field))) throw ApiV3WriteInputs.invalid();
            if (field.equals("level")) ApiV3WriteInputs.integer(input, field, -1, 2, 4);
            else if (!CultivationPath.valid(field, ApiV3WriteInputs.string(input, field, 12, false))) throw ApiV3WriteInputs.invalid();
            return;
        }
        final Set<String> required = switch (action) {
            case "refine", "use" -> Set.of("pill", "grade");
            case "artifact-convert" -> Set.of("realm", "pill", "grade");
            case "synthesize" -> Set.of("grade");
            case "rubbing" -> Set.of("realm", "ink");
            case "autoheal" -> Set.of("grade", "threshold");
            case "hunt", "meditate" -> Set.of("active");
            case "formation-upgrade" -> Set.of("level", "cost");
            case "breakthrough" -> input.has("guard") ? Set.of("guard", "grade") : Set.of();
            default -> throw ApiV3Requests.notFound();
        };
        for (String field : input.keySet()) {
            if ("formation-upgrade".equals(action) && "ascended".equals(field)) {
                ApiV3WriteInputs.bool(input, "ascended", false);
                continue;
            }
            if ("refine".equals(action) && "recipe".equals(field) && "regional".equals(input.opt(field))) continue;
            if ("hunt".equals(action) && Set.of("region", "path", "petId", "feed", "preferHerbs", "suppliesOnlyWhenRewarded").contains(field)) continue;
            if (!"realm".equals(field) && !required.contains(field)) throw ApiV3WriteInputs.invalid();
        }
        if (!input.keySet().containsAll(required)) throw ApiV3WriteInputs.invalid();
        if (input.has("realm")) ApiV3WriteInputs.integer(input, "realm", -1, 0, 8);
        if (input.has("grade")) {
            int maximum = switch (action) {
                case "synthesize" -> 2;
                case "refine", "artifact-convert" -> 3;
                default -> 4;
            };
            ApiV3WriteInputs.integer(input, "grade", -1, "artifact-convert".equals(action) ? 2 : 0, maximum);
        }
        if (input.has("level")) ApiV3WriteInputs.integer(input, "level", -1, 1, 9);
        if (input.has("cost")) ApiV3WriteInputs.integer(input, "cost", -1, 1, Integer.MAX_VALUE);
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
    private ApiV3MutationStore guarded(final JSONObject identity, final String scope) {
        return new ApiV3MutationStore() {
            public boolean hasTransactionBegun() { return requests.hasTransactionBegun(); }
            public Transaction beginTransaction() { return ApiV3Transactions.strict(requests.beginTransaction()); }
            public JSONObject getForUpdate(final String id) throws RepositoryException {
                proofs.authorizePartnerInCurrentTransaction(identity, scope);
                return requests.getForUpdate(id);
            }
            public String add(final JSONObject row) throws RepositoryException { return requests.add(row); }
            public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                requests.update(id, row, fields);
            }
        };
    }
}
