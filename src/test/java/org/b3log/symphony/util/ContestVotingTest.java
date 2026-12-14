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

import org.b3log.symphony.util.ContestVoting.Ballot;
import org.b3log.symphony.util.ContestVoting.Entry;
import org.b3log.symphony.util.ContestVoting.Score;
import org.json.JSONArray;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.b3log.symphony.util.ContestVoting.choices;
import static org.b3log.symphony.util.ContestVoting.draw;
import static org.b3log.symphony.util.ContestVoting.tally;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class ContestVotingTest {
    private static final long NOW = 5_000_000L;
    private static final List<Entry> ENTRIES = List.of(new Entry("A", "a"), new Entry("B", "b"),
            new Entry("C", "c"), new Entry("D", "d"));
    private static final List<String> AB = List.of("A", "B");
    private static final List<String> CD = List.of("C", "D");

    private static Ballot voted(final List<String> group, final int position) {
        return new Ballot(group, List.of(position), "VOTED", NOW);
    }

    @Test
    public void choicesAcceptOnlyDistinctPositionsAndExplicitAbstention() {
        assertEquals(choices(new JSONArray("[2,0]"), 3, 2), List.of(2, 0));
        assertTrue(choices(new JSONArray(), 3, 2).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> choices(null, 3, 2));
        for (final String raw : List.of("[0,0]", "[3]", "[-1]", "[0,1,2]", "[null]", "[true]", "[\"1\"]",
                "[1.0]", "[1.5]", "[1e0]", "[4294967296]", "[18446744073709551617]", "[{}]", "[[]]")) {
            assertThrows(IllegalArgumentException.class, () -> choices(new JSONArray(raw), 3, 2));
        }
        assertThrows(IllegalArgumentException.class, () -> choices(new JSONArray(), 3, 3));
    }

    @Test
    public void drawNeverIncludesSelfOrShrinksTheGroup() {
        assertEquals(Set.copyOf(draw(ENTRIES, List.of(), "a", 3, NOW)), Set.of("B", "C", "D"));
        assertTrue(draw(ENTRIES, List.of(), "a", 4, NOW).isEmpty());
        assertEquals(draw(ENTRIES, List.of(), "other", 4, NOW).size(), 4);
    }

    @Test
    public void reservationsOnlyAffectNewDrawsForThirtyMinutes() {
        final var fresh = new Ballot(AB, List.of(), "DRAWN", NOW - 1_799_999);
        final var expired = new Ballot(CD, List.of(), "DRAWN", NOW - 1_800_000);
        final var abstained = new Ballot(CD, List.of(), "ABSTAIN", NOW);
        final var voided = new Ballot(CD, List.of(1), "VOID", NOW);
        final var history = List.of(fresh, expired, expired, abstained, abstained, voided, voided);
        assertEquals(Set.copyOf(draw(ENTRIES, history, "viewer", 2, NOW)), Set.copyOf(CD));
        final var result = tally(ENTRIES, history, 1, 1);
        assertEquals(result.validBallots(), 0);
        assertFalse(result.ranked());
        assertTrue(result.items().stream().allMatch(s -> s.reviews() == 0 && s.supports() == 0));
    }

    @Test
    public void avoidsRepeatedOpponentsWhenExposureIsEqual() {
        final var history = List.of(voted(AB, 0), voted(CD, 0));
        final var next = draw(ENTRIES, history, "viewer", 2, NOW);
        assertEquals(next.stream().filter(AB::contains).count(), 1L);
        assertEquals(next.stream().filter(CD::contains).count(), 1L);
    }

    @Test
    public void fullOptionGroupsRotateEveryPositionBeforeRepeating() {
        final var entries = IntStream.range(0, 12).mapToObj(i -> new Entry("option" + i, "")).toList();
        final var ballots = new ArrayList<Ballot>();
        for (int i = 0; i < 12; i++) {
            final var next = draw(entries, ballots, "viewer" + i, 12, NOW);
            assertEquals(new HashSet<>(next).size(), 12);
            for (final var prior : ballots) {
                for (int position = 0; position < 12; position++) {
                    assertFalse(next.get(position).equals(prior.entries().get(position)));
                }
            }
            ballots.add(voted(next, 0));
        }
    }

    @Test
    public void exposureStaysBalancedAcrossTwoThousandRealDraws() {
        final var entries = IntStream.range(0, 200).mapToObj(i -> new Entry("item" + i, "author" + i)).toList();
        final var ballots = new ArrayList<Ballot>();
        for (int i = 0; i < 2_000; i++) {
            final var group = draw(entries, ballots, "viewer" + i, 6, NOW);
            ballots.add(new Ballot(group, List.of(0, 5), "VOTED", NOW));
        }
        final var result = tally(entries, ballots, 60, 3);
        assertTrue(result.ranked());
        assertEquals(result.validBallots(), 2_000);
        assertTrue(result.items().stream().allMatch(s -> s.reviews() == 60));
        assertEquals(result.items().stream().mapToInt(Score::supports).sum(), 4_000);
    }

    @Test
    public void minimumReviewsIsAContestWideGateAndTiesSharePrizes() {
        final var abc = List.of("A", "B", "C");
        final var bcd = List.of("B", "C", "D");
        final var history = List.of(voted(abc, 0), voted(abc, 2), voted(bcd, 0), voted(bcd, 0));
        final var result = tally(ENTRIES, history, 2, 1);
        assertTrue(result.ranked());
        assertEquals(result.items(), List.of(new Score("A", 2, 1, 1, true), new Score("B", 4, 2, 1, true),
                new Score("C", 4, 1, 3, false), new Score("D", 2, 0, 4, false)));
        assertFalse(tally(ENTRIES, history, 2, 4).items().getLast().winner());
        final var insufficient = tally(ENTRIES, history, 3, 1);
        assertFalse(insufficient.ranked());
        assertTrue(insufficient.items().stream().allMatch(s -> s.rank() == 0 && !s.winner()));
        assertFalse(tally(List.of(), List.of(), 1, 1).ranked());
    }

    @Test
    public void changingVotingAndVoidingUseOnlyLatestState() {
        final var ballots = new ArrayList<>(List.of(voted(AB, 0), voted(CD, 0)));
        ballots.set(0, voted(AB, 1));
        final var changed = tally(ENTRIES, ballots, 1, 1);
        assertEquals(changed.validBallots(), 2);
        assertEquals(changed.items().getFirst(), new Score("B", 1, 1, 1, true));
        ballots.set(0, new Ballot(AB, List.of(1), "VOID", NOW));
        final var reviewed = tally(ENTRIES, ballots, 1, 1);
        assertEquals(reviewed.validBallots(), 1);
        assertFalse(reviewed.ranked());
        ballots.set(0, voted(AB, 1));
        assertEquals(tally(ENTRIES, ballots, 1, 1), changed);
    }

    @Test
    public void closeRatesDoNotTieOrOverflowAtLargeCounts() {
        final var history = new ArrayList<>(Collections.nCopies(50_000, voted(AB, 0)));
        history.add(voted(AB, 1));
        history.addAll(Collections.nCopies(50_001, voted(CD, 0)));
        history.add(voted(CD, 1));
        final var result = tally(ENTRIES, history, 1, 1);
        assertEquals(result.items().get(0), new Score("C", 50_002, 50_001, 1, true));
        assertEquals(result.items().get(1), new Score("A", 50_001, 50_000, 2, false));
    }

    @Test
    public void corruptHistoryCannotSilentlyAlterTheResult() {
        assertThrows(IllegalArgumentException.class, () -> new Ballot(AB, List.of(), "VOTED", NOW));
        assertThrows(IllegalArgumentException.class, () -> new Ballot(AB, List.of(0), "ABSTAIN", NOW));
        assertThrows(IllegalArgumentException.class, () -> new Ballot(AB, List.of(2), "VOID", NOW));
        assertThrows(IllegalArgumentException.class, () -> new Ballot(AB, List.of(), "unknown", NOW));
        assertThrows(IllegalArgumentException.class, () -> new Ballot(List.of("A", "B", "C"), List.of(0, 0), "VOTED", NOW));
        assertThrows(IllegalArgumentException.class, () -> tally(List.of(ENTRIES.getFirst(), ENTRIES.getFirst()), List.of(), 1, 1));
        assertThrows(IllegalArgumentException.class, () -> tally(ENTRIES, List.of(voted(List.of("A", "A"), 0)), 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> tally(ENTRIES, List.of(new Ballot(List.of("A", "missing"), List.of(), "VOID", NOW)), 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> tally(ENTRIES, List.of(voted(AB, 0), voted(List.of("A", "C", "D"), 2)), 1, 1));
        assertThrows(IllegalArgumentException.class, () -> draw(ENTRIES, List.of(voted(AB, 0)), "viewer", 3, NOW));
    }
}
