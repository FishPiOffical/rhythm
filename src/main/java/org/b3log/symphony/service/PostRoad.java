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

import java.util.List;
import java.util.Random;

/** 半张邮路图。格子按两列三行从左到右编号，入口在左，出口在右，行号从 1 开始。 */
record PostRoad(int entry, int exit, String tiles) {
    // 从西岸到下游桥的连续路径。沿河翻转得到驿车路线，左右翻转得到东岸。
    // 只用它决定直道和弯道的位置。交卷时任何接通两端的走法都算数。
    private static final List<List<Integer>> PATHS = List.of(
            List.of(2, 3, 5), List.of(0, 2, 4, 5), List.of(0, 1, 3, 5),
            List.of(4, 2, 3, 5), List.of(2, 4, 5), List.of(0, 2, 3, 5),
            List.of(0, 1, 3, 2, 4, 5), List.of(2, 0, 1, 3, 5), List.of(4, 2, 0, 1, 3, 5));
    private static final int NORTH = 1, EAST = 2, SOUTH = 4, WEST = 8;
    private static final int[] OPEN = {NORTH | SOUTH, EAST | WEST, NORTH | EAST, EAST | SOUTH, SOUTH | WEST, WEST | NORTH};

    static PostRoad draw(int number, boolean car, boolean east) {
        var path = PATHS.get((number + (east ? 3 : 0)) % PATHS.size());
        var random = new Random(31L * number + (east ? 2 : 0) + (car ? 1 : 0));
        var tiles = new StringBuilder();
        for (int cell = 0; cell < 6; cell++) {
            int original = car ? 4 - cell / 2 * 2 + cell % 2 : cell;
            if (east) original ^= 1;
            int pos = path.indexOf(original);
            boolean turn = pos < 0 ? random.nextBoolean() : vertical(path, pos - 1) != vertical(path, pos);
            tiles.append(turn ? 2 + random.nextInt(4) : random.nextInt(2));
        }
        int start = car ? 3 - path.getFirst() / 2 : 1 + path.getFirst() / 2;
        int bridge = car ? 1 : 3;
        int entry = east ? bridge : start;
        // 初始入口朝外时，转一下第一格，避免整岸开场就接通。
        int first = (entry - 1) * 2;
        if ((OPEN[tiles.charAt(first) - '0'] & WEST) != 0)
            tiles.setCharAt(first, tiles.charAt(first) == '1' ? '0' : '3');
        return new PostRoad(entry, east ? start : bridge, tiles.toString());
    }

    private static boolean vertical(List<Integer> path, int pos) {
        return pos >= 0 && pos + 1 < path.size() && Math.abs(path.get(pos) - path.get(pos + 1)) == 2;
    }

    // 0、1 分别是南北、东西。2 到 5 从北东开始顺时针转。只能旋转，不能替换或挪走路块。
    boolean connected(String answer) {
        if (!answer.matches("[0-5]{6}")) return false;
        for (int i = 0; i < 6; i++)
            if ((answer.charAt(i) < '2') != (tiles.charAt(i) < '2')) return false;
        int cell = (entry - 1) * 2, incoming = WEST;
        for (int steps = 0; steps < 6 && cell >= 0 && cell < 6; steps++) {
            int mask = OPEN[answer.charAt(cell) - '0'];
            if ((mask & incoming) == 0) return false;
            switch (mask ^ incoming) {
                case NORTH -> { cell -= 2; incoming = SOUTH; }
                case SOUTH -> { cell += 2; incoming = NORTH; }
                case WEST -> {
                    if (cell % 2 == 0) return false;
                    cell--;
                    incoming = EAST;
                }
                case EAST -> {
                    if (cell % 2 == 1) return cell / 2 + 1 == exit;
                    cell++;
                    incoming = WEST;
                }
                default -> throw new IllegalStateException("邮路方向异常");
            }
        }
        return false;
    }

    JSONObject view(String positions) {
        return new JSONObject().put("entry", entry).put("exit", exit).put("tiles", positions);
    }
}
