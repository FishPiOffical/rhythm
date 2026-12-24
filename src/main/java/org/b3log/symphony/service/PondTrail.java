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
import java.util.Map;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.PondStory.changed;
import static org.b3log.symphony.util.ApiV3WriteInputs.invalid;
import static org.b3log.symphony.util.ApiV3WriteInputs.string;

/** 荷塘小路。每段两种走法，带对本领的伙伴能找到另一处线索。只写本人池塘手记。 */
final class PondTrail {
    private static final List<String> STORIES = List.of("basket", "letter", "rain");
    private static final Map<String, String> HINTS = Map.of(
            "mill", "左上方的水车挨着菜田。",
            "bridge", "去上游那座石桥，桥北就是山门。",
            "market", "河东岸的茶摊搭着红棚。",
            "willow", "两座桥之间，西岸有棵垂柳。",
            "pier", "下游的乌篷船就靠在木码头边。",
            "lotus", "找南边水面上开粉花的地方。");

    private record Clue(String spot, String text) { }
    private record Path(Clue first, Clue foot, Clue together, Clue last) {
        Clue next(JSONObject run) {
            return switch (run.getJSONArray("steps").length()) {
                case 0 -> first;
                case 1 -> run.getString("petId").isEmpty() ? foot : together;
                case 2 -> last;
                default -> throw new IllegalStateException("小路脚印异常");
            };
        }
    }

    // 前后两站相同。中途换步行时，已经找到的线索仍然算数，也永远有路可走。
    private static final Map<String, Path> PATHS = Map.of(
            "basket/track", new Path(
                    new Clue("willow", "菜叶上缠着一根垂到水里的长枝，窄窄的叶片还在滴水。"),
                    new Clue("mill", "枝头挂着半截篮绳。顺着泥印往上走，听见木轮咯吱咯吱响。"),
                    new Clue("lotus", "伙伴从树根下翻出一片圆叶。被水托着的粉花间，也有同样的碎叶。"),
                    new Clue("pier", "篮绳一头的蓝线在水上漂，另一头绕在系船的木桩上。")),
            "basket/ask", new Path(
                    new Clue("market", "船工说，有人拎着那个篮子，往红棚下添了一壶热茶。"),
                    new Clue("bridge", "摊主还记得她。她朝山门走，过河时在上游的石栏边停了一会儿。"),
                    new Clue("pier", "伙伴学着摊主的吆喝声。她笑着说，去问问解缆绳的小徒弟吧。"),
                    new Clue("mill", "问到了，补篮把的叫阿禾。她正在给菜畦引水，守着一架转个不停的木轮。")),
            "letter/track", new Path(
                    new Clue("pier", "夜船开走了。缆绳刚刚松开，木板上留着几滴红蜡。"),
                    new Clue("lotus", "一小块封蜡滚进水里，落在一把把圆圆的绿伞中间。"),
                    new Clue("willow", "伙伴沿着蓝线往上游跑。线梢绕上了两座桥之间低垂的树枝。"),
                    new Clue("bridge", "风把信吹向了上游。隔着石拱洞，还能望见山门的灯。")),
            "letter/ask", new Path(
                    new Clue("bridge", "最后看见送信人的是一位点灯人。他负责点亮山门下的那座石桥。"),
                    new Clue("market", "点灯人说，送信人走得口渴，过了河就去找能续水的红棚了。"),
                    new Clue("mill", "伙伴比画出信上的蓝线。点灯人认出了缝线的人，叫你去找看水车的阿禾。"),
                    new Clue("pier", "原来信是写给小徒弟的。快去拴乌篷船的地方，趁他还没离岸。")),
            "rain/track", new Path(
                    new Clue("mill", "雨点敲在屋瓦上。菜田旁转动的木轮里，卡着一根新鲜的绿梗。"),
                    new Clue("pier", "水流带着断梗一路向下，直到一排伸进水里的木板前才停下来。"),
                    new Clue("bridge", "伙伴抖了抖耳朵。顺着噼啪声看去，山门前的石拱上有片翻飞的绿影。"),
                    new Clue("lotus", "断梗还在淌水。往下游看，粉花丛里有一把绿伞正逆流而上。")),
            "rain/ask", new Path(
                    new Clue("lotus", "一串笑声从贴着水面的粉花里传来。有人在圆叶下躲雨。"),
                    new Clue("willow", "采莲人指了指西岸。两座桥之间，有人把嫩枝编成了伞柄。"),
                    new Clue("market", "伙伴和采莲人打了个招呼。她想起来，借走大叶子的人还带了红棚下的热茶。"),
                    new Clue("bridge", "送伞的人上山去了，约好在离山门最近的石栏边碰头。")));

    private PondTrail() { }

    private static Path path(JSONObject run) {
        return PATHS.get(run.getString("story") + "/" + run.getString("route"));
    }

    private static JSONArray pages(JSONObject book) {
        return book.has("trailPages") ? book.getJSONArray("trailPages") : new JSONArray();
    }

    static boolean withPet(JSONObject book) {
        return book.has("trailRun") && !book.getJSONObject("trailRun").getString("petId").isEmpty();
    }

    private static boolean available(JSONObject run, JSONObject pet) {
        String id = run.getString("petId");
        String skill = "track".equals(run.getString("route")) ? "exploration" : "expression";
        return id.isEmpty() || pet != null && id.equals(pet.getString("id"))
                && !pet.getBoolean("busy") && pet.getBoolean(skill);
    }

    static JSONObject state(JSONObject book, JSONObject pet) {
        var history = new JSONArray();
        boolean seat = false;
        for (var item : pages(book)) {
            var page = (JSONObject) item;
            history.put(new JSONObject(page, new String[]{"story", "route", "steps", "petName", "at"}));
            // 同名新宠不继承旧宠的座位。只返回当时的名字，旧伙伴的编号保留在存档中。
            if (pet != null && pet.getString("id").equals(page.getString("petId"))) seat = true;
        }
        var result = new JSONObject().put("pages", history).put("active", JSONObject.NULL)
                .put("pet", pet == null ? JSONObject.NULL : pet.put("seat", seat));
        if (book.has("trailRun")) {
            var run = book.getJSONObject("trailRun");
            var active = new JSONObject(run, new String[]{"story", "route", "steps", "petId", "miss"});
            if (available(run, pet)) {
                var clue = path(run).next(run);
                active.put("clue", clue.text).put("hint", run.getString("miss").isEmpty() ? "" : HINTS.get(clue.spot));
            } else {
                active.put("clue", JSONObject.NULL).put("hint", "");
            }
            result.put("active", active);
        }
        return result;
    }

    static String start(JSONObject book, JSONObject input, JSONObject pet) {
        shape(input, "revision", "story", "route", "petId");
        int chapter = STORIES.indexOf(string(input, "story", 12, false));
        String route = string(input, "route", 8, false);
        String id = string(input, "petId", 19, false);
        if (chapter < 0 || !List.of("track", "ask").contains(route)
                || !id.isEmpty() && !id.matches("[1-9][0-9]{0,18}")) throw invalid();
        if (book.has("trailRun")) throw changed("已经在小路上了，请先走完或返回选路");
        if (chapter > 0 && !completed(book, STORIES.get(chapter - 1))) throw changed("先走完上一段故事吧");
        var run = new JSONObject().put("story", STORIES.get(chapter)).put("route", route).put("petId", id)
                .put("steps", new JSONArray()).put("miss", "");
        if (!available(run, pet)) throw changed("请带上空闲且学过对应本领的伙伴，或选择步行");
        book.put("trailRun", run);
        return id.isEmpty() ? "出发了，按线索寻找第一处脚印" : "伙伴跟上来了，一起去找线索吧";
    }

    private static boolean completed(JSONObject book, String story) {
        for (var page : pages(book)) {
            if (story.equals(((JSONObject) page).getString("story"))) return true;
        }
        return false;
    }

    static String step(JSONObject book, JSONObject input, long now, JSONObject pet) {
        shape(input, "revision", "spot");
        String spot = string(input, "spot", 12, false);
        if (!HINTS.containsKey(spot)) throw invalid();
        if (!book.has("trailRun")) throw changed("请先选一条小路");
        var run = book.getJSONObject("trailRun");
        // 不占用家园活动位。途中换宠、外出或本领变化时，不凭出发时的快照继续记同行。
        if (!available(run, pet)) throw changed("伙伴暂时不能同行，请刷新后改为步行或等它回来");
        var steps = run.getJSONArray("steps");
        if (steps.toList().contains(spot)) throw changed("已经来过这里了");
        if (!path(run).next(run).spot.equals(spot)) {
            run.put("miss", spot);
            return "这儿没找到，看看新的提示";
        }
        steps.put(spot);
        run.put("miss", "");
        if (steps.length() < 3) return "找到一条新线索";
        remember(book, run, pet, now);
        book.remove("trailRun");
        return "走完了，回忆已收进手记";
    }

    /** 每段、每条支线分别保留最近一次步行和同行，最多十二页，重玩只把对应页移到末尾。 */
    private static void remember(JSONObject book, JSONObject run, JSONObject pet, long now) {
        var history = pages(book);
        String id = run.getString("petId");
        for (int i = 0; i < history.length(); i++) {
            var old = history.getJSONObject(i);
            if (old.getString("story").equals(run.getString("story"))
                    && old.getString("route").equals(run.getString("route"))
                    && old.getString("petId").isEmpty() == id.isEmpty()) {
                history.remove(i);
                break;
            }
        }
        var page = new JSONObject(run, new String[]{"story", "route", "steps", "petId"})
                .put("petName", id.isEmpty() ? "" : pet.getString("name")).put("at", now);
        book.put("trailPages", history.put(page));
    }

    static String walk(JSONObject book, JSONObject input) {
        shape(input, "revision");
        if (!withPet(book)) throw changed("当前没有同行的伙伴");
        book.getJSONObject("trailRun").put("petId", "").put("miss", "");
        return "改为步行，走过的地方都记着";
    }

    static String leave(JSONObject book, JSONObject input) {
        shape(input, "revision");
        if (!book.has("trailRun")) throw changed("已经回到渡口了");
        book.remove("trailRun");
        return "已收起这趟线索，往日回忆仍在";
    }
}
