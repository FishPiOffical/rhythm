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
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;
import static org.testng.Assert.*;

public class TownHostTest {
    private static final List<String> GUESTS = List.of("boat", "post", "herb");
    private static final List<String> DISHES = List.of("soup", "bread", "cake", "kelp-pot", "pepper-skewer", "clear-cup");
    private static final Map<String, String> SECOND = Map.of(
            "soup", "kelp-pot", "bread", "pepper-skewer", "cake", "clear-cup");

    @BeforeClass
    public void initialize() { TownFixture.initialize(); }

    static JSONObject host(TownStoryFixture f) throws Exception {
        return f.home().getJSONObject("host");
    }

    static JSONObject start(TownStoryFixture f, String group) throws Exception {
        return f.input(false).put("group", group);
    }

    static JSONObject menu(TownStoryFixture f) throws Exception {
        return f.input(false).put("menu", new JSONArray(List.of("soup", "pepper-skewer", "cake")));
    }

    static JSONObject order(TownStoryFixture f) throws Exception {
        return f.input(false).put("order", new JSONArray(List.of("boat", "herb", "post")));
    }

    static JSONObject visit(TownStoryFixture f) throws Exception {
        return f.input(false).put("guest", "herb").put("dish", "clear-cup");
    }

    private static JSONObject saved(TownStoryFixture f) throws Exception {
        return new JSONObject(f.selectSQL("SELECT stateJson FROM town WHERE oId='1'").getFirst().getString("stateJson"));
    }

    private static void harvest(TownStoryFixture f, int count) throws Exception {
        f.send("harvest-open", f.input(false).put("car", ""));
        for (int i = 0; i < count; i++) {
            f.time += 60_000L;
            f.send("harvest-serve", f.input(false).put("guest", GUESTS.get(i)).put("dish", DISHES.get(i)).put("crop", ""));
        }
    }

    private static void move(JSONObject town, String action, JSONObject input, long time) {
        int revision = town.getInt("revision");
        TownHost.apply(action, input.put("revision", revision), town, time);
        town.put("revision", revision + 1);
    }

    // 独立按玩家看到的口味和先后顺序核算。每桌有六份菜单，每份可以排三种次序。
    private static void playTable(JSONObject town, String group, List<String> snacks, String first,
                                  String last, long now) throws Exception {
        var start = new JSONObject().put("group", group);
        int finished = 0;
        for (var a : DISHES) for (var b : DISHES) for (var c : DISHES) {
            var choices = List.of(a, b, c);
            var input = new JSONObject().put("menu", new JSONArray(choices));
            boolean valid = choices.stream().anyMatch(SECOND::containsKey) && choices.stream().anyMatch(SECOND::containsValue);
            for (int i = 0; i < 3; i++) {
                var snack = snacks.get(i);
                valid &= List.of(snack, SECOND.get(snack)).contains(choices.get(i));
            }
            move(town, "host-start", start, now);
            if (!valid) error(422, () -> move(town, "host-menu", input, now));
            move(town, "host-cancel", new JSONObject(), now);
            if (!valid) continue;
            for (var x : GUESTS) for (var y : GUESTS) for (var z : GUESTS) {
                move(town, "host-start", start, now);
                move(town, "host-menu", input, now);
                var queue = List.of(x, y, z);
                var order = new JSONObject().put("order", new JSONArray(queue));
                if (!queue.containsAll(GUESTS) || queue.indexOf(first) > queue.indexOf(last)) {
                    error(422, () -> move(town, "host-serve", order, now));
                    move(town, "host-cancel", new JSONObject(), now);
                    continue;
                }
                move(town, "host-serve", order, now);
                int seat = GUESTS.indexOf(y);
                String snack = snacks.get(seat);
                String other = snack.equals(choices.get(seat)) ? SECOND.get(snack) : snack;
                for (var guest : GUESTS) for (var dish : DISHES) {
                    if (guest.equals(y) && dish.equals(other)) continue;
                    var wrong = new JSONObject().put("guest", guest).put("dish", dish);
                    error(422, () -> move(town, "host-return", wrong, now));
                }
                move(town, "host-return", new JSONObject().put("guest", y).put("dish", other), now);
                var pages = TownHost.view(town).getJSONArray("pages");
                var page = pages.getJSONObject(pages.length() - 1);
                assertEquals(page.getString("group"), group);
                assertEquals(page.getJSONArray("menu").toList(), choices);
                assertEquals(page.getJSONArray("order").toList(), queue);
                assertEquals(page.getString("guest"), y);
                assertEquals(page.getString("dish"), other);
                finished++;
            }
        }
        assertEquals(finished, 18);
    }

    @Test
    public void everyMenuOrderAndReturnIsCheckedAndAllTwelvePagesAreReachable() throws Exception {
        try (var f = new TownStoryFixture()) {
            harvest(f, 3);
            var town = saved(f);
            String market = town.getJSONObject("harvest").toString();
            assertEquals(TownHost.view(town).getJSONArray("known").toList(), GUESTS);
            playTable(town, "street", List.of("soup", "bread", "cake"), "boat", "post", f.time);
            playTable(town, "boat", List.of("bread", "cake", "soup"), "boat", "herb", f.time);
            playTable(town, "post", List.of("cake", "soup", "bread"), "post", "boat", f.time);
            playTable(town, "herb", List.of("bread", "soup", "cake"), "herb", "post", f.time);
            var result = TownHost.view(town);
            assertTrue(result.isNull("active"));
            assertEquals(result.getJSONArray("pages").length(), 12);
            assertEquals(town.getJSONObject("harvest").toString(), market);
            assertEquals(town.getJSONObject("host").keySet(), Set.of("active", "pages"));
        }
    }

    @Test
    public void knownGuestsRequireRealMealsAndBelongToTheOwner() throws Exception {
        try (var f = new TownStoryFixture()) {
            var initial = host(f);
            assertTrue(initial.isNull("active") && initial.getJSONArray("known").isEmpty() && initial.getJSONArray("pages").isEmpty());
            assertTrue(f.selectSQL("SELECT * FROM town").isEmpty());
            harvest(f, 1);
            assertEquals(host(f).getJSONArray("known").toList(), List.of("boat"));
            error(409, () -> f.send("host-start", start(f, "post")));
            f.send("shift-start", TownShiftTest.start(f, "listen", "herb", ""));
            f.send("shift-pass", TownShiftTest.answer(f));
            error(409, () -> f.send("host-start", start(f, "herb")));
            f.send("shift-serve", TownShiftTest.answer(f));
            assertEquals(host(f).getJSONArray("known").toList(), List.of("boat", "herb"));
            var second = f.second();
            for (String id : GUESTS) {
                error(409, () -> f.town.command(second, "host-start", "other-" + id, start(f, id).put("revision", 0)));
            }
            f.send("host-start", start(f, "herb"));

            // 已经开席后，原换班手记的同一菜品可被其他客人覆盖。东家桌依然可以续走和重摆。
            for (int i = 0; i < 18; i++) {
                var current = TownShiftTest.shift(f).getJSONArray("pages");
                if (current.toList().stream().noneMatch(p -> "herb".equals(((Map<?, ?>) p).get("guest")))) break;
                f.send("shift-start", TownShiftTest.start(f, "listen", "post", ""));
                f.send("shift-pass", TownShiftTest.answer(f));
                f.send("shift-serve", TownShiftTest.answer(f));
            }
            var town = saved(f);
            for (Object page : TownShift.pages(town)) assertEquals(((JSONObject) page).getString("guest"), "post");
            assertEquals(host(f).getJSONArray("known").toList(), GUESTS);
            f.send("host-menu", f.input(false).put("menu", new JSONArray(List.of("bread", "kelp-pot", "cake"))));
            f.send("host-serve", order(f));
            f.send("host-return", visit(f));
            assertEquals(host(f).getJSONArray("known").toList(), GUESTS);
            f.send("host-start", start(f, "herb"));
            f.send("host-cancel", f.input(false));
            assertEquals(host(f).getJSONArray("pages").length(), 1);
            assertTrue(f.town.state(second).getJSONObject("host").similar(initial));
            assertTrue(saved(f).getJSONObject("harvest").similar(town.getJSONObject("harvest")));
            assertTrue(saved(f).getJSONObject("shift").similar(town.getJSONObject("shift")));
        }
    }

    @Test
    public void firstTableSavesEachStepAndRollsBackFailedReceipts() throws Exception {
        try (var f = new TownStoryFixture()) {
            var begin = start(f, "street");
            f.town.command(identity(), "host-start", "start", begin);
            var opened = host(f);
            f.town.command(identity(), "host-start", "start", begin);
            assertTrue(host(f).similar(opened));
            error(409, () -> f.send("host-start", begin));
            error(409, () -> f.send("host-start", start(f, "street")));
            error(409, () -> f.send("host-serve", order(f)));
            error(409, () -> f.send("host-return", visit(f)));
            f.send("host-menu", menu(f));
            assertTrue(host(f).getJSONObject("active").isNull("order"));
            error(409, () -> f.send("host-menu", menu(f)));
            f.send("host-serve", order(f));
            error(409, () -> f.send("host-serve", order(f)));
            var ready = host(f);
            var visit = visit(f);
            f.failReceipt = true;
            expectThrows(RepositoryException.class, () -> f.town.command(identity(), "host-return", "finish", visit));
            f.failReceipt = false;
            assertTrue(host(f).similar(ready));
            f.time += TownFixture.DAY;
            f.town.command(identity(), "host-return", "finish", visit);
            f.town.command(identity(), "host-return", "finish", visit);
            var book = host(f);
            assertTrue(book.isNull("active") && book.getJSONArray("known").isEmpty());
            assertEquals(book.getJSONArray("pages").length(), 1);
            assertEquals(book.getJSONArray("pages").getJSONObject(0).getString("day"), f.home().getString("day"));
            assertTrue(f.home().getJSONArray("stamps").isEmpty());
            for (String table : List.of("wallet", "ledger", "farm", "inventory", "pet", "garage", "drive", "stall"))
                assertTrue(f.selectSQL("SELECT * FROM " + table).isEmpty());
            sql(f.db, "UPDATE tokens SET state=1 WHERE oId='100'");
            error(403, () -> f.town.command(identity(), "host-return", "finish", visit));
        }
    }

    @Test
    public void wrongFieldsShapesAndSelectionsDoNotAdvanceTheTable() throws Exception {
        try (var f = new TownStoryFixture()) {
            error(422, () -> f.send("host-start", start(f, "street").put("owner", "1")));
            error(422, () -> f.send("host-start", start(f, "night")));
            error(409, () -> f.send("host-cancel", f.input(false)));
            f.send("host-start", start(f, "street"));
            for (Object bad : List.of("soup", JSONObject.NULL, new JSONArray(), new JSONArray(List.of("soup", "bread")),
                    new JSONArray(List.of("soup", "bread", "clear-cup", "cake")), new JSONArray(List.of("soup", "bread", 1)))) {
                error(422, () -> f.send("host-menu", menu(f).put("menu", bad)));
                error(422, () -> f.send("host-menu", menu(f).put("known", bad)));
            }
            f.send("host-menu", menu(f));
            for (Object bad : List.of("boat", JSONObject.NULL, new JSONArray(List.of("boat", "herb", 1)),
                    new JSONArray(List.of("boat", "post", "post")), new JSONArray(List.of("boat", "x", "post")))) {
                error(422, () -> f.send("host-serve", order(f).put("order", bad)));
            }
            f.send("host-serve", order(f));
            error(422, () -> f.send("host-return", visit(f).put("dish", "cake")));
            error(422, () -> f.send("host-return", visit(f).put("guest", "boat")));
            error(422, () -> f.send("host-cancel", f.input(false).put("group", "street")));
            assertEquals(f.home().getInt("revision"), 3);
            f.send("host-cancel", f.input(false));
            assertTrue(host(f).isNull("active") && host(f).getJSONArray("pages").isEmpty());
        }
    }

    @Test
    public void anEarlierDayCannotReplaceANewerPageOrConsumeTheReturn() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.send("host-start", start(f, "street"));
            f.send("host-menu", menu(f));
            f.send("host-serve", order(f));
            f.send("host-return", visit(f));
            f.send("host-start", start(f, "street"));
            f.send("host-menu", menu(f));
            f.send("host-serve", order(f));
            var town = saved(f);
            var before = new JSONObject(town.toString());
            var returning = visit(f);
            error(409, () -> move(town, "host-return", returning, f.time - 86_400_000L));
            assertTrue(town.similar(before));
            move(town, "host-return", returning, f.time);
            assertTrue(TownHost.view(town).isNull("active"));
            assertEquals(TownHost.pages(town).length(), 1);
        }
    }

    @Test
    public void invalidOrPrivateExtrasInStorageAreNeverProjected() throws Exception {
        try (var f = new TownStoryFixture()) {
            f.send("host-start", start(f, "street"));
            var town = saved(f);
            var active = town.getJSONObject("host").getJSONObject("active");
            active.put("order", order(f).getJSONArray("order"));
            assertThrows(RuntimeException.class, () -> TownHost.view(town));
            active.put("order", JSONObject.NULL).put("owner", "invalid");
            assertThrows(RuntimeException.class, () -> TownHost.view(town));
            f.send("host-menu", menu(f));
            f.send("host-serve", order(f));
            f.send("host-return", visit(f));
            String snapshot = saved(f).toString();
            for (String field : List.of("group", "menu", "order", "guest", "dish", "day", "owner")) {
                var data = new JSONObject(snapshot);
                data.getJSONObject("host").getJSONArray("pages").getJSONObject(0).put(field, "bad");
                assertThrows(RuntimeException.class, () -> TownHost.view(data));
            }
            var impossible = new JSONObject(snapshot).put("revision", 3);
            assertThrows(IllegalStateException.class, () -> TownHost.view(impossible));
            var data = new JSONObject(snapshot).put("revision", 8);
            var pages = data.getJSONObject("host").getJSONArray("pages");
            pages.put(pages.getJSONObject(0));
            assertThrows(RuntimeException.class, () -> TownHost.view(data));
        }
    }
}
