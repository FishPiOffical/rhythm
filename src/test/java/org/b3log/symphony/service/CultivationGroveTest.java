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

import java.util.HashSet;
import java.util.List;

public class CultivationGroveTest {
    private static void check(boolean valid, String label) {
        if (!valid) throw new AssertionError(label);
    }

    private static void reject(JSONObject input, int region, int status) {
        try {
            CultivationGrove.path(input, region);
            throw new AssertionError(input.toString());
        } catch (ApiV3Exception expected) {
            check(expected.status == status, "明确的路线错误码");
        }
    }

    public static void main(String[] args) {
        var old = new JSONObject();
        check(CultivationGrove.path(old, 8) == null, "旧探索各地图照常生效");
        check(CultivationGrove.journal(old).isEmpty() && old.isEmpty(), "读取旧存档不新增记录");
        reject(new JSONObject().put("petId", "1"), 0, 422);
        reject(new JSONObject().put("path", "missing"), 0, 422);
        reject(new JSONObject().put("path", JSONObject.NULL), 0, 422);
        reject(new JSONObject().put("path", "scent"), 0, 422);
        reject(new JSONObject().put("path", "scent").put("petId", 1), 0, 422);
        reject(new JSONObject().put("path", "footprints").put("petId", "1"), 0, 422);
        reject(new JSONObject().put("path", "footprints"), 1, 409);
        reject(new JSONObject().put("path", "scent").put("petId", "1"), 3, 409);
        var foot = CultivationGrove.path(new JSONObject().put("path", "footprints"), 0);
        var scent = CultivationGrove.path(new JSONObject().put("path", "scent").put("petId", "1"), 0);
        check(foot == CultivationGrove.Path.footprints && scent == CultivationGrove.Path.scent, "两种青竹路线");
        var player = new JSONObject().put("journeyPages", new JSONObject().put("0/foot", "已有画页"));
        var first = CultivationGrove.visit(player, foot, null, CultivationWorld.Exploration.ORE, 100);
        check(first.isNull("companion"), "独行不记宠物");
        var firstPet = new JSONObject().put("id", "1").put("name", "团团").put("species", "momota");
        var firstTrack = CultivationGrove.visit(player, scent, firstPet, CultivationWorld.Exploration.HERBS, 200);
        var stories = new HashSet<String>();
        for (String species : List.of("momota", "hexiaotun", "yubingmiao", "paixiaoyu", "future_species")) {
            var next = new JSONObject().put("id", "2").put("name", "小满").put("species", species);
            var page = CultivationGrove.visit(player, scent, next, CultivationWorld.Exploration.HEALER, 300);
            check(page.getJSONObject("companion").similar(next) && page.getString("story").startsWith("小满"), "当次使用真实宠物快照");
            stories.add(page.getString("story"));
        }
        check(stories.size() == 5, "四个物种各有叙事，未知物种不借用其他物种");
        var journal = CultivationGrove.journal(player);
        check(journal.length() == 2 && journal.getJSONObject(0).similar(first) && journal.getJSONObject(1).similar(firstTrack),
                "重复游历保留首次足迹和携宠快照");
        check(firstTrack.getJSONObject("companion").getString("name").equals("团团"), "换宠不覆盖首章");
        check(player.getJSONObject("journeyPages").getString("0/foot").equals("已有画页"), "驿站画页保留");
        System.out.println("CultivationGroveTest OK");
    }
}
