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

import java.time.Instant;
import java.util.Map;

import static org.b3log.symphony.service.CultivationWorld.rewardDate;

/** 宗门规则回归，传入事务内读到的最新角色和宗门行。 */
public final class CultivationGuildTest {
    private static final long MIDNIGHT = Instant.parse("2026-12-12T16:00:00Z").toEpochMilli();
    private static final String CONFLICT = "cultivation_world_conflict";
    private static final String CHANGED = "guild_membership_changed";

    private static JSONObject row(String id) {
        return new JSONObject().put("oId", id).put("theme", 0).put("progressJson", JSONObject.NULL);
    }

    private static JSONObject member() {
        var player = CultivationRules.initial(MIDNIGHT).put("guildId", "31").put("realm", 1).put("stones", 100_000);
        for (Object material : player.getJSONArray("materials")) {
            ((JSONObject) material).put("herb", 100).put("beast", 50);
        }
        return player;
    }

    private static JSONObject choice(int theme, int realm) {
        return new JSONObject().put("guildId", "31").put("theme", theme).put("realm", realm);
    }

    private static JSONObject offering(int theme, long now) {
        return choice(theme, 0).put("date", rewardDate(now));
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void reject(CultivationGuild guild, JSONObject player, String action, JSONObject input, long now, String code) {
        String before = player.toString();
        String progress = guild.serialize();
        try {
            guild.act("41", player, action, input, now);
            throw new AssertionError("应拒绝 " + action);
        } catch (ApiV3Exception e) {
            check(e.code.equals(code) && e.status == (code.equals("invalid_request") ? 422 : 409));
        }
        check(before.equals(player.toString()) && progress.equals(guild.serialize()));
    }

    private static void dayAndMembership() {
        var guild = new CultivationGuild(row("31"));
        var player = member();
        long before = MIDNIGHT - 1;
        var old = offering(1, before);
        reject(guild, player, "guild-contribute", offering(0, before), before, CONFLICT);
        reject(guild, player, "guild-contribute", offering(1, before).put("realm", 2), before, CONFLICT);
        reject(guild, player, "guild-contribute", offering(3, before), before, "invalid_request");
        reject(guild, player, "guild-contribute", offering(1, before).put("guildId", "32"), before, CHANGED);
        var first = guild.act("41", player, "guild-contribute", old, before);
        var cost = first.getJSONObject("cost");
        check(first.getInt("count") == 1 && first.getString("date").equals("2026-12-12"));
        check(cost.getInt("herb") == 8 && cost.getInt("beast") == 4 && cost.getInt("stones") == 200);
        check(player.getInt("stones") == 99_800 && player.getInt("guildContributions") == 1);
        check(guild.view(player, before, Map.of()).getBoolean("contributedToday"));
        reject(guild, player, "guild-contribute", offering(2, before), before, CONFLICT);
        player.put("guildId", "32").remove("guildContributions");
        var next = new CultivationGuild(row("32"));
        reject(guild, player, "guild-publish", new JSONObject().put("guildId", "31"), before, CHANGED);
        reject(next, player, "guild-craft", choice(0, 0), before, CHANGED);
        old.put("guildId", "32");
        reject(next, player, "guild-contribute", old, before, CONFLICT);
        check(!next.view(player, MIDNIGHT, Map.of()).getBoolean("contributedToday"));
        reject(next, player, "guild-contribute", old, MIDNIGHT, CONFLICT);
        var current = offering(1, MIDNIGHT).put("guildId", "32").put("realm", 1);
        var stock = player.getJSONArray("materials").getJSONObject(1).put("herb", 6).put("legacyMain", 2);
        var paid = next.act("41", player, "guild-contribute", current, MIDNIGHT).getJSONObject("cost");
        check(paid.getInt("stones") == 400 && paid.getInt("legacyMain") == 2 && stock.getInt("legacyMain") == 0);
        check(stock.getInt("herb") == 0 && stock.getInt("beast") == 46 && player.getInt("guildContributions") == 1);
    }

    private static void rejectInsufficient(CultivationGuild guild, JSONObject player) {
        String before = player.toString();
        String progress = guild.serialize();
        try {
            guild.act("41", player, "guild-contribute", offering(1, MIDNIGHT), MIDNIGHT);
            throw new AssertionError("灵石或兽材不足时不应共建成功");
        } catch (IllegalArgumentException e) {
            // spend 失败由原命令层统一映射为 cultivation_unavailable。
            check(e.getMessage().contains("不足"));
        }
        check(before.equals(player.toString()) && progress.equals(guild.serialize()));
    }

    private static void insufficientMaterials() {
        var guild = new CultivationGuild(row("31"));
        var player = member().put("stones", 199);
        var stock = player.getJSONArray("materials").getJSONObject(0);
        rejectInsufficient(guild, player);
        player.put("stones", 200);
        stock.put("beast", 3);
        rejectInsufficient(guild, player);
        stock.put("beast", 4);
        guild.act("41", player, "guild-contribute", offering(1, MIDNIGHT), MIDNIGHT);
        check(player.getLong("stones") == 0 && stock.getLong("beast") == 0 && player.getInt("guildContributions") == 1);
    }

    private static void sharedProjectAndFirstPage() {
        var guild = new CultivationGuild(row("31"));
        var player = member();
        check(CultivationGuild.catalog().similar(new JSONObject("{\"goal\":6,\"herb\":8,\"beast\":4,\"feeUnits\":2}")));
        check(guild.unlocked(0) && !guild.unlocked(1) && !guild.unlocked(2));
        reject(guild, player, "guild-craft", choice(1, 0), MIDNIGHT, CONFLICT);
        for (int i = 1; i <= 6; i++) {
            var result = guild.act("5" + i, member(), "guild-contribute", offering(1, MIDNIGHT), MIDNIGHT);
            check(result.getInt("count") == i);
            guild = new CultivationGuild(row("31").put("progressJson", guild.serialize()));
            check(guild.unlocked(1) == (i == 6) && !guild.unlocked(2));
        }
        // 最后一份已经由同门完成，旧页面的提交不能再扣料或占用今日额度。
        reject(guild, player, "guild-contribute", offering(1, MIDNIGHT), MIDNIGHT, CONFLICT);
        guild.act("41", player, "guild-contribute", offering(2, MIDNIGHT), MIDNIGHT);
        var projects = guild.view(player, MIDNIGHT, Map.of()).getJSONArray("projects");
        check(projects.length() == 3 && projects.getJSONObject(0).getInt("count") == 0);
        check(projects.getJSONObject(1).getBoolean("unlocked") && projects.getJSONObject(2).getInt("count") == 1);
        var receipt = guild.act("41", player, "guild-craft", choice(1, 0), MIDNIGHT);
        check(receipt.getJSONObject("item").getInt("theme") == 1 && receipt.getJSONObject("cost").getInt("stones") == 2400);
        reject(guild, player, "guild-craft", choice(1, 0), MIDNIGHT, CONFLICT);
        guild.act("42", member(), "guild-craft", choice(1, 0), MIDNIGHT + 5);
        var reloaded = new CultivationGuild(row("31").put("progressJson", guild.serialize()));
        var pages = reloaded.view(player, MIDNIGHT, Map.of("41", "青竹", "42", "云水")).getJSONArray("pages");
        check(pages.length() == 1);
        check(pages.getJSONObject(0).similar(new JSONObject().put("theme", 1).put("realm", 0)
                .put("author", "青竹").put("at", MIDNIGHT)));
        check(reloaded.view(player, MIDNIGHT, Map.of()).getJSONArray("pages").getJSONObject(0).getString("author").isEmpty());
    }

    private static void oldCollectionAndPublishing() {
        var guild = new CultivationGuild(new JSONObject().put("oId", "31").put("theme", 0));
        var player = member();
        var request = new JSONObject().put("guildId", "31");
        reject(guild, player, "guild-publish", request, MIDNIGHT, CONFLICT);
        reject(guild, player, "guild-craft", request, MIDNIGHT, "invalid_request");
        reject(guild, player, "guild-craft", new JSONObject().put("theme", 0), MIDNIGHT, "invalid_request");
        reject(guild, player, "guild-craft", choice(0, 2), MIDNIGHT, CONFLICT);
        var legacy = guild.act("41", player, "guild-craft", new JSONObject(), MIDNIGHT).getJSONObject("item");
        check(legacy.getInt("realm") == 1 && legacy.getInt("theme") == 0);
        guild.act("41", player, "guild-craft", new JSONObject().put("realm", 0), MIDNIGHT);
        player.getJSONArray("worldCollection").put(new JSONObject().put("theme", 1).put("realm", 0));
        var other = new CultivationGuild(row("32"));
        player.put("guildId", "32");
        request.put("guildId", "32");
        String before = player.toString();
        check(other.act("41", player, "guild-publish", request, MIDNIGHT).getInt("added") == 2);
        check(before.equals(player.toString()));
        JSONArray pages = other.view(player, MIDNIGHT, Map.of()).getJSONArray("pages");
        check(pages.length() == 2 && pages.getJSONObject(0).getInt("theme") == 0 && pages.getJSONObject(1).getInt("theme") == 0);
        reject(other, player, "guild-publish", request, MIDNIGHT, CONFLICT);
        for (int i = 1; i <= 6; i++) {
            other.act("5" + i, member().put("guildId", "32"), "guild-contribute",
                    offering(1, MIDNIGHT).put("guildId", "32"), MIDNIGHT);
        }
        check(other.act("41", player, "guild-publish", request, MIDNIGHT).getInt("added") == 1);
        check(before.equals(player.toString()));
    }

    public static void main(String[] args) {
        dayAndMembership();
        insufficientMaterials();
        sharedProjectAndFirstPage();
        oldCollectionAndPublishing();
        System.out.println("PASS 宗门共建、跨日换宗、客方炼制、同门首录与旧藏补录");
    }
}
