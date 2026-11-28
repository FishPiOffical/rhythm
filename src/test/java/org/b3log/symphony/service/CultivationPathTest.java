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

import org.json.JSONObject;

public class CultivationPathTest {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void rejects(Runnable op) {
        try { op.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("unexpected success");
    }
    private static JSONObject apply(JSONObject p, String action, String field, Object value) {
        return CultivationRules.command(p, "path-" + action, new JSONObject().put(field, value), 0);
    }

    public static void main(String[] args) {
        var player = CultivationRules.initial(0);
        var directory = CultivationPath.catalog().getJSONArray("levels");
        check(directory.length() == 4 && directory.getJSONObject(0).getInt("stones") == 0);
        check(CultivationPath.view(player).getInt("level") == 0 && !player.has("path"));
        rejects(() -> apply(player, "discipline", "discipline", "body"));
        player.put("realm", 1);
        apply(player, "discipline", "discipline", "body");
        rejects(() -> apply(player, "discipline", "discipline", "qi"));
        rejects(() -> apply(player, "oath", "oath", "demon"));
        rejects(() -> apply(player, "refine", "level", 2));
        var old = CultivationRules.initial(0).put("realm", 8);
        check(CultivationPath.view(old).getString("discipline").isEmpty());
        rejects(() -> apply(old, "oath", "oath", "immortal"));
        apply(old, "discipline", "discipline", "qi");
        apply(old, "oath", "oath", "immortal");
        rejects(() -> apply(old, "oath", "oath", "demon"));
        rejects(() -> apply(old, "refine", "level", 3));
        for (int next = 2; next <= 4; next++) {
            var rule = directory.getJSONObject(next - 1);
            int tier = rule.getInt("realm"), fee = rule.getInt("stones");
            check(rule.getInt("percent") == 10 + 2 * next);
            int herbs = rule.getInt("herb"), beasts = rule.getInt("beast");
            var stock = old.getJSONArray("materials").getJSONObject(tier);
            stock.put("herb", herbs - 1).put("beast", beasts).put("legacyMain", 1);
            old.put("stones", fee - 1);
            final int target = next;
            rejects(() -> apply(old, "refine", "level", target));
            check(stock.getInt("herb") == herbs - 1 && CultivationPath.view(old).getInt("level") == next - 1);
            old.put("stones", fee);
            var cost = apply(old, "refine", "level", next).getJSONObject("cost");
            check(cost.getInt("realm") == tier && cost.getInt("stones") == fee && cost.getInt("legacyMain") == 1);
            check(old.getLong("stones") == 0 && stock.getInt("herb") == 0 && stock.getInt("beast") == 0);
            rejects(() -> apply(old, "refine", "level", target));
        }
        rejects(() -> apply(old, "refine", "level", 5));
        check(old.getLong("xp") == 0 && old.getInt("realm") == 8);
        System.out.println("PASS: optional permanent choices, unlock tiers, exact costs, stale refinement and legacy state");
    }
}
