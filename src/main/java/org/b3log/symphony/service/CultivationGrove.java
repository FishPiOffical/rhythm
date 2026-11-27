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

/** 青竹谷的两条见闻共用地图探索的奖励和额度，这里只记录出游当时的故事。 */
final class CultivationGrove {
    enum Path {
        footprints("竹泥里的足印"), scent("竹风捎来的气味");

        final String title;

        Path(String title) {
            this.title = title;
        }
    }

    private CultivationGrove() {}

    static Path path(JSONObject input, int region) {
        if (!input.has("path")) {
            if (input.has("petId")) throw ApiV3WriteInputs.invalid();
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
        if (region != 0) throw CultivationWorld.denied("这条山径在青竹谷，请先前往青竹谷");
        return path;
    }

    static JSONArray journal(JSONObject player) {
        return player.has("groveJournal") ? player.getJSONArray("groveJournal") : new JSONArray();
    }

    static JSONObject visit(JSONObject player, Path path, JSONObject pet, CultivationWorld.Exploration draw, long now) {
        String lead = path == Path.footprints ? "你沿着湿泥里的小脚印走过一架竹桥。" : pet.getString("name") + switch (pet.getString("species")) {
            case "momota" -> "贴着水面嗅了嗅，拨开一团顺水漂来的竹叶，带你游过浅溪。";
            case "hexiaotun" -> "从荷叶间探出头，迎着竹风转了个圈，把你引到背风的泥滩。";
            case "yubingmiao" -> "伏在竹篱上闻了闻，轻轻跳下去，用尾尖拨开一簇湿草。";
            case "paixiaoyu" -> "循着泉眼的气味钻入竹桥下，甩起的水珠在岸边画出一条路。";
            default -> "嗅了嗅竹叶上的露水，领你走进笋壳半掩的小径。";
        };
        String ending = switch (draw) {
            case HERBS -> "一排细小的爪印停在溪石旁，石缝里长着一丛青节竹髓。";
            case ORE -> "你掬水洗净一块滚石，青白的石纹在掌心里亮了起来。";
            case HEALER -> "竹棚里的药师正翻找吹落的药笺。你把它从笋壳里拾回，换来一包行路的补给。";
        };
        JSONObject page = new JSONObject().put("path", path.name()).put("at", now).put("title", path.title)
                .put("story", lead + ending).put("companion", pet == null ? JSONObject.NULL : pet);
        JSONArray pages = journal(player);
        for (int i = 0; i < pages.length(); i++) {
            if (path.name().equals(pages.getJSONObject(i).getString("path"))) return page;
        }
        player.put("groveJournal", pages.put(page));
        return page;
    }
}
