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
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;

/** 驿站补给按账号和北京时间限购，每种只需保留最近一次购买日期。 */
enum CultivationSupplies {
    food("兽粮", 3, 120),
    heal("回春丹", 1, 180),
    ward("金甲丹", 1, 240);

    static final String PURCHASE = "supply-buy";
    final String title;
    final int amount, price;

    CultivationSupplies(String title, int amount, int price) {
        this.title = title;
        this.amount = amount;
        this.price = price;
    }

    private boolean available(JSONObject purchases, String date) {
        return purchases == null || purchases.optString(name()).compareTo(date) < 0;
    }

    static JSONObject view(JSONObject player, long coins, long now) {
        String date = CultivationWorld.rewardDate(now);
        var purchases = player.optJSONObject("supplyPurchases");
        var items = new JSONArray();
        for (var item : values()) {
            items.put(new JSONObject().put("id", item.name()).put("amount", item.amount).put("price", item.price)
                    .put("remaining", item.available(purchases, date) ? 1 : 0));
        }
        return new JSONObject().put("coins", coins).put("date", date).put("realm", player.getInt("realm")).put("items", items);
    }

    static JSONObject buy(GameWalletService wallet, String actor, JSONObject player, JSONObject input, long now)
            throws RepositoryException {
        if (!input.keySet().equals(Set.of("item", "realm", "price", "date"))) throw ApiV3WriteInputs.invalid();
        CultivationSupplies item;
        try {
            item = valueOf(ApiV3WriteInputs.string(input, "item", 8, false));
        } catch (IllegalArgumentException invalidItem) {
            throw ApiV3WriteInputs.invalid();
        }
        String date = CultivationWorld.rewardDate(now);
        int realm = ApiV3WriteInputs.integer(input, "realm", -1, 0, 8);
        int price = ApiV3WriteInputs.integer(input, "price", -1, 1, Integer.MAX_VALUE);
        if (!date.equals(ApiV3WriteInputs.string(input, "date", 10, false))
                || realm != player.getInt("realm") || price != item.price) {
            throw new ApiV3Exception(409, "quote_changed", "补给日期、境阶或价格已变化，请重新确认");
        }
        var purchases = player.optJSONObject("supplyPurchases");
        if (!item.available(purchases, date)) throw new ApiV3Exception(409, "supply_limit", "今日这份补给已购买");
        // 外层事务已锁住本人的修仙存档。钱包流水、库存、限购日期和原单回执共同提交。
        wallet.open(actor);
        wallet.change(actor, -price, PURCHASE, date + "/" + item.name(), now);
        CultivationRules.addSupply(player, item);
        if (purchases == null) player.put("supplyPurchases", purchases = new JSONObject());
        purchases.put(item.name(), date);
        var receipt = new JSONObject().put("item", item.name()).put("realm", realm).put("price", price)
                .put("paidCoins", price).put("amount", item.amount).put("date", date);
        if (item != food) receipt.put("grade", 0);
        String name = item == food ? item.title : "下品" + item.title;
        return receipt.put("message", "花费 " + price + " 游园币，获得" + name + " ×" + item.amount);
    }
}
