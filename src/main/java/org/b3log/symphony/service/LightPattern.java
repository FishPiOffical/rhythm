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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.b3log.symphony.util.ApiV3WriteInputs.invalid;

/** 八盏灯排成两行，按从左到右、先上后下编号。两行各有一条横绳，竖绳所在的列决定灯阵。 */
enum LightPattern {
    SNAKE("snake", 2, 3),
    RING("ring", 3, 0, 3),
    GRID("grid", 4, 0, 1, 2, 3);

    private static final int ALL = 0xff;
    private final String id;
    private final int[] masks = new int[8];
    private final List<String> puzzles;

    LightPattern(String id, int steps, int... columns) {
        this.id = id;
        for (int i = 0; i < masks.length; i++) {
            masks[i] |= 1 << i;
            if (i % 4 != 3) link(i, i + 1);
        }
        for (int column : columns) link(column, column + 4);

        // 同一盏灯按两次会还原。枚举所有按法的奇偶性，只出最少需要指定步数的题。
        int[] shortest = new int[ALL + 1];
        Arrays.fill(shortest, Integer.MAX_VALUE);
        for (int presses = 0; presses <= ALL; presses++) {
            int start = ALL ^ effect(presses);
            shortest[start] = Math.min(shortest[start], Integer.bitCount(presses));
        }
        var layouts = new ArrayList<String>();
        for (int start = 1; start < ALL; start++) {
            if (shortest[start] == steps) layouts.add(bits(start));
        }
        puzzles = List.copyOf(layouts);
    }

    private void link(int a, int b) {
        masks[a] |= 1 << b;
        masks[b] |= 1 << a;
    }

    private int effect(int presses) {
        int changed = 0;
        for (int i = 0; i < masks.length; i++) {
            if ((presses & (1 << i)) != 0) changed ^= masks[i];
        }
        return changed;
    }

    private static String bits(int mask) {
        var result = new StringBuilder(8);
        for (int i = 0; i < 8; i++) result.append((mask >> i) & 1);
        return result.toString();
    }

    static LightPattern of(String id) {
        for (var pattern : values()) if (pattern.id.equals(id)) return pattern;
        throw invalid();
    }

    List<String> puzzles() { return puzzles; }

    boolean solves(String initial, String switches) {
        if (!switches.matches("[01]{8}")) throw invalid();
        int presses = 0;
        for (int i = 0; i < 8; i++) {
            if (switches.charAt(i) == '1') presses |= 1 << i;
        }
        return puzzles.contains(initial) && bits(ALL ^ effect(presses)).equals(initial);
    }
}
