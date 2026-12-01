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
import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONObject;

import java.time.Instant;

public final class CultivationSuppliesTest {
    private static final long MIDNIGHT = Instant.parse("2026-12-01T16:00:00Z").toEpochMilli();

    private static final class Wallet extends GameWalletService {
        private long coins = 540;
        private int charges;

        @Override public void open(String actor) { }
        @Override public void change(String actor, int delta, String operation, String reference, long now) {
            check(actor.equals("traveler") && operation.equals("supply-buy") && delta < 0, "使用本人游园币钱包");
            check(reference.startsWith(CultivationWorld.rewardDate(now) + "/"), "流水含实际采购日、商品");
            if (coins + delta < 0) throw new ApiV3Exception(409, "not_enough_coins", "游园币不足");
            coins += delta;
            charges++;
        }
    }

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }

    private static JSONObject quote(JSONObject p, String id, Wallet wallet, long now) {
        var shop = CultivationSupplies.view(p, wallet.coins, now);
        for (var entry : shop.getJSONArray("items")) {
            var item = (JSONObject) entry;
            if (id.equals(item.getString("id"))) {
                return new JSONObject(shop, new String[]{"date", "realm"}).put("item", id).put("price", item.getInt("price"));
            }
        }
        throw new AssertionError("商品缺失 " + id);
    }

    private static void reject(Wallet wallet, JSONObject player, JSONObject quote, long now, String code)
            throws RepositoryException {
        String original = player.toString();
        long coins = wallet.coins;
        try {
            CultivationSupplies.buy(wallet, "traveler", player, quote, now);
            throw new AssertionError("不应成交");
        } catch (ApiV3Exception expected) {
            check(expected.code.equals(code) && wallet.coins == coins && original.equals(player.toString()), "拒绝时保留余额与原库存 " + code);
        }
    }

    public static void main(String[] args) throws Exception {
        var player = CultivationRules.initial(MIDNIGHT - 1);
        player.remove("food");
        player.put("realm", 2);
        CultivationRules.migrateEconomy(player);
        var wallet = new Wallet();
        long today = MIDNIGHT - 1;
        var food = quote(player, "food", wallet, today);
        var heal = quote(player, "heal", wallet, today);
        var ward = quote(player, "ward", wallet, today);
        check(food.getString("date").equals("2026-12-01") && !player.has("supplyPurchases"), "旧角色第一次打开不会登记限购");
        reject(wallet, player, new JSONObject(food.toString()).put("price", 121), today, "quote_changed");
        reject(wallet, player, new JSONObject(food.toString()).put("realm", 1), today, "quote_changed");

        var first = CultivationSupplies.buy(wallet, "traveler", player, food, today);
        check(first.getInt("amount") == 3 && first.getInt("paidCoins") == 120 && !first.has("grade")
                && player.getLong("food") == 3, "兽粮三份一次入原库存");
        reject(wallet, player, food, today, "supply_limit");
        var healReceipt = CultivationSupplies.buy(wallet, "traveler", player, heal, today);
        var wardReceipt = CultivationSupplies.buy(wallet, "traveler", player, ward, today);
        check(wallet.coins == 0 && wallet.charges == 3 && healReceipt.getInt("grade") == 0
                && wardReceipt.getInt("paidCoins") == 240, "三种报价实扣共540游园币");
        check(player.getJSONObject("stacks").getLong("2/heal/0") == 1
                && player.getJSONObject("stacks").getLong("2/ward/0") == 1, "药品按本人境界加入下品丹药原栈");
        CultivationRules.command(player, "use", new JSONObject().put("pill", "ward").put("grade", 0), today);
        check(player.getInt("wardPercent") == 10 && !player.getJSONObject("stacks").has("2/ward/0"), "购买的金甲丹可交既有使用入口");
        for (var row : CultivationSupplies.view(player, wallet.coins, today).getJSONArray("items"))
            check(((JSONObject)row).getInt("remaining") == 0, "服药后当天限购仍保留");

        var restored = new JSONObject(player.toString()).put("realm", 3);
        reject(wallet, restored, heal, today, "quote_changed");
        reject(wallet, restored, quote(restored, "heal", wallet, today), today, "supply_limit");
        reject(wallet, restored, food, MIDNIGHT, "quote_changed");
        for (var row : CultivationSupplies.view(restored, wallet.coins, MIDNIGHT).getJSONArray("items"))
            check(((JSONObject)row).getInt("remaining") == 1, "北京时间零点恢复各商品次数");
        var fresh = quote(restored, "heal", wallet, MIDNIGHT);
        reject(wallet, restored, fresh, MIDNIGHT, "not_enough_coins");
        wallet.coins = 180;
        var next = CultivationSupplies.buy(wallet, "traveler", restored, fresh, MIDNIGHT);
        check(next.getInt("realm") == 3 && next.getString("date").equals("2026-12-02")
                && restored.getJSONObject("stacks").getLong("3/heal/0") == 1
                && restored.getJSONObject("stacks").getLong("2/heal/0") == 1, "次日新报价仅发新境阶");
        System.out.println("PASS 驿站三种补给、当天限购、旧存档、旧价、境阶、跨日、余额不足、真实药栈与使用");
    }
}
