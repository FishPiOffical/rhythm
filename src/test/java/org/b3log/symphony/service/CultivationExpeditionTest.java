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

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.b3log.symphony.service.CultivationWorld.*;

public final class CultivationExpeditionTest {
    static final long START = Instant.parse("2026-11-28T11:00:00Z").toEpochMilli();
    static final long HOUR = CultivationRules.HOUR, DAY = CultivationRules.DAY;

    static final class Ledger implements CultivationExpedition.Events {
        final JSONObject p;
        final Map<String, Integer> quotas = new HashMap<>();
        final JSONArray receipts = new JSONArray();
        Ledger(JSONObject p) { this.p = p; }
        public void settleHunt(long at) { CultivationRules.settle(p, at); }
        public boolean reserve(Quota kind, long at) {
            String key = rewardDate(at) + kind;
            int prior = quotas.getOrDefault(key, 0);
            if (prior >= kind.limit) return false;
            quotas.put(key, prior + 1);
            return true;
        }
        public JSONObject income(int region, Quota kind, Loot loot, String name, long at, long ordinal, JSONObject pet) {
            receipts.put(loot.json().put("region", region).put("kind", kind.name()).put("at", at).put("ordinal", ordinal));
            return pet == null ? null : new JSONObject().put("petId", pet.getString("id")).put("ordinal", ordinal);
        }
        public boolean hasGarage() { return false; }
        public boolean hasPartners() { return false; }
    }

    static JSONObject player(int region, boolean withPet) {
        var pet = withPet ? new JSONObject().put("id", "2").put("name", "阿团").put("species", "yubingmiao") : null;
        return CultivationRules.initial(START).put("realm", 8).put("lootSeed", 71946L)
                .put("worldRegion", region).put("hunting", true)
                .put("expedition", CultivationExpedition.fresh(region, pet, false, START));
    }
    static void advance(JSONObject p, Ledger ledger, long until) throws Exception {
        long from = p.getLong("lastAt"), end = Math.min(until, from + DAY);
        CultivationExpedition.advance(p, from, end, ledger);
        ledger.settleHunt(end);
        p.put("lastAt", until);
    }
    static void check(boolean ok, String desc) {
        if (!ok) throw new AssertionError(desc);
    }
    private static void specialtyOdds() {
        int[][] expected = {{40,40,20},{45,30,25},{50,30,20},{45,35,20}};
        JSONArray catalog = CultivationPetSpecialty.catalog();
        for (var specialty : CultivationPetSpecialty.values()) {
            var pet = new JSONObject().put("species", specialty.name()).put("id", "2").put("name", "小竹");
            int[] observed = new int[3];
            int redirects = 0;
            for (int roll = 0; roll < 100; roll++) {
                var base = Exploration.forRoll(roll);
                var draw = CultivationPetSpecialty.draw(pet, roll);
                observed[draw.ordinal()]++;
                String help = CultivationExpedition.encounterHelp(new JSONObject(), pet, draw, roll, false);
                if (draw != base) {
                    redirects++;
                    check(help.contains("小竹") && help.contains("改道"), "只在实际改变结果时记录特长");
                } else check(help.isEmpty(), "不把基础奇遇写成特长帮助");
            }
            check(redirects == (specialty == CultivationPetSpecialty.paixiaoyu ? 0 : 5), "偏好只转移五个概率点");
            var odds = catalog.getJSONObject(specialty.ordinal()).getJSONObject("encounterOdds");
            check(java.util.Arrays.equals(observed, expected[specialty.ordinal()])
                    && java.util.Arrays.equals(observed, new int[]{odds.getInt("herbs"), odds.getInt("ore"), odds.getInt("healer")}),
                    "四种灵宠的实际百种抽签结果与目录一致");
        }
        var unknown = new JSONObject().put("id", "8").put("species", "future-pet");
        for (int roll = 0; roll < 100; roll++) {
            check(CultivationPetSpecialty.draw(null, roll) == Exploration.forRoll(roll)
                    && CultivationPetSpecialty.draw(unknown, roll) == Exploration.forRoll(roll), "独行与未知物种保留原权重");
        }
    }

    private static void otterRewards() throws Exception {
        for (int region = 0; region < 9; region++) {
            var raw = player(region, true);
            raw.getJSONObject("expedition").getJSONObject("companion").put("species", "momota");
            raw.put("worldNextExplore", START + HOUR).put("tripRemainingMs", 1);
            var sorted = new JSONObject(raw.toString());
            sorted.getJSONObject("expedition").put("preferHerbs", true);
            var rawLedger = new Ledger(raw);
            var sortedLedger = new Ledger(sorted);
            advance(raw, rawLedger, START + 1);
            advance(sorted, sortedLedger, START + 1);
            var unconverted = rawLedger.receipts.getJSONObject(0);
            var converted = sortedLedger.receipts.getJSONObject(0);
            check(unconverted.getInt("beast") == 4 && unconverted.getInt("herb") == 0
                    && converted.getInt("beast") == 3 && converted.getInt("herb") == 2, "各图仅从本人有奖战斗整理一份兽材");
            check(unconverted.getJSONArray("catalysts").similar(converted.getJSONArray("catalysts"))
                    && unconverted.getLong("stones") == converted.getLong("stones")
                    && unconverted.getLong("food") == converted.getLong("food"), "整理材料保持其他实际掉落");
            var rawStock = raw.getJSONArray("materials").getJSONObject(region);
            var sortedStock = sorted.getJSONArray("materials").getJSONObject(region);
            check(sortedStock.getInt("herb") == rawStock.getInt("herb") + 2
                    && sortedStock.getInt("beast") == rawStock.getInt("beast") - 1, "背包与净奖励数一致");
            var tripLog = CultivationExpedition.view(sorted).getJSONArray("recent");
            var report = tripLog.getJSONObject(0).getJSONObject("petReport");
            check(tripLog.getJSONObject(0).getJSONObject("homeGrowth").getLong("ordinal") == 1
                    && "2".equals(tripLog.getJSONObject(0).getJSONObject("homeGrowth").getString("petId")), "带宠有奖场次按原宠和行程序号归属");
            check(report.getInt("convertedBeast") == 1 && report.getInt("convertedHerb") == 2
                    && tripLog.getJSONObject(0).getJSONObject("reward").getInt("beast") == 3, "战报逐项记录实际转换");
            sorted.put("tripRemainingMs", 1);
            sortedLedger.quotas.put(rewardDate(START) + Quota.normal, Quota.normal.limit);
            advance(sorted, sortedLedger, START + 2);
            var unpaid = CultivationExpedition.view(sorted).getJSONArray("recent").getJSONObject(1);
            check(!unpaid.has("reward") && !unpaid.has("homeGrowth") && unpaid.getJSONObject("petReport").getInt("convertedHerb") == 0,
                    "无奖场次不凭空整理物资");
        }
        var none = new Loot(2, 0, new int[4], 4, 0);
        check(CultivationExpedition.sortLoot(none, true) == none, "首领个人份额无兽材时不转换");
    }

    private static void storedTide() throws Exception {
        var p = player(0, true);
        var pet = CultivationExpedition.companion(p).put("species", "paixiaoyu");
        var other = new JSONObject(pet.toString()).put("id", "88");
        var draw = Exploration.forRoll(3);
        check(CultivationExpedition.encounterHelp(p, pet, draw, 3, false).isEmpty()
                && !CultivationExpedition.view(p).getBoolean("tideReady"), "无奖奇遇不蓄势");
        check(CultivationExpedition.encounterHelp(p, pet, draw, 3, true).contains("1层水势")
                && CultivationExpedition.view(p).getBoolean("tideReady"), "首次有奖奇遇存水势");
        check(CultivationExpedition.encounterHelp(p, pet, draw, 3, true).isEmpty()
                && !CultivationExpedition.takeTide(p, other), "水势不叠加，也不能给另一只同种宠");
        p.put("expedition", CultivationExpedition.fresh(0, null, false, START));
        check(!CultivationExpedition.takeTide(p, null) && !CultivationExpedition.view(p).getBoolean("tideReady"),
                "改选独行时不会动用留在原宠身上的水势");
        p.put("expedition", CultivationExpedition.fresh(0, pet, false, START));
        check(CultivationExpedition.view(p).getBoolean("tideReady"), "同一只派小鱼再次同行时保留水势");
        p.put("realm", 0).put("worldNextExplore", START + HOUR).put("tripRemainingMs", 1);
        var ledger = new Ledger(p);
        advance(p, ledger, START + 1);
        var report = CultivationExpedition.view(p).getJSONArray("recent").getJSONObject(0).getJSONObject("petReport");
        check(report.getBoolean("usedTide") && report.getInt("wave") == 5
                && !CultivationExpedition.view(p).getBoolean("tideReady") && !CultivationExpedition.takeTide(p, pet),
                "带水势出发第三击实际追加五点，一次使用");
    }

    public static void main(String[] args) throws Exception {
        specialtyOdds();
        otterRewards();
        storedTide();
        for (int region = 0; region < 9; region++) {
            for (boolean withPet : new boolean[]{false, true}) {
                var bulk = player(region, withPet);
                var split = new JSONObject(bulk.toString());
                var away = new JSONObject(bulk.toString()).put("worldRegion", (region + 1) % 9);
                var a = new Ledger(bulk); var b = new Ledger(split); var c = new Ledger(away);
                advance(bulk, a, START + DAY);
                advance(away, c, START + DAY);
                for (int i = 1; i <= 96; i++) advance(split, b, START + i * HOUR / 4);
                check(new JSONObject(bulk.toString()).similar(new JSONObject(split.toString())) && a.receipts.similar(b.receipts), "离线与每十五分钟重读必须一致");
                check(a.receipts.similar(c.receipts), "查看其他区域不影响奖励和随机数");
                var trip = CultivationExpedition.view(bulk);
                check(trip.getLong("elapsedMs") == DAY && trip.getLong("battles") > 12 && trip.getLong("encounters") > 6,
                        "领奖次数用尽后仍继续历练");
                check(trip.getJSONArray("recent").length() == 16 && a.quotas.size() == 4, "见闻有界，依次消耗两天的两类额度");
                check(a.receipts.length() == 18, "跨北京时间午夜最多十二场普通怪与六次奇遇");
                for (Object receipt : a.receipts) check(((JSONObject)receipt).getInt("region") == region, "按出行地图发奖");
                var pages = CultivationEncounters.journal(bulk);
                check(pages.length() == 1 && pages.getJSONObject(0).getString("path").equals(withPet ? "scent" : "footprints"), "只收藏首次路线");
                if (withPet) check(pages.getJSONObject(0).getJSONObject("companion").getString("name").equals("阿团"), "手记保留同行快照");
                String snapshot = bulk.toString();
                advance(bulk, a, START + DAY);
                check(new JSONObject(snapshot).similar(new JSONObject(bulk.toString())) && a.receipts.length() == 18, "重复读取同一时刻不发奖");
            }
        }
        var solo = player(0, false); var pet = player(0, true); var fed = player(0, true);
        fed.getJSONObject("expedition").put("feed", true);
        for (var p : new JSONObject[]{solo, pet, fed}) {
            p.put("realm", 0).put("food", 10).put("worldNextExplore", START + HOUR).put("tripRemainingMs", 1);
            advance(p, new Ledger(p), START + 1);
        }
        check(solo.getInt("hp") == 840 && pet.getInt("hp") == 880 && fed.getInt("hp") == 890,
                "普通狼五击独行、四击携宠，主动喂食只减免首次反击");
        check(fed.getLong("food") + 1 == pet.getLong("food"), "留粮给首领时不会在小怪战消耗");
        check(CultivationExpedition.view(fed).getJSONArray("recent").getJSONObject(0).getString("message").contains("一份兽粮"),
                "普通战按实际消耗留记录");
        var report = player(0, false); var book = new Ledger(report);
        advance(report, book, START + 2 * HOUR);
        boolean paidBattle = false, paidEncounter = false, unpaid = false;
        for (Object item : CultivationExpedition.view(report).getJSONArray("recent")) {
            var event = (JSONObject)item;
            if (!event.getBoolean("rewarded")) {
                unpaid = true;
                check(!event.has("reward"), "无奖励的见闻不添加空战利品");
                continue;
            }
            var loot = event.getJSONObject("reward");
            var receipt = java.util.stream.IntStream.range(0, book.receipts.length()).mapToObj(book.receipts::getJSONObject)
                    .filter(r -> r.getLong("at") == event.getLong("at")).findFirst().orElseThrow();
            check(loot.similar(new JSONObject(receipt, new String[]{"herb", "beast", "catalysts", "stones", "food"})),
                    "见闻中的数量和实际这一次的物资流水相同");
            if ("battle".equals(event.getString("kind"))) paidBattle = true;
            else paidEncounter = true;
        }
        check(paidBattle && paidEncounter && unpaid, "同一趟实际覆盖普通战、奇遇和无奖见闻");
        var limited = player(0, false); var ledger = new Ledger(limited);
        advance(limited, ledger, START + 6 * DAY);
        check(CultivationExpedition.view(limited).getLong("elapsedMs") == DAY && ledger.receipts.length() == 18, "离线六天只计算最初二十四小时");
        System.out.println("PASS 九图独行与携宠，随机战斗、奇遇、跨日配额、挂机补算、翻页与重试");
    }
}
