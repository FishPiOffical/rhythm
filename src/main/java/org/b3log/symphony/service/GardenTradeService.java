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
import org.b3log.latke.util.Ids;
import org.b3log.symphony.model.Liveness;
import org.b3log.symphony.repository.GameTradeRepository;
import org.b3log.symphony.repository.GameWalletLedgerRepository;
import org.b3log.symphony.repository.PetAccountRepository;
import org.b3log.symphony.repository.PetActivityRepository;
import org.b3log.symphony.repository.PetInventoryRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3PetExploration;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 采集委托托管游园币，集市托管实物。两者都在游园命令的账号锁、幂等和根事务内完成。 */
@Service
public class GardenTradeService {
    private static final String COMMISSION = "commission";
    private static final String MARKET = "market";
    private static final long DELIVERY_MS = 2 * 60 * 60_000L;
    private static final int PAGE_SIZE = 12;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Inject private GameTradeRepository trades;
    @Inject private GameWalletLedgerRepository ledger;
    @Inject private GameWalletService wallet;
    @Inject private GameLivenessService gameLiveness;
    @Inject private UserRepository users;
    @Inject private PetAccountRepository accounts;
    @Inject private PetInventoryRepository inventory;
    @Inject private PetActivityRepository activities;

    private record Material(String id, int fee, int min, int max) {
        ApiV3PetExploration.Exploration place() {
            return ApiV3PetExploration.PLACES.stream().filter(p -> p.itemId().equals(id)).findFirst().orElseThrow();
        }

        JSONObject describe(final int quantity) {
            return new JSONObject().put("id", id).put("name", ApiV3PetExploration.item(id).name())
                    .put("place", place().name()).put("quantity", quantity)
                    .put("fee", fee).put("min", min).put("max", max);
        }
    }

    private static final List<Material> MATERIALS = List.of(
            new Material("reed", 100, 20, 60),
            new Material("forest-seed", 200, 30, 120),
            new Material("sea-shell", 200, 30, 120));

    private static Material material(final String id) {
        return MATERIALS.stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow(ApiV3WriteInputs::invalid);
    }

    private String table() {
        return "`" + trades.getName() + "`";
    }

    private boolean hasPet(final String user, final boolean lock) throws RepositoryException {
        return !accounts.select("SELECT oId FROM `" + accounts.getName() + "` WHERE oId=?" + (lock ? " FOR UPDATE" : ""), user).isEmpty();
    }

    private void requirePet(final String user) throws RepositoryException {
        if (!hasPet(user, true)) throw conflict("请先在宠物家园领养宠物");
    }

    private void lockOwner(final String owner) throws RepositoryException {
        final var rows = users.select("SELECT userStatus FROM `" + users.getName() + "` WHERE oId=? FOR UPDATE", owner);
        if (rows.size() != 1 || rows.getFirst().getInt("userStatus") != 0) throw conflict("对方账号暂时无法交易");
        requirePet(owner);
    }

    private void transferItem(final String user, final String id, final int delta, final long now) throws RepositoryException {
        final var rows = inventory.select("SELECT oId,quantity FROM `" + inventory.getName()
                + "` WHERE userId=? AND itemId=? FOR UPDATE", user, id);
        final int previous = rows.isEmpty() ? 0 : rows.getFirst().getInt("quantity");
        if (rows.size() > 1 || previous < 0) throw new IllegalStateException("宠物背包数据异常");
        final int next = Math.addExact(previous, delta);
        if (next < 0) throw conflict("背包里的材料不足，请先补齐");
        final var update = new JSONObject().put("quantity", next).put("updatedAt", now);
        if (rows.isEmpty()) {
            inventory.add(update.put("oId", user + ":" + id).put("userId", user).put("itemId", id));
        } else {
            inventory.update(rows.getFirst().getString("oId"), update, "quantity", "updatedAt");
        }
    }

    // 整单只取一次手续费；集市向上取整，委托固定抽两成。
    private static int payout(final JSONObject row) {
        return row.getInt("price") * (COMMISSION.equals(row.getString("kind")) ? 8 : 9) / 10;
    }

    private static long deadline(final JSONObject row) {
        return "accepted".equals(row.getString("state")) ? Math.addExact(row.getLong("acceptedAt"), DELIVERY_MS) : 0L;
    }

    /** 接单后须完成并领取本次探索。一次仅能接一单，先前已领取的探索和在途探索都不能用来交付。 */
    private boolean collected(final JSONObject row, final long now) throws RepositoryException {
        if (now >= deadline(row)) return false;
        final String entry = material(row.getString("itemId")).place().id();
        return !activities.select("SELECT oId FROM `" + activities.getName()
                        + "` WHERE userId=? AND kind='outing' AND entryId=? AND startedAt>=?"
                        + " AND claimedAt>=endsAt AND claimedAt<=? AND claimedAt>0 LIMIT 1",
                row.getString("peerId"), entry, row.getLong("acceptedAt"), now).isEmpty();
    }

    private JSONObject view(final String actor, final JSONObject row, final Map<String, Integer> stock,
                            final long now) throws RepositoryException {
        final String item = row.getString("itemId");
        final boolean assigned = actor.equals(row.getString("peerId"));
        final boolean ready = assigned && "accepted".equals(row.getString("state"))
                && stock.getOrDefault(item, 0) >= row.getInt("quantity") && collected(row, now);
        return new JSONObject().put("id", row.getString("oId")).put("itemId", item)
                .put("price", row.getInt("price")).put("payout", payout(row)).put("quantity", row.getInt("quantity"))
                .put("state", row.getString("state")).put("mine", actor.equals(row.getString("ownerId")))
                .put("assigned", assigned).put("ready", ready).put("expiresAt", deadline(row));
    }

    public JSONObject state(final String actor, final String section, final int page, final long now) throws Exception {
        if (!Set.of(COMMISSION, MARKET).contains(section) || page < 1) throw ApiV3WriteInputs.invalid();
        final var stock = new HashMap<String, Integer>();
        for (final var row : inventory.select("SELECT itemId,quantity FROM `" + inventory.getName() + "` WHERE userId=?", actor)) {
            stock.put(row.getString("itemId"), row.getInt("quantity"));
        }
        final var materials = new JSONArray();
        for (final var item : MATERIALS) materials.put(item.describe(stock.getOrDefault(item.id(), 0)));
        final var result = new JSONObject().put("hasPet", hasPet(actor, false)).put("materials", materials);
        final var orders = new JSONArray();
        final var mine = new JSONArray();
        final long cutoff = COMMISSION.equals(section) ? visibleUntil(actor, now) : now;
        final String open = " FROM " + table() + " WHERE kind=? AND state='open' AND ownerId<>? AND createdAt<=?";
        final long total = trades.select("SELECT COUNT(*) AS n" + open, section, actor, cutoff).getFirst().getLong("n");
        final int pages = Math.toIntExact((total + PAGE_SIZE - 1) / PAGE_SIZE);
        final int current = Math.min(page, Math.max(1, pages));
        for (final var row : trades.select("SELECT *" + open + " ORDER BY createdAt DESC,oId DESC LIMIT ? OFFSET ?",
                section, actor, cutoff, PAGE_SIZE, (current - 1L) * PAGE_SIZE)) {
            orders.put(view(actor, row, stock, now));
        }
        final String personal = "SELECT * FROM " + table() + " WHERE kind=? AND (ownerId=? OR peerId=?)";
        for (final var row : trades.select(personal + " AND state IN ('open','accepted') ORDER BY createdAt DESC,oId DESC",
                section, actor, actor)) mine.put(view(actor, row, stock, now));
        for (final var row : trades.select(personal + " AND state IN ('done','cancelled') ORDER BY closedAt DESC,oId DESC LIMIT 10",
                section, actor, actor)) mine.put(view(actor, row, stock, now));
        if (COMMISSION.equals(section)) {
            final Quota q = quota(actor, now, false);
            result.put("doneToday", q.today()).put("earnedWeek", q.week());
        }
        return result.put("orders", orders).put("mine", mine).put("page", current).put("pageCount", pages);
    }

    private static long dayStart(final long now) {
        return Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate().atStartOfDay(ZONE).toInstant().toEpochMilli();
    }

    // 仅统计过去七个完整自然日的三种玩法收入，不按可临时转出的余额划分优先资格。
    private long visibleUntil(final String actor, final long now) throws RepositoryException {
        final long end = dayStart(now);
        final long earnings = ledger.select("SELECT COALESCE(SUM(coinDelta),0) AS total FROM `" + ledger.getName()
                        + "` WHERE userId=? AND createdAt>=? AND createdAt<? AND coinDelta>0"
                        + " AND operation IN ('pet-work','partner-income','parking-income')",
                actor, end - 7L * 86_400_000, end).getFirst().getLong("total");
        return earnings < 1_200 ? now : now - 5 * 60_000L;
    }

    private record Quota(int today, int week) { }

    private Quota quota(final String actor, final long now, final boolean lock) throws RepositoryException {
        final long start = dayStart(now);
        final long monday = Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(ZONE).toInstant().toEpochMilli();
        final var rows = trades.select("SELECT kind,price,closedAt FROM " + table()
                + " WHERE peerId=? AND kind='commission' AND state='done' AND closedAt>=?"
                + (lock ? " FOR UPDATE" : ""), actor, monday);
        int today = 0, week = 0;
        for (final var row : rows) {
            if (row.getLong("closedAt") > now) throw conflict("订单时间正在校准，请稍后重试");
            if (row.getLong("closedAt") >= start) today++;
            week += payout(row);
        }
        return new Quota(today, week);
    }

    private void checkLimit(final String actor, final JSONObject row, final long now) throws RepositoryException {
        final Quota q = quota(actor, now, true);
        if (q.today() >= 3) throw conflict("今天已完成 3 笔委托");
        if (q.week() + payout(row) > 1_200) throw conflict("此单会超过本周 1200 币的委托收入上限");
        final String owner = row.getString("ownerId");
        if (!trades.select("SELECT oId FROM " + table() + " WHERE kind='commission' AND state='done' AND closedAt>=?"
                        + " AND ((ownerId=? AND peerId=?) OR (ownerId=? AND peerId=?)) LIMIT 1 FOR UPDATE",
                dayStart(now), actor, owner, owner, actor).isEmpty()) throw conflict("同一对玩家每天只能完成一笔委托");
    }

    public JSONObject apply(final String actor, final String action, final JSONObject input, final long now) throws Exception {
        if (!trades.hasTransactionBegun()) throw new IllegalStateException("游园交易必须在账号事务中执行");
        final Set<String> fields = switch (action) {
            case "commission-post" -> Set.of("itemId", "price");
            case "market-post" -> Set.of("itemId", "quantity", "unitPrice");
            case "commission-accept", "market-buy" -> Set.of("id", "price");
            case "commission-deliver", "commission-cancel", "market-cancel" -> Set.of("id");
            default -> throw ApiV3WriteInputs.invalid();
        };
        if (!input.keySet().equals(fields)) throw ApiV3WriteInputs.invalid();
        final String kind = action.startsWith("commission-") ? COMMISSION : MARKET;
        if (action.endsWith("-post")) return post(actor, kind, input, now);

        final String id = ApiV3WriteInputs.string(input, "id", 19, false);
        if (!id.matches("[1-9][0-9]{0,18}")) throw ApiV3WriteInputs.invalid();
        final var matches = trades.select("SELECT * FROM " + table() + " WHERE oId=? AND kind=? FOR UPDATE", id, kind);
        if (matches.isEmpty()) throw ApiV3Requests.notFound();
        final var row = matches.getFirst();
        final String owner = row.getString("ownerId");
        final boolean accepted = "accepted".equals(row.getString("state"));
        if (!accepted && !"open".equals(row.getString("state"))) throw conflict("此订单已结束，请刷新");
        if (now < Math.max(row.getLong("createdAt"), row.getLong("acceptedAt"))) throw conflict("订单时间正在校准，请稍后重试");
        if (action.endsWith("-cancel")) {
            cancel(actor, row, now);
        } else {
            if (actor.equals(owner)) throw conflict("不能与自己交易");
            if (action.equals("commission-deliver")) {
                if (!accepted || !actor.equals(row.getString("peerId"))) throw ApiV3Requests.forbidden();
            } else {
                if (accepted) throw conflict("这笔委托已被接走");
                checkPrice(input, row.getInt("price"));
            }
            lockOwner(owner);
            requirePet(actor);
            switch (action) {
                case "commission-accept" -> accept(actor, row, now);
                case "commission-deliver" -> deliver(actor, row, now);
                case "market-buy" -> buy(actor, row, now);
                default -> throw ApiV3WriteInputs.invalid();
            }
        }
        trades.update(id, row, "state", "peerId", "acceptedAt", "closedAt");
        if ("commission-deliver".equals(action)) gameLiveness.record(actor, Liveness.GameKind.COMMISSION, now);
        return new JSONObject().put("id", id);
    }

    private JSONObject post(final String actor, final String kind, final JSONObject input, final long now) throws Exception {
        final Material item = material(ApiV3WriteInputs.string(input, "itemId", 24, false));
        requirePet(actor);
        if (trades.select("SELECT oId FROM " + table()
                + " WHERE ownerId=? AND kind=? AND state IN ('open','accepted') LIMIT 5 FOR UPDATE",
                actor, kind).size() >= 5) throw conflict("同一类型最多同时发布 5 单");
        final String id = Ids.genTimeMillisId();
        final int quantity, price;
        if (COMMISSION.equals(kind)) {
            quantity = 2;
            price = item.fee();
            checkPrice(input, price);
            wallet.change(actor, -price, "commission-post", id, now);
        } else {
            quantity = ApiV3WriteInputs.integer(input, "quantity", 0, 1, 10);
            price = quantity * ApiV3WriteInputs.integer(input, "unitPrice", 0, item.min(), item.max());
            transferItem(actor, item.id(), -quantity, now);
        }
        trades.add(new JSONObject().put("oId", id).put("kind", kind).put("ownerId", actor).put("peerId", "")
                .put("itemId", item.id()).put("quantity", quantity).put("price", price).put("state", "open")
                .put("createdAt", now).put("acceptedAt", 0L).put("closedAt", 0L));
        return new JSONObject().put("id", id);
    }

    private void accept(final String actor, final JSONObject row, final long now) throws RepositoryException {
        if (row.getLong("createdAt") > visibleUntil(actor, now)) throw conflict("还在低收入玩家优先接单期");
        if (!trades.select("SELECT oId FROM " + table()
                + " WHERE peerId=? AND kind='commission' AND state='accepted' LIMIT 1 FOR UPDATE", actor).isEmpty())
            throw conflict("请先完成或放弃已接的委托");
        checkLimit(actor, row, now);
        row.put("peerId", actor).put("acceptedAt", now).put("state", "accepted");
    }

    private void deliver(final String actor, final JSONObject row, final long now) throws RepositoryException {
        if (now >= deadline(row)) throw conflict("委托超时，请取消退款");
        if (!collected(row, now)) throw conflict("请在接单后完成对应的宠物探索并领取成果");
        checkLimit(actor, row, now);
        final String item = row.getString("itemId");
        transferItem(actor, item, -row.getInt("quantity"), now);
        transferItem(row.getString("ownerId"), item, row.getInt("quantity"), now);
        wallet.change(actor, payout(row), "commission-deliver", row.getString("oId"), now);
        row.put("state", "done").put("closedAt", now);
    }

    private void buy(final String actor, final JSONObject row, final long now) throws RepositoryException {
        final String id = row.getString("oId");
        wallet.change(actor, -row.getInt("price"), "market-buy", id, now);
        wallet.change(row.getString("ownerId"), payout(row), "market-sell", id, now);
        transferItem(actor, row.getString("itemId"), row.getInt("quantity"), now);
        row.put("state", "done").put("peerId", actor).put("closedAt", now);
    }

    private void cancel(final String actor, final JSONObject row, final long now) throws RepositoryException {
        final String owner = row.getString("ownerId");
        final boolean assigned = actor.equals(row.getString("peerId"));
        if (!owner.equals(actor) && !assigned) throw ApiV3Requests.forbidden();
        if (!assigned && now < deadline(row)) throw conflict("采集中，委托到期前仅接单者能放弃");
        // 不依赖对方仍在游戏中。发布者可在超时后自行取回，接单者也可放弃。
        if (assigned) users.select("SELECT oId FROM `" + users.getName() + "` WHERE oId=? FOR UPDATE", owner);
        if (COMMISSION.equals(row.getString("kind"))) {
            wallet.change(owner, row.getInt("price"), "commission-refund", row.getString("oId"), now);
        } else {
            requirePet(owner);
            transferItem(owner, row.getString("itemId"), row.getInt("quantity"), now);
        }
        row.put("state", "cancelled").put("closedAt", now);
    }

    private static void checkPrice(final JSONObject input, final int price) {
        if (ApiV3WriteInputs.integer(input, "price", 0, 1, 1200) != price) throw conflict("交易报价已变化，请刷新");
    }

    private static ApiV3Exception conflict(final String message) {
        return new ApiV3Exception(409, "garden_trade_conflict", message);
    }
}
