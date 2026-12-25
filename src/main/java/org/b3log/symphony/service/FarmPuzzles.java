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

import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import static org.b3log.symphony.service.FarmPuzzleRules.*;
import static org.b3log.symphony.service.FarmRules.changed;
import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 题目、练习进度和答题记录各归本人。好友只能获得单次挂出的题面及自己交过的答案。 */
final class FarmPuzzles {
    private static final int HISTORY = 6;
    private static final int ANSWERS = 24;

    private FarmPuzzles() {}

    private static JSONObject read(JSONObject farm) {
        return farm.has("puzzles") ? farm.getJSONObject("puzzles") : new JSONObject();
    }

    private static JSONArray rows(JSONObject puzzles, String key) {
        return puzzles.has(key) ? puzzles.getJSONArray(key) : new JSONArray();
    }

    // 在旧服务运行期间可能收过一部分。失去原地块凭据就舍弃这批，不能拿补种的菜顶替。
    static void resume(JSONObject farm) {
        var waiting = rows(read(farm), "waiting");
        var beds = farm.getJSONArray("beds");
        for (int i = waiting.length() - 1; i >= 0; i--) {
            var batch = waiting.getJSONObject(i);
            var remaining = batch.getJSONObject("remaining");
            for (String key : remaining.keySet()) {
                var bed = beds.optJSONObject(Integer.parseInt(key) - 1);
                if (bed == null || batch.getLong("plantedAt") != bed.getLong("plantedAt")
                        || !remaining.getString(key).equals(bed.getString("crop"))) {
                    waiting.remove(i);
                    break;
                }
            }
        }
    }

    // 每个进行中的批次至少占一个地块。只跟踪同一次播下的六格基础作物，不采信私人种法槽。
    static void planted(JSONObject farm, JSONObject counts, JSONArray plots, long now) {
        if (plots.length() != SIZE || counts.keySet().stream().anyMatch(id -> FarmRules.crop(id).plots() != SIZE)) return;
        var puzzles = read(farm);
        var waiting = rows(puzzles, "waiting");
        var remaining = new JSONObject();
        var beds = farm.getJSONArray("beds");
        for (int i = 0; i < SIZE; i++) {
            int plot = plots.getInt(i);
            remaining.put(String.valueOf(plot), beds.getJSONObject(plot - 1).getString("crop"));
        }
        waiting.put(new JSONObject().put("start", counts).put("remaining", remaining).put("plantedAt", now));
        farm.put("puzzles", puzzles.put("waiting", waiting));
    }

    static void harvest(JSONObject farm, int plot, JSONObject bed) {
        var puzzles = read(farm);
        var waiting = rows(puzzles, "waiting");
        String key = String.valueOf(plot);
        for (int i = 0; i < waiting.length(); i++) {
            var batch = waiting.getJSONObject(i);
            var remaining = batch.getJSONObject("remaining");
            if (!remaining.has(key)) continue;
            if (batch.getLong("plantedAt") != bed.getLong("plantedAt") ||
                    !bed.getString("crop").equals(remaining.getString(key))) {
                waiting.remove(i);
                return;
            }
            remaining.remove(key);
            if (!remaining.isEmpty()) return;
            waiting.remove(i);
            var recent = rows(puzzles, "recent");
            var start = batch.getJSONObject("start");
            for (int j = 0; j < recent.length(); j++) {
                if (recent.getJSONObject(j).similar(start)) {
                    recent.remove(j);
                    break;
                }
            }
            if (recent.length() == HISTORY) recent.remove(0);
            puzzles.put("recent", recent.put(start));
            return;
        }
    }

    static List<Layout> sources(JSONObject farm) {
        var set = new LinkedHashSet<Layout>();
        var recent = rows(read(farm), "recent");
        for (int i = recent.length() - 1; i >= 0; i--) set.add(layout(recent.getJSONObject(i)));
        // 旧档只有已收齐的筹备轮次和已开张的菜单能证明收成。未完成的 pending 不能入选。
        var supper = FerrySupper.read(farm);
        var journey = supper.optJSONObject("journey");
        if (journey != null) {
            var rounds = journey.getJSONArray("rounds");
            for (int i = rounds.length() - 1; i >= 0; i--) set.add(layout(rounds.getJSONObject(i)));
        }
        var opened = supper.getJSONObject("opened");
        for (String route : List.of("takeout", "table")) {
            if (opened.has(route)) set.add(layout(opened.getJSONObject(route).getJSONObject("counts")));
        }
        return List.copyOf(set);
    }

    private static JSONObject progress(JSONObject puzzles, Goal goal) {
        return puzzles.has(goal.id) ? puzzles.getJSONObject(goal.id) : new JSONObject().put("number", 1);
    }

    private static JSONObject question(Problem task, int target, JSONObject answer) {
        var view = new JSONObject().put("goal", task.goal().id).put("start", task.start().counts())
                .put("target", target).put("answer", answer == null ? JSONObject.NULL : layout(answer).counts());
        if (answer != null) view.put("best", task.best());
        return view;
    }

    static JSONObject view(JSONObject farm) {
        var puzzles = read(farm);
        var list = new JSONArray();
        for (var start : sources(farm))
            list.put(new JSONObject().put("counts", start.counts()).put("goals", new JSONArray(goals(start))));
        var pending = new JSONArray();
        var waiting = rows(puzzles, "waiting");
        for (int i = 0; i < waiting.length(); i++)
            pending.put(waiting.getJSONObject(i).getJSONObject("remaining").length());
        var exercises = new JSONArray();
        for (Goal goal : Goal.values()) {
            var row = progress(puzzles, goal);
            int number = row.getInt("number");
            var task = practice(goal).get(number - 1);
            exercises.put(question(task, task.target(), row.optJSONObject("answer"))
                    .put("number", number).put("total", practice(goal).size()).put("hint", task.hint())
                    .put("completed", row.optBoolean("completed", false)));
        }
        var post = puzzles.optJSONObject("post");
        return new JSONObject().put("sources", list).put("practice", exercises).put("pending", pending)
                .put("post", post == null ? JSONObject.NULL :
                        question(posted(post), post.getInt("target"), post.getJSONObject("answer"))
                                .put("shared", post.has("issue")));
    }

    private static Problem posted(JSONObject post) {
        return problem(layout(post.getJSONObject("start")), Goal.read(post));
    }

    private static Layout answer(JSONObject input) { return layout(input.optJSONObject("counts")); }

    private static void improve(Problem task, int target, Layout answer, JSONObject previous) {
        int score = task.check(answer, target);
        if (previous != null && score >= task.goal().score(layout(previous))) throw invalid();
    }

    static String practiceCommand(JSONObject farm, JSONObject input, boolean next) {
        if (next) shape(input, "revision", "goal");
        else shape(input, "revision", "goal", "counts");
        var puzzles = read(farm);
        Goal goal = Goal.read(input);
        var row = progress(puzzles, goal);
        int number = row.getInt("number");
        var tasks = practice(goal);
        var task = tasks.get(number - 1);
        if (next) {
            if (!row.has("answer")) throw invalid();
            row.remove("answer");
            row.put("number", number % tasks.size() + 1);
            farm.put("puzzles", puzzles.put(goal.id, row));
            return number == tasks.size() ? "这一册已经练完，回到第一题" : "翻到下一题";
        }
        var answer = answer(input);
        improve(task, task.target(), answer, row.optJSONObject("answer"));
        row.put("answer", answer.counts());
        if (number == tasks.size()) row.put("completed", true);
        farm.put("puzzles", puzzles.put(goal.id, row));
        return "街坊练习通过，已记下这份解法";
    }

    static String create(JSONObject farm, JSONObject input) {
        shape(input, "revision", "goal", "source", "counts");
        var puzzles = read(farm);
        var old = puzzles.optJSONObject("post");
        if (old != null && old.has("issue")) throw changed("请先收回挂出的题目");
        var starts = sources(farm);
        int source = integer(input, "source", 0, 1, starts.size());
        var goal = Goal.read(input);
        var task = problem(starts.get(source - 1), goal);
        var answer = answer(input);
        int score = task.check(answer, task.target());
        var post = new JSONObject().put("start", task.start().counts()).put("goal", goal.id)
                .put("target", score).put("answer", answer.counts());
        farm.put("puzzles", puzzles.put("post", post));
        return "题目已保存，目前仅自己可见";
    }

    static String share(JSONObject farm, JSONObject input, boolean share) {
        shape(input, "revision");
        var post = read(farm).optJSONObject("post");
        if (post == null || post.has("issue") == share) throw changed("题目状态已变化，请刷新");
        if (share) {
            var task = posted(post);
            int score = task.check(layout(post.getJSONObject("answer")), task.target());
            if (score != post.getInt("target")) throw changed("这道题需要重新试解");
            post.put("issue", UUID.randomUUID().toString());
            return "已挂给互关好友，随时可以收回";
        }
        post.remove("issue");
        return "已收回，题目仅自己可见";
    }

    private static int find(JSONArray answers, String issue) {
        for (int i = 0; i < answers.length(); i++)
            if (issue.equals(answers.getJSONObject(i).getString("issue"))) return i;
        return -1;
    }

    /** 只向种子会提供仍在挂出的原种法，不带出题者答案或解题记录。 */
    static Layout sharedStart(JSONObject other, String issue) {
        var post = read(other).optJSONObject("post");
        if (post == null || !post.has("issue") || !post.getString("issue").equals(issue)) return null;
        return posted(post).start();
    }

    static JSONObject friendView(JSONObject mine, JSONObject other) {
        var post = read(other).getJSONObject("post");
        String issue = post.getString("issue");
        var answers = rows(read(mine), "answers");
        int index = find(answers, issue);
        return question(posted(post), post.getInt("target"),
                index < 0 ? null : answers.getJSONObject(index).getJSONObject("answer")).put("issue", issue);
    }

    static String submit(JSONObject mine, JSONObject other, JSONObject input) {
        var post = read(other).optJSONObject("post");
        String issue = string(input, "issue", 36, false);
        if (post == null || !post.has("issue") || !post.getString("issue").equals(issue)) throw ApiV3Requests.forbidden();
        var puzzles = read(mine);
        var answers = rows(puzzles, "answers");
        int index = find(answers, issue);
        var answer = answer(input);
        improve(posted(post), post.getInt("target"), answer,
                index < 0 ? null : answers.getJSONObject(index).getJSONObject("answer"));
        if (index >= 0) answers.remove(index);
        if (answers.length() == ANSWERS) answers.remove(0);
        answers.put(new JSONObject().put("issue", issue).put("answer", answer.counts()));
        mine.put("puzzles", puzzles.put("answers", answers));
        return "通过好友的挑战，解法只保存在你的农场";
    }
}
