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

import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.TownFerryRepository;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/** 个人手记记上次参与周，镇志只保留每周总数。周一换周，已修好的渡口不会复原。 */
@Service
public class TownFerryService {
    private static final List<Integer> GOALS = List.of(1, 2, 4);
    @Inject private TownFerryRepository ferry;

    private static LocalDate monday(long now) {
        return GardenWalletService.date(now).with(DayOfWeek.MONDAY);
    }

    public JSONObject state(JSONObject book, long now) throws RepositoryException {
        var week = monday(now);
        var row = ferry.select("SELECT COALESCE(SUM(lights),0) AS total,"
                + "COALESCE(SUM(CASE WHEN oId=? THEN lights ELSE 0 END),0) AS thisWeek FROM " + ferry.getName(),
                week.toString()).getFirst();
        long total = row.getLong("total");
        return new JSONObject().put("total", total).put("thisWeek", row.getInt("thisWeek"))
                .put("contributed", week.toString().equals(book.getString("lastWeek")))
                .put("nextWeek", GardenWalletService.start(week.plusWeeks(1)))
                .put("goals", new JSONArray(GOALS)).put("stage", GOALS.stream().filter(goal -> total >= goal).count());
    }

    /** 调用前锁定每位参与者的手记，最后才锁周汇总。双方同周分别判定，不能因一人已记过就漏掉另一人。 */
    public void contribute(long now, JSONObject... books) throws RepositoryException {
        if (!ferry.hasTransactionBegun()) throw new IllegalStateException("共建需要小镇事务");
        String week = monday(now).toString();
        int added = 0;
        for (JSONObject book : books) {
            int comparison = week.compareTo(book.getString("lastWeek"));
            if (comparison < 0) throw PondStory.changed("渡口正在校准时间，请稍后再试");
            if (comparison == 0) continue;
            book.put("lastWeek", week).put("contributions", Math.incrementExact(book.getInt("contributions")));
            added++;
        }
        if (added == 0) return;
        var rows = ferry.select("SELECT lights FROM " + ferry.getName() + " WHERE oId=? FOR UPDATE", week);
        if (rows.isEmpty()) {
            ferry.add(new JSONObject().put("oId", week).put("lights", added));
        } else {
            int count = Math.addExact(rows.getFirst().getInt("lights"), added);
            ferry.update(week, new JSONObject().put("lights", count), "lights");
        }
    }
}
