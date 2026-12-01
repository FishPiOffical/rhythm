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

import java.time.Instant;
import org.json.JSONArray;
import org.json.JSONObject;

/** 验证青竹谷共享阵时、九重灵石报价，以及逐段结算与离线结算的一致性。 */
public final class CultivationFormationTest {
    private static final long HOUR = CultivationRules.HOUR, DAY = CultivationRules.DAY;
    private static final long T = Instant.parse("2026-11-28T00:00:00+08:00").toEpochMilli();
    private static final int[] PERCENT = {3,5,7,9,11,13,15,17,20};
    private static final int[] PRICES = {1200,4800,19200,50400,144000,384000,921600,2073600,4320000};
    private static final long[] DAILY = {50_000,200_000,600_000,2_000_000,6_000_000,18_000_000,50_000_000,150_000_000,500_000_000};

    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    private static void equal(long actual, long expected) {
        check(actual == expected, "expected " + expected + ", got " + actual);
    }

    private static void reject(Runnable command) {
        try {
            command.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("条件不符时仍执行了操作");
    }

    private static JSONObject state(JSONObject p, long time) {
        return CultivationRules.view(p, time).getJSONObject("formation");
    }

    private static JSONObject fresh(long now) {
        return CultivationRules.initial(now).put("lootSeed", 1234);
    }

    private static void mode(JSONObject p, String action, boolean active, long time) {
        CultivationRules.settle(p, time);
        CultivationRules.command(p, action, new JSONObject().put("active", active), time);
    }

    private static JSONObject buy(JSONObject p, int level, long cost, long time) {
        return CultivationRules.command(p,"formation-upgrade",new JSONObject().put("level",level).put("cost",cost),time);
    }

    private static void quotes() {
        JSONObject p = fresh(T);
        final JSONObject catalog = CultivationRules.catalog().getJSONObject("formation");
        final JSONArray levels = catalog.getJSONArray("levels");
        equal(catalog.getLong("dailyMs"), 2 * HOUR);
        equal(levels.length(), 9);
        reject(() -> buy(p, 1, 1200, T));
        equal(p.getLong("stones"), 600);
        p.put("stones", 8_000_000L);
        for (int i = 0; i < 9; i++) {
            p.put("realm", i);
            JSONObject row = levels.getJSONObject(i), next = state(p,T).getJSONObject("next");
            equal(row.getInt("level"), i + 1);
            equal(row.getInt("realm"), i);
            equal(row.getInt("percent"), PERCENT[i]);
            equal(row.getLong("cost"), PRICES[i]);
            for (String key : new String[]{"level","realm","percent","cost"}) equal(next.getLong(key),row.getLong(key));
            int previous = i == 0 ? 0 : PERCENT[i - 1];
            equal(next.getLong("dailyGain"), DAILY[i] * PERCENT[i] / 1200 - DAILY[i] * previous / 1200);
            check(next.getBoolean("unlocked"),"境界已到");
            final int level = i + 1, target = PRICES[i];
            final long before = p.getLong("stones");
            reject(() -> buy(p, level, target - 1, T));
            equal(buy(p, level, target, T).getJSONObject("cost").getLong("stones"), target);
            equal(p.getLong("stones"), before - target);
            reject(() -> buy(p, level, target, T));
            equal(p.getLong("stones"), before - target);
            if (i < 8) {
                check(!state(p,T).getJSONObject("next").getBoolean("unlocked"),"下一重境界锁定");
                reject(() -> buy(p, level + 1, PRICES[level], T));
            }
        }
        equal(8_000_000 - p.getLong("stones"), 7_918_800);
        check(state(p,T).has("next") && state(p,T).isNull("next"),"九重报价为空");
        // 渡劫日修为五亿，离线一次和小批结算的分母乘积均应安全。
        mode(p,"meditate",true,T);
        CultivationRules.settle(p,T+DAY);
        equal(p.getLong("xp"), 508_333_333L);
    }

    private static void switchModes() {
        JSONObject p = fresh(T).put("stones",1200);
        check("idle".equals(state(p,T).getString("mode")), "旧角色静止");
        mode(p,"meditate",true,T);
        CultivationRules.settle(p,T+HOUR);
        equal(p.getLong("xp"),2_083);
        buy(p,1,1200,T+HOUR);
        equal(state(p,T+HOUR).getLong("remainingMs"),2*HOUR);
        p.put("spiritMs",8*HOUR).put("spiritRealmBps",60).put("treasureMs",4*HOUR).put("treasurePct",10);
        String herbBefore = p.getJSONArray("materials").getJSONObject(0).toString();
        long time=T+HOUR+40*60_000;
        mode(p,"hunt",true,time);
        equal(state(p,time).getLong("remainingMs"),80*60_000);
        equal(p.getLong("spiritMs"),8*HOUR);
        equal(p.getLong("treasureMs"),4*HOUR);
        check(herbBefore.equals(p.getJSONArray("materials").getJSONObject(0).toString()), "打坐期间药材或掉落进度变化");
        mode(p,"meditate",true,T+3*HOUR);
        equal(state(p,T+3*HOUR).getLong("remainingMs"),0);
        check(!p.getBoolean("hunting") && "meditate".equals(state(p,T+3*HOUR).getString("mode")), "打坐巡猎互斥");
        equal(p.getLong("stones"),100);
        equal(p.getLong("spiritMs"),8*HOUR-80*60_000);
        equal(p.getLong("bonusUsed"),100);
        equal(p.getLong("xp"),6_250+125+100);
        mode(p,"meditate",false,T+4*HOUR);
        long before = p.getLong("xp");
        CultivationRules.settle(p,T+7*HOUR);
        equal(p.getLong("xp"),before);
        check("idle".equals(state(p,T+7*HOUR).getString("mode")),"暂停打坐");
    }

    private static void midnightAndOffline() {
        long start = T+DAY-HOUR/2;
        JSONObject whole = fresh(start).put("stones",1200);
        buy(whole,1,1200,start);
        mode(whole,"meditate",true,start);
        JSONObject pieces = new JSONObject(whole.toString());
        mode(pieces,"hunt",true,T+DAY);
        equal(state(pieces,T+DAY).getLong("remainingMs"),2*HOUR);
        mode(pieces,"meditate",true,T+DAY);
        long end=T+DAY+3*HOUR;
        for (long at=start+HOUR/2+43217;at<end;at+=43217) CultivationRules.settle(pieces,at);
        CultivationRules.settle(pieces,end);
        CultivationRules.settle(whole,end);
        equal(whole.getLong("xp"),7_447);
        equal(whole.getLong("xp"),pieces.getLong("xp"));
        equal(state(whole,end).getLong("remainingMs"),0);
        CultivationRules.settle(whole,end);
        CultivationRules.settle(whole,end-1000);
        CultivationRules.settle(whole,end);
        equal(whole.getLong("xp"),pieces.getLong("xp"));
        equal(whole.getLong("bonusUsed"),0);

        JSONObject offline = fresh(start).put("stones",1200);
        buy(offline,1,1200,start);
        mode(offline,"meditate",true,start);
        CultivationRules.settle(offline,start+3*DAY);
        equal(offline.getLong("xp"),50_156);
        equal(state(offline,start+3*DAY).getLong("remainingMs"),2*HOUR);
        CultivationRules.settle(offline,start+3*DAY);
        equal(offline.getLong("xp"),50_156);
    }

    private static void combinedCap() {
        JSONObject one = fresh(T).put("realm",8).put("stones",7_918_800L);
        for (int i = 0; i < PRICES.length; i++) buy(one, i+1, PRICES[i], T);
        long cap = 112_500_000_000L, potionLimit = cap * 3 / 100;
        one.put("xp",cap-512_346).put("spiritMs",8*HOUR).put("spiritRealmBps",240)
                .put("bonusUsed",potionLimit-70_000).put("bonusRemainder",0);
        mode(one,"hunt",true,T);
        JSONObject split = new JSONObject(one.toString());
        long end = T + 2*HOUR;
        JSONObject total = CultivationRules.settle(one,end);
        long base=0, formation=0, pill=0;
        for (long at = T + 8113; at < end+8113; at += 8113) {
            JSONObject part = CultivationRules.settle(split,Math.min(at,end));
            base += part.getLong("naturalXp");
            formation += part.getLong("formationXp");
            pill += part.getLong("bonusXp");
        }
        equal(total.getLong("naturalXp"), base);
        equal(total.getLong("formationXp"), formation);
        equal(total.getLong("bonusXp"), pill);
        equal(pill,70_000);
        equal(base + formation + pill,512_346);
        equal(one.getLong("xp"),cap);
        equal(split.getLong("bonusUsed"),potionLimit);
        equal(state(split,end).getLong("remainingMs"),state(one,end).getLong("remainingMs"));
    }

    private static void upgradeAndCap() {
        JSONObject p = fresh(T).put("realm",1).put("stones",6000);
        buy(p,1,1200,T);
        mode(p,"meditate",true,T);
        CultivationRules.settle(p,T+HOUR);
        buy(p,2,4800,T+HOUR);
        equal(state(p,T+HOUR).getLong("remainingMs"),HOUR);
        CultivationRules.settle(p,T+2*HOUR);
        equal(p.getLong("xp"),16_666 + 666);
        equal(p.getLong("bonusUsed"),0);
        JSONObject cap=fresh(T).put("realm",0).put("stones",1200).put("xp",99_995);
        buy(cap,1,1200,T);
        mode(cap,"meditate",true,T);
        CultivationRules.settle(cap,T+HOUR);
        equal(cap.getLong("xp"),100_000);
        long remaining = state(cap,T+HOUR).getLong("remainingMs");
        check(remaining < 2*HOUR && remaining > 2*HOUR-12_000,"满境只用修满所需的阵时");
        cap.put("entryGrade",0);
        CultivationRules.command(cap,"breakthrough",new JSONObject(),T+HOUR);
        equal(cap.getInt("realm"),1);
        equal(state(cap,T+HOUR).getInt("level"),1);
        equal(state(cap,T+HOUR).getLong("remainingMs"),remaining);
    }

    private static void ascensionQuote() {
        JSONObject mortal = fresh(T).put("realm", 8);
        equal(CultivationRules.view(mortal, T).getLong("daily"), 500_000_000L);
        mode(mortal, "meditate", true, T);
        equal(CultivationRules.settle(mortal, T + DAY).getLong("naturalXp"), 500_000_000L);
        equal(CultivationRules.catalog().getJSONArray("realms").getJSONObject(8).getLong("daily"), 500_000_000L);
        JSONObject p = fresh(T).put("realm", 8).put("xp", 112_500_000_000L).put("formationLevel", 8)
                .put("stones", 5_000_000).put("entryGrade", 0).put("failures", 3);
        JSONObject before = state(p, T).getJSONObject("next");
        equal(before.getLong("dailyGain"), 1_250_000);
        check(!before.getBoolean("ascended"), "飞升前的升阵报价");
        JSONObject order = new JSONObject().put("level", 9).put("cost", 4_320_000).put("realm", 8)
                .put("ascended", before.getBoolean("ascended"));
        CultivationRules.command(p, "breakthrough", new JSONObject(), T);
        equal(CultivationRules.view(p, T).getLong("daily"), 0);
        reject(() -> CultivationRules.command(p, "formation-upgrade", order, T));
        equal(p.getLong("stones"), 5_000_000);
        equal(p.getInt("formationLevel"), 8);
        JSONObject after = state(p, T).getJSONObject("next");
        check(after.getBoolean("ascended") && after.getBoolean("unlocked"), "飞升后仍可升级外观");
        equal(after.getLong("dailyGain"), 0);
        equal(after.getLong("cost"), before.getLong("cost"));
        CultivationRules.command(p, "formation-upgrade", order.put("ascended", after.getBoolean("ascended")), T);
        equal(p.getLong("stones"), 680_000);
        equal(p.getInt("formationLevel"), 9);
        mode(p, "meditate", true, T);
        JSONObject result = CultivationRules.settle(p, T + DAY);
        equal(result.getLong("naturalXp"), 0);
        equal(result.getLong("formationXp"), 0);
        equal(p.getLong("xp"), 112_500_000_000L);
        equal(CultivationRules.view(p, T + DAY).getLong("daily"), 0);
    }

    public static void main(String[] args) {
        quotes();
        ascensionQuote();
        switchModes();
        midnightAndOffline();
        upgradeAndCap();
        combinedCap();
        System.out.println("聚灵阵通过：九重报价、共享时钟、离线24小时、北京跨日、分段重读、升级和跨境。");
    }
}
