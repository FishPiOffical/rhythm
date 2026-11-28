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

import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;

/** 奇遇只选择叙事，奖励和配额由地图探索事务结算。 */
final class CultivationEncounters {
    enum Path { footprints, scent }

    private record Trails(String footTitle, String scentTitle, String alone, String withPet,
                          String herbs, String ore, String healer) {
        String title(Path path) { return path == Path.footprints ? footTitle : scentTitle; }

        String ending(CultivationWorld.Exploration draw) {
            return switch (draw) {
                case HERBS -> herbs;
                case ORE -> ore;
                case HEALER -> healer;
            };
        }
    }

    private static final Trails[] REGIONS = {
        new Trails("竹泥里的足印", "竹风捎来的气味",
                "你沿着湿泥里的小脚印走过一架竹桥。", "",
                "一排细小的爪印停在溪石旁，石缝里长着一丛青节竹髓。",
                "你掬水洗净一块滚石，青白的石纹在掌心里亮了起来。",
                "竹棚里的药师正翻找吹落的药笺。你把它从笋壳里拾回，换来一包行路的补给。"),
        new Trails("雾梯上的鹿蹄", "松烟里的干草香",
                "雾吞了石梯，你踩着云纹鹿留下的半月蹄印，在第三道拐弯找回山路。",
                "闻见松烟里混着干草香，在一棵歪松旁停下。树后有头云纹鹿，角上还挂着草绳。",
                "云气在歪松背面凝成水珠，水珠底下，一层层卧云芝正从树皮里探出头。",
                "顺着卧云芝上滚落的露珠，你听见石梯底下有空响。撬开松动的踏石，石脉露了出来。",
                "一个药师被雾困在上一段石梯。你摇响鹿铃替他指路，他抵达松下，取出云纹灵骨教你辨纹。"),
        new Trails("灰坡上的翼印", "风口的焦花香",
                "热风吹走浮灰，坡面露出赤羽鸮落地时两翅扇开的浅沟。你循沟避开了烫脚的石头。",
                "在两股热风之间辨出焦花香，带你找到赤羽鸮歇脚的背阴岩。",
                "丹霞花的外瓣焦黑，花心却还红着。你掸掉花上的灰，看清它扎根的那条地缝。",
                "一朵丹霞花从玄黑的岩缝中长出。缝里的红光随云影明灭，原来有灵石贴着岩壁。",
                "看炉的药师被烟迷了眼。你帮他把炉口转向下风，他拿赤焰翎扫净炉灰，露出压在下面的药包。"),
        new Trails("退水后的爪沟", "芦荡里的莲香",
                "污泥里有两排沼泽鳞鳄爪沟。你等沟底的水倒流，踩着刚露出的堤背穿过浅泽。",
                "从芦荡的水腥里找出一缕莲香。你们等沼泽鳞鳄游开，才绕进那片回水湾。",
                "芦杆挂住了碧潭莲的长茎，你解开那一结，看见莲叶底下连着一整片浅泥滩。",
                "碧潭莲的倒影被泉眼搅碎。你探手移开泉眼上的蚌壳，看见水下嵌着一排灵石。",
                "药师的小舟搁在泥上。你撑住船头让他把药筐搬回舱里，他从筐底挑出透光的碧水鳞。"),
        new Trails("朝阳下的豹踪", "逆风的葵香",
                "草籽上的露还没干，逐光豹的每一步都在草坡上留下暗斑。你趁日头升起前跟了上去。",
                "迎着风偏离了小路。前方一头逐光豹穿过葵田，惊起的花粉在空中划出一道金线。",
                "大半片逐日葵都朝着太阳，唯有坡底一排朝着水洼。你走过去，看见晨光正从水面折回来。",
                "逐日葵的影子缓缓移开，草皮下闪了一下。你拨开草根，找到了把阳光折回田里的灵石。",
                "药师赶着在日落前封好药瓶。你用斗篷遮住斜阳，他把最后一瓶流光兽血移入阴凉处，分给你一份。"),
        new Trails("倒悬的爪痕", "雾镜后的藤香",
                "虚空蝠倒挂的爪痕印在一片浮石底面。你转过浮石，发现镜中的峡口才是去路。",
                "闻出雾镜两侧只有一边带着藤香。一群虚空蝠正从那一面飞来，你跟着它们穿过了镜雾。",
                "崖上垂下的空明藤有两个影子。你没有碰影子，只沿着藤身上的水珠摸到了根。",
                "空明藤在半空绕了个弯。你顺着它托起的重量伸手，原来看似空处嵌着一块透明灵石。",
                "药师隔着雾镜喊你，他的药筐却落在你这边。你沿藤把筐送过去，他用蜃雾晶照亮了回路。"),
        new Trails("退潮时的鳐痕", "浮标下的藻香",
                "退潮后的沙面上，星沙鳐划出一道宽弧。你沿着弧线走，赶在下一浪前登上暗礁。",
                "在一排浮标前认准了挂藻的那一个。星沙鳐正贴着浮标的绳影游，你随它找到一处静水。",
                "星砂藻缠着一段旧缆绳。你把缆绳从礁口挪开，水下顿时亮起细碎的蓝光。",
                "一蓬星砂藻随浪忽明忽暗，最深处却有一点光始终不动。你俯身探进潮池，摸到了灵石。",
                "药师把耳朵贴在礁石上等回潮声。你帮他系牢药篓，他取出潮音珠同你听了一回海底的回响。"),
        new Trails("雪阶上的鹤印", "雷雨后的芝香",
                "霜翎鹤在雪阶上一步一停。你跟着它三趾间的空隙落脚，避开了还在吐电的铜钉。",
                "在雨后的石栏旁停下，气味从铜柱背面传来。一只霜翎鹤正在那里甩去翅上的冰珠。",
                "被雷劈开的柱座里冒出霜雷芝。你等最后一丝电光沉下去，才拨开遮住芝盖的残雪。",
                "霜雷芝在台阶缝里震个不停。你循着震动摸到松脱的石板，板下的灵石还带着余温。",
                "药师的药幡缠上了避雷索。你趁雷歇解开死结，他拈起引雷翎，替你引开索上的最后一点电光。"),
        new Trails("阙门前的兽辙", "石隙里的穗香",
                "守阙石兽在空门前踱出两道深辙。你照着它每次折返的落点，绕过一排会翻的地砖。",
                "从石隙的冷风里嗅出了谷穗的暖香。守阙石兽低下头，你跟着它的影子穿过了半扇阙门。",
                "风把天门金穗吹向同一个方向。你顺着穗尖扒开瓦砾，找到了古门后那方还在结穗的小田。",
                "天门金穗轻轻敲着一块门砖。你把耳朵贴过去听，有空响的砖后露出一缕灵石的光。",
                "门轴卡住了药师的独轮车。你托起车辕，让他从车底取出滚落的镇阙灵核，车子终于出了门。")
    };

    private static final String[] GROVE_FIELDS = {"path", "at", "title", "story", "companion"};

    private CultivationEncounters() {}

    static JSONObject catalog(int region) {
        Trails trails = REGIONS[region];
        return new JSONObject().put("footprints", trails.footTitle()).put("scent", trails.scentTitle());
    }

    static Path path(JSONObject input, int currentRegion) {
        if (!input.has("path")) {
            if (input.has("petId") || input.has("region")) throw ApiV3WriteInputs.invalid();
            return null;
        }
        Path path = switch (ApiV3WriteInputs.string(input, "path", 12, false)) {
            case "footprints" -> Path.footprints;
            case "scent" -> Path.scent;
            default -> throw ApiV3WriteInputs.invalid();
        };
        if (path == Path.scent) {
            if (!ApiV3WriteInputs.string(input, "petId", 19, false).matches("[1-9][0-9]{0,18}")) {
                throw ApiV3WriteInputs.invalid();
            }
        } else if (input.has("petId")) {
            throw ApiV3WriteInputs.invalid();
        }
        int requested = ApiV3WriteInputs.integer(input, "region", 0, 0, REGIONS.length - 1);
        if (currentRegion != requested) throw CultivationWorld.denied("这条路线位于" + CultivationWorld.regionName(requested) + "，请重新选择当前地图的路线");
        return path;
    }

    static JSONArray groveJournal(JSONObject player) {
        return player.has("groveJournal") ? player.getJSONArray("groveJournal") : new JSONArray();
    }

    static JSONArray journal(JSONObject player) {
        var all = new ArrayList<JSONObject>();
        for (Object entry : groveJournal(player)) {
            all.add(new JSONObject((JSONObject) entry, GROVE_FIELDS).put("region", 0));
        }
        if (player.has("encounterJournal")) {
            for (Object entry : player.getJSONArray("encounterJournal")) all.add((JSONObject) entry);
        }
        all.sort(Comparator.comparingLong(entry -> entry.getLong("at")));
        return new JSONArray(all);
    }

    static String trailLead(int region, Path path, JSONObject pet) {
        Trails trails = REGIONS[region];
        if (path == Path.footprints) return trails.alone();
        return pet.getString("name") + (region == 0 ? bambooScent(pet.getString("species")) : "") + trails.withPet();
    }

    static JSONObject visit(JSONObject player, int region, Path path, JSONObject pet, CultivationWorld.Exploration draw, long now) {
        Trails trails = REGIONS[region];
        String lead = trailLead(region, path, pet);
        JSONObject page = new JSONObject().put("region", region).put("path", path.name()).put("at", now)
                .put("title", trails.title(path)).put("story", lead + trails.ending(draw)).put("companion", pet == null ? JSONObject.NULL
                        : new JSONObject(pet, new String[]{"id", "species", "name"}));
        String key = region == 0 ? "groveJournal" : "encounterJournal";
        JSONArray pages = player.has(key) ? player.getJSONArray(key) : new JSONArray();
        for (int i = 0; i < pages.length(); i++) {
            JSONObject prior = pages.getJSONObject(i);
            if (prior.optInt("region", 0) == region && path.name().equals(prior.getString("path"))) return page;
        }
        // 青竹谷沿用原存档形状，旧版本仍能正确识别两条首篇。
        pages.put(region == 0 ? new JSONObject(page, GROVE_FIELDS) : page);
        player.put(key, pages);
        return page;
    }

    private static String bambooScent(String species) {
        return switch (species) {
            case "momota" -> "贴着水面嗅了嗅，拨开一团顺水漂来的竹叶，带你游过浅溪。";
            case "hexiaotun" -> "从荷叶间探出头，迎着竹风转了个圈，把你引到背风的泥滩。";
            case "yubingmiao" -> "伏在竹篱上闻了闻，轻轻跳下去，用尾尖拨开一簇湿草。";
            case "paixiaoyu" -> "循着泉眼的气味钻入竹桥下，甩起的水珠在岸边画出一条路。";
            default -> "嗅了嗅竹叶上的露水，领你走进笋壳半掩的小径。";
        };
    }
}
