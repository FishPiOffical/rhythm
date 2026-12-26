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
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.invalid;

/** 原九种的顺序还用于旧图集、种法和题号。新品种只追加，图鉴按品类单独排序。 */
final class FarmCatalog {
    private FarmCatalog() { }

    static final List<Crop> EXTRA = List.of(
            new Crop("bokchoy", "小白菜", 60, 3, 6, 16, 9, 3),
            new Crop("spinach", "菠菜", 120, 5, 10, 28, 12, 3),
            new Crop("cabbage", "紫甘蓝", 240, 8, 16, 48, 16, 2),
            new Crop("iceplant", "冰菜", 480, 12, 25, 80, 20, 3),
            new Crop("potato", "土豆", 120, 5, 10, 28, 6, 0),
            new Crop("sweetpotato", "红薯", 240, 8, 16, 48, 9, 2),
            new Crop("taro", "芋头", 480, 12, 25, 80, 12, 2),
            new Crop("yam", "山药", 720, 16, 33, 106, 16, 3),
            new Crop("lily", "百合", 1440, 24, 52, 170, 20, 1),
            new Crop("cucumber", "黄瓜", 60, 3, 6, 16, 6, 1),
            new Crop("pepper", "辣椒", 120, 5, 10, 28, 9, 1),
            new Crop("pumpkin", "南瓜", 480, 12, 25, 80, 12, 2),
            new Crop("eggplant", "茄子", 240, 8, 16, 48, 16, 1),
            new Crop("melon", "甜瓜", 720, 16, 33, 106, 20, 1),
            new Crop("soy", "黄豆", 240, 8, 16, 48, 9, 2),
            new Crop("corn", "玉米", 480, 12, 25, 80, 12, 1),
            new Crop("buckwheat", "荞麦", 720, 16, 33, 106, 16, 2),
            new Crop("cherry", "樱桃", 240, 8, 16, 48, 6, 0),
            new Crop("grape", "葡萄", 480, 12, 25, 80, 6, 2),
            new Crop("peach", "桃树", 720, 16, 33, 106, 16, 1),
            new Crop("pear", "香梨", 1440, 24, 52, 170, 20, 2),
            new Crop("daisy", "雏菊", 30, 2, 4, 9, 6, 0),
            new Crop("sunflower", "向日葵", 120, 5, 10, 28, 6, 1),
            new Crop("rapeseed", "油菜花", 240, 8, 16, 48, 9, 0),
            new Crop("lavender", "薰衣草", 480, 12, 25, 80, 12, 1),
            new Crop("rose", "玫瑰", 720, 16, 33, 106, 16, 0),
            new Crop("peony", "牡丹", 1440, 24, 52, 170, 20, 0),
            new Crop("mint", "薄荷", 30, 2, 4, 9, 6, 1),
            new Crop("basil", "罗勒", 60, 3, 6, 16, 6, 1),
            new Crop("rosemary", "迷迭香", 240, 8, 16, 48, 9, 0),
            new Crop("perilla", "紫苏", 120, 5, 10, 28, 12, 2),
            new Crop("lemongrass", "柠檬草", 480, 12, 25, 80, 16, 1),
            new Crop("vanilla", "香荚兰", 1440, 24, 52, 170, 20, 0),
            new Crop("cress", "水芹", 60, 3, 6, 16, 6, 0),
            new Crop("chestnut", "荸荠", 120, 5, 10, 28, 6, 3),
            new Crop("caltrop", "菱角", 240, 8, 16, 48, 9, 2),
            new Crop("cane", "茭白", 480, 12, 25, 80, 12, 1),
            new Crop("lotus", "莲藕", 720, 16, 33, 106, 16, 2),
            new Crop("gorgon", "芡实", 1440, 24, 52, 170, 20, 2));

    static final List<Crop> ALL = Stream.concat(CROPS.stream(), EXTRA.stream()).toList();
    private static final Map<String, Crop> BY_ID = ALL.stream().collect(Collectors.toUnmodifiableMap(Crop::id, Function.identity()));

    record Line(String id, String family, int grade, boolean adjacent, String partner, String variant, String use) {
        int soil() {
            return grade <= 2 ? 1 : grade <= 4 ? 2 : 3;
        }
    }

    static final List<Line> LINES = List.of(
            new Line("scallion", "叶菜", 1, false, "rice", "玉白葱", "渡口·青白饭团"),
            new Line("lettuce", "叶菜", 1, false, "scallion", "奶油生菜", "青禾·奶香菜卷"),
            new Line("bokchoy", "叶菜", 2, true, "radish", "红心白菜", "夜市·双色饺"),
            new Line("spinach", "叶菜", 3, false, "wheat", "翡翠菠菜", "渡口·碧玉面"),
            new Line("cabbage", "叶菜", 4, true, "grape", "霞纹甘蓝", "染坊·云霞桌布"),
            new Line("iceplant", "叶菜", 5, true, "cress", "琉璃冰菜", "小院·冰晶窗花"),

            new Line("radish", "根茎", 1, true, "scallion", "玫心萝卜", "夜市·花心萝卜饼"),
            new Line("potato", "根茎", 1, false, "wheat", "金皮土豆", "驿站·烤薯纸袋"),
            new Line("sweetpotato", "根茎", 2, false, "soy", "蜜瓤红薯", "夜市·烤薯小摊"),
            new Line("taro", "根茎", 3, true, "cress", "雪点芋头", "夜市·雪点芋圆"),
            new Line("yam", "根茎", 4, false, "corn", "白玉山药", "渡口·玉泥糕"),
            new Line("lily", "根茎", 5, true, "mint", "露心百合", "小院·白瓷香盏"),

            new Line("tomato", "瓜菜", 1, true, "lettuce", "灯笼番茄", "夜市·红果灯串"),
            new Line("cucumber", "瓜菜", 1, false, "scallion", "月牙黄瓜", "驿站·清口小碟"),
            new Line("pepper", "瓜菜", 2, true, "tomato", "朝霞椒", "夜市·双色辣酱"),
            new Line("pumpkin", "瓜菜", 3, false, "potato", "星斑南瓜", "小院·南瓜灯"),
            new Line("eggplant", "瓜菜", 4, true, "perilla", "墨玉茄", "染坊·墨色门帘"),
            new Line("melon", "瓜菜", 5, false, "soy", "金丝甜瓜", "渡口·瓜盏冰"),

            new Line("wheat", "粮豆", 1, false, "radish", "云絮麦", "夜市·云朵面包"),
            new Line("rice", "粮豆", 1, false, "wheat", "月光稻", "渡口·月白饭包"),
            new Line("soy", "粮豆", 2, true, "wheat", "翠珠豆", "夜市·豆乳凉糕"),
            new Line("corn", "粮豆", 3, true, "pumpkin", "彩穗玉米", "小院·五彩穗串"),
            new Line("buckwheat", "粮豆", 4, false, "soy", "霜花荞麦", "驿站·行旅荞面"),
            new Line("goldrice", "粮豆", 5, true, "sunflower", "日轮金稻", "风车·金穗风向标"),

            new Line("cherry", "水果", 1, true, "daisy", "双子樱桃", "驿站·并蒂邮戳"),
            new Line("grape", "水果", 1, false, "wheat", "琥珀葡萄", "小院·藤架灯"),
            new Line("berry", "水果", 2, true, "mint", "初雪草莓", "夜市·初雪莓糕"),
            new Line("apple", "水果", 3, true, "sunflower", "蜜心苹果", "渡口·焦糖果片"),
            new Line("peach", "水果", 4, false, "rapeseed", "晚霞桃", "染坊·桃色摊旗"),
            new Line("pear", "水果", 5, true, "lily", "霜雪梨", "夜市·雪梨盅"),

            new Line("daisy", "花卉", 1, false, "lettuce", "铃铛雏菊", "小院·雏菊风铃"),
            new Line("sunflower", "花卉", 1, true, "rice", "夕照葵", "风车·夕照花环"),
            new Line("rapeseed", "花卉", 2, false, "wheat", "春金菜花", "驿站·春野邮票"),
            new Line("lavender", "花卉", 3, true, "mint", "晚星薰衣草", "小院·星夜香包"),
            new Line("rose", "花卉", 4, false, "bokchoy", "晨露玫瑰", "染坊·玫瑰印花"),
            new Line("peony", "花卉", 5, true, "daisy", "雪顶牡丹", "小展·牡丹花屏"),

            new Line("mint", "香草", 1, false, "lettuce", "霜尖薄荷", "驿站·凉茶壶"),
            new Line("basil", "香草", 1, true, "tomato", "紫梢罗勒", "夜市·罗勒烤饼"),
            new Line("rosemary", "香草", 2, false, "potato", "银叶迷迭香", "小院·银叶门环"),
            new Line("perilla", "香草", 3, true, "cucumber", "赤脉紫苏", "染坊·叶脉方巾"),
            new Line("lemongrass", "香草", 4, false, "rice", "柚香柠檬草", "渡口·果香冷饮"),
            new Line("vanilla", "香草", 5, true, "lavender", "星点香荚兰", "夜市·星点布丁"),

            new Line("cress", "水生", 1, false, "rice", "碧梗水芹", "渡口·水芹馄饨"),
            new Line("chestnut", "水生", 1, true, "cress", "冰糖荸荠", "夜市·清甜马蹄糕"),
            new Line("caltrop", "水生", 2, false, "cress", "燕尾菱", "渡口·燕尾船饰"),
            new Line("cane", "水生", 3, true, "caltrop", "青玉茭白", "夜市·清炒双鲜"),
            new Line("lotus", "水生", 4, true, "chestnut", "花窗莲藕", "小院·藕纹花窗"),
            new Line("gorgon", "水生", 5, false, "lotus", "珠光芡实", "小展·珠光相框"));

    private static final Map<String, Line> BY_CROP = LINES.stream().collect(Collectors.toUnmodifiableMap(Line::id, Function.identity()));

    static Crop find(String id) {
        var crop = BY_ID.get(id);
        if (crop == null) throw invalid();
        return crop;
    }

    static Line line(String id) {
        var line = BY_CROP.get(id);
        if (line == null) throw invalid();
        return line;
    }

    /** 仅两本账都恰好是旧九种时补齐。部分缺失、负数、未知键都不能按零保存覆盖原账。 */
    static void prepare(JSONObject data) {
        var seeds = data.getJSONObject("seeds");
        var stock = data.getJSONObject("stock");
        boolean legacy = seeds.length() == CROPS.size() && stock.length() == CROPS.size()
                && !data.has("soil") && !data.has("lines") && !data.has("workshop");
        for (var items : List.of(seeds, stock)) {
            if (legacy) for (Crop crop : EXTRA) items.put(crop.id(), 0);
            if (!items.keySet().equals(BY_ID.keySet())) throw new IllegalStateException("农场库存目录异常");
            for (String id : items.keySet()) {
                if (!(items.get(id) instanceof Integer n) || n < 0 || n > MAX_STOCK)
                    throw new IllegalStateException("农场库存数量异常");
            }
        }
    }

    static boolean unlocked(JSONObject data, Crop crop) {
        if (tier(data).plots() < crop.plots()) return false;
        var line = line(crop.id());
        if (line.grade() != 5 || crop.id().equals("goldrice")) return true;
        return LINES.stream().anyMatch(item -> item.family().equals(line.family()) && FarmBreeding.stable(data, item.id()));
    }

    static void requireUnlocked(JSONObject data, Crop crop) {
        if (tier(data).plots() < crop.plots()) throw changed("请先扩建农场，解锁" + crop.name());
        if (!unlocked(data, crop)) throw changed("请先留下一种" + line(crop.id()).family() + "变种");
    }

    static boolean starter(String id) {
        return FarmPuzzleRules.SEEDS.contains(find(id));
    }
}
