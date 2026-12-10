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

    private static void paperDoll() {
        var player = CultivationRules.initial(1);
        var look = new JSONObject().put("robe", true).put("hat", false).put("basket", false).put("sword", false);
        var reset = new JSONObject().put("reset", true);
        check(CultivationEquipment.view(player, 0).get("paperDoll") == JSONObject.NULL);
        CultivationEquipment.command(player, "gear-look", look);
        check(CultivationEquipment.view(player, 0).getJSONObject("paperDoll").similar(look));
        for (String part : new String[]{"hat", "basket", "sword"}) {
            var locked = new JSONObject(look.toString()).put(part, true);
            rejects(() -> CultivationEquipment.command(player, "gear-look", locked));
        }
        for (JSONObject invalid : new JSONObject[]{new JSONObject(), new JSONObject().put("reset", false),
                new JSONObject(look.toString()).put("robe", "true"), new JSONObject(look.toString()).put("reset", true)}) {
            rejects(() -> CultivationEquipment.command(player, "gear-look", invalid));
        }
        check(CultivationEquipment.view(player, 0).getJSONObject("paperDoll").similar(look));

        var face = new JSONObject().put("shape", "square").put("skin", "umber").put("hair", "silver").put("eyes", "keen");
        var withFace = new JSONObject(look.toString()).put("face", face);
        CultivationEquipment.command(player, "gear-look", withFace);
        CultivationEquipment.command(player, "gear-look", look);
        for (Object broken : new Object[]{JSONObject.NULL, "face", new JSONObject().put("shape", "oval"),
                new JSONObject(face.toString()).put("skin", "unknown"), new JSONObject(face.toString()).put("eyes", 1),
                new JSONObject(face.toString()).put("name", "private")}) {
            rejects(() -> CultivationEquipment.command(player, "gear-look", new JSONObject(look.toString()).put("face", broken)));
        }
        check(CultivationEquipment.view(player, 0).getJSONObject("paperDoll").similar(withFace));
        CultivationEquipment.command(player, "gear-look", reset);
        check(CultivationEquipment.view(player, 0).getJSONObject("face").similar(face));
        check(CultivationEquipment.view(player, 0).isNull("paperDoll"));
        CultivationEquipment.command(player, "gear-look", look);
        check(CultivationEquipment.view(player, 0).getJSONObject("paperDoll").getJSONObject("face").similar(face));
        equip(player, "outfit", "");
        check(CultivationEquipment.view(player, 0).getJSONObject("paperDoll").getJSONObject("face").similar(face));

        CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.FISHER);
        CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.LEAF);
        CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.TIDE_SWORD);
        equip(player, "outfit", "fisher");
        equip(player, "dye", "leaf-dye");
        var combat = CultivationEquipment.loadout(player);
        for (int bits = 0; bits < 16; bits++) {
            var parts = new JSONObject().put("robe", (bits & 1) != 0).put("hat", (bits & 2) != 0)
                    .put("basket", (bits & 4) != 0).put("sword", (bits & 8) != 0);
            CultivationEquipment.command(player, "gear-look", parts);
            check(CultivationEquipment.view(player, 0).getJSONObject("paperDoll").similar(new JSONObject(parts.toString()).put("face", face)));
            check(CultivationEquipment.loadout(player).similar(combat));
        }
        equip(player, "dye", "");
        check(!CultivationEquipment.view(player, 0).isNull("paperDoll"));
        equip(player, "dye", "leaf-dye");
        CultivationEquipment.command(player, "gear-look", reset);
        var state = CultivationEquipment.view(player, 0);
        check(state.get("paperDoll") == JSONObject.NULL && state.getJSONObject("equipped").getString("dye").equals("leaf-dye"));
        CultivationEquipment.command(player, "gear-look", look);
        equip(player, "outfit", "");
        check(CultivationEquipment.view(player, 0).getJSONObject("paperDoll").similar(withFace));
    }

    private static void outfitSets() {
        var player = CultivationRules.initial(1);
        CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.FISHER);
        CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.LEAF);
        CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.TIDE_SWORD);
        var gear = player.getJSONObject("gear");
        var equipped = gear.getJSONObject("equipped");
        var face = new JSONObject().put("shape", "heart").put("skin", "rose").put("hair", "pony")
                .put("eyes", "peach").put("irisColor", "#ccbbaa").put("hairColor", "#234567");
        var fisher = new JSONObject().put("robe", true).put("hat", true).put("basket", true)
                .put("face", face).put("sword", true);
        var plain = new JSONObject(fisher.toString()).put("hat", false).put("basket", false);
        // A partial legacy save can disagree with its separate outfit slot.
        for (String part : new String[]{"basket", "hat"}) {
            var legacy = new JSONObject(fisher.toString()).put(part, false).put("robe", false);
            equipped.put("outfit", "");
            gear.put("paperDoll", legacy);
            check(CultivationEquipment.view(player, 0).getJSONObject("equipped").getString("outfit").equals("fisher"));
            check(CultivationEquipment.outfitForLook(legacy, "").equals("fisher"));
            equip(player, "dye", "leaf-dye");
            // Reading and dyeing cannot silently rewrite a legacy player's face or layer choices.
            check(legacy.similar(gear.getJSONObject("paperDoll")));
        }
        CultivationEquipment.command(player, "gear-look", fisher);
        check(equipped.getString("outfit").equals("fisher") && equipped.getString("dye").equals("leaf-dye"));
        equip(player, "outfit", "");
        check(equipped.getString("dye").isEmpty() && plain.similar(gear.getJSONObject("paperDoll")));
        equip(player, "outfit", "fisher");
        check(fisher.similar(CultivationEquipment.publicPaperDoll(gear.getJSONObject("paperDoll"))));
        equip(player, "dye", "leaf-dye");
        var training = new JSONObject(plain.toString()).put("robe", false);
        CultivationEquipment.command(player, "gear-look", training);
        check(equipped.getString("outfit").isEmpty() && equipped.getString("dye").isEmpty());
        rejects(() -> equip(player, "dye", "leaf-dye"));

        // Inverse legacy mismatch: the slot still says fisher but the visible costume is free.
        equipped.put("outfit", "fisher").put("dye", "leaf-dye");
        var wearing = CultivationEquipment.view(player, 0).getJSONObject("equipped");
        check(wearing.getString("outfit").isEmpty() && wearing.getString("dye").isEmpty());
        rejects(() -> equip(player, "dye", "leaf-dye"));
        CultivationEquipment.command(player, "gear-look", new JSONObject().put("reset", true));
        check(gear.optJSONObject("paperDoll") == null && gear.getJSONObject("face").similar(face));
        check(equipped.getString("outfit").isEmpty() && equipped.getString("dye").isEmpty());
        equip(player, "outfit", "fisher");
        check(CultivationEquipment.view(player, 0).isNull("paperDoll"));
    }

    private static void facePalette(JSONObject choices) {
        var player = CultivationRules.initial(1);
        var parts = new JSONObject().put("robe", true).put("hat", false).put("sword", false).put("basket", false);
        int total = 0, original = 0;
        for (Object shape : choices.getJSONArray("shape"))
            for (Object skin : choices.getJSONArray("skin"))
                for (Object hair : choices.getJSONArray("hair"))
                    for (Object eyes : choices.getJSONArray("eyes")) {
                        var face = new JSONObject().put("shape", shape).put("skin", skin).put("hair", hair).put("eyes", eyes);
                        var input = new JSONObject(parts.toString()).put("face", face);
                        var receipt = CultivationEquipment.command(player, "gear-look", input);
                        check(!receipt.has("face") && !receipt.has("paperDoll"));
                        var view = CultivationEquipment.view(player, 0);
                        check(face.similar(view.getJSONObject("face")) && input.similar(view.getJSONObject("paperDoll")));
                        var neighbor = new JSONObject().put("paperDoll", CultivationEquipment.publicPaperDoll(input));
                        CultivationEquipment.projectOriginalFaces(view, new JSONArray().put(neighbor));
                        if (view.has("face")) {
                            check(input.similar(view.getJSONObject("paperDoll")) && input.similar(neighbor.getJSONObject("paperDoll")));
                            original++;
                        } else {
                            check(!view.has("paperDoll") && parts.similar(neighbor.getJSONObject("paperDoll")));
                        }
                        check(input.similar(CultivationEquipment.view(player, 0).getJSONObject("paperDoll")));
                        total++;
                    }
        check(original == 36 && total == 700);
    }

    private static void faceColors() {
        var player = CultivationRules.initial(1);
        var parts = new JSONObject().put("robe", true).put("hat", false).put("sword", false).put("basket", false);
        var choices = new JSONObject().put("shape", "heart").put("skin", "rose").put("hair", "twin").put("eyes", "peach");
        var colored = new JSONObject(choices.toString()).put("hairColor", "#Ba20CA").put("irisColor", "#002FcF");
        var input = new JSONObject(parts.toString()).put("face", colored);
        CultivationEquipment.command(player, "gear-look", input);
        check("#Ba20CA".equals(colored.getString("hairColor"))); // The idempotent input stays byte-for-byte reusable.
        var expected = new JSONObject(choices.toString()).put("hairColor", "#ba20ca").put("irisColor", "#002fcf");
        var saved = CultivationEquipment.view(player, 0);
        check(expected.similar(saved.getJSONObject("face")));
        check(expected.similar(saved.getJSONObject("paperDoll").getJSONObject("face")));
        var neighbor = (JSONObject) CultivationEquipment.publicPaperDoll(
                player.getJSONObject("gear").getJSONObject("paperDoll"));
        check(expected.similar(neighbor.getJSONObject("face")));
        for (String field : new String[]{"hairColor", "irisColor"}) {
            for (Object invalid : new Object[]{"blue", "#123", "#aa22ff\n", "#112233ff", 4, true, new JSONArray()}) {
                var broken = new JSONObject(choices.toString()).put(field, invalid);
                rejects(() -> CultivationEquipment.command(player, "gear-look", input.put("face", broken)));
            }
        }
        rejects(() -> CultivationEquipment.command(player, "gear-look", new JSONObject(input.toString())
                .put("face", new JSONObject(choices.toString()).put("hairColor", JSONObject.NULL)).put("sword", true)));
        check(expected.similar(CultivationEquipment.view(player, 0).getJSONObject("face")));

        // A palette-v2 wardrobe changes style while omitting color, even after reverting to the full outfit.
        CultivationEquipment.command(player, "gear-look", new JSONObject().put("reset", true));
        check(expected.similar(CultivationEquipment.view(player, 0).getJSONObject("face")));
        check(CultivationEquipment.view(player, 0).isNull("paperDoll"));
        CultivationEquipment.command(player, "gear-look", input.put("face", choices.put("hair", "wave")));
        expected.put("hair", "wave");
        check(expected.similar(CultivationEquipment.view(player, 0).getJSONObject("face")));
        for (String field : new String[]{"hairColor", "irisColor"}) {
            CultivationEquipment.command(player, "gear-look", input.put("face", new JSONObject(choices.toString()).put(field, JSONObject.NULL)));
            expected.remove(field);
            var view = CultivationEquipment.view(player, 0);
            check(expected.similar(view.getJSONObject("face")) && expected.similar(view.getJSONObject("paperDoll").getJSONObject("face")));
        }
    }

    private static void engravingAndDrawGear() {
        var player = CultivationRules.initial(1);
        CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.TIDE_SWORD);
        var engraving = item("tide-sword").put("mark", "edge");
        var stock = player.getJSONArray("materials").getJSONObject(0).getJSONObject("reagents");
        stock.put("grit", 3);
        rejects(() -> CultivationEquipment.command(player, "gear-engrave", engraving));
        check(stock.getInt("grit") == 3);
        stock.put("marrow", 3);
        rejects(() -> CultivationEquipment.command(player, "gear-engrave", item("tide-sword").put("mark", "guard")));
        rejects(() -> CultivationEquipment.command(player, "gear-engrave", item("linen-robe").put("mark", "guard")));
        equip(player, "weapon", "tide-sword");
        var oldBattle = CultivationEquipment.loadout(player);
        var receipt = CultivationEquipment.command(player, "gear-engrave", engraving);
        check(receipt.getJSONObject("cost").getInt("realm") == 0);
        rejects(() -> CultivationEquipment.command(player, "gear-engrave", engraving));
        check(stock.getInt("grit") == 1 && stock.getInt("marrow") == 2);
        check(oldBattle.getString("weaponMark").isEmpty());
        check(CultivationEquipment.loadout(player).getString("weaponMark").equals("edge"));
        check(CultivationEquipment.trialLoadout(player, "bamboo-sword", -1).getString("weaponMark").isEmpty());
        rejects(() -> CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.TRAVELER));
        rejects(() -> CultivationEquipment.grantDraw(player, CultivationEquipment.Item.BELL));
        player.put("realm", 2).put("stones", 800);
        player.getJSONArray("materials").getJSONObject(1).put("herb", 12).put("beast", 8);
        CultivationEquipment.command(player, "gear-reforge", item("tide-sword").put("realm", 1));
        check(CultivationEquipment.loadout(player).getString("weaponMark").equals("edge"));
        CultivationEquipment.grantDraw(player, CultivationEquipment.Item.BELL);
        equip(player, "relic", "mist-bell");
        CultivationEquipment.command(player, "gear-attune", item("mist-bell"));
        check(CultivationEquipment.loadout(player).getString("active").equals("mist-bell"));
        var traveler = new JSONObject().put("robe", true).put("hat", false).put("basket", false).put("sword", false)
                .put("outfit", "bamboo-traveler");
        rejects(() -> CultivationEquipment.command(player, "gear-look", traveler));
        CultivationEquipment.grantDraw(player, CultivationEquipment.Item.TRAVELER);
        rejects(() -> CultivationEquipment.grantDraw(player, CultivationEquipment.Item.TRAVELER));
        CultivationEquipment.command(player, "gear-look", traveler);
        var view = CultivationEquipment.view(player, 0);
        check(view.getJSONObject("equipped").getString("outfit").equals("bamboo-traveler")
                && view.getJSONObject("paperDoll").similar(traveler));
        rejects(() -> equip(player, "dye", "leaf-dye"));
        CultivationEquipment.grantGardenDye(player, "mist-dye");
        equip(player, "dye", "mist-dye");
        equip(player, "outfit", "");
        check(CultivationEquipment.view(player, 0).getJSONObject("equipped").getString("outfit").isEmpty());
        equip(player, "outfit", "bamboo-traveler");
        check(CultivationEquipment.view(player, 0).getJSONObject("paperDoll").getString("outfit").equals("bamboo-traveler"));
    }

    private static void accessorySlots() {
        var player = CultivationRules.initial(1).put("realm", 2).put("stones", 5000);
        CultivationEquipment.grantPurchase(player, CultivationEquipment.Item.TIDE_SEAL);
        equip(player, "relic", "tide-seal");
        CultivationEquipment.command(player, "gear-attune", item("tide-seal"));
        var stored = player.getJSONObject("gear").getJSONObject("equipped");
        for (var accessory : CultivationEquipment.Accessory.values()) stored.remove(accessory.slot);
        var oldBattle = CultivationEquipment.loadout(player);
        var before = CultivationEquipment.view(player, 0).getJSONObject("equipped");
        var mats = player.getJSONArray("materials");
        mats.getJSONObject(0).put("herb", 72).put("beast", 48);
        mats.getJSONObject(1).put("herb", 12).put("beast", 8);
        for (var accessory : CultivationEquipment.Accessory.values()) {
            check(before.getString(accessory.slot).isEmpty());
            for (String id : new String[]{accessory.attackId, accessory.guardId}) {
                rejects(() -> equip(player, accessory.slot, id));
                var old = CultivationEquipment.loadout(player);
                var trial = CultivationEquipment.trialLoadout(player, id, 0);
                check(trial.getString("active").equals("tide-seal") && trial.getString("relic").equals("tide-seal"));
                var compare = new JSONObject(old.toString()).put(accessory.slot, id).put(accessory.slot + "Realm", 0);
                compare.remove(accessory.slot + "Power");
                compare.remove(accessory.slot + "Affix");
                check(trial.similar(compare) && CultivationEquipment.loadout(player).similar(old));
                CultivationEquipment.command(player, "gear-forge", item(id).put("realm", 0));
                equip(player, accessory.slot, id);
                rejects(() -> CultivationEquipment.command(player, "gear-engrave", item(id).put("mark", "edge")));
                rejects(() -> CultivationEquipment.command(player, "gear-attune", item(id)));
                check(CultivationEquipment.loadout(player).getString(accessory.slot).equals(id));
                check(CultivationEquipment.view(player, 0).getJSONObject("equipped").getString(accessory.slot).equals(id));
            }
            check(oldBattle.getString(accessory.slot).isEmpty());
        }
        check(mats.getJSONObject(0).getLong("herb") == 0 && mats.getJSONObject(0).getLong("beast") == 0 && player.getLong("stones") == 2600);
        CultivationEquipment.command(player, "gear-reforge", item("rock-boots").put("realm", 1));
        var upgraded = CultivationEquipment.loadout(player);
        check(upgraded.getInt("bootsRealm") == 1 && upgraded.getString("bracer").equals("scale-bracer")
                && upgraded.getString("crown").equals("stone-crown") && upgraded.getString("active").equals("tide-seal"));
        equip(player, "bracer", "");
        check(CultivationEquipment.loadout(player).getInt("bracerRealm") == -1 && upgraded.getString("bracer").equals("scale-bracer"));
    }

    private static void forgedInstances() {
        var p = CultivationRules.initial(1).put("realm", 4).put("stones", 100000);
        for (Object cell : p.getJSONArray("materials")) ((JSONObject) cell).put("herb", 240).put("beast", 160);
        var grit = p.getJSONArray("materials").getJSONObject(0).getJSONObject("reagents");
        grit.put("grit", 2).put("marrow", 1);
        // 模拟更新前同名旧剑，原穿戴及刻纹不得因造出新剑而换件或重抽。
        var gear = p.put("gear", new JSONObject().put("owned", new JSONObject().put("bamboo-sword", 0))
                .put("equipped", new JSONObject().put("weapon", "bamboo-sword").put("outfit", "").put("dye", ""))
                .put("active", "").put("marks", new JSONObject().put("bamboo-sword", "edge"))).getJSONObject("gear");
        var old = CultivationEquipment.loadout(p);
        check(!old.has("weaponPower") && old.getString("weaponMark").equals("edge"));
        var forge = item("bamboo-sword").put("realm", 0);
        var r1 = CultivationEquipment.command(p, "gear-forge", forge);
        var r2 = CultivationEquipment.command(p, "gear-forge", forge);
        String first = r1.getString("instanceId"), second = r2.getString("instanceId");
        check(!first.equals(second) && !first.equals("bamboo-sword") && CultivationEquipment.loadout(p).similar(old));
        check(gear.getJSONObject("owned").length() == 3);
        check(CultivationEquipment.view(p, 0).getJSONArray("owned").length() == 3);
        equip(p, "weapon", second);
        var wearing = CultivationEquipment.view(p, 0);
        check(wearing.getJSONObject("equipped").getString("weapon").equals("bamboo-sword")
                && wearing.getJSONObject("equippedInstances").getString("weapon").equals(second));
        var before = CultivationEquipment.loadout(p);
        check(before.getString("weaponMark").isEmpty() && before.getInt("weaponPower") == r2.getInt("power"));
        check(CultivationEquipment.trialLoadout(p, first, -1).getInt("weaponPower") == r1.getInt("power"));
        var upgraded = CultivationEquipment.command(p, "gear-reforge", item(second).put("realm", 1));
        check(upgraded.getInt("power") == r2.getInt("power") && upgraded.getInt("grade") == r2.getInt("grade")
                && upgraded.getString("affix").equals(r2.getString("affix"))
                && CultivationEquipment.trialLoadout(p, first, -1).getInt("weaponRealm") == 0);
        CultivationEquipment.command(p, "gear-engrave", item(first).put("mark", "edge"));
        check(CultivationEquipment.trialLoadout(p, first, -1).getString("weaponMark").equals("edge"));
        check(CultivationEquipment.loadout(p).getString("weaponMark").isEmpty());
        check(before.getInt("weaponRealm") == 0 && CultivationEquipment.loadout(p).getInt("weaponRealm") == 1);
        rejects(() -> equip(p, "weapon", "f-999999"));
        rejects(() -> CultivationEquipment.command(p, "gear-forge", item(second).put("realm", 1)));

        int[] frequencies = new int[4];
        for (int roll = 0; roll < 100; roll++) frequencies[CultivationForge.grade(roll)]++;
        check(java.util.Arrays.equals(frequencies, new int[]{55, 30, 13, 2}));
        var random = new java.util.Random(20261129);
        for (var recipe : CultivationEquipment.Item.values()) if (recipe.source.equals("craft")) {
            var spec = new JSONObject();
            CultivationForge.describe(spec, recipe);
            boolean[] seen = new boolean[4];
            for (int n = 0; n < 800; n++) {
                var rolled = CultivationForge.roll(recipe, random);
                int grade = rolled.getInt("grade"), power = rolled.getInt("power");
                var band = spec.getJSONArray("rolls").getJSONObject(grade);
                check(power >= band.getInt("min") && power <= band.getInt("max"));
                var affix = rolled.getString("affix");
                check(grade < 2 ? affix.isEmpty() : spec.getJSONArray("affixes").toList().stream()
                        .anyMatch(a -> ((Map<?, ?>) a).get("id").equals(affix)));
                seen[grade] = true;
            }
            for (boolean reached : seen) check(reached);
        }
        for (var recipe : CultivationEquipment.Item.values()) if (!recipe.discipline.isEmpty()) {
            var player = CultivationRules.initial(1).put("realm", 4).put("stones", 20000);
            player.getJSONArray("materials").getJSONObject(recipe.minRealm).put("herb", 24).put("beast", 16);
            var input = item(recipe.id).put("realm", recipe.minRealm);
            rejects(() -> CultivationEquipment.command(player, "gear-forge", input));
            var path = new JSONObject().put("discipline", recipe.discipline).put("oath", "").put("level", 1);
            player.put("path", path);
            if (!recipe.oath.isEmpty()) {
                rejects(() -> CultivationEquipment.command(player, "gear-forge", input));
                path.put("oath", recipe.oath);
            }
            player.put("realm", recipe.minRealm - 1);
            rejects(() -> CultivationEquipment.command(player, "gear-forge", input));
            player.put("realm", recipe.minRealm);
            var firstPiece = CultivationEquipment.command(player, "gear-forge", input);
            var secondPiece = CultivationEquipment.command(player, "gear-forge", input);
            check(firstPiece.getString("instanceId").equals(recipe.id));
            String instance = secondPiece.getString("instanceId");
            equip(player, recipe.slot, instance);
            if (recipe.exclusive()) {
                rejects(() -> CultivationEquipment.command(player, "gear-attune", item(recipe.id)));
                CultivationEquipment.command(player, "gear-attune", item(instance));
                check(CultivationEquipment.view(player, 0).getString("activeInstance").equals(instance));
                check(CultivationEquipment.loadout(player).getString("active").equals(recipe.id));
                equip(player, recipe.slot, recipe.id);
                check(CultivationEquipment.loadout(player).getString("active").isEmpty());
                check(CultivationEquipment.publicRelic(recipe.id).equals(recipe.id));
            }
        }
        var novice = CultivationRules.initial(0);
        check(CultivationEquipment.loanWeapon(novice, "bamboo-gauntlet").getInt("weaponRealm") == 0);
        check(CultivationEquipment.view(novice, 0).getJSONArray("owned").isEmpty());
        rejects(() -> CultivationEquipment.trialLoadout(novice, "bamboo-gauntlet", -1));
    }

    private static JSONObject recycleOrder(long stones, String... ids) {
        final var lines = new JSONArray();
        for (String id : ids) lines.put(new JSONObject().put("instanceId", id));
        return new JSONObject().put("items", lines).put("stones", stones);
    }

    private static void recycleForgedInstances() {
        final var p = CultivationRules.initial(1).put("stones", 6_000);
        final var stock = p.getJSONArray("materials").getJSONObject(0).put("herb", 80).put("beast", 64);
        stock.getJSONObject("reagents").put("grit", 2).put("marrow", 1);
        final var forge = item("bamboo-sword").put("realm", 0);
        final String first = CultivationEquipment.command(p, "gear-forge", forge).getString("instanceId");
        final String second = CultivationEquipment.command(p, "gear-forge", forge).getString("instanceId");
        final var rolls = p.getJSONObject("gear").getJSONObject("rolls");
        rolls.getJSONObject(first).put("grade", 0).put("affix", "").put("power", 10);
        rolls.getJSONObject(second).put("grade", 2).put("affix", "strike").put("power", 13);
        equip(p, "weapon", first);
        final var loadout = CultivationEquipment.loadout(p).toString();
        final long before = p.getLong("stones");
        rejects(() -> CultivationRules.command(p, "recycle", recycleOrder(40, first), 1));
        rejects(() -> CultivationRules.command(p, "recycle", recycleOrder(120, second, first), 1));
        rejects(() -> CultivationRules.command(p, "recycle", recycleOrder(160, second, second), 1));
        rejects(() -> CultivationRules.command(p, "recycle", recycleOrder(81, second), 1));
        check(p.getLong("stones") == before && CultivationEquipment.owns(p, second));
        final var result = CultivationRules.command(p, "recycle", recycleOrder(80, second), 1);
        final var line = result.getJSONArray("items").getJSONObject(0);
        check(line.getString("instanceId").equals(second) && line.getInt("grade") == 2 && line.getString("affix").equals("strike"));
        check(p.getLong("stones") == before + 80 && CultivationEquipment.owns(p, first) && !CultivationEquipment.owns(p, second));
        check(!rolls.has(second) && CultivationEquipment.loadout(p).toString().equals(loadout));
        rejects(() -> CultivationRules.command(p, "recycle", recycleOrder(80, second), 1));

        equip(p, "weapon", "");
        CultivationRules.command(p, "recycle", recycleOrder(40, first), 1);
        final String replacement = CultivationEquipment.command(p, "gear-forge", forge).getString("instanceId");
        check(!replacement.equals(first) && !replacement.equals(second));
        rejects(() -> CultivationRules.command(p, "recycle", recycleOrder(40, first), 1));
        CultivationEquipment.command(p, "gear-engrave", item(replacement).put("mark", "edge"));
        CultivationEquipment.grantPurchase(p, CultivationEquipment.Item.TIDE_SWORD);
        CultivationEquipment.grantDraw(p, CultivationEquipment.Item.TRAVELER);
        for (String id : new String[]{replacement, "tide-sword", "bamboo-traveler"}) {
            rejects(() -> CultivationRules.command(p, "recycle", recycleOrder(40, id), 1));
            check(CultivationEquipment.owns(p, id));
        }
    }

    public static void main(String[] args) {
        forgedInstances();
        recycleForgedInstances();
        accessorySlots();
        engravingAndDrawGear();
        paperDoll();
        outfitSets();
        faceColors();
        Map<String, JSONObject> prices = new HashMap<>();
        for (var entry : Map.of("tide-sword", 512, "rain-robe", 1280, "tide-seal", 4096, "fisher", 896,
                "leaf-dye", 128, "rose-dye", 128).entrySet())
            prices.put(entry.getKey(), new JSONObject().put("price", entry.getValue()).put("revision", 1));
        var catalog = CultivationEquipment.catalog(prices);
        check(catalog.getBoolean("customFaceColors"));
        check(catalog.getJSONArray("drawItems").length() == 2 && catalog.getJSONArray("marks").length() == 2);
        facePalette(catalog.getJSONObject("faceOptions"));
        check(catalog.getInt("feeUnits") == 4);
        for (String list : new String[]{"items", "drawItems", "accessoryItems", "pathItems"}) {
            for (Object value : catalog.getJSONArray(list)) {
                JSONObject row = (JSONObject) value;
                check(row.has("powerEffect") == row.getString("source").equals("craft"));
                if (!row.has("powerEffect")) continue;
                String effect = row.getString("powerEffect");
                check(effect.contains("{power}%") && effect.indexOf("{power}") == effect.lastIndexOf("{power}"));
                check(effect.contains(row.getString("slot").equals("weapon") ? "减 2 个百分点，最低 2%" : "减 1 个百分点，最低 1%"));
                for (var accessory : CultivationEquipment.Accessory.values()) {
                    if (row.getString("slot").equals(accessory.slot)) {
                        check(effect.contains(accessory.timing));
                        check(effect.contains(row.getString("id").equals(accessory.attackId) ? "追加伤害" : "减伤"));
                    }
                }
            }
        }
        var counts = new HashMap<String, Integer>();
        var items = catalog.getJSONArray("items");
        for (int i = 0; i < items.length(); i++) counts.merge(items.getJSONObject(i).getString("source"), 1, Integer::sum);
        check(counts.equals(Map.of("craft", 3, "points", 6, "garden", 9)));
        var accessoryItems = catalog.getJSONArray("accessoryItems");
        check(accessoryItems.length() == 6);
        for (Object value : accessoryItems) {
            var row = (JSONObject) value;
            check(row.getString("source").equals("craft") && row.getInt("minRealm") == 0 && row.getString("technique").isEmpty());
        }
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
