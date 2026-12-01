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

import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** 一名跑堂和一名掌勺轮流接单；菜谱保留第一次出餐的两位名字。 */
public final class PartnerStallTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final JSONObject BOOK = new JSONObject().put("recipes",new JSONObject());

    private static void expectError(Runnable action) {
        try { action.run(); }
        catch (ApiV3Exception expected) { return; }
        throw new AssertionError("应拒绝此操作");
    }

    private static JSONObject order(String customer, List<String> cards, String runnerName) {
        return PartnerStallService.invite("101","102",runnerName,"小荷","102/1",
                new JSONObject().put("customer",customer).put("cards",new JSONArray(cards)),NOW);
    }

    private static void cook(JSONObject order, String dish, int stars) {
        expectError(() -> PartnerStallService.respond(order,"101","stall-accept",new JSONObject(),NOW));
        expectError(() -> PartnerStallService.respond(order,"103","stall-cancel",new JSONObject(),NOW));
        PartnerStallService.respond(order,"102","stall-accept",new JSONObject(),NOW);
        if (order.getLong("expiresAt") != NOW + 2 * PartnerStallService.DAY) throw new AssertionError("接受后交接有效期");
        PartnerStallService.respond(order,"102","stall-serve",new JSONObject().put("dish",dish),NOW);
        if (order.getInt("stars") != stars || !order.getString("status").equals("served") || order.getString("review").isBlank())
            throw new AssertionError("备料和出餐必须决定客人评价");
        expectError(() -> PartnerStallService.respond(order,"102","stall-serve",new JSONObject().put("dish",dish),NOW));
        expectError(() -> PartnerStallService.respond(order,"101","stall-cancel",new JSONObject(),NOW));
        PartnerStallService.finish(BOOK,order);
    }

    public static void main(String[] args) {
        expectError(() -> order("commuter",List.of("cup","cup"),"阿鱼"));
        expectError(() -> order("commuter",List.of("cup"),"阿鱼"));
        expectError(() -> order("commuter",List.of("cup","pearls"),"阿鱼"));
        cook(order("commuter",List.of("broth","cup"),"阿鱼"),"clear-cup",3);
        cook(order("musician",List.of("chili","skewer"),"阿鱼"),"pepper-skewer",3);
        cook(order("fisher",List.of("kelp","pot"),"阿鱼"),"kelp-pot",3);
        cook(order("fisher",List.of("cup","skewer"),"又开一摊"),"clear-cup",1);
        if (BOOK.getJSONObject("recipes").length() != 3
                || !BOOK.getJSONObject("recipes").getJSONObject("clear-cup").getString("runnerName").equals("阿鱼")
                || !BOOK.getJSONObject("last").getString("runnerName").equals("又开一摊")) throw new AssertionError("保留首制署名和最新结单");
        var declined = order("commuter",List.of("cup","pot"),"阿鱼");
        PartnerStallService.respond(declined,"102","stall-decline",new JSONObject(),NOW);
        PartnerStallService.finish(BOOK,declined);
        if (BOOK.has("active") || !BOOK.getJSONObject("last").getString("status").equals("declined")) throw new AssertionError("记录婉拒");
        System.out.println("PASS 三种招牌、备料评价、两方身份、重复出餐、首制菜谱与婉拒");
    }
}
