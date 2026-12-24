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
import org.json.JSONObject;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.b3log.symphony.service.FarmPuzzleRules.*;
import static org.b3log.symphony.service.TownFixture.DAY;
import static org.testng.Assert.*;

public class FarmChallengeTest {
    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject counts(int... quantities) {
        var result = new JSONObject();
        for (int i = 0; i < quantities.length; i++) {
            if (quantities[i] > 0) result.put(FarmRules.CROPS.get(i).id(), quantities[i]);
        }
        return result;
    }

    static JSONObject input(int... quantities) {
        return new JSONObject().put("goal", "cost").put("counts", counts(quantities));
    }

    static JSONObject draft() { return input(2, 3, 1).put("source", 1); }
    static JSONObject mix() { return new JSONObject().put("counts", counts(2, 2, 2)); }

    static void author(TownFixture f) throws Exception {
        f.act("open", new JSONObject());
        f.act("mix", mix());
        f.time += DAY;
        f.act("harvest", new JSONObject().put("plot", 0));
        f.act("puzzle-create", draft());
    }

    private static JSONObject puzzles(TownFixture f) throws Exception {
        return f.state().getJSONObject("puzzles");
    }

    private static JSONObject peers(TownFixture f) throws Exception {
        return f.farm.challenges(f.second(), 1);
    }

    private static JSONObject first(TownFixture f) throws Exception {
        return peers(f).getJSONArray("items").getJSONObject(0);
    }

    private static void mutual(TownFixture f) throws Exception {
        sql(f.db, "INSERT INTO follow VALUES ('2','1',0),('1','2',0)");
    }

    // 独立用六位七进制数穷举，验证全部题材及三册题的最优值、入门目标和通关循环。
    @Test
    public void everyPublishedGoalAndAllExercisesAreSolvable() {
        var all = new ArrayList<Layout>();
        for (int code = 0; code < 117649; code++) {
            int sum = 0;
            var digits = new int[6];
            int value = code;
            for (int i = 0; i < 6; i++) {
                digits[i] = value % 7;
                sum += digits[i];
                value /= 7;
            }
            if (sum >= 4 && sum <= 6) all.add(layout(counts(digits)));
        }
        assertEquals(all.size(), 840);
        int bases = 0;
        var eligible = new HashSet<Problem>();
        for (var start : all) {
            if (start.plots() != 6) continue;
            bases++;
            assertFalse(goals(start).isEmpty());
            for (Goal goal : Goal.values()) {
                int min = Integer.MAX_VALUE, max = 0;
                for (var answer : all) {
                    int retained = 0;
                    for (int i = 0; i < 6; i++)
                        retained += Math.min(start.amounts().get(i), answer.amounts().get(i));
                    if (retained < 4 || answer.kinds() < Math.min(3, start.kinds()) ||
                            answer.value() < (4 * start.value() + 4) / 5 ||
                            goal != Goal.LAND && answer.plots() < 6) continue;
                    int score = goal.score(answer);
                    if (score >= goal.score(start)) continue;
                    min = Math.min(min, score);
                    max = Math.max(max, score);
                }
                assertEquals(goals(start).contains(goal.id), max > 0);
                if (max == 0) continue;
                var task = problem(start, goal);
                assertEquals(task.target(), max);
                assertEquals(task.best(), min);
                if (start.kinds() >= 3) eligible.add(task);
            }
        }
        assertEquals(bases, 462);
        var farm = new JSONObject();
        for (Goal goal : Goal.values()) {
            assertEquals(practice(goal).size(), List.of(380, 199, 381).get(goal.ordinal()).intValue());
            for (var task : practice(goal)) {
                assertTrue(eligible.remove(task));
                var answer = all.stream().filter(row -> task.start().fits(row) &&
                        (goal == Goal.LAND || row.plots() == 6) && goal.score(row) == task.best() &&
                        row.counts().optInt(task.hint()) < task.start().counts().getInt(task.hint())).findFirst().orElseThrow();
                var input = new JSONObject().put("goal", goal.id).put("revision", 1);
                FarmPuzzles.practiceCommand(farm, input.put("counts", answer.counts()), false);
                input.remove("counts");
                FarmPuzzles.practiceCommand(farm, input, true);
            }
            var progress = FarmPuzzles.view(farm).getJSONArray("practice").getJSONObject(goal.ordinal());
            assertTrue(progress.getBoolean("completed"));
            assertEquals(progress.getInt("number"), 1);
            assertTrue(progress.isNull("answer"));
        }
        assertTrue(eligible.isEmpty());
    }

    @Test
    public void newAndLegacyHarvestProofsOnly() throws Exception {
        try (var f = new TownFixture()) {
            assertTrue(puzzles(f).isNull("post"));
            assertTrue(f.selectSQL("SELECT * FROM farm").isEmpty());
            error(409, () -> f.act("puzzle-solve", input(2, 3, 1)));
            f.act("open", new JSONObject());
            f.act("plan-save", mix().put("slot", 1));
            assertFalse(f.stored().has("puzzles"));
            error(422, () -> f.act("puzzle-create", draft()));
            f.act("mix", mix());
            assertEquals(puzzles(f).getJSONArray("pending").getInt(0), 6);
            f.time += DAY;
            f.act("harvest", new JSONObject().put("plot", 1));
            f.act("sow", new JSONObject().put("plot", 1).put("crop", "scallion"));
            f.time += DAY;
            f.act("harvest", new JSONObject().put("plot", 1));
            assertEquals(puzzles(f).getJSONArray("pending").getInt(0), 5);
            error(422, () -> f.act("puzzle-create", draft()));
            f.act("harvest", new JSONObject().put("plot", 0));
            var source = puzzles(f).getJSONArray("sources").getJSONObject(0);
            assertTrue(source.getJSONObject("counts").similar(counts(2, 2, 2)));
            assertEquals(source.getJSONArray("goals").toList(), List.of("cost", "land"));
            assertTrue(puzzles(f).getJSONArray("pending").isEmpty());
            f.act("supper-sow", mix().put("route", "takeout").put("round", 1));
            f.time += DAY;
            f.act("harvest", new JSONObject().put("plot", 0));
            assertEquals(puzzles(f).getJSONArray("sources").length(), 1);
            var data = f.stored();
            data.remove("puzzles");
            f.setData(data);
            assertTrue(puzzles(f).getJSONArray("sources").getJSONObject(0).similar(source));
            assertFalse(f.stored().has("puzzles"));
            f.act("puzzle-create", draft());
            assertFalse(puzzles(f).getJSONObject("post").getBoolean("shared"));
            error(422, () -> f.act("puzzle-create", draft().put("source", 2)));
            error(422, () -> f.act("puzzle-create", draft().put("goal", "time")));
            error(422, () -> f.act("puzzle-create", draft().put("shared", true)));
        }
    }

    @Test
    public void privatePracticeChecksRulesAndPreservesRealProgress() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            var before = f.state();
            error(422, () -> f.act("puzzle-next", new JSONObject().put("goal", "cost")));
            for (var wrong : List.of(input(2, 2, 2), input(0, 4, 2), input(1, 2, 2), input(1, 1, 1, 3),
                    input(4, 1, 1), input(2, 1, 3), input(6), input(7), input(2, 3, 1).put("goal", "profit"),
                    input(2, 3, 1).put("target", 12), input(2, 3, 1).put("counts", counts(2, 3, 1).put("berry", 1)),
                    input(2, 3, 1).put("counts", counts(2, 3, 1).put("rice", 0)),
                    input(2, 3, 1).put("counts", counts(2, 3, 1).put("lettuce", "3"))))
                error(422, () -> f.act("puzzle-solve", wrong));
            var input = input(2, 3, 1).put("revision", 1);
            var receipt = f.farm.command(identity(), "puzzle-solve", "solve", input);
            assertTrue(receipt.similar(f.farm.command(identity(), "puzzle-solve", "solve", input)));
            error(409, () -> f.farm.command(identity(), "puzzle-solve", "old", input));
            var done = puzzles(f).getJSONArray("practice").getJSONObject(0);
            assertTrue(done.getJSONObject("answer").similar(counts(2, 3, 1)));
            assertEquals(done.getInt("best"), 10);
            error(422, () -> f.act("puzzle-solve", input(2, 3, 1)));
            f.act("puzzle-solve", input(3, 2, 1));
            error(422, () -> f.act("puzzle-solve", input(2, 3, 1)));
            f.act("puzzle-solve", input(1, 1, 4).put("goal", "time"));
            f.act("puzzle-solve", input(0, 1, 1, 2).put("goal", "land"));
            f.act("puzzle-next", new JSONObject().put("goal", "cost"));
            var exercises = puzzles(f).getJSONArray("practice");
            assertEquals(exercises.getJSONObject(0).getInt("number"), 2);
            assertTrue(exercises.getJSONObject(0).isNull("answer"));
            assertFalse(exercises.getJSONObject(0).has("best"));
            assertEquals(exercises.getJSONObject(1).getInt("number"), 1);
            assertTrue(exercises.getJSONObject(2).getJSONObject("answer").similar(counts(0, 1, 1, 2)));
            var after = f.state();
            for (String key : List.of("puzzles", "revision")) {
                before.remove(key);
                after.remove(key);
            }
            assertTrue(before.similar(after));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
        }
    }

    @Test
    public void incompleteOrRolledBackBatchesCannotProduceProof() throws Exception {
        try (var f = new TownFixture()) {
            f.act("open", new JSONObject());
            f.act("mix", mix());
            var current = f.stored();
            var legacy = new JSONObject(current.toString());
            var oldBed = legacy.getJSONArray("beds").getJSONObject(0);
            oldBed.put("plantedAt", oldBed.getLong("plantedAt") - 1);
            f.setData(legacy);
            assertTrue(puzzles(f).getJSONArray("pending").isEmpty());
            assertTrue(f.stored().similar(legacy)); // GET 只在内存里清理。
            f.time += DAY;
            f.act("harvest", new JSONObject().put("plot", 0));
            assertTrue(puzzles(f).getJSONArray("sources").isEmpty());

            current.getJSONObject("stock").put("rice", 96);
            f.setData(current);
            error(409, () -> f.act("harvest", new JSONObject().put("plot", 0)));
            assertTrue(f.stored().similar(current));
            assertTrue(puzzles(f).getJSONArray("sources").isEmpty());
            assertEquals(puzzles(f).getJSONArray("pending").getInt(0), 6);
            current.getJSONObject("stock").put("rice", 0);
            f.setData(current);
            f.act("harvest", new JSONObject().put("plot", 0));
            assertEquals(puzzles(f).getJSONArray("sources").length(), 1);
        }
    }

    @Test
    public void boundedHistoryAndPrivateSnapshotSurviveNewHarvests() throws Exception {
        var farm = FarmRules.initial(1_000_000);
        for (var seed : FarmRules.CROPS) farm.getJSONObject("seeds").put(seed.id(), 60);
        var mine = new JSONObject();
        var crops = List.of(counts(2, 2, 2), counts(1, 5), counts(2, 4), counts(3, 3), counts(4, 2), counts(5, 1), counts(6));
        long time = 1_000_000;
        for (var counts : crops) {
            FarmPlanting.plant(farm, counts, time);
            time += DAY;
            FarmRules.tend(farm, "harvest", new JSONObject().put("revision", 1).put("plot", 0), time);
            if (counts == crops.getFirst()) FarmPuzzles.create(farm, draft().put("revision", 1));
        }
        var puzzles = FarmPuzzles.view(farm);
        assertEquals(puzzles.getJSONArray("sources").length(), 6);
        assertTrue(puzzles.getJSONArray("sources").getJSONObject(0).getJSONObject("counts").similar(counts(6)));
        assertTrue(puzzles.getJSONObject("post").getJSONObject("start").similar(crops.getFirst()));
        var toggle = new JSONObject().put("revision", 1);
        for (int i = 0; i < 28; i++) {
            FarmPuzzles.share(farm, toggle, true);
            var item = FarmPuzzles.friendView(mine, farm);
            assertTrue(item.isNull("answer"));
            FarmPuzzles.submit(mine, farm, new JSONObject().put("issue", item.getString("issue")).put("counts", counts(2, 3, 1)));
            FarmPuzzles.share(farm, toggle, false);
        }
        assertEquals(mine.getJSONObject("puzzles").getJSONArray("answers").length(), 24);
        assertFalse(FarmPuzzles.view(mine).has("answers"));
    }

    @Test
    public void pagesCountOnlyActiveSharedMutualAccounts() throws Exception {
        try (var f = new TownFixture()) {
            author(f);
            f.act("puzzle-share", new JSONObject());
            var original = f.stored();
            for (int i = 10; i <= 24; i++) {
                String id = String.valueOf(i);
                var farm = new JSONObject(original.toString());
                var post = farm.getJSONObject("puzzles").getJSONObject("post");
                post.put("issue", java.util.UUID.randomUUID().toString());
                if (i == 10) post.remove("issue");
                sql(f.db, "INSERT INTO u (oId,userStatus,userName) VALUES (?,?,?)", id, i == 11 ? 1 : 0, "玩家" + id);
                sql(f.db, "INSERT INTO follow VALUES ('2',?,0),(?,'2',0)", id, id);
                sql(f.db, "INSERT INTO farm VALUES (?,0,?)", id, farm.toString());
            }
            var first = peers(f);
            assertEquals(first.getJSONArray("items").length(), 12);
            assertTrue(first.getBoolean("more"));
            assertEquals(first.getJSONArray("items").getJSONObject(0).getString("ownerId"), "12");
            var second = f.farm.challenges(f.second(), 2);
            assertFalse(second.getBoolean("more"));
            assertEquals(second.getJSONArray("items").length(), 1);
            assertEquals(second.getJSONArray("items").getJSONObject(0).getString("ownerId"), "24");
        }
    }

    @Test
    public void mutualExplicitOptInAndRevocation() throws Exception {
        try (var f = new TownFixture()) {
            author(f);
            f.farm.command(f.second(), "open", "other", new JSONObject().put("revision", 0));
            mutual(f);
            f.act("visits", new JSONObject().put("allow", true));
            assertTrue(peers(f).getJSONArray("items").isEmpty());
            f.act("visits", new JSONObject().put("allow", false));
            f.act("puzzle-share", new JSONObject());
            assertTrue(f.farm.friends(f.second(), 1).getJSONArray("items").isEmpty());
            assertTrue(f.farm.challenges(identity(), 1).getJSONArray("items").isEmpty());
            var visible = first(f);
            assertEquals(visible.keySet(), Set.of("ownerId", "name", "goal", "start", "target", "issue", "answer"));
            assertEquals(visible.getInt("target"), 11);
            assertTrue(visible.isNull("answer"));
            assertFalse(peers(f).getBoolean("more"));
            assertTrue(f.farm.challenges(f.second(), 2).getJSONArray("items").isEmpty());
            error(422, () -> f.farm.challenges(f.second(), 0));
            error(409, () -> f.act("puzzle-create", draft()));
            error(409, () -> f.act("puzzle-share", new JSONObject()));
            var input = new JSONObject().put("ownerId", "1").put("issue", visible.getString("issue"))
                    .put("counts", counts(3, 2, 1)).put("revision", 1);
            error(422, () -> f.act("puzzle-answer", new JSONObject(input.toString())));
            error(422, () -> f.farm.command(f.second(), "puzzle-answer", "bad",
                    new JSONObject(input.toString()).put("counts", counts(2, 2, 2))));
            for (String id : List.of("1", "2")) {
                sql(f.db, "DELETE FROM follow WHERE followerId=?", id);
                assertTrue(peers(f).getJSONArray("items").isEmpty());
                error(403, () -> f.farm.command(f.second(), "puzzle-answer", "gone", input));
                sql(f.db, "INSERT INTO follow VALUES (?,?,0)", id, "1".equals(id) ? "2" : "1");
            }
            sql(f.db, "UPDATE u SET userStatus=1 WHERE oId='1'");
            assertTrue(peers(f).getJSONArray("items").isEmpty());
            error(403, () -> f.farm.command(f.second(), "puzzle-answer", "disabled", input));
            sql(f.db, "UPDATE u SET userStatus=0 WHERE oId='1'");
            f.act("puzzle-hide", new JSONObject());
            assertTrue(peers(f).getJSONArray("items").isEmpty());
            error(403, () -> f.farm.command(f.second(), "puzzle-answer", "closed", input));
            f.act("puzzle-share", new JSONObject());
            assertNotEquals(first(f).getString("issue"), input.getString("issue"));
            error(403, () -> f.farm.command(f.second(), "puzzle-answer", "old", input));
            var author = f.stored();
            input.put("issue", first(f).getString("issue"));
            f.failReceipt = true;
            try {
                f.farm.command(f.second(), "puzzle-answer", "answer", input);
                fail("回执失败不能留答卷");
            } catch (RepositoryException expected) {
                assertTrue(first(f).isNull("answer"));
            }
            f.failReceipt = false;
            var receipt = f.farm.command(f.second(), "puzzle-answer", "answer", input);
            assertTrue(first(f).getJSONObject("answer").similar(counts(3, 2, 1)));
            assertEquals(first(f).getInt("best"), 10);
            assertTrue(f.stored().similar(author));
            assertTrue(f.farm.state(f.second()).getJSONObject("puzzles").isNull("post"));
            assertTrue(f.selectSQL("SELECT * FROM ledger").isEmpty());
            f.act("puzzle-hide", new JSONObject());
            assertTrue(peers(f).getJSONArray("items").isEmpty());
            assertTrue(f.farm.command(f.second(), "puzzle-answer", "answer", input).similar(receipt));
            error(403, () -> f.farm.command(f.second(), "puzzle-answer", "new", input.put("revision", 2)));
            f.act("puzzle-share", new JSONObject());
            assertTrue(first(f).isNull("answer"));
            sql(f.db, "UPDATE tokens SET clientId='third' WHERE oId='102'");
            error(403, () -> peers(f));
            error(403, () -> f.farm.command(f.second(), "puzzle-answer", "other-app", input));
        }
    }
}
