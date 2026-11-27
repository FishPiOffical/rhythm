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
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** 旧角色首次加载、物品归属、实际材料成本和试用隔离。 */
public final class CultivationEquipmentTest {
    private static JSONObject item(String id) { return new JSONObject().put("item", id); }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("修仙装备断言失败");
    }

    private static void rejects(Runnable command) {
        try { command.run(); }
        catch (ApiV3Exception | IllegalArgumentException expected) { return; }
        throw new AssertionError("应拒绝不合法的装备请求");
    }

    private static void equip(JSONObject player, String slot, String id) {
        CultivationEquipment.command(player, "gear-equip", item(id).put("slot", slot));
    }

    public static void main(String[] args) {
        Map<String, JSONObject> prices = new HashMap<>();
        for (var entry : Map.of("tide-sword", 512, "rain-robe", 1280, "tide-seal", 4096, "fisher", 896,
                "leaf-dye", 128, "rose-dye", 128).entrySet())
            prices.put(entry.getKey(), new JSONObject().put("price", entry.getValue()).put("revision", 1));
        var catalog = CultivationEquipment.catalog(prices);
        check(catalog.getInt("feeUnits") == 4);
        var counts = new HashMap<String, Integer>();
        var items = catalog.getJSONArray("items");
        for (int i = 0; i < items.length(); i++) counts.merge(items.getJSONObject(i).getString("source"), 1, Integer::sum);
        check(counts.equals(Map.of("craft", 3, "points", 6, "garden", 9)));
        var p = CultivationRules.initial(1);
        check(CultivationEquipment.view(p, -10).getLong("points") == -10);
        check(CultivationEquipment.view(p, 512).getJSONArray("owned").isEmpty());
        check(CultivationEquipment.loadout(p).getInt("weaponRealm") == -1);
        rejects(() -> CultivationEquipment.grantPurchase(p, CultivationEquipment.Item.TIDE_SEAL));
        rejects(() -> CultivationEquipment.command(p, "gear-attune", item("tide-sword")));
        rejects(() -> CultivationEquipment.grantPurchase(p, CultivationEquipment.Item.LEAF));
        rejects(() -> CultivationEquipment.trialLoadout(p, "rain-robe", -1));
        var trial = CultivationEquipment.trialLoadout(p, "tide-sword", -1);
        check(trial.getString("active").equals("tide-sword") && trial.getInt("weaponRealm") == 0);
        check(!CultivationEquipment.owns(p, "tide-sword") && CultivationEquipment.loadout(p).getString("active").isEmpty());
        var first = p.getJSONArray("materials").getJSONObject(0);
        first.put("legacyMain", 2);
        var forge = CultivationEquipment.command(p, "gear-forge", item("bamboo-sword").put("realm", 0)).getJSONObject("cost");
        check(forge.getInt("herb") == 12 && forge.getInt("beast") == 6 && forge.getInt("legacyMain") == 2 && forge.getInt("stones") == 400);
        check(p.getLong("stones") == 200);
        rejects(() -> CultivationEquipment.command(p, "gear-forge", item("bamboo-sword").put("realm", 0)));
        rejects(() -> CultivationEquipment.command(p, "gear-equip", item("tide-sword").put("slot", "weapon")));
        CultivationEquipment.grantPurchase(p, CultivationEquipment.Item.TIDE_SWORD);
        rejects(() -> CultivationEquipment.grantPurchase(p, CultivationEquipment.Item.TIDE_SWORD));
        equip(p, "weapon", "tide-sword");
        CultivationEquipment.command(p, "gear-attune", item("tide-sword"));
        var unpowered = CultivationEquipment.trialLoadout(p, "bamboo-sword", -1);
        check(unpowered.getString("active").isEmpty() && CultivationEquipment.loadout(p).getString("active").equals("tide-sword"));
        equip(p, "weapon", "bamboo-sword");
        check(CultivationEquipment.loadout(p).getString("active").isEmpty());
        rejects(() -> equip(p, "outfit", "bamboo-sword"));
        p.put("realm", 2).put("stones", 1200);
        p.getJSONArray("materials").getJSONObject(1).put("herb", 12).put("beast", 8);
        rejects(() -> CultivationEquipment.command(p, "gear-reforge", item("tide-sword").put("realm", 2)));
        CultivationEquipment.command(p, "gear-reforge", item("tide-sword").put("realm", 1));
        check(p.getLong("stones") == 400 && CultivationEquipment.trialLoadout(p, "tide-sword", -1).getInt("weaponRealm") == 1);
        CultivationEquipment.grantPurchase(p, CultivationEquipment.Item.FISHER);
        CultivationEquipment.grantPurchase(p, CultivationEquipment.Item.LEAF);
        rejects(() -> equip(p, "dye", "leaf-dye"));
        equip(p, "outfit", "fisher");
        equip(p, "dye", "leaf-dye");
        equip(p, "outfit", "");
        check(CultivationEquipment.view(p, 0).getJSONObject("equipped").getString("dye").isEmpty());
        CultivationEquipment.grantGardenDye(p, "ember-dye");
        equip(p, "dye", "ember-dye");
        equip(p, "outfit", "fisher");
        equip(p, "outfit", "");
        check(CultivationEquipment.view(p, 0).getJSONObject("equipped").getString("dye").equals("ember-dye"));
        check(CultivationEquipment.publicAppearance("", "rose-dye").getString("dye").isEmpty());
        check(CultivationEquipment.publicAppearance("<bad>", "invalid").toString().equals(CultivationEquipment.publicAppearance("", "").toString()));
        System.out.println("PASS: gear catalog, ownership, exact costs, preview isolation, reforge, wardrobe and public projection");
    }
}
