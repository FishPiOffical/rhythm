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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 每条路线只留最近的进度。育种与留种使用普通种子和仓库，不能额外卖一份。 */
final class FarmBreeding {
    private FarmBreeding() { }

    static String week(LocalDate day) {
        return day.with(DayOfWeek.MONDAY).toString();
    }

    private static JSONObject record(JSONObject farm, String id) {
        if (farm.has("lines") && farm.getJSONObject("lines").has(id))
            return farm.getJSONObject("lines").getJSONObject(id);
        return new JSONObject().put("tries", 0).put("found", false).put("grown", 0);
    }

    static boolean stable(JSONObject farm, String id) {
        var lines = farm.optJSONObject("lines");
        return lines != null && lines.has(id) && lines.getJSONObject(id).getInt("grown") == 2;
    }

    static void requireStable(JSONObject farm, String id) {
        FarmCatalog.line(id);
        if (!stable(farm, id)) throw changed("请先完成两次复种，留下这个品种");
    }

    static List<String> stableIds(JSONObject farm) {
        return FarmCatalog.LINES.stream().map(FarmCatalog.Line::id).filter(id -> stable(farm, id)).toList();
    }

    static boolean fresh(JSONObject farm, String id, LocalDate today) {
        return stable(farm, id) && week(today).equals(record(farm, id).optString("week"));
    }

    private static int slots(JSONObject farm) {
        return tier(farm).plots() >= 12 ? 2 : 1;
    }

    private static String mode(JSONObject entry) {
        if (!entry.getBoolean("found")) return "trial";
        return entry.getInt("grown") == 2 ? "stable" : "grow";
    }

    static JSONObject view(JSONObject farm, LocalDate today) {
        var crops = new JSONArray();
        for (var crop : FarmCatalog.EXTRA) crops.put(crop.view(today, farm));
        var lines = new JSONArray();
        for (var line : FarmCatalog.LINES) {
            String id = line.id();
            var crop = crop(id);
            var entry = record(farm, id);
            lines.put(new JSONObject(entry, new String[]{"tries", "found", "grown"})
                    .put("crop", id).put("family", line.family()).put("grade", line.grade())
                    .put("season", List.of("春", "夏", "秋", "冬").get(crop.season()))
                    .put("adjacent", line.adjacent()).put("partner", line.partner()).put("soil", line.soil())
                    .put("variant", line.variant()).put("use", line.use())
                    .put("unlocked", FarmCatalog.unlocked(farm, crop)).put("fresh", fresh(farm, id, today)));
        }
        return new JSONObject().put("version", 1).put("extraCrops", crops).put("lines", lines)
                .put("slots", slots(farm)).put("soil", FarmSoil.view(farm)).put("week", week(today))
                .put("workshop", FarmWorkshop.view(farm));
    }

    /** 普通播种永不占育种位。发现与两次复种只能指定一块地，留种以后可一键种满。 */
    static String sowLine(JSONObject farm, JSONObject input, long now) {
        shape(input, "revision", "plot", "crop", "mode");
        var line = FarmCatalog.line(string(input, "crop", 16, false));
        var seed = crop(line.id());
        FarmCatalog.requireUnlocked(farm, seed);
        var beds = farm.getJSONArray("beds");
        int plot = integer(input, "plot", -1, 0, beds.length());
        var entry = record(farm, line.id());
        String mode = mode(entry);
        if (!mode.equals(string(input, "mode", 8, false))) throw changed("育种进度有变化，请重新查看");
        if (plot > 0 && !beds.isNull(plot - 1)) throw changed("请先选择空地");
        if (!mode.equals("stable")) {
            if (plot == 0) throw invalid();
            if (FarmSoil.rank(farm, plot) < line.soil()) throw changed("请先改良这块田的土质");
            int active = 0;
            for (Object value : beds) {
                if (!(value instanceof JSONObject bed) || !bed.has("strain") || bed.getString("strain").equals("stable")) continue;
                if (bed.getString("crop").equals(line.id())) throw changed("这个品种已经在培育中");
                active++;
            }
            if (active >= slots(farm)) throw changed("育种位已满，先收获正在培育的作物");
            if (entry.getInt("tries") == 0 && !FarmSoil.matches(farm, plot, line))
                throw changed(line.adjacent() ? "请检查相邻地块的作物" : "请检查这块地上一茬收过什么");
        }

        int count = 0;
        for (int i = 0; i < beds.length(); i++) {
            if (plot != 0 && plot != i + 1 || !beds.isNull(i)) continue;
            sow(farm, i, seed, now);
            beds.getJSONObject(i).put("strain", mode);
            count++;
        }
        if (count == 0) throw changed("请先腾出一块空地");
        return switch (mode) {
            case "trial" -> "已经在第 " + plot + " 块田试育" + seed.name() + "，收获时揭晓结果";
            case "grow" -> "已复种" + line.variant() + "，收获后记入种子册";
            default -> "种下了 " + count + " 份" + line.variant();
        };
    }

    static String harvest(JSONObject farm, int plot, JSONObject bed, long now) {
        return harvest(farm, plot, bed, now, () -> ThreadLocalRandom.current().nextInt(4));
    }

    /** 邻作只在播种时校验。第一次合格收获以后永久记住配方，不让玩家重新准备邻作或前茬。 */
    static String harvest(JSONObject farm, int plot, JSONObject bed, long now, IntSupplier draw) {
        String id = bed.getString("crop");
        var day = GardenWalletService.date(now);
        FarmSoil.harvest(farm, plot, id, day);
        if (!bed.has("strain")) return "";
        var line = FarmCatalog.line(id);
        var entry = record(farm, id);
        String mode = bed.getString("strain");
        if (!mode.equals(mode(entry))) throw changed("这株作物的育种记录已变化，请重新查看");
        if (!farm.has("lines")) farm.put("lines", new JSONObject());
        farm.getJSONObject("lines").put(id, entry);
        if ("trial".equals(mode)) {
            int tries = entry.getInt("tries") + 1;
            entry.put("tries", tries);
            if (id.equals("lettuce") || tries == 4 || draw.getAsInt() == 0) {
                entry.put("found", true);
                return "，发现了「" + line.variant() + "」，再复种两次就能留种";
            }
            return "，" + crop(id).name() + "已试 " + tries + " 次，最多再试 " + (4 - tries) + " 次";
        }
        if ("grow".equals(mode)) {
            int grown = entry.getInt("grown") + 1;
            entry.put("grown", grown);
            if (grown == 1) return "，「" + line.variant() + "」还需复种一次";
        }
        entry.put("week", week(day));
        return mode.equals("grow") ? "，「" + line.variant() + "」留种成功，解锁" + line.use() : "";
    }
}
