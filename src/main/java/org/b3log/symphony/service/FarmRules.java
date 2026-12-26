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

import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 农场的时间全部来自同一次服务端读写。地里只存播种、照料及到期时间，不需要后台定时任务。 */
final class FarmRules {
    static final int DAILY_SALES = 360;
    static final int MAX_LEVEL = 50;
    static final int MAX_STOCK = 999;
    static final int FEED_COST = 3;
    static final int FEED_YIELD = 6;
    static final int BOOST_PERCENT = 20;
    static final int HELP_PERCENT = 5;

    private FarmRules() {}

    record Crop(String id, String name, int minutes, int buy, int sell, int xp, int plots, int season) {
        long duration() { return minutes * 60_000L; }
        int experience(LocalDate today) { return xp + (season == seasonIndex(today) ? Math.max(1, xp / 5) : 0); }

        JSONObject view(LocalDate today, JSONObject farm) {
            return new JSONObject().put("id", id).put("name", name).put("minutes", minutes)
                    .put("buy", buy).put("sell", sell).put("xp", experience(today)).put("inSeason", season == seasonIndex(today))
                    .put("plots", plots).put("seeds", farm.getJSONObject("seeds").getInt(id))
                    .put("stock", farm.getJSONObject("stock").getInt(id));
        }
    }

    // 旧版九种作物的固定投影。全量作物使用 FarmCatalog.ALL，旧试验田、六格题库顺序保持不变。
    static final List<Crop> CROPS = List.of(
            new Crop("scallion", "小葱", 10, 1, 2, 4, 6, 0),
            new Crop("lettuce", "生菜", 30, 2, 4, 9, 6, 0),
            new Crop("radish", "萝卜", 60, 3, 6, 16, 6, 3),
            new Crop("tomato", "番茄", 120, 5, 10, 28, 6, 1),
            new Crop("wheat", "小麦", 240, 8, 16, 48, 6, 1),
            new Crop("rice", "水稻", 480, 12, 25, 80, 6, 2),
            new Crop("berry", "草莓", 720, 16, 33, 106, 9, 3),
            new Crop("apple", "苹果树", 1440, 24, 52, 170, 12, 2),
            new Crop("goldrice", "金穗稻", 720, 28, 48, 135, 24, 2));

    record Tier(int level, int plots, int price, int capacity, String benefit) {
        JSONObject view() {
            return new JSONObject().put("level", level).put("plots", plots).put("price", price)
                    .put("capacity", capacity).put("benefit", benefit);
        }
    }

    static final List<Tier> TIERS = List.of(
            new Tier(1, 6, 0, 96, "开垦菜地，领取种子和肥料"),
            new Tier(5, 9, 60, 144, "水井让浇水加速提高到 15%，可种草莓"),
            new Tier(10, 12, 180, 240, "扩建仓库，开放苹果园"),
            new Tier(20, 16, 400, 360, "鸡舍每天可用一份谷物换 8 袋肥料"),
            new Tier(30, 20, 800, 480, "温室自动浇水"),
            new Tier(50, 24, 1600, 720, "解锁金穗稻和庄园风车"));

    static Crop crop(String id) {
        return FarmCatalog.find(id);
    }

    static int seasonIndex(LocalDate today) { return (today.getMonthValue() + 9) % 12 / 3; }
    static String season(LocalDate today) { return List.of("春", "夏", "秋", "冬").get(seasonIndex(today)); }

    static String weather(LocalDate today) {
        return switch (Math.floorMod(today.toEpochDay(), 11)) {
            case 1, 6, 9 -> "rain";
            case 2, 4, 8 -> "cloud";
            default -> "sun";
        };
    }

    static ApiV3Exception changed(String text) { return new ApiV3Exception(409, "farm_changed", text); }
    static void shape(JSONObject input, String... keys) {
        if (!input.keySet().equals(Set.of(keys))) throw invalid();
    }

    static int threshold(int level) {
        int n = level - 1;
        return 24 * n + 8 * n * n;
    }

    static int level(JSONObject farm) {
        int level = 1;
        while (level < MAX_LEVEL && farm.getInt("xp") >= threshold(level + 1)) level++;
        return level;
    }

    static Tier tier(JSONObject farm) {
        final int plots = farm.getJSONArray("beds").length();
        return TIERS.stream().filter(t -> t.plots == plots).findFirst().orElseThrow();
    }

    static int waterPercent(JSONObject farm) { return tier(farm).plots >= 9 ? 15 : 10; }

    static JSONObject initial(long now) {
        var seeds = new JSONObject();
        var stock = new JSONObject();
        for (var crop : FarmCatalog.ALL) {
            seeds.put(crop.id, switch (crop.id) {
                case "scallion" -> 12;
                case "lettuce", "radish", "tomato", "wheat", "rice" -> 6;
                default -> 0;
            });
            stock.put(crop.id, 0);
        }
        var beds = new JSONArray();
        for (int i = 0; i < TIERS.getFirst().plots; i++) beds.put(JSONObject.NULL);
        return new JSONObject().put("revision", 0).put("xp", 0).put("fertilizer", 6)
                .put("stock", stock).put("seeds", seeds).put("beds", beds).put("updatedAt", now)
                .put("salesDay", GardenWalletService.date(now).toString()).put("sales", 0)
                .put("henDay", "").put("helpCount", 0);
    }

    static int used(JSONObject farm) {
        var stock = farm.getJSONObject("stock");
        int count = 0;
        for (var crop : FarmCatalog.ALL) count = Math.addExact(count, stock.getInt(crop.id));
        return count;
    }

    static void changeStock(JSONObject bag, String id, int quantity) {
        int next = Math.addExact(bag.getInt(id), quantity);
        if (next < 0) throw changed("库存不足，请刷新后再试");
        if (next > MAX_STOCK) throw changed("这一种物品最多存放 " + MAX_STOCK + " 份");
        bag.put(id, next);
    }

    /** 自售和小镇配送共用同一份当日收购额度。 */
    static void useSales(JSONObject farm, int total) {
        int next = Math.addExact(farm.getInt("sales"), total);
        if (total <= 0 || next > DAILY_SALES) throw changed("超过今天的收购额度，请减少数量或明天再来");
        farm.put("sales", next);
    }

    static boolean growing(JSONObject bed, long now) {
        return bed != null && now < bed.getLong("readyAt");
    }

    static void speedUp(JSONObject bed, int percent, long now) {
        long saving = crop(bed.getString("crop")).duration() * percent / 100;
        bed.put("readyAt", Math.max(now, bed.getLong("readyAt") - saving));
    }

    private static void water(JSONObject farm, JSONObject bed, long now) {
        speedUp(bed, waterPercent(farm), now);
        bed.put("watered", true);
    }

    // 只在内存里推演。最长一茬 24 小时，至多跨一个零点；离线时下过雨也能享受一次浇灌。
    static void advance(JSONObject farm, long now) {
        if (farm.getLong("updatedAt") > now) throw changed("农场时间正在校准，请稍后再试");
        LocalDate today = GardenWalletService.date(now);
        if (!today.toString().equals(farm.getString("salesDay"))) {
            farm.put("salesDay", today.toString()).put("sales", 0);
        }
        var beds = farm.getJSONArray("beds");
        for (int i = 0; i < beds.length(); i++) {
            var bed = beds.optJSONObject(i);
            if (bed == null || bed.getBoolean("watered")) continue;
            long planted = bed.getLong("plantedAt");
            var tomorrow = GardenWalletService.date(planted).plusDays(1);
            long midnight = GardenWalletService.start(tomorrow);
            if (midnight <= now && growing(bed, midnight) && "rain".equals(weather(tomorrow))) water(farm, bed, midnight);
            else if (beds.length() >= 20 && growing(bed, now)) water(farm, bed, now);
        }
    }

    static boolean canHelp(JSONObject bed, long now) {
        return growing(bed, now) && (!bed.getBoolean("watered") || !bed.getBoolean("weeded"));
    }

    static int helpable(JSONObject farm, long now) {
        int count = 0;
        var beds = farm.getJSONArray("beds");
        for (int i = 0; i < beds.length(); i++) if (canHelp(beds.optJSONObject(i), now)) count++;
        return count;
    }

    static String help(JSONObject farm, long now) {
        int count = 0;
        var beds = farm.getJSONArray("beds");
        for (int i = 0; i < beds.length(); i++) {
            var bed = beds.optJSONObject(i);
            if (!canHelp(bed, now)) continue;
            if (!bed.getBoolean("watered")) water(farm, bed, now);
            if (!bed.getBoolean("weeded")) {
                bed.put("weeded", true);
                speedUp(bed, HELP_PERCENT, now);
            }
            count++;
        }
        if (count == 0) throw changed("田地已经照料好了");
        farm.put("helpCount", Math.addExact(farm.getInt("helpCount"), count));
        return "帮忙照料了 " + count + " 块地";
    }

    // 单块、一键和混种共用同一套耗种、当季经验、下雨和温室规则。下标从 0 开始。
    static void sow(JSONObject farm, int index, Crop seed, long now) {
        var beds = farm.getJSONArray("beds");
        if (!beds.isNull(index)) throw changed("这块地已经种过了");
        FarmCatalog.requireUnlocked(farm, seed);
        changeStock(farm.getJSONObject("seeds"), seed.id, -1);
        var today = GardenWalletService.date(now);
        var bed = new JSONObject().put("crop", seed.id).put("plantedAt", now).put("readyAt", now + seed.duration())
                .put("watered", false).put("fertilized", false).put("weeded", false)
                .put("xp", seed.experience(today));
        if (beds.length() >= 20 || "rain".equals(weather(today))) water(farm, bed, now);
        beds.put(index, bed);
    }

    static String tend(JSONObject farm, String action, JSONObject input, long now) {
        final boolean sow = action.equals("sow");
        if (sow) shape(input, "revision", "plot", "crop");
        else if (input.has("nurseryVersion")) {
            shape(input, "revision", "plot", "nurseryVersion");
            if (integer(input, "nurseryVersion", -1, 1, 1) != 1) throw invalid();
        } else shape(input, "revision", "plot");
        var beds = farm.getJSONArray("beds");
        int plot = integer(input, "plot", -1, 0, beds.length());
        var seed = sow ? crop(string(input, "crop", 16, false)) : null;
        if (sow) FarmCatalog.requireUnlocked(farm, seed);
        // 旧客户端不认识正在育种的地块或新作物，不能一键误收、误施肥。
        if (!sow && !input.has("nurseryVersion")) {
            for (int i = 0; i < beds.length(); i++) {
                var bed = beds.optJSONObject(i);
                if ((plot == 0 || plot == i + 1) && bed != null
                        && (bed.has("strain") || !CROPS.contains(crop(bed.getString("crop")))))
                    throw changed("田里有新品种，请更新农场页面后再操作");
            }
        }
        int count = 0;
        int xp = 0;
        String discovery = "";
        for (int i = 0; i < beds.length(); i++) {
            if (plot != 0 && i + 1 != plot) continue;
            var bed = beds.optJSONObject(i);
            if (sow && bed == null) {
                sow(farm, i, seed, now);
            } else if (action.equals("water") && growing(bed, now) && !bed.getBoolean("watered")) {
                water(farm, bed, now);
            } else if (action.equals("fertilize") && growing(bed, now) && !bed.getBoolean("fertilized")) {
                changeStock(farm, "fertilizer", -1);
                speedUp(bed, BOOST_PERCENT, now);
                bed.put("fertilized", true);
            } else if (action.equals("harvest") && bed != null && !growing(bed, now)) {
                changeStock(farm.getJSONObject("stock"), bed.getString("crop"), 1);
                xp += bed.getInt("xp");
                FerrySupper.harvest(farm, i + 1, bed);
                HarvestTables.harvest(farm, i + 1, bed.getString("crop"));
                FarmPuzzles.harvest(farm, i + 1, bed);
                discovery += FarmBreeding.harvest(farm, i + 1, bed, now);
                discovery += FarmTrial.harvest(farm, i + 1, bed.getString("crop"), now);
                beds.put(i, JSONObject.NULL);
            } else continue;
            count++;
        }
        if (count == 0) throw changed("这次没有可操作的田地，请重新查看");
        if (used(farm) > tier(farm).capacity) throw changed("仓库空间不够，作物会留在地里，先卖出或加工一些吧");
        xp = Math.min(xp, threshold(MAX_LEVEL) - farm.getInt("xp"));
        farm.put("xp", farm.getInt("xp") + xp);
        return switch (action) {
            case "sow" -> "种下了 " + count + " 份" + seed.name;
            case "water" -> "浇好了 " + count + " 块地";
            case "fertilize" -> "给 " + count + " 块地施了肥";
            case "harvest" -> "收获 " + count + " 份作物，农场经验 +" + xp + discovery;
            default -> throw invalid();
        };
    }
}
