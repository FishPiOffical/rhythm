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

import java.util.HashSet;
import java.util.List;

public class CultivationEncountersTest {
    private static void check(boolean valid, String label) {
        if (!valid) throw new AssertionError(label);
    }

    private static void reject(JSONObject input, int region, int status) {
        try {
            CultivationEncounters.path(input, region);
            throw new AssertionError(input.toString());
        } catch (ApiV3Exception expected) {
            check(expected.status == status, "明确的路线错误码");
        }
    }

    public static void main(String[] args) {
        routes();
        contentsAndCollection();
        oldSave();
        bambooStory();
        System.out.println("CultivationEncountersTest OK");
    }

    private static void routes() {
        var empty = new JSONObject();
        check(CultivationEncounters.path(empty, 8) == null, "旧探索各地图照常生效");
        check(CultivationEncounters.journal(empty).isEmpty() && empty.isEmpty(), "读取旧存档不新增记录");
        reject(new JSONObject().put("region", 0), 0, 422);
        reject(new JSONObject().put("petId", "1"), 0, 422);
        reject(new JSONObject().put("path", "missing"), 0, 422);
        reject(new JSONObject().put("path", JSONObject.NULL), 0, 422);
        reject(new JSONObject().put("path", "scent"), 0, 422);
        reject(new JSONObject().put("path", "scent").put("petId", 1), 0, 422);
        reject(new JSONObject().put("path", "footprints").put("petId", "1"), 0, 422);
        var footprints = new JSONObject().put("path", "footprints");
        var scent = new JSONObject().put("path", "scent").put("petId", "1");
        reject(footprints, 1, 409);
        reject(scent, 3, 409);
        check(CultivationEncounters.path(footprints, 0) == CultivationEncounters.Path.footprints, "青竹谷旧独行");
        check(CultivationEncounters.path(scent, 0) == CultivationEncounters.Path.scent, "青竹谷旧携宠");
        for (Object invalid : List.of("1", 1.1, 9, -1, JSONObject.NULL)) reject(footprints.put("region", invalid), 1, 422);
        for (int region = 0; region < 9; region++) {
            check(CultivationEncounters.path(footprints.put("region", region), region) == CultivationEncounters.Path.footprints, "当前地图可独行");
            check(CultivationEncounters.path(scent.put("region", region), region) == CultivationEncounters.Path.scent, "当前地图可携宠");
            reject(footprints, (region + 1) % 9, 409);
            reject(scent, (region + 8) % 9, 409);
        }
    }

    private static void contentsAndCollection() {
        var player = new JSONObject().put("journeyPages", new JSONObject().put("0/foot", "已有画页"));
        var map = CultivationWorld.catalog().getJSONArray("regions");
        var goods = CultivationRules.catalog().getJSONArray("realms");
        var pet = new JSONObject().put("id", "1").put("species", "momota").put("name", "团团");
        var titles = new HashSet<String>();
        var scenes = new HashSet<String>();
        int at = 0;
        for (int region = 8; region >= 0; region--) {
            var names = map.getJSONObject(region).getJSONObject("encounter");
            for (var path : CultivationEncounters.Path.values()) {
                check(titles.add(names.getString(path.name())), "九图各有独立路线标题");
                for (var draw : CultivationWorld.Exploration.values()) {
                    var page = CultivationEncounters.visit(player, region, path, path == CultivationEncounters.Path.scent ? pet : null, draw, ++at);
                    String story = page.getString("story");
                    check(page.getInt("region") == region && page.getString("title").equals(names.getString(path.name())), "回执与目录同图同名");
                    check(page.isNull("companion") == (path == CultivationEncounters.Path.footprints), "只有携宠快照才有宠物");
                    if (path == CultivationEncounters.Path.scent) check(story.startsWith("团团") && page.getJSONObject("companion").similar(pet), "确认为本次出游的宠物");
                    if (region > 0) {
                        check(story.contains(map.getJSONObject(region).getString("ordinaryName")) || story.contains(map.getJSONObject(region).getString("eliteName")), "写实当地魔兽");
                        String material = goods.getJSONObject(region).getString(draw == CultivationWorld.Exploration.HEALER ? "beastName" : "herbName");
                        check(story.contains(material), "叙事与当地此次确实有产出的材料一致：" + material);
                    }
                    check(scenes.add(story), "不同地图与路线有各自的三种结局");
                }
            }
        }
        var journal = CultivationEncounters.journal(player);
        check(journal.length() == 18 && player.getJSONArray("encounterJournal").length() == 16, "十八条首篇分开收录");
        check(scenes.size() == 54 && titles.size() == 18, "九图两条路线三个结局");
        for (int i = 0; i < journal.length(); i++) check(journal.getJSONObject(i).getInt("at") == 1 + i * 3, "手记按首次完成时间排序");
        var grove = CultivationEncounters.groveJournal(player);
        check(grove.length() == 2 && !grove.getJSONObject(0).has("region"), "青竹谷继续给旧版结构");
        check(player.getJSONObject("journeyPages").getString("0/foot").equals("已有画页"), "驿站画页保留");
        var stories = new HashSet<String>();
        for (String species : List.of("momota", "hexiaotun", "yubingmiao", "paixiaoyu", "future_species")) {
            var next = new JSONObject().put("id", "2").put("name", "小满").put("species", species);
            var page = CultivationEncounters.visit(player, 0, CultivationEncounters.Path.scent, next, CultivationWorld.Exploration.HEALER, 200);
            stories.add(page.getString("story"));
        }
        check(stories.size() == 5, "青竹谷四种宠物原动作和未知物种");
        check(CultivationEncounters.journal(player).similar(journal), "换宠重游不覆盖首篇");
    }

    private static void bambooStory() {
        var endings = List.of("一排细小的爪印停在溪石旁，石缝里长着一丛青节竹髓。",
                "你掬水洗净一块滚石，青白的石纹在掌心里亮了起来。", "竹棚里的药师正翻找吹落的药笺。你把它从笋壳里拾回，换来一包行路的补给。");
        var pet = new JSONObject().put("id", "1").put("name", "团团").put("species", "yubingmiao");
        String catLead = "团团伏在竹篱上闻了闻，轻轻跳下去，用尾尖拨开一簇湿草。";
        for (var draw : CultivationWorld.Exploration.values()) {
            String end = endings.get(draw.ordinal());
            var alone = CultivationEncounters.visit(new JSONObject(), 0, CultivationEncounters.Path.footprints, null, draw, 4);
            var together = CultivationEncounters.visit(new JSONObject(), 0, CultivationEncounters.Path.scent, pet, draw, 4);
            check(alone.getString("story").equals("你沿着湿泥里的小脚印走过一架竹桥。" + end), "青竹谷独行保留原文");
            check(together.getString("story").equals(catLead + end), "青竹谷携宠保留原文");
        }
    }

    private static void oldSave() {
        var oldPet = new JSONObject().put("id", "1").put("name", "旧名").put("species", "momota");
        var page = new JSONObject().put("path", "scent").put("at", 1_800_000_000_042L).put("title", "当年的标题").put("story", "当年的原文").put("companion", oldPet);
        var player = new JSONObject().put("groveJournal", new JSONArray().put(page));
        var view = CultivationEncounters.journal(player).getJSONObject(0);
        check(view.getInt("region") == 0 && view.getString("story").equals("当年的原文"), "旧青竹谷手记挂到正确地图");
        check(!page.has("region") && !player.has("encounterJournal"), "读取旧记录无写入");
        var newPet = new JSONObject().put("id", "2").put("name", "新名").put("species", "hexiaotun");
        CultivationEncounters.visit(player, 0, CultivationEncounters.Path.scent, newPet, CultivationWorld.Exploration.ORE, 1_800_000_000_080L);
        check(CultivationEncounters.journal(player).getJSONObject(0).similar(view), "不改旧标题、原文、时间和宠物");
        var replay = CultivationRules.presentReceipt(new JSONObject().put("action", "explore").put("grove", new JSONObject(page.toString())));
        check(replay.getJSONObject("grove").similar(view), "旧幂等回执补来源于青竹谷");
        replay.getJSONObject("grove").put("region", 8);
        check(CultivationRules.presentReceipt(replay).getJSONObject("grove").getInt("region") == 8, "新回执保留原图");
        check(!CultivationRules.presentReceipt(new JSONObject().put("action", "explore")).has("grove"), "旧无参探索没有手记");
    }
}
