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
package org.b3log.symphony.util;

import org.json.JSONArray;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 官方征集分组与计票。调用方只传入每位投票人的最新一张选票，改票、作废和申诉历史不参与计算。 */
public final class ContestVoting {
    public static final int MAX_ENTRIES = 200;
    private static final int MAX_GROUP_SIZE = 12;
    private static final long RESERVATION_MILLIS = Duration.ofMinutes(30).toMillis();
    private static final SecureRandom RANDOM = new SecureRandom();
    // 比较两个分数的交叉乘积，不让展示时的四舍五入改变名次。
    private static final Comparator<Score> BY_RATE = (a, b) ->
            Long.compare((long) b.supports * a.reviews, (long) a.supports * b.reviews);

    private ContestVoting() { }

    public record Entry(String id, String authorId) { }

    /** 分组只依赖作品顺序和占用状态，不需要读取其他人的选择。 */
    public sealed interface Assignment permits Draw, Ballot {
        List<String> entries();
        String status();
        long drawnAt();
    }

    public record Draw(List<String> entries, String status, long drawnAt) implements Assignment { }

    public record Ballot(List<String> entries, List<Integer> choices, String status, long drawnAt) implements Assignment {
        public Ballot {
            if (entries == null || choices == null || status == null || drawnAt < 0) {
                throw new IllegalArgumentException("选票缺少必要信息");
            }
            checkGroupSize(entries.size());
            if (choices.size() >= entries.size()) throw new IllegalArgumentException("选择数量无效");
            switch (status) {
                case "VOTED" -> {
                    if (choices.isEmpty()) throw new IllegalArgumentException("有效选票没有选择");
                }
                case "DRAWN", "ABSTAIN" -> {
                    if (!choices.isEmpty()) throw new IllegalArgumentException("未投或弃权的选票不能包含选择");
                }
                case "VOID" -> { /* 作废票保留原选择，供申诉复核。 */ }
                default -> throw new IllegalArgumentException("选票状态无效");
            }
            int selected = 0;
            for (final Integer choice : choices) selected = mark(selected, choice, entries.size());
            for (final String id : entries) {
                if (id == null || id.isBlank()) throw new IllegalArgumentException("选票作品编号无效");
            }
            entries = List.copyOf(entries);
            choices = List.copyOf(choices);
        }
    }

    public record Score(String id, int reviews, int supports, int rank, boolean winner) { }
    public record Result(boolean ranked, int validBallots, List<Score> items) { }

    /** 按选票上的零基位置选择。空数组是主动弃权，数字字符串、浮点值和重复位置均不接受。 */
    public static List<Integer> choices(final JSONArray raw, final int groupSize, final int maxChoices) {
        checkGroupSize(groupSize);
        if (raw == null || maxChoices < 1 || maxChoices >= groupSize || raw.length() > maxChoices) {
            throw new IllegalArgumentException("选择数量无效");
        }
        final List<Integer> result = new ArrayList<>(raw.length());
        int selected = 0;
        for (int i = 0; i < raw.length(); i++) {
            final Object value = raw.opt(i);
            if (!(value instanceof Integer || value instanceof Long || value instanceof BigInteger)) {
                throw new IllegalArgumentException("选择位置必须为整数");
            }
            // intValue() 会把超大整数截断成合法位置。
            final int choice = Integer.parseInt(value.toString());
            selected = mark(selected, choice, groupSize);
            result.add(choice);
        }
        return List.copyOf(result);
    }

    private static void checkGroupSize(final int size) {
        if (size < 2 || size > MAX_GROUP_SIZE) throw new IllegalArgumentException("选票分组大小无效");
    }

    private static int mark(final int selected, final Integer choice, final int size) {
        if (choice == null || choice < 0 || choice >= size || (selected & (1 << choice)) != 0) {
            throw new IllegalArgumentException("选择位置重复或超出范围");
        }
        return selected | (1 << choice);
    }

    /** 仅用于首次领取。调用方持有活动锁并持久化返回的完整顺序，重访时直接返回原票。 */
    public static List<String> draw(final List<Entry> entries, final List<? extends Assignment> ballots, final String voterId,
                                    final int groupSize, final long now) {
        checkGroupSize(groupSize);
        if (voterId == null || voterId.isBlank() || now < 0) throw new IllegalArgumentException("领票信息无效");
        final Counts counts = new Counts(entries, ballots, groupSize, now);
        final List<Integer> pool = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            if (!voterId.equals(entries.get(i).authorId)) pool.add(i);
        }
        if (pool.size() < groupSize) return List.of();
        // 先均衡曝光，同曝光时优先避免反复遇到相同对手，完全同分则按打乱后的顺序决定。
        Collections.shuffle(pool, RANDOM);
        final List<Integer> group = new ArrayList<>(groupSize);
        final long[] repeats = new long[entries.size()];
        while (group.size() < groupSize) {
            int best = 0;
            for (int i = 1; i < pool.size(); i++) {
                final int candidate = pool.get(i);
                final int current = pool.get(best);
                if (counts.exposure[candidate] < counts.exposure[current]
                        || (counts.exposure[candidate] == counts.exposure[current] && repeats[candidate] < repeats[current])) {
                    best = i;
                }
            }
            final int next = pool.remove(best);
            group.add(next);
            for (final int other : pool) repeats[other] += counts.pairs[next][other];
        }
        return order(entries, group, counts.positions);
    }

    /** 每组至多 12 件，枚举子集求全组历史位置次数之和最小的排列，避免最后一件总被分到重复位置。 */
    private static List<String> order(final List<Entry> entries, final List<Integer> group, final int[][] positions) {
        Collections.shuffle(group, RANDOM);
        final int states = 1 << group.size();
        final long[] costs = new long[states];
        final int[] last = new int[states];
        for (int mask = 1; mask < states; mask++) {
            final int position = Integer.bitCount(mask) - 1;
            costs[mask] = Long.MAX_VALUE;
            // mask 记录已放入前若干位置的作品，尝试把其中每一件放在当前末位。
            for (int bits = mask; bits != 0; bits &= bits - 1) {
                final int index = Integer.numberOfTrailingZeros(bits);
                final long cost = costs[mask ^ (1 << index)] + positions[group.get(index)][position];
                if (cost < costs[mask]) {
                    costs[mask] = cost;
                    last[mask] = index;
                }
            }
        }
        final String[] ordered = new String[group.size()];
        int mask = states - 1;
        for (int position = ordered.length - 1; position >= 0; position--) {
            final int index = last[mask];
            ordered[position] = entries.get(group.get(index)).id;
            mask ^= 1 << index;
        }
        return List.of(ordered);
    }

    /** 全部作品均达到最低有效评阅人数才排名；相同比例并列占位，临界并列同奖，零支持不授奖。 */
    public static Result tally(final List<Entry> entries, final List<Ballot> ballots, final int minReviews, final int winners) {
        if (minReviews < 1 || minReviews > 10_000 || winners < 1 || winners > 20) throw new IllegalArgumentException("评选规则无效");
        final Counts counts = new Counts(entries, ballots, 0, 0);
        final boolean ranked = !entries.isEmpty() && Arrays.stream(counts.exposure).allMatch(n -> n >= minReviews);
        final List<Score> scores = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            scores.add(new Score(entries.get(i).id, counts.exposure[i], counts.supports[i], 0, false));
        }
        if (ranked) {
            scores.sort(BY_RATE.thenComparing(Score::id));
            int rank = 0;
            for (int i = 0; i < scores.size(); i++) {
                final Score score = scores.get(i);
                if (i == 0 || BY_RATE.compare(scores.get(i - 1), score) != 0) rank = i + 1;
                scores.set(i, new Score(score.id, score.reviews, score.supports, rank, rank <= winners && score.supports > 0));
            }
        }
        return new Result(ranked, counts.validBallots, List.copyOf(scores));
    }

    /** 分组和结算共用同一选票校验。结算不保留临时占位，也无需构建对手和位置矩阵。 */
    private static final class Counts {
        private final int[] exposure;
        private final int[] supports;
        private final int[][] pairs;
        private final int[][] positions;
        private int validBallots;

        private Counts(final List<Entry> entries, final List<? extends Assignment> ballots, final int groupSize, final long now) {
            if (entries == null || ballots == null || entries.size() > MAX_ENTRIES) {
                throw new IllegalArgumentException("作品或选票集合无效");
            }
            final int size = entries.size();
            final Map<String, Integer> ids = HashMap.newHashMap(size);
            for (int i = 0; i < size; i++) {
                final Entry entry = entries.get(i);
                if (entry == null || entry.id == null || entry.id.isBlank() || entry.authorId == null
                        || ids.put(entry.id, i) != null) {
                    throw new IllegalArgumentException("作品信息无效或编号重复");
                }
            }
            final boolean drawing = groupSize != 0;
            exposure = new int[size];
            supports = new int[size];
            pairs = drawing ? new int[size][size] : null;
            positions = drawing ? new int[size][groupSize] : null;
            int expectedSize = groupSize;
            final int[] group = new int[MAX_GROUP_SIZE];
            final int[] seen = new int[size];
            int sequence = 0;
            for (final Assignment ballot : ballots) {
                if (ballot == null) throw new IllegalArgumentException("选票缺失");
                if (expectedSize == 0) expectedSize = ballot.entries().size();
                if (ballot.entries().size() != expectedSize) throw new IllegalArgumentException("选票分组大小不一致");
                sequence++;
                for (int i = 0; i < expectedSize; i++) {
                    final Integer index = ids.get(ballot.entries().get(i));
                    if (index == null || seen[index] == sequence) throw new IllegalArgumentException("选票作品不存在或重复");
                    seen[index] = sequence;
                    group[i] = index;
                }
                if ("VOTED".equals(ballot.status())) {
                    validBallots++;
                    if (!drawing && ballot instanceof Ballot vote) {
                        for (final int choice : vote.choices) supports[group[choice]]++;
                    }
                } else if (!drawing || !"DRAWN".equals(ballot.status()) || now - ballot.drawnAt() >= RESERVATION_MILLIS) {
                    continue;
                }
                for (int i = 0; i < expectedSize; i++) {
                    final int index = group[i];
                    exposure[index]++;
                    if (!drawing) continue;
                    positions[index][i]++;
                    for (int j = 0; j < i; j++) {
                        pairs[index][group[j]]++;
                        pairs[group[j]][index]++;
                    }
                }
            }
        }
    }
}
