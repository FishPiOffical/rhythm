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
        conflict(() -> garden(p, "garden-gather", 1, NOW));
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
        var first = new JSONObject().put("region", 0).put("route", "cart").put("pet", "fox").put("mount", "old");
        CultivationJourneyService.collect(p, first);
        CultivationJourneyService.collect(p, new JSONObject(first.toString()).put("pet", "cat").put("mount", "new"));
        CultivationJourneyService.collect(p, new JSONObject(first.toString()).put("region", 1));
        var pages = p.getJSONObject("journeyPages");
        check(pages.length() == 2 && pages.getJSONObject("0/cart").getString("mount").equals("old")
                && pages.getJSONObject("0/cart").getString("pet").equals("fox"), "只保存首次路线的宠物与坐骑");
        var catalog = journey.catalog();
        check(catalog.getJSONArray("routes").length() == 3 && catalog.getInt("growHours") == 8
                && catalog.getJSONArray("seeds").length() == 2, "驿站和灵圃目录");
    }

    public static void main(String[] args) {
        collectedPages();
        gardenBoundaries();
        System.out.println("CultivationJourneyTest OK");
    }
}
