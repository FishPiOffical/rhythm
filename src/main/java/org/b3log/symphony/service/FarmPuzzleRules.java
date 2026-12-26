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

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 六格试排。目录只算一次，出题和验答共用这套独立于真实种子、天气和仓库的规则。 */
final class FarmPuzzleRules {
    static final int SIZE = 6;
    static final List<FarmRules.Crop> SEEDS = FarmRules.CROPS.stream().filter(c -> c.plots() == SIZE).toList();

    enum Goal {
        COST("cost"), TIME("time"), LAND("land");

        final String id;
        Goal(String id) { this.id = id; }

        static Goal read(JSONObject input) {
            String id = string(input, "goal", 8, false);
            for (Goal goal : values()) if (goal.id.equals(id)) return goal;
            throw invalid();
        }

        int score(Layout board) {
            return switch (this) {
                case COST -> board.cost;
                case TIME -> board.minutes;
                case LAND -> board.plots;
            };
        }
    }

    record Layout(List<Integer> amounts, int plots, int kinds, int cost, int minutes, int value) {
        JSONObject counts() {
            var result = new JSONObject();
            for (int i = 0; i < SEEDS.size(); i++) {
                int n = amounts.get(i);
                if (n > 0) result.put(SEEDS.get(i).id(), n);
            }
            return result;
        }

        // 只数原种法中被换走或休耕的格数，挪动位置不算换种。
        int changes(Layout answer) {
            int result = 0;
            for (int i = 0; i < SEEDS.size(); i++)
                result += Math.max(0, amounts.get(i) - answer.amounts.get(i));
            return result;
        }

        boolean fits(Layout answer) {
            return answer.kinds >= Math.min(3, kinds) && answer.value * 5 >= value * 4 && changes(answer) <= 2;
        }
    }

    record Problem(Layout start, Goal goal, int target, int best, String hint) {
        int check(Layout answer, int limit) {
            int score = goal.score(answer);
            if (!start.fits(answer) || goal != Goal.LAND && answer.plots != SIZE ||
                    limit >= goal.score(start) || score > limit) throw invalid();
            return score;
        }
    }

    private static final Map<List<Integer>, Layout> LAYOUTS = new HashMap<>();
    private static final Map<Layout, Map<Goal, Problem>> PROBLEMS = new HashMap<>();
    private static final Map<Goal, List<Problem>> PRACTICE = new EnumMap<>(Goal.class);

    static {
        var layouts = new ArrayList<Layout>();
        for (int n = SIZE; n >= SIZE - 2; n--) enumerate(layouts, new ArrayList<>(), n);
        for (Layout row : layouts) LAYOUTS.put(row.amounts, row);
        for (Goal goal : Goal.values()) PRACTICE.put(goal, new ArrayList<>());
        for (Layout start : layouts) {
            if (start.plots != SIZE) continue;
            var choices = layouts.stream().filter(start::fits).toList();
            var problems = new EnumMap<Goal, Problem>(Goal.class);
            for (Goal goal : Goal.values()) {
                var problem = solve(start, goal, choices);
                if (problem == null) continue;
                problems.put(goal, problem);
                if (start.kinds >= 3) PRACTICE.get(goal).add(problem);
            }
            PROBLEMS.put(start, problems);
        }
        // 第一题固定，后续按所需作物逐步展开。同档顺序由枚举决定，不依赖 Map 顺序或随机数。
        for (Goal goal : Goal.values()) {
            var first = switch (goal) {
                case COST -> List.of(2, 2, 2, 0, 0, 0);
                case TIME -> List.of(1, 1, 3, 1, 0, 0);
                case LAND -> List.of(2, 1, 1, 2, 0, 0);
            };
            PRACTICE.get(goal).sort(Comparator.comparingInt(p -> p.start.amounts.equals(first) ? 0 : p.start.minutes));
            PRACTICE.put(goal, List.copyOf(PRACTICE.get(goal)));
        }
    }

    private FarmPuzzleRules() {}

    private static void enumerate(List<Layout> rows, List<Integer> counts, int left) {
        if (counts.size() == SEEDS.size() - 1) {
            counts.add(left);
            int plots = 0, kinds = 0, cost = 0, minutes = 0, value = 0;
            for (int i = 0; i < SEEDS.size(); i++) {
                int n = counts.get(i);
                if (n == 0) continue;
                var crop = SEEDS.get(i);
                plots += n;
                kinds++;
                cost += crop.buy() * n;
                value += crop.sell() * n;
                minutes = Math.max(minutes, crop.minutes());
            }
            rows.add(new Layout(List.copyOf(counts), plots, kinds, cost, minutes, value));
            counts.removeLast();
            return;
        }
        for (int n = left; n >= 0; n--) {
            counts.add(n);
            enumerate(rows, counts, left - n);
            counts.removeLast();
        }
    }

    private static Problem solve(Layout start, Goal goal, List<Layout> choices) {
        int target = 0, best = goal.score(start);
        Layout solution = null;
        for (Layout answer : choices) {
            if (goal != Goal.LAND && answer.plots != SIZE) continue;
            int score = goal.score(answer);
            if (score >= goal.score(start)) continue;
            target = Math.max(target, score);
            if (score < best) {
                best = score;
                solution = answer;
            }
        }
        if (solution == null) return null;
        for (int i = 0; i < SEEDS.size(); i++) {
            if (solution.amounts.get(i) < start.amounts.get(i))
                return new Problem(start, goal, target, best, SEEDS.get(i).id());
        }
        throw new IllegalStateException("种法没有变化");
    }

    // 与街坊出题共用六格全集。这里只给不可变的配比，不带任何玩家数据。
    static List<Layout> sixPlots() { return List.copyOf(PROBLEMS.keySet()); }

    static List<Problem> practice(Goal goal) { return PRACTICE.get(goal); }

    static Layout layout(JSONObject counts) {
        if (counts == null || counts.isEmpty() || counts.length() > SEEDS.size()) throw invalid();
        var values = new ArrayList<Integer>();
        int kinds = 0;
        for (var crop : SEEDS) {
            int n = integer(counts, crop.id(), 0, 1, SIZE);
            values.add(n);
            if (n > 0) kinds++;
        }
        Layout result = LAYOUTS.get(values);
        if (result == null || kinds != counts.length()) throw invalid();
        return result;
    }

    static Problem problem(Layout start, Goal goal) {
        var problem = PROBLEMS.getOrDefault(start, Map.of()).get(goal);
        if (problem == null) throw invalid();
        return problem;
    }

    static List<String> goals(Layout start) {
        return PROBLEMS.get(start).keySet().stream().map(g -> g.id).toList();
    }
}
