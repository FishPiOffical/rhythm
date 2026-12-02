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
import org.json.JSONObject;

import java.time.Instant;

import static org.b3log.symphony.service.CultivationExpeditionTest.*;
import static org.b3log.symphony.service.CultivationWorld.*;

public final class CultivationMirrorTest {
    private static final long MIDNIGHT = Instant.parse("2026-11-28T16:00:00Z").toEpochMilli();

    private static void acquire(JSONObject p, long now) {
        p.put("artifacts", new JSONObject().put("wins", new JSONObject().put("mirror", now)));
    }

    private static JSONObject choose(int region, String event) {
        return new JSONObject().put("region", region).put("event", event);
    }

    private static void rejects(int status, Runnable command) {
        try {
            command.run();
            throw new AssertionError("本次操作应被拒绝");
        } catch (ApiV3Exception expected) {
            check(expected.status == status, "拒绝原因不符：" + expected.status);
        }
    }

    private static void booking() {
        var p = player(0, false).put("realm", 0);
        check(!CultivationMirror.view(p, START).getBoolean("available"), "无镜不能指定");
        rejects(409, () -> CultivationMirror.designate(p, choose(0, "herbs"), START));
        acquire(p, START);
        rejects(409, () -> CultivationMirror.designate(p, choose(1, "ore"), START));
        rejects(422, () -> CultivationMirror.designate(p, choose(0, "miss"), START));
        rejects(422, () -> CultivationMirror.designate(p, choose(0, "ore").put("at", 1), START));
        check(CultivationMirror.view(p, START).getBoolean("available"), "无效命令不占机会");
        CultivationMirror.designate(p, choose(0, "healer"), START);
        rejects(409, () -> CultivationMirror.designate(p, choose(0, "herbs"), START));
        check(CultivationMirror.view(p, START).getJSONObject("pending").similar(choose(0, "healer")), "只公开目的地和已选奇遇");
        check(CultivationMirror.consume(p, 0, START - 1, true) == null, "较早离线事件不占新预定");
        check(CultivationMirror.consume(p, 1, START, true) == null, "换图不占用");
        check(CultivationMirror.consume(p, 0, MIDNIGHT - 1, false) == null, "已领满的奇遇只收录");
        check(CultivationMirror.consume(p, 0, MIDNIGHT, true) == Exploration.HEALER, "跨天后首个有奖事件兑现");
        check(CultivationMirror.consume(p, 0, MIDNIGHT, true) == null, "同刻重读不再次指定");
        rejects(409, () -> CultivationMirror.designate(p, choose(0, "ore"), MIDNIGHT + DAY - 1));
        CultivationMirror.designate(p, choose(0, "herbs"), MIDNIGHT + DAY);
        check(CultivationMirror.consume(p, 0, MIDNIGHT + DAY, true) == Exploration.HERBS, "按兑现日刷新下一次机会");
    }

    private static void offlineHunt() throws Exception {
        for (int region = 0; region < 9; region++) {
            var p = player(region, true);
            acquire(p, START);
            CultivationMirror.designate(p, choose(region, "ore"), START);
            var ledger = new Ledger(p);
            ledger.quotas.put(rewardDate(START) + Quota.explore, 3);
            advance(p, ledger, MIDNIGHT - 1);
            check(p.has("mirrorPending") && !CultivationEncounters.journal(p).isEmpty(), "满额后可以补手记，也能保留镜中奇遇");
            advance(p, ledger, MIDNIGHT + HOUR * 3);
            String head = ledger.receipts.toString();
            var first = ledger.receipts.iterator();
            JSONObject firstPaid = null;
            while (first.hasNext()) {
                var receipt = (JSONObject) first.next();
                if (receipt.getString("kind").equals("explore")) { firstPaid = receipt; break; }
            }
            check(!p.has("mirrorPending") && firstPaid != null && firstPaid.getInt("herb") == Exploration.ORE.herb
                    && firstPaid.getLong("stones") == 2 * CultivationRules.stoneRate(region)
                    && !CultivationMirror.view(p, MIDNIGHT + HOUR * 3).getBoolean("available"), "本人首个跨日有奖奇遇按矿脉发放");
            check(ledger.quotas.get(rewardDate(MIDNIGHT) + Quota.explore) == 3, "定向仍共用三次探索奖励");
            advance(p, ledger, MIDNIGHT + HOUR * 3);
            check(head.equals(ledger.receipts.toString()), "同刻重连不重复发奖");
        }
    }

    private static void reflections() throws Exception {
        var journey = new CultivationJourneyService() {
            @Override String authorName(String actor) { return "听泉"; }
        };
        var p = player(0, false);
        var page = choose(0, "ore").put("route", "foot").put("story", "首游");
        page.remove("event");
        CultivationJourneyService.collect(p, page.put("completedAt", START - 20));
        var old = new JSONObject(page.toString()).put("completedAt", START - 10);
        CultivationJourneyService.collect(p, old);
        acquire(p, START);
        CultivationJourneyService.collect(p, old);
        check(!p.has("journeyReflections"), "持镜前的旧邀请重复结算不会生成重游");
        var second = new JSONObject(page.toString()).put("completedAt", START + 10).put("story", "同行")
                .put("travelers", new JSONObject().put("hostName", "甲").put("guestName", "乙"));
        CultivationJourneyService.collect(p, second);
        CultivationJourneyService.collect(p, second);
        journey.command("1", p, "trip-frame", new JSONObject().put("page", "mirror:0/foot"), START + 11);
        check(p.getString("journeyFrame").equals("mirror:0/foot"), "重游可以单独装裱");
        journey.command("1", p, "trip-go", new JSONObject().put("region", 0).put("route", "foot"), START + 12);
        CultivationJourneyService.collect(p, second);
        check(p.getJSONObject("journeyPages").getJSONObject("0/foot").similar(page), "首游始终保留");
        var reflections = p.getJSONObject("journeyReflections");
        check(reflections.length() == 1 && reflections.getJSONObject("0/foot").getLong("completedAt") == START + 12
                && !reflections.getJSONObject("0/foot").has("travelers"), "旧回执不覆盖真实新一趟的记录");
        journey.command("1", p, "trip-frame", new JSONObject().put("page", "0/foot"), START + 13);
        check(p.getString("journeyFrame").equals("0/foot"), "仍可改挂首游");
    }

    public static void main(String[] args) throws Exception {
        booking();
        offlineHunt();
        reflections();
        System.out.println("CultivationMirrorTest OK");
    }
}
