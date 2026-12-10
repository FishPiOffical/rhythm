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
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** 永久器物的目录、持有和穿戴规则；买卖与战斗都从同一份角色装配读取。 */
final class CultivationEquipment {
    static final int HERB = 12, BEAST = 8, FEE_UNITS = 4;
    private static final List<String> COMBAT_SLOTS = List.of("weapon", "robe", "relic", "crown", "bracer", "boots");
    private static final List<String> SLOTS = List.of("weapon", "robe", "relic", "crown", "bracer", "boots", "outfit", "dye");

    private static final SecureRandom FORGE_RANDOM = new SecureRandom();
    private static final Set<String> LOOK_LAYERS = Set.of("robe", "hat", "basket", "sword");

    private static final Map<String, List<String>> FACE_CHOICES = Map.of(
            "shape", List.of("oval", "square", "round", "heart"),
            "skin", List.of("wheat", "fair", "umber", "honey", "rose"),
            "hair", List.of("knot", "short", "silver", "twin", "braid", "pony", "wave"),
            "eyes", List.of("calm", "keen", "apricot", "smile", "peach"));
    private static final List<String> FACE_COLORS = List.of("hairColor", "irisColor");
    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final Set<String> ORIGINAL_FACE_VALUES = Set.of(
            "oval", "square", "wheat", "fair", "umber", "knot", "short", "silver", "calm", "keen");

    enum Accessory {
        CROWN("crown", "bamboo-crown", "stone-crown", "首次", 1, 8),
        BRACER("bracer", "vine-bracer", "scale-bracer", "每第三次", 3, 6),
        BOOTS("boots", "cloud-boots", "rock-boots", "每第二次", 2, 3);

        final String slot, attackId, guardId, timing;
        final int interval, percent;

        Accessory(String slot, String attackId, String guardId, String timing, int interval, int percent) {
            this.slot = slot;
            this.attackId = attackId;
            this.guardId = guardId;
            this.timing = timing;
            this.interval = interval;
            this.percent = percent;
        }

        boolean triggers(int turn) {
            return turn > 0 && (interval == 1 ? turn == 1 : turn % interval == 0);
        }

        String description(boolean attack) {
            return timing + (attack ? "有效出招追加本击 " : "受到反击时减少余下伤害的 ") + percent
                    + "%。装备每低于地图一境减少 1 个百分点，最低 1%；触发时至少 1 点，以实际剩余气血为限。";
        }
    }

    enum Item {
        SWORD("bamboo-sword", "青竹飞剑", "weapon", "craft", 0, "", "同阶手动出招增伤 10%，每低一阶减少 2 个百分点，最低 2%。"),
        ROBE("linen-robe", "素纹法衣", "robe", "craft", 0, "", "同阶减少 6% 反击伤害，每低一阶减少 1 个百分点，最低 1%。"),
        SEAL("wood-seal", "青木印", "relic", "craft", 2, "", "同阶减少 2% 反击伤害，低阶减免 1%。"),
        GAUNTLET("bamboo-gauntlet", "竹牙拳套", "weapon", "body", "", "拳劲增强普通出拳；上品和极品可炼出借力或护主词缀。"),
        ARMOR("bamboo-armor", "叠竹战甲", "robe", "body", "", "以层叠竹甲抵御反击；上品和极品可炼出借力或叠甲词缀。"),
        BLADE("verdant-blade", "青篁法剑", "weapon", "qi", "", "剑气增强普通出招；上品和极品可炼出催印或连击词缀。"),
        SPRING("spring-robe", "引泉法衣", "robe", "qi", "", "引泉护体，减免反击；上品和极品可炼出催印或回澜词缀。"),
        MOUNTAIN("mountain-bell", "镇岳钟", "relic", "body", "immortal", "金身首挡：激活后，第一次遭遇反击也可触发一次金身。"),
        SCARLET("scarlet-fist", "赤煞拳印", "relic", "body", "demon", "赤煞蓄势：激活后，本场第一次实际受击多蓄一层劲。"),
        MIRROR("water-mirror", "照水灵镜", "relic", "qi", "immortal", "照水凝盾：激活后，第一面灵盾额外抵挡原始反击的 5%。"),
        BANNER("ember-banner", "烬魂幡", "relic", "qi", "demon", "余烬入印：激活后，挑战半血及以下魔兽时入场自带一枚咒印。"),
        BAMBOO_CROWN("青竹冠", Accessory.CROWN, true),
        STONE_CROWN("凝岩冠", Accessory.CROWN, false),
        VINE_BRACER("青藤护腕", Accessory.BRACER, true),
        SCALE_BRACER("鳞甲护腕", Accessory.BRACER, false),
        CLOUD_BOOTS("流云靴", Accessory.BOOTS, true),
        ROCK_BOOTS("磐石靴", Accessory.BOOTS, false),
        TIDE_SWORD("tide-sword", "潮生剑", "weapon", "points", 0, "", "普通属性同青竹飞剑。激活后，每第三次有效出招追加本击 15% 剑气伤害。"),
        RAIN_ROBE("rain-robe", "听雨法衣", "robe", "points", 1, "", "普通属性同素纹法衣。激活后，每第二次遭遇反击时减免本次 10% 伤害。"),
        TIDE_SEAL("tide-seal", "归潮印", "relic", "points", 2, "", "普通属性同青木印。激活后，四次有效出招蓄满，下一击可追加 25% 伤害或抵消下一次反击的 25%。"),
        BELL("mist-bell", "听澜铃", "relic", "draw", 2, "", "普通属性同青木印。激活后，每第四次有效出招追加本击 16% 的回响伤害。"),
        TRAVELER("bamboo-traveler", "青篁行者", "outfit", "draw", 0, "", "整套青篁行装，可与战斗法衣同时穿戴。"),
        FISHER("fisher", "烟波钓客", "outfit", "points", 0, "", "整套钓客服，含斗笠、蓑衣、束脚裤与鱼篓，可独立于战斗法衣穿戴。"),
        LEAF("leaf-dye", "竹青", "dye", "points", 0, "fisher", "烟波钓客专用的竹青色，可反复换用。"),
        ROSE("rose-dye", "霞红", "dye", "points", 0, "fisher", "烟波钓客专用的霞红色，可反复换用。"),
        MIST("mist-dye", "青竹霜", 0),
        CLOUD("cloud-dye", "云岫白", 1),
        EMBER("ember-dye", "丹霞金", 2),
        MARSH("marsh-dye", "碧潭翠", 3),
        SUNSET("sunset-dye", "流光橙", 4),
        VEIL("veil-dye", "太虚紫", 5),
        TIDE("tide-dye", "星潮蓝", 6),
        STORM("storm-dye", "霄雷靛", 7),
        GATE("gate-dye", "天门朱", 8);

        final String id, name, slot, source, requires, description, discipline, oath;
        final int minRealm;
        Item(String name, Accessory accessory, boolean attack) {
            this(attack ? accessory.attackId : accessory.guardId, name, accessory.slot, "craft", 0, "", accessory.description(attack));
        }
        Item(String id, String name, int gardenRegion) {
            this(id, name, "dye", "garden", gardenRegion, "",
                    "在" + CultivationRules.mapName(gardenRegion) + "采种后回洞府培育，可染基础道袍和钓客服。");
        }
        Item(String id, String name, String slot, String source, int minRealm, String requires, String description) {
            this(id, name, slot, source, minRealm, requires, description, "", "");
        }
        Item(String id, String name, String slot, String discipline, String oath, String description) {
            this(id, name, slot, "craft", oath.isEmpty() ? 1 : 4, "", description, discipline, oath);
        }
        Item(String id, String name, String slot, String source, int minRealm, String requires, String description,
             String discipline, String oath) {
            this.id = id;
            this.name = name;
            this.slot = slot;
            this.discipline = discipline;
            this.oath = oath;
            this.source = source;
            this.minRealm = minRealm;
            this.requires = requires;
            this.description = description;
        }
        boolean combat() { return COMBAT_SLOTS.contains(slot); }
        boolean exclusive() { return combat() && (source.equals("points") || source.equals("draw") || !oath.isEmpty()); }
    }

    enum Mark {
        EDGE("edge", "破锋", "weapon", "每第三次有效出招追加本击 8% 的伤害。"),
        GUARD("guard", "守元", "robe", "每第二次受到反击，减少结算伤害的 8%。");

        static final int GRIT = 2, MARROW = 1;
        final String id, name, slot, description;

        Mark(String id, String name, String slot, String description) {
            this.id = id;
            this.name = name;
            this.slot = slot;
            this.description = description;
        }

        static Mark forItem(String mark, Item item) {
            for (Mark candidate : values()) if (candidate.slot.equals(item.slot) && candidate.id.equals(mark)) return candidate;
            throw ApiV3WriteInputs.invalid();
        }

        static JSONObject cost() {
            return new JSONObject().put("grit", GRIT).put("marrow", MARROW);
        }
    }

    private CultivationEquipment() {}

    static Item item(String id) {
        final Item found = findItem(id);
        if (found == null) throw ApiV3WriteInputs.invalid();
        return found;
    }

    private static Item findItem(String id) {
        for (Item item : Item.values()) if (item.id.equals(id)) return item;
        return null;
    }

    static JSONObject catalog(Map<String, JSONObject> prices) {
        var list = new JSONArray();
        var drawItems = new JSONArray();
        var accessoryItems = new JSONArray();
        var pathItems = new JSONArray();
        for (Item item : Item.values()) {
            boolean paid = item.source.equals("points");
            JSONObject quote = prices.get(item.id);
            if (paid && (quote == null || quote.getInt("price") <= 0 || quote.getInt("revision") <= 0))
                throw new IllegalStateException("修仙坊市缺少有效报价");
            // 旧版客户端只认识三种来源；抽取装备使用独立目录，字段结构与原装备一致。
            var items = item.source.equals("draw") ? drawItems : list;
            if (item.slot.equals("crown") || item.slot.equals("bracer") || item.slot.equals("boots")) items = accessoryItems;
            if (!item.discipline.isEmpty()) items = pathItems;
            var row = new JSONObject().put("id", item.id).put("name", item.name).put("slot", item.slot)
                    .put("source", item.source).put("minRealm", item.minRealm).put("requires", item.requires)
                    .put("description", item.description).put("technique", item.exclusive() ? item.id : "")
                    .put("price", paid ? quote.getInt("price") : 0).put("revision", paid ? quote.getInt("revision") : 0);
            if (item.source.equals("craft")) CultivationForge.describe(row, item);
            if (!item.oath.isEmpty()) row.put("forgeRealm", item.minRealm);
            if (!item.discipline.isEmpty()) row.put("discipline", item.discipline).put("oath", item.oath);
            items.put(row);
        }
        var marks = new JSONArray();
        for (Mark mark : Mark.values()) marks.put(new JSONObject().put("id", mark.id).put("name", mark.name)
                .put("slot", mark.slot).put("description", mark.description).put("realm", 0).put("cost", Mark.cost()));
        return new JSONObject().put("items", list).put("drawItems", drawItems).put("accessoryItems", accessoryItems).put("pathItems", pathItems).put("marks", marks).put("herb", HERB).put("beast", BEAST).put("feeUnits", FEE_UNITS)
                .put("faceOptions", new JSONObject(FACE_CHOICES)).put("customFaceColors", true);
    }

    private static JSONObject gear(JSONObject player) {
        if (!player.has("gear")) {
            var equipped = new JSONObject();
            for (String slot : SLOTS) equipped.put(slot, "");
            player.put("gear", new JSONObject().put("owned", new JSONObject()).put("equipped", equipped).put("active", ""));
        }
        return player.getJSONObject("gear");
    }

    static boolean owns(JSONObject player, String id) {
        return gear(player).getJSONObject("owned").has(id);
    }

    private static String itemMark(JSONObject gear, String id) {
        var marks = gear.optJSONObject("marks");
        return marks == null ? "" : marks.optString(id);
    }

    static JSONObject view(JSONObject player, long points) {
        JSONObject gear = gear(player), owned = gear.getJSONObject("owned"), equipped = gear.getJSONObject("equipped");
        var inventory = new JSONArray();
        for (String id : owned.keySet().stream().sorted().toList()) {
            JSONObject roll = rolled(gear, id);
            String blueprint = roll == null ? id : roll.getString("id");
            var row = new JSONObject().put("id", blueprint).put("instanceId", id).put("realm", owned.getInt(id)).put("mark", itemMark(gear, id));
            if (roll != null) row.put("grade", roll.getInt("grade")).put("power", roll.getInt("power")).put("affix", roll.getString("affix"));
            final int recycleStones = recycleStones(gear, id, findItem(blueprint), row.getInt("realm"), roll);
            if (recycleStones > 0) row.put("recycleStones", recycleStones);
            inventory.put(row);
        }
        var savedLook = gear.optJSONObject("paperDoll");
        var wearing = publicAppearance(outfitForLook(savedLook, equipped.getString("outfit")), equipped.getString("dye"));
        for (var slot : COMBAT_SLOTS) {
            String id = equipped.optString(slot);
            wearing.put(slot, slot.equals("relic") ? publicRelic(id) : id);
        }
        var instances = new JSONObject();
        for (String slot : SLOTS) instances.put(slot, wornInstance(gear, slot));
        String active = gear.getString("active");
        return new JSONObject().put("owned", inventory).put("equipped", wearing).put("equippedInstances", instances)
                .put("activeInstance", active.isEmpty() ? "" : wornInstance(gear, item(active).slot))
                .put("active", gear.getString("active")).put("points", points)
                .put("paperDoll", publicPaperDoll(savedLook))
                .put("face", wardrobeFace(gear));
    }

    /** 款式未设置时沿用客户端默认外观，公开名片不读取本人保留的脸。 */
    static String publicPortraitVariant(JSONObject row) {
        String variant = row.optString("portraitVariant");
        return "male".equals(variant) || "female".equals(variant) ? variant : null;
    }

    static Object publicPaperDoll(JSONObject saved) {
        if (saved == null) return JSONObject.NULL;
        var appearance = new JSONObject();
        for (String layer : LOOK_LAYERS) appearance.put(layer, saved.getBoolean(layer));
        if (Item.TRAVELER.id.equals(saved.optString("outfit"))) appearance.put("outfit", Item.TRAVELER.id);
        JSONObject face = saved.optJSONObject("face");
        if (face != null) {
            var publicFace = new JSONObject();
            for (var choice : FACE_CHOICES.entrySet()) {
                String value = face.optString(choice.getKey());
                if (!choice.getValue().contains(value)) return appearance;
                publicFace.put(choice.getKey(), value);
            }
            for (String field : FACE_COLORS) {
                String color = face.optString(field);
                if (HEX_COLOR.matcher(color).matches()) publicFace.put(field, color.toLowerCase(Locale.ROOT));
            }
            appearance.put("face", publicFace);
        }
        return appearance;
    }

    /** 旧衣橱只认识原有的 36 种面容，且会随换装重新提交整张脸。此处只修改返回视图。 */
    static void projectOriginalFaces(JSONObject gearView, JSONArray nearby) {
        if (hasNewFace(gearView.optJSONObject("face"))) {
            gearView.remove("face");
            // 旧网页收到缺省搭配时可以试穿，不会把本人的新脸当成默认脸保存。
            gearView.remove("paperDoll");
        }
        for (int i = 0; i < nearby.length(); i++) {
            var look = nearby.getJSONObject(i).optJSONObject("paperDoll");
            if (look != null && hasNewFace(look.optJSONObject("face"))) look.remove("face");
        }
    }

    private static boolean hasNewFace(JSONObject face) {
        return face != null && FACE_CHOICES.keySet().stream().anyMatch(key -> !ORIGINAL_FACE_VALUES.contains(face.getString(key)));
    }

    private static JSONObject wardrobeFace(JSONObject gear) {
        JSONObject look = gear.optJSONObject("paperDoll");
        JSONObject face = look == null ? null : look.optJSONObject("face");
        return face == null ? gear.optJSONObject("face") : face;
    }

    // An older paper doll may have saved only the hat or only the creel.
    static String outfitForLook(JSONObject look, String fallback) {
        if (look == null) return fallback;
        if (Item.TRAVELER.id.equals(look.optString("outfit"))) return Item.TRAVELER.id;
        return look.getBoolean("hat") || look.getBoolean("basket") ? Item.FISHER.id : "";
    }

    private static void wearOutfit(JSONObject equipped, String id) {
        JSONObject appearance = publicAppearance(id, equipped.getString("dye"));
        equipped.put("outfit", appearance.getString("outfit")).put("dye", appearance.getString("dye"));
    }

    private static void restoreOutfit(JSONObject gear) {
        JSONObject equipped = gear.getJSONObject("equipped");
        wearOutfit(equipped, outfitForLook(gear.optJSONObject("paperDoll"), equipped.getString("outfit")));
        // 留下本人下次试穿时要用的脸。同图名片只读正在展示的 paperDoll。
        gear.put("face", wardrobeFace(gear));
        gear.remove("paperDoll");
    }

    private static JSONObject editFace(JSONObject input, JSONObject previous) {
        if (input == null || !input.keySet().containsAll(FACE_CHOICES.keySet())
                || input.keySet().stream().anyMatch(key -> !FACE_CHOICES.containsKey(key) && !FACE_COLORS.contains(key)))
            throw ApiV3WriteInputs.invalid();
        var result = new JSONObject();
        for (var field : FACE_CHOICES.entrySet()) {
            String choice = ApiV3WriteInputs.string(input, field.getKey(), 16, false);
            if (!field.getValue().contains(choice)) throw ApiV3WriteInputs.invalid();
            result.put(field.getKey(), choice);
        }
        for (String field : FACE_COLORS) {
            if (!input.has(field)) {
                // Older wardrobes send all four face choices without either color.
                if (previous != null && previous.has(field)) result.put(field, previous.getString(field));
            } else if (!input.isNull(field)) {
                if (!(input.get(field) instanceof String hex) || !HEX_COLOR.matcher(hex).matches())
                    throw ApiV3WriteInputs.invalid();
                result.put(field, hex.toLowerCase(Locale.ROOT));
            }
        }
        return result;
    }

    private static JSONObject changeLook(JSONObject gear, JSONObject input) {
        if (input.has("reset")) {
            inputs(input, "reset");
            if (!Boolean.TRUE.equals(input.opt("reset"))) throw ApiV3WriteInputs.invalid();
            restoreOutfit(gear);
            return new JSONObject().put("message", "已恢复整套外观");
        }
        if (!input.keySet().containsAll(LOOK_LAYERS)
                || input.keySet().stream().anyMatch(k -> !LOOK_LAYERS.contains(k) && !k.equals("outfit") && !k.equals("face")))
            throw ApiV3WriteInputs.invalid();
        var look = new JSONObject();
        for (String layer : LOOK_LAYERS) look.put(layer, ApiV3WriteInputs.bool(input, layer, false));
        JSONObject face = wardrobeFace(gear);
        if (input.has("face")) face = editFace(input.optJSONObject("face"), face);
        if (face != null) look.put("face", face);
        JSONObject owned = gear.getJSONObject("owned");
        check(!(look.getBoolean("hat") || look.getBoolean("basket")) || owned.has(Item.FISHER.id), "尚未持有烟波钓客");
        check(!look.getBoolean("sword") || owned.has(Item.TIDE_SWORD.id), "尚未持有潮生剑");
        var equipped = gear.getJSONObject("equipped");
        String outfit = outfitForLook(look, "");
        if (input.has("outfit")) {
            String requested = ApiV3WriteInputs.string(input, "outfit", 32, false);
            if (Item.TRAVELER.id.equals(requested)) {
                if (!outfit.isEmpty() || !look.getBoolean("robe")) throw ApiV3WriteInputs.invalid();
                check(owned.has(requested), "尚未持有青篁行者");
                outfit = requested;
            } else if (!requested.equals(outfit)) throw ApiV3WriteInputs.invalid();
        } else if (outfit.isEmpty() && look.getBoolean("robe") && Item.TRAVELER.id.equals(equipped.getString("outfit"))) {
            // 旧衣橱只修改脸或剑时，保留已穿的青篁套装。
            outfit = Item.TRAVELER.id;
        }
        if (Item.TRAVELER.id.equals(outfit)) look.put("outfit", outfit);
        wearOutfit(equipped, outfit);
        gear.remove("face");
        gear.put("paperDoll", look);
        return new JSONObject().put("message", "已保存纸娃娃装扮");
    }

    /** 只展示对外穿戴中的纸娃娃。恢复整套后，备用捏脸仍只对本人可见。 */
    static JSONObject publicChatLook(JSONObject saved, String equippedOutfit) {
        if (!hasPublicLayers(saved)) saved = null;
        JSONObject look = saved == null ? new JSONObject().put("robe", true).put("sword", false)
                : (JSONObject) publicPaperDoll(saved);
        String outfit = saved == null ? equippedOutfit : outfitForLook(look, "");
        if (Item.TRAVELER.id.equals(equippedOutfit) && (saved == null || !saved.has("outfit"))) outfit = equippedOutfit;
        boolean fisher = Item.FISHER.id.equals(outfit);
        if (Item.TRAVELER.id.equals(outfit)) look.put("outfit", outfit);
        if (fisher || Item.TRAVELER.id.equals(outfit)) look.put("robe", true);
        return look.put("hat", fisher).put("basket", fisher);
    }

    private static boolean hasPublicLayers(JSONObject saved) {
        return saved != null && LOOK_LAYERS.stream().allMatch(layer -> saved.opt(layer) instanceof Boolean);
    }

    static String publicRelic(String id) {
        for (Item item : Item.values()) if (item.slot.equals("relic") && item.id.equals(id)) return item.id;
        return "";
    }

    static JSONObject publicAppearance(String outfit, String dye) {
        String dress = Item.FISHER.id.equals(outfit) || Item.TRAVELER.id.equals(outfit) ? outfit : "";
        for (Item item : Item.values()) {
            if (item.slot.equals("dye") && item.id.equals(dye) && (item.requires.isEmpty() || item.requires.equals(dress)))
                return new JSONObject().put("outfit", dress).put("dye", item.id);
        }
        return new JSONObject().put("outfit", dress).put("dye", "");
    }

    private static JSONObject rolled(JSONObject gear, String id) {
        var rolls = gear.optJSONObject("rolls");
        return rolls == null ? null : rolls.optJSONObject(id);
    }

    static Item resolveItem(JSONObject player, String instance) {
        var roll = rolled(gear(player), instance);
        return item(roll == null ? instance : roll.getString("id"));
    }

    private static String wornInstance(JSONObject gear, String slot) {
        var instances = gear.optJSONObject("equippedInstances");
        return instances != null && instances.has(slot) ? instances.getString(slot) : gear.getJSONObject("equipped").optString(slot);
    }

    private static JSONObject map(JSONObject gear, String key) {
        if (!gear.has(key)) gear.put(key, new JSONObject());
        return gear.getJSONObject(key);
    }

    private static int recycleStones(JSONObject gear, String id, Item item, int realm, JSONObject roll) {
        if (item == null || !item.source.equals("craft") || !item.combat() || !itemMark(gear, id).isEmpty()
                || COMBAT_SLOTS.stream().anyMatch(slot -> wornInstance(gear, slot).equals(id))) return 0;
        final int grade = roll == null ? 0 : roll.getInt("grade");
        return CultivationRules.recycleFee(FEE_UNITS * CultivationRules.stoneRate(realm), grade);
    }

    static JSONObject quoteRecycling(JSONObject player, String id) {
        final JSONObject gear = gear(player), owned = gear.getJSONObject("owned");
        check(owned.has(id), "这件装备已不在行囊中");
        final JSONObject roll = rolled(gear, id);
        final String blueprint = roll == null ? id : roll.getString("id");
        final int realm = owned.getInt(id);
        final int stones = recycleStones(gear, id, findItem(blueprint), realm, roll);
        check(stones > 0, "这件装备当前不可回收");
        final JSONObject line = new JSONObject().put("instanceId", id).put("item", blueprint).put("realm", realm)
                .put("stones", stones).put("quantity", 1);
        if (roll != null) line.put("grade", roll.getInt("grade")).put("affix", roll.getString("affix"));
        return line;
    }

    static void removeRecycled(JSONObject player, String id, String blueprint) {
        final JSONObject gear = gear(player);
        gear.getJSONObject("owned").remove(id);
        final JSONObject rolls = gear.optJSONObject("rolls");
        if (rolls != null) rolls.remove(id);
        // 首件装备可能用了图纸 ID，回收后保留该编号，旧清单不能指向后来打造的新装备。
        if (id.equals(blueprint)) map(gear, "retiredForgeIds").put(id, true);
    }

    private static void checkRoute(JSONObject player, Item item) {
        if (item.discipline.isEmpty()) return;
        JSONObject path = CultivationPath.view(player);
        check(item.discipline.equals(path.optString("discipline")), "主修方向不符");
        check(item.oath.isEmpty() || item.oath.equals(path.optString("oath")), "仙魔道途不符");
    }

    private static void fillSlot(JSONObject loadout, JSONObject gear, String slot, String blueprint, String instance, int realm) {
        loadout.put(slot, blueprint).put(slot + "Realm", realm);
        if (slot.equals("weapon") || slot.equals("robe")) loadout.put(slot + "Mark", itemMark(gear, instance));
        var roll = rolled(gear, instance);
        if (roll == null) {
            loadout.remove(slot + "Power");
            loadout.remove(slot + "Affix");
        } else {
            loadout.put(slot + "Power", roll.getInt("power")).put(slot + "Affix", roll.getString("affix"));
        }
    }

    static JSONObject loadout(JSONObject player) {
        JSONObject gear = gear(player), equipped = gear.getJSONObject("equipped"), owned = gear.getJSONObject("owned");
        var loadout = new JSONObject().put("active", gear.getString("active")).put("path", CultivationPath.view(player));
        for (String slot : COMBAT_SLOTS) {
            String instance = wornInstance(gear, slot);
            fillSlot(loadout, gear, slot, equipped.optString(slot), instance, instance.isEmpty() ? -1 : owned.getInt(instance));
        }
        return loadout;
    }

    static JSONObject trialLoadout(JSONObject player, String id, int realm) {
        Item item = resolveItem(player, id);
        if (!item.combat()) throw ApiV3WriteInputs.invalid();
        int unlocked = player.getInt("realm");
        check(unlocked >= item.minRealm, "境界尚未解锁");
        checkRoute(player, item);
        if (realm == -1) realm = gear(player).getJSONObject("owned").optInt(id, item.source.equals("craft") ? unlocked : item.minRealm);
        check(realm >= item.minRealm && realm <= unlocked, "试用境阶尚未解锁");
        JSONObject loadout = loadout(player);
        String active = loadout.getString("active");
        if (item.exclusive()) loadout.put("active", item.id);
        else if (!active.isEmpty() && item(active).slot.equals(item.slot)) loadout.put("active", "");
        fillSlot(loadout, gear(player), item.slot, item.id, id, realm);
        return loadout;
    }

    // 路线试修统一借用未刻纹、未随机打造的基准武器，背包与永久选择均不受影响。
    static JSONObject loanWeapon(JSONObject player, String id) {
        Item item = item(id);
        if (item != Item.GAUNTLET && item != Item.BLADE) throw ApiV3WriteInputs.invalid();
        JSONObject loadout = loadout(player);
        String active = loadout.getString("active");
        if (!active.isEmpty() && item(active).slot.equals("weapon")) loadout.put("active", "");
        fillSlot(loadout, gear(player), "weapon", item.id, "", player.getInt("realm"));
        return loadout;
    }

    static void requirePurchasable(JSONObject player, Item item) {
        if (!item.source.equals("points")) throw ApiV3WriteInputs.invalid();
        check(player.getInt("realm") >= item.minRealm, "境界尚未解锁");
        JSONObject owned = gear(player).getJSONObject("owned");
        if (owned.has(item.id)) throw new ApiV3Exception(409, "already_owned", "已永久持有此物品");
        check(item.requires.isEmpty() || owned.has(item.requires), "请先取得对应时装");
    }

    static void grantPurchase(JSONObject player, Item item) {
        requirePurchasable(player, item);
        gear(player).getJSONObject("owned").put(item.id, item.minRealm);
    }

    static void grantDraw(JSONObject player, Item item) {
        if (!item.source.equals("draw")) throw ApiV3WriteInputs.invalid();
        check(player.getInt("realm") >= item.minRealm, "境界尚未解锁");
        check(!owns(player, item.id), "已永久持有此物品");
        gear(player).getJSONObject("owned").put(item.id, item.minRealm);
    }

    static void grantGardenDye(JSONObject player, String id) {
        Item item = item(id);
        if (!item.source.equals("garden") || item.minRealm > player.getInt("realm")) throw ApiV3WriteInputs.invalid();
        gear(player).getJSONObject("owned").put(id, item.minRealm);
    }

    static void inputs(JSONObject input, String... keys) {
        if (!input.keySet().equals(Set.of(keys))) throw ApiV3WriteInputs.invalid();
    }

    static JSONObject command(JSONObject player, String action, JSONObject input) {
        String id = ApiV3WriteInputs.string(input, "item", 32, false);
        JSONObject gear = gear(player), equipped = gear.getJSONObject("equipped"), owned = gear.getJSONObject("owned");
        switch (action) {
            case "gear-look" -> { return changeLook(gear, input); }
            case "gear-equip" -> {
                inputs(input, "slot", "item");
                String slot = ApiV3WriteInputs.string(input, "slot", 16, false);
                if (!SLOTS.contains(slot)) throw ApiV3WriteInputs.invalid();
                if (!id.isEmpty()) {
                    Item item = resolveItem(player, id);
                    checkRoute(player, item);
                    if (!slot.equals(item.slot)) throw ApiV3WriteInputs.invalid();
                    check(owned.has(id), "尚未持有此物品");
                    if (item.combat()) check(owned.getInt(id) <= player.getInt("realm"), "这件装备的境阶尚未解锁");
                    if (slot.equals("dye")) check(item.requires.isEmpty()
                            || item.requires.equals(outfitForLook(gear.optJSONObject("paperDoll"), equipped.getString("outfit"))),
                            "请先穿上对应时装");
                }
                String old = equipped.optString(slot);
                if (!wornInstance(gear, slot).equals(id) && old.equals(gear.getString("active"))) gear.put("active", "");
                if (slot.equals("outfit")) {
                    wearOutfit(equipped, id);
                    JSONObject look = gear.optJSONObject("paperDoll");
                    if (look != null) {
                        boolean fisher = Item.FISHER.id.equals(id);
                        look.put("robe", true).put("hat", fisher).put("basket", fisher);
                        if (Item.TRAVELER.id.equals(id)) look.put("outfit", id);
                        else look.remove("outfit");
                    }
                } else if (COMBAT_SLOTS.contains(slot)) {
                    equipped.put(slot, id.isEmpty() ? "" : resolveItem(player, id).id);
                    map(gear, "equippedInstances").put(slot, id);
                } else equipped.put(slot, id);
                return new JSONObject().put("message", id.isEmpty() ? "已卸下" : "已穿戴" + resolveItem(player, id).name);
            }
            case "gear-attune" -> {
                inputs(input, "item");
                if (!id.isEmpty()) {
                    Item item = resolveItem(player, id);
                    if (!item.exclusive()) throw ApiV3WriteInputs.invalid();
                    check(owned.has(id) && wornInstance(gear, item.slot).equals(id), "请先穿戴对应装备");
                }
                gear.put("active", id.isEmpty() ? "" : resolveItem(player, id).id);
                return new JSONObject().put("message", id.isEmpty() ? "已关闭专属战技" : "已激活" + resolveItem(player, id).name + "战技");
            }
            case "gear-engrave" -> {
                inputs(input, "item", "mark");
                Item item = resolveItem(player, id);
                Mark mark = Mark.forItem(ApiV3WriteInputs.string(input, "mark", 16, false), item);
                check(owned.has(id), "请先取得要刻纹的装备");
                check(itemMark(gear, id).isEmpty(), "这件装备已刻过器纹");
                var stock = player.getJSONArray("materials").getJSONObject(0).getJSONObject("reagents");
                check(stock.getLong("grit") >= Mark.GRIT && stock.getLong("marrow") >= Mark.MARROW,
                        "刻纹需青溪细砂两份、竹狼灵髓一份");
                var cost = CultivationRules.spend(player, 0, 0, 0, 0).put("reagents", Mark.cost());
                stock.put("grit", stock.getLong("grit") - Mark.GRIT).put("marrow", stock.getLong("marrow") - Mark.MARROW);
                if (!gear.has("marks")) gear.put("marks", new JSONObject());
                gear.getJSONObject("marks").put(id, mark.id);
                return new JSONObject().put("item", id).put("mark", mark.id)
                        .put("cost", cost)
                        .put("message", item.name + "已刻上" + mark.name);
            }
            case "gear-forge", "gear-reforge" -> {
                inputs(input, "item", "realm");
                boolean forge = action.equals("gear-forge");
                Item item = forge ? item(id) : resolveItem(player, id);
                if (!item.combat()) throw ApiV3WriteInputs.invalid();
                int realm = ApiV3WriteInputs.integer(input, "realm", -1, 0, 8);
                check(realm >= item.minRealm && realm <= player.getInt("realm"), "尚未解锁该境阶");
                checkRoute(player, item);
                if (forge) {
                    check(item.source.equals("craft"), "该物品不可打造");
                    check(item.oath.isEmpty() || realm == item.minRealm, "仙魔本命首铸须用化神图纸及材料");
                } else check(owned.has(id) && realm == owned.getInt(id) + 1, "重铸须选择持有装备的下一境阶");
                JSONObject cost = CultivationRules.spend(player, realm, HERB, BEAST, (long) FEE_UNITS * CultivationRules.stoneRate(realm));
                String instance = id;
                if (forge) {
                    final JSONObject retired = gear.optJSONObject("retiredForgeIds");
                    if (owned.has(id) || (retired != null && retired.has(id))) {
                        int serial = Math.incrementExact(gear.optInt("forgeSerial"));
                        instance = "f-" + serial;
                        gear.put("forgeSerial", serial);
                    }
                    map(gear, "rolls").put(instance, CultivationForge.roll(item, FORGE_RANDOM));
                }
                owned.put(instance, realm);
                JSONObject result = new JSONObject().put("item", item.id).put("instanceId", instance).put("realm", realm).put("cost", cost)
                        .put("message", (forge ? "已打造" : "已重铸") + item.name);
                JSONObject roll = rolled(gear, instance);
                if (roll != null) {
                    result.put("grade", roll.getInt("grade")).put("power", roll.getInt("power")).put("affix", roll.getString("affix"));
                    result.put("message", (forge ? "已打造" : "已重铸") + CultivationForge.gradeName(roll.getInt("grade")) + item.name);
                }
                return result;
            }
            default -> throw ApiV3WriteInputs.invalid();
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new ApiV3Exception(409, "cultivation_unavailable", message);
    }
}
