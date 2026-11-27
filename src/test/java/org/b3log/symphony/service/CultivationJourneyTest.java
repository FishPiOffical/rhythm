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

/** 游戏原有养成资源独立于画页、种子和永久衣橱染方。 */
public final class CultivationJourneyTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long DURATION = 8 * 3_600_000L;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void conflict(Runnable action) {
        try {
            action.run();
            throw new AssertionError("应拒绝此次操作");
        } catch (ApiV3Exception expected) {
            check(expected.status == 409, "拒绝的状态不正确");
        }
    }

    private static void garden(JSONObject p, String action, int region, long now) {
        CultivationJourneyService.garden(p, action, new JSONObject().put("region", region), now);
    }

    private static void gardenBoundaries() {
        var p = CultivationRules.initial(NOW);
        var before = new JSONObject(p.toString());
        p.put("worldRegion", 2);
        conflict(() -> garden(p, "garden-gather", 0, NOW));
        conflict(() -> garden(p, "garden-gather", 2, NOW));
        p.put("realm", 2).put("worldRegion", 1);
        conflict(() -> garden(p, "garden-gather", 2, NOW));
        p.put("worldRegion", 0);
        garden(p, "garden-gather", 0, NOW);
        conflict(() -> garden(p, "garden-gather", 0, NOW));
        p.put("worldRegion", 2);
        garden(p, "garden-gather", 2, NOW);
        garden(p, "garden-plant", 2, NOW);
        conflict(() -> garden(p, "garden-gather", 2, NOW));
        conflict(() -> garden(p, "garden-plant", 0, NOW));
        check(p.getJSONArray("gardenSeeds").length() == 1, "占用中的灵圃不能吃掉下一份种子");
        for (int region : new int[]{2, 0}) {
            long start = region == 2 ? NOW : NOW + DURATION;
            if (region == 0) garden(p, "garden-plant", region, start);
            check(p.getJSONObject("gardenPlot").getLong("readyAt") == start + DURATION, "灵圃成熟时间");
            conflict(() -> garden(p, "garden-harvest", region, start + DURATION - 1));
            garden(p, "garden-harvest", region, start + DURATION);
            conflict(() -> garden(p, "garden-harvest", region, start + DURATION));
            p.put("worldRegion", region);
            conflict(() -> garden(p, "garden-gather", region, start + DURATION));
            String item = region == 0 ? "mist-dye" : "ember-dye";
            check(CultivationEquipment.owns(p, item), "获得同图的染方");
            check(CultivationEquipment.publicAppearance("", item).getString("dye").equals(item), "基础衣袍可用灵圃染方");
        }
        check(p.getJSONArray("gardenSeeds").isEmpty() && !p.has("gardenPlot"), "两次收获用完染种");
        for (String key : new String[]{"materials", "stones", "food", "xp", "stacks"}) {
            check(JSONObject.valueToString(before.get(key)).equals(JSONObject.valueToString(p.get(key))), "灵圃改动了" + key);
        }
    }

    private static void collectedPages() {
        var p = CultivationRules.initial(NOW);
        var journey = new CultivationJourneyService();
        var first = new JSONObject().put("region", 0).put("route", "cart").put("pet", "fox").put("mount", "old").put("story", "旧版手记");
        CultivationJourneyService.collect(p, first);
        CultivationJourneyService.collect(p, new JSONObject(first.toString()).put("pet", "cat").put("mount", "new").put("story", "新手记"));
        CultivationJourneyService.collect(p, new JSONObject(first.toString()).put("region", 1));
        var pages = p.getJSONObject("journeyPages");
        check(pages.length() == 2 && pages.getJSONObject("0/cart").getString("mount").equals("old")
                && pages.getJSONObject("0/cart").getString("pet").equals("fox")
                && pages.getJSONObject("0/cart").getString("story").equals("旧版手记"), "保留首次路线的故事、宠物与坐骑");
        var catalog = journey.catalog();
        check(catalog.getJSONArray("routes").length() == 3 && catalog.getInt("growHours") == 8
                && catalog.getJSONArray("seeds").length() == 9, "驿站和灵圃目录");
    }

    private static void allMaps() throws Exception {
        var journey = new CultivationJourneyService();
        var catalog = journey.catalog();
        var seeds = catalog.getJSONArray("seeds");
        var regions = new HashSet<Integer>();
        var dyes = new HashSet<String>();
        var colors = new HashSet<String>();
        var stories = new HashSet<String>();
        var player = CultivationRules.initial(NOW);
        var before = new JSONObject(player.toString());
        for (int i = 0; i < seeds.length(); i++) {
            var seed = seeds.getJSONObject(i);
            int region = seed.getInt("region");
            String dye = seed.getString("dye"), swatch = seed.getString("swatch");
            var item = CultivationEquipment.item(dye);
            check(region == i && regions.add(region), "地图ID唯一且按境阶排列");
            check(dyes.add(dye) && item.source.equals("garden") && item.minRealm == region, "地图与衣橱共用染方");
            check(colors.add(swatch) && swatch.matches("#[0-9A-F]{6}"), "各图显示六位色值");
            check(seed.getString("name").startsWith(CultivationRules.mapName(region)), "按图寻种");

            player.put("realm", region).put("worldRegion", region);
            long start = NOW + region * DURATION;
            garden(player, "garden-gather", region, start);
            garden(player, "garden-plant", region, start);
            conflict(() -> garden(player, "garden-harvest", region, start + DURATION - 1));
            garden(player, "garden-harvest", region, start + DURATION);
            conflict(() -> garden(player, "garden-gather", region, start + DURATION));
            CultivationEquipment.command(player, "gear-equip", new JSONObject().put("slot", "dye").put("item", dye));
            var equipped = CultivationEquipment.view(player, 0).getJSONObject("equipped");
            check(equipped.getString("outfit").isEmpty() && equipped.getString("dye").equals(dye), "全部染方可穿在基础道袍上");
            check(CultivationEquipment.publicAppearance("", dye).getString("dye").equals(dye), "同图道友可见");
            for (var route : CultivationJourneyService.Route.values()) {
                String story = route.story(region);
                int startOfText = story.indexOf(" · ") + 3;
                check(story.startsWith(CultivationRules.mapName(region) + " · "), "故事所属地图");
                String text = story.substring(startOfText);
                check(!text.isBlank() && stories.add(text), "各条路线各有一段故事");
                check(!catalog.toString().contains(text), "出发前的目录不透露路线正文");
            }
            var result = journey.command("1", player, "trip-go",
                    new JSONObject().put("region", region).put("route", "foot"), start);
            var saved = player.getJSONObject("journeyPages").getJSONObject(region + "/foot");
            check(saved.getString("story").equals(CultivationJourneyService.Route.foot.story(region))
                    && saved.getString("story").equals(result.getString("message")), "真实步行入口保存本区域故事");
        }
        check(regions.size() == 9 && stories.size() == 27, "九境二十七条路线");
        check(CultivationEquipment.view(player, 0).getJSONArray("owned").length() == 9, "每图只有一份永久染方");
        for (String key : new String[]{"materials", "stones", "food", "xp", "stacks"}) {
            check(JSONObject.valueToString(before.get(key)).equals(JSONObject.valueToString(player.get(key))),
                    "旅行染色改动了" + key);
        }
    }

    private static void oldSaves() {
        var p = CultivationRules.initial(NOW);
        p.put("realm", 2).put("gardenSeeds", new JSONArray().put(0))
                .put("gardenPlot", new JSONObject().put("region", 2).put("readyAt", NOW));
        garden(p, "garden-harvest", 2, NOW);
        check(CultivationEquipment.owns(p, "ember-dye"), "保留旧金蕊的收获");
        garden(p, "garden-plant", 0, NOW);
        garden(p, "garden-harvest", 0, NOW + DURATION);
        check(CultivationEquipment.owns(p, "mist-dye"), "旧霜竹种子可继续栽培");
        var corruptPlot = new JSONObject().put("region", 9).put("readyAt", NOW);
        p.put("gardenPlot", corruptPlot);
        var original = new JSONObject(p.toString());
        try {
            garden(p, "garden-harvest", 9, NOW);
            throw new AssertionError("未知地图不能生成染方");
        } catch (ApiV3Exception expected) {
            check(expected.status == 422 && original.similar(p), "未知种源应报错并保留原状");
        }
    }

    public static void main(String[] args) throws Exception {
        collectedPages();
        gardenBoundaries();
        oldSaves();
        allMaps();
        System.out.println("CultivationJourneyTest OK");
    }
}
