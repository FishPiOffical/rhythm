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

import org.b3log.latke.repository.RepositoryException;
import org.json.JSONArray;
import org.json.JSONObject;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.PondStory.changed;
import static org.b3log.symphony.util.ApiV3WriteInputs.invalid;
import static org.b3log.symphony.util.ApiV3WriteInputs.string;

/** 渡口点灯只占用本人的灯阵和灯册，不动正在晾的灯船、邀约或池塘摆设。 */
final class PondLights {
    private PondLights() { }

    private static JSONArray pages(JSONObject book) {
        return book.has("lightPages") ? book.getJSONArray("lightPages") : new JSONArray();
    }

    static JSONObject state(JSONObject book) {
        return new JSONObject().put("active", book.has("lightRun") ? book.getJSONObject("lightRun") : JSONObject.NULL)
                .put("pages", pages(book));
    }

    static String start(JSONObject book, JSONObject input) {
        shape(input, "revision", "color", "pattern");
        String color = string(input, "color", 4, false);
        if (!PondStory.COLORS.contains(color) && !"mix".equals(color)) throw invalid();
        String pattern = string(input, "pattern", 5, false);
        var puzzles = LightPattern.of(pattern).puzzles();
        if (book.has("lightRun")) throw changed("渡口还有一组灯，先点完或收起它吧");

        // 每种灯阵独立轮换。换颜色、离开页面或参与其他池塘活动都不会打乱顺序。
        var turns = book.has("lightTurns") ? book.getJSONObject("lightTurns") : new JSONObject();
        int index = turns.has(pattern) ? turns.getInt(pattern) : puzzles.size() * 2 / 3;
        book.put("lightRun", new JSONObject().put("color", color).put("pattern", pattern)
                .put("initial", puzzles.get(index)));
        book.put("lightTurns", turns.put(pattern, (index + 1) % puzzles.size()));
        return "自家灯已点好，来试试点亮整组灯";
    }

    static String finish(JSONObject book, JSONObject input, long now, TownFerryService ferry) throws RepositoryException {
        shape(input, "revision", "switches");
        String switches = string(input, "switches", 8, false);
        if (!book.has("lightRun")) throw changed("渡口没有待点的灯阵，请重新读取");
        var run = book.getJSONObject("lightRun");
        String color = run.getString("color");
        String pattern = run.getString("pattern");
        if (!LightPattern.of(pattern).solves(run.getString("initial"), switches))
            throw changed("灯阵还没全亮，请重新核对灯绳");

        // 先验灯，再和放灯船、好友挂灯共用一次判定。灯册中记录的是这一局是否添了共建。
        int before = book.getInt("contributions");
        ferry.contribute(now, book);
        boolean added = book.getInt("contributions") != before;
        var pages = pages(book);
        for (int i = 0; i < pages.length(); i++) {
            var page = pages.getJSONObject(i);
            if (color.equals(page.getString("color")) && pattern.equals(page.getString("pattern"))) {
                pages.remove(i);
                break;
            }
        }
        pages.put(new JSONObject().put("color", color).put("pattern", pattern).put("at", now).put("contributed", added));
        book.put("lightPages", pages);
        book.remove("lightRun");
        return added ? "八盏灯都亮了，本周渡口共建记上了一次" : "新灯景已收入灯册，本周共建已记过";
    }

    static String cancel(JSONObject book, JSONObject input) {
        shape(input, "revision");
        if (book.remove("lightRun") == null) throw changed("这组灯已经收起，请重新读取");
        return "已收起这组灯，灯册仍然保留";
    }
}
