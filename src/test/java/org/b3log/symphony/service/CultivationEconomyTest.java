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

import java.time.Instant;
import java.time.LocalDate;

public class CultivationEconomyTest {
    private static final LocalDate TODAY = LocalDate.of(2028, 3, 1);

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void reject(String from, String to, String realm) {
        try {
            CultivationEconomyService.Window.parse(from, to, realm, TODAY);
            throw new AssertionError("应拒绝该区间或境界");
        } catch (ApiV3Exception expected) {
            check(expected.status == 422, "输入错误返回 422");
        }
    }

    public static void main(String[] args) {
        long midnight = Instant.parse("2028-02-29T16:00:00Z").toEpochMilli();
        check(CultivationEconomyService.bookDay(midnight - 1).equals(TODAY.minusDays(1)), "北京午夜前的收入");
        check(CultivationEconomyService.bookDay(midnight).equals(TODAY), "新自然日的收入");
        var week = CultivationEconomyService.Window.parse(null, null, null, TODAY);
        check(week.from().equals(TODAY.minusDays(6)) && week.to().equals(TODAY) && week.realm() == null, "默认七个自然日和九境");
        var custom = CultivationEconomyService.Window.parse("2028-01-31", "2028-03-01", "8", TODAY);
        check(custom.from().plusDays(30).equals(custom.to()) && custom.realm() == 8, "闰年边界和最高境");
        check(CultivationEconomyService.Window.parse(null, "2028-02-29", "0", TODAY).from().equals(LocalDate.of(2028, 2, 23)), "按自选截止日回推");
        reject("2028-01-30", "2028-03-01", null);
        reject("2028-02-29", "2028-02-28", null);
        reject(null, "2028-03-02", null);
        reject("2028-02-30", null, null);
        reject(null, null, "-1");
        reject(null, null, "9");
        var rules = CultivationRules.entryRequirements();
        var catalog = CultivationRules.catalog();
        var pills = catalog.getJSONArray("pills");
        var recipe = java.util.stream.IntStream.range(0, pills.length()).mapToObj(pills::getJSONObject)
                .filter(pill -> "entry".equals(pill.getString("id"))).findFirst().orElseThrow();
        for (int i = 0; i < rules.length(); i++) {
            var rule = rules.getJSONObject(i);
            var tier = catalog.getJSONArray("realms").getJSONObject(i);
            check(rule.getLong("xp") == tier.getLong("threshold") && rule.getInt("realm") == tier.getInt("id"), "用现有境界门槛");
            check(rule.getInt("herb") == recipe.getInt("herb") && rule.getInt("beast") == recipe.getInt("beast")
                    && rule.getLong("stones") == (long) tier.getInt("stoneRate") * recipe.getInt("feeUnits"), "缺料判定跟随实际丹方");
        }
        check(rules.length() == 9, "九境有引境丹门槛");
        System.out.println("CultivationEconomyTest passed");
    }
}
