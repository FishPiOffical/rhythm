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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** 三个餐位。第一轮按客人或主菜摆，第二轮用第一轮已摆好的东西当线索。 */
record ShiftBoard(String layout, List<Clue> clues) {
    static final List<String> ORDERS = List.of("012", "021", "102", "120", "201", "210");

    record Clue(String kind, int a, int b) {
        // with / without 的 a 指固定餐位，其他线索的两个数都指本轮可以移动的东西。
        boolean matches(String slots) {
            return switch (kind) {
                case "with" -> at(slots, a) == b;
                case "without" -> at(slots, a) != b;
                case "left" -> slots.indexOf('0' + a) < slots.indexOf('0' + b);
                case "near" -> Math.abs(slots.indexOf('0' + a) - slots.indexOf('0' + b)) == 1;
                default -> throw new IllegalStateException("未知换班线索");
            };
        }
    }

    static int at(String slots, int index) {
        return slots.charAt(index) - '0';
    }

    static String startWith(int first, boolean reverse) {
        int second = (first + (reverse ? 2 : 1)) % 3;
        return Integer.toString(first) + second + (3 - first - second);
    }

    // 取正确排列的左、中、右三项作为 x、y、z。每组线索都有唯一解，去掉任意一条都会有多解。
    static ShiftBoard draw(String solution, int variant, boolean swapped) {
        int x = at(solution, 0), y = at(solution, 1), z = at(solution, 2);
        List<Clue> hints;
        if (swapped) {
            hints = switch (variant) {
                case 0 -> List.of(without(0, y), left(x, z), near(x, y));
                case 1 -> List.of(left(x, z), without(2, y), near(y, z));
                case 2 -> List.of(left(x, z), without(1, x), left(y, z));
                case 3 -> List.of(without(1, z), left(x, y), left(x, z));
                case 4 -> List.of(without(0, z), left(x, y), without(1, z));
                case 5 -> List.of(without(1, x), without(2, x), left(y, z));
                default -> throw new IllegalStateException("换班题号异常");
            };
        } else {
            int a = variant % 3;
            int b = (a + (variant < 3 ? 1 : 2)) % 3;
            hints = List.of(new Clue("with", a, at(solution, a)), without(b, at(solution, 3 - a - b)));
        }
        // 开场可一步完成。换位后的三份餐都在别处，要动两次。
        String shuffle = swapped ? (variant % 2 == 0 ? "120" : "201")
                : switch (variant % 3) { case 0 -> "102"; case 1 -> "210"; default -> "021"; };
        var start = new StringBuilder();
        for (int i = 0; i < 3; i++) start.append(solution.charAt(at(shuffle, i)));
        return new ShiftBoard(start.toString(), hints);
    }

    private static Clue without(int index, int item) { return new Clue("without", index, item); }
    private static Clue left(int a, int b) { return new Clue("left", a, b); }
    private static Clue near(int a, int b) { return new Clue("near", a, b); }

    boolean solved(String slots) {
        return ORDERS.contains(slots) && clues.stream().allMatch(clue -> clue.matches(slots));
    }

    JSONObject view() {
        var hints = new JSONArray();
        for (var clue : clues) {
            hints.put(new JSONObject().put("kind", clue.kind()).put("a", clue.a()).put("b", clue.b()));
        }
        return new JSONObject().put("layout", layout).put("clues", hints);
    }
}
