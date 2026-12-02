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

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 验证开始日、北京午夜、近七个自然日及重叠账号口径。 */
public class FrontendUsageServiceTest {
    static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    public static void main(String[] args) {
        final LocalDate today = LocalDate.of(2026, 12, 2);
        check(Instant.parse("2026-12-01T15:59:59Z").atZone(FrontendUsageService.ZONE).toLocalDate().equals(today.minusDays(1)), "午夜前一天");
        check(Instant.parse("2026-12-01T16:00:00Z").atZone(FrontendUsageService.ZONE).toLocalDate().equals(today), "午夜新自然日");
        final JSONObject row = new JSONObject().put("usageDay", today.toString()).put("modern", 5L)
                .put("classic", 4L).put("bothCount", 2L).put("accountCount", 7L);
        final var first = FrontendUsageService.report(today, today, List.of(row));
        check(first.getString("timezone").equals("Asia/Shanghai") && first.getString("since").equals(today.toString()), "统计时区和采集日");
        check(first.getJSONArray("days").length() == 1, "不补采集前日期");
        final var day = first.getJSONArray("days").getJSONObject(0);
        check(day.getLong("modern") == 5 && day.getLong("classic") == 4 && day.getLong("both") == 2 && day.getLong("total") == 7, "两端分别计数、合并去重");
        final var days = FrontendUsageService.report(today.plusDays(2), today, List.of(row)).getJSONArray("days");
        check(days.length() == 3 && days.getJSONObject(0).getLong("total") == 0 && days.getJSONObject(1).getLong("classic") == 0
                && days.getJSONObject(2).getString("date").equals(today.toString()), "启动后的空日为零，日期从新到旧");
        final var week = FrontendUsageService.report(today, today.minusDays(30), List.of()).getJSONArray("days");
        check(week.length() == 7 && week.getJSONObject(6).getString("date").equals(today.minusDays(6).toString()), "最多七天");
        System.out.println("FrontendUsageServiceTest passed");
    }
}
