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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.FarmPuzzleRules.*;
import static org.b3log.symphony.service.FarmRules.changed;
import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 邻里种子会只操作纸上的六格田。与播种、食谱发现、好友交卷及钱包分开。 */
final class FarmSeedFair {
    private static final int HISTORY = 6;
    private static final List<Problem> SAMPLES = practice(Goal.COST);
    private static final List<String> IDS = SEEDS.stream().map(FarmRules.Crop::id).toList();

    @FunctionalInterface
    interface Published {
        Layout find(String owner, String issue) throws RepositoryException;
    }

    private FarmSeedFair() { }

    // 原种法只有数量，没有好友的真实地号。按目录先后从左往右、每列先上后下排出六格。
    static List<String> plots(Layout start) {
        var sorted = new ArrayList<String>();
        for (int i = 0; i < IDS.size(); i++) sorted.addAll(Collections.nCopies(start.amounts().get(i), IDS.get(i)));
        check(sorted.size() == SIZE);
        return List.of(sorted.get(0), sorted.get(2), sorted.get(4), sorted.get(1), sorted.get(3), sorted.get(5));
    }

    private static boolean follows(String before, String after) {
        return IDS.contains(after) && FarmTrial.rotationDish(before, after) != null;
    }

    private static boolean validPair(int top, int bottom) {
        return top >= 1 && top <= 3 && bottom >= 4 && bottom <= 6 && bottom != top + 3;
    }

    // 每行一格留种，两格不能同列。试排的本钱是另外四格的种子标价。
    static int cost(List<String> board, int top, int bottom) {
        if (!validPair(top, bottom)) throw invalid();
        int sum = 0;
        for (int i = 0; i < SIZE; i++) {
            if (i + 1 != top && i + 1 != bottom) sum += SEEDS.get(IDS.indexOf(board.get(i))).buy();
        }
        return sum;
    }

    static int budget(List<String> board) {
        int best = Integer.MAX_VALUE;
        for (int top = 1; top <= 3; top++) {
            for (int bottom = 4; bottom <= 6; bottom++) {
                if (validPair(top, bottom)) best = Math.min(best, cost(board, top, bottom));
            }
        }
        return best;
    }

    // 本局的进阶目标遍历所有合法的两格轮作。普通过关只需在自己选的后茬里找到最低本钱。
    static int floor(List<String> start) {
        int best = Integer.MAX_VALUE;
        var board = new ArrayList<>(start);
        for (int a = 0; a < SIZE; a++) {
            for (String x : IDS) {
                if (!follows(start.get(a), x)) continue;
                board.set(a, x);
                for (int b = a + 1; b < SIZE; b++) {
                    for (String y : IDS) {
                        if (!follows(start.get(b), y)) continue;
                        board.set(b, y);
                        best = Math.min(best, budget(board));
                    }
                    board.set(b, start.get(b));
                }
            }
            board.set(a, start.get(a));
        }
        check(best != Integer.MAX_VALUE);
        return best;
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("种子会记录异常");
    }

    private static JSONObject book(JSONObject farm) {
        if (!farm.has("seedFair")) return new JSONObject().put("number", 1)
                .put("seals", new JSONObject()).put("pages", new JSONArray());
        var book = farm.getJSONObject("seedFair");
        int number = book.getInt("number");
        check(number > 0 && number <= SAMPLES.size() && book.getJSONArray("pages").length() <= HISTORY);
        return book;
    }

    // 小院只显示玩家自己的印数，不读取好友、题面或本轮选择。
    static int sealCount(JSONObject farm) {
        var seals = book(farm).getJSONObject("seals");
        check(IDS.containsAll(seals.keySet()));
        return seals.length();
    }

    private static Layout sample(JSONObject book) {
        return SAMPLES.get(book.getInt("number") - 1).start();
    }

    // 好友题只在进度中引用一次挂出的编号，读取和每次推进都重新验证。过期时不还原题面。
    private static Layout resolve(JSONObject book, JSONObject run, Published friends) throws RepositoryException {
        return switch (run.getString("source")) {
            case "village" -> sample(book);
            case "own" -> layout(run.getJSONObject("counts"));
            case "friend" -> friends.find(run.getString("ownerId"), run.getString("issue"));
            default -> throw new IllegalStateException("未知种子会来源");
        };
    }

    private static List<String> rotation(List<String> start, JSONObject moves) {
        int a = integer(moves, "firstPlot", 0, 1, SIZE), b = integer(moves, "secondPlot", 0, 1, SIZE);
        String x = string(moves, "firstCrop", 16, false), y = string(moves, "secondCrop", 16, false);
        if (a == 0 || b == 0 || a == b || !follows(start.get(a - 1), x) || !follows(start.get(b - 1), y)) throw invalid();
        var board = new ArrayList<>(start);
        board.set(a - 1, x);
        board.set(b - 1, y);
        return board;
    }

    private static JSONObject visible(JSONObject book, JSONObject run, Published friends) throws RepositoryException {
        var source = resolve(book, run, friends);
        var view = new JSONObject().put("source", run.getString("source"));
        if (source == null) return view.put("expired", true);
        var start = plots(source);
        view.put("plots", new JSONArray(start)).put("floor", floor(start));
        if (!run.has("moves")) return view.put("rotated", JSONObject.NULL).put("budget", JSONObject.NULL);
        var next = rotation(start, run.getJSONObject("moves"));
        return view.put("rotated", new JSONArray(next)).put("budget", budget(next));
    }

    static JSONObject view(JSONObject farm, Published friends) throws RepositoryException {
        var book = book(farm);
        var seals = book.getJSONObject("seals");
        var stamps = new JSONArray();
        for (String id : IDS) {
            if (seals.has(id)) stamps.put(new JSONObject().put("crop", id).put("gold", seals.getBoolean(id)));
        }
        check(stamps.length() == seals.length());
        return new JSONObject().put("number", book.getInt("number")).put("total", SAMPLES.size())
                .put("sample", new JSONArray(plots(sample(book)))).put("seals", stamps).put("pages", pages(farm))
                .put("active", book.has("active") ? visible(book, book.getJSONObject("active"), friends) : JSONObject.NULL);
    }

    // 小展仅读本人已完成的试种，不解析正在借用的好友题。
    static JSONArray pages(JSONObject farm) {
        var book = book(farm);
        var pages = new JSONArray();
        for (Object item : book.getJSONArray("pages")) {
            var page = (JSONObject) item;
            check(page.keySet().equals(Set.of("plots", "top", "bottom", "cost", "day", "gold")));
            var board = page.getJSONArray("plots").toList().stream().map(String.class::cast).toList();
            int top = page.getInt("top"), bottom = page.getInt("bottom");
            check(board.size() == SIZE && IDS.containsAll(board) && validPair(top, bottom)
                    && page.getInt("cost") == cost(board, top, bottom) && page.getInt("cost") == budget(board)
                    && LocalDate.parse(page.getString("day")).toString().equals(page.getString("day"))
                    && page.get("gold") instanceof Boolean);
            pages.put(page);
        }
        return pages;
    }

    static String apply(String action, JSONObject input, JSONObject farm, long now, Published friends) throws RepositoryException {
        var book = book(farm);
        if (action.equals("seed-join")) {
            if (book.has("active")) throw changed("请先完成或结束这一轮试种");
            var run = join(input, farm, book, friends);
            farm.put("seedFair", book.put("active", run));
            return "种袋已拆开，选两格试试新搭配";
        }
        if (!book.has("active")) throw changed("请先挑一袋种子");
        // 即使好友收回了题目，自己也始终能丢弃这次未完成的试排。
        if (action.equals("seed-leave")) {
            shape(input, "revision");
            book.remove("active");
            return "本轮已结束，收集过的种子印都还在";
        }
        var run = book.getJSONObject("active");
        var source = resolve(book, run, friends);
        if (source == null) throw changed("这份好友题已不可用，请刷新后换一袋");
        var start = plots(source);
        if (action.equals("seed-rotate")) {
            shape(input, "revision", "firstPlot", "firstCrop", "secondPlot", "secondCrop");
            var next = rotation(start, input);
            if (run.has("moves") && rotation(start, run.getJSONObject("moves")).equals(next)) throw changed("这两格已经换好了");
            // 只存本人的两个选择，不能把好友原来的六格拷贝进进度。
            run.put("moves", new JSONObject(input, new String[]{"firstPlot", "firstCrop", "secondPlot", "secondCrop"}));
            return "两格后茬已选好，来算算本钱";
        }
        if (!"seed-finish".equals(action)) throw invalid();
        shape(input, "revision", "top", "bottom");
        if (!run.has("moves")) throw changed("先换好两格后茬");
        var board = rotation(start, run.getJSONObject("moves"));
        int top = integer(input, "top", 0, 1, 3), bottom = integer(input, "bottom", 0, 4, 6);
        int paid = cost(board, top, bottom);
        if (paid != budget(board)) throw invalid();
        boolean gold = paid == floor(start);
        var seals = book.getJSONObject("seals");
        for (int i = 0; i < SIZE; i++) {
            String crop = board.get(i);
            if (!crop.equals(start.get(i))) seals.put(crop, gold || seals.optBoolean(crop));
        }
        // 只留自己完成的新种法和成绩，不留原题、好友身份、题号、原始两格或改种位置。
        var pages = book.getJSONArray("pages");
        if (pages.length() == HISTORY) pages.remove(0);
        pages.put(new JSONObject().put("plots", new JSONArray(board)).put("top", top).put("bottom", bottom)
                .put("cost", paid).put("gold", gold).put("day", GardenWalletService.date(now).toString()));
        if ("village".equals(run.getString("source"))) book.put("number", book.getInt("number") % SAMPLES.size() + 1);
        book.remove("active");
        return gold ? "这袋种子省到了底，盖上金色种子印" : "本轮种法和种子印已收好";
    }

    private static JSONObject join(JSONObject input, JSONObject farm, JSONObject book, Published friends) throws RepositoryException {
        String source = string(input, "seedSource", 8, false);
        var run = new JSONObject().put("source", source);
        switch (source) {
            case "village" -> {
                shape(input, "revision", "seedSource", "number");
                if (integer(input, "number", 0, 1, SAMPLES.size()) != book.getInt("number"))
                    throw changed("街坊换了种袋，请刷新后重新挑选");
            }
            case "own" -> {
                shape(input, "revision", "seedSource", "batch");
                var harvests = FarmPuzzles.sources(farm);
                int batch = integer(input, "batch", 0, 1, harvests.size());
                run.put("counts", harvests.get(batch - 1).counts());
            }
            case "friend" -> {
                shape(input, "revision", "seedSource", "ownerId", "issue");
                String owner = string(input, "ownerId", 19, false);
                String issue = string(input, "issue", 36, false);
                if (!issue.matches("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")) throw invalid();
                if (friends.find(owner, issue) == null) throw changed("这份好友题已不可用，请刷新后重新挑选");
                run.put("ownerId", owner).put("issue", issue);
            }
            default -> throw invalid();
        }
        return run;
    }
}
