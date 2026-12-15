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
import org.b3log.symphony.repository.GameWalletLedgerRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.TreeMap;

/** 全部金额来自同一个钱包，周奖励只计算三个玩法的基础入账。 */
@Service
public class GardenWalletService {
    private static final int PAGE_SIZE = 20;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    @Inject private GameWalletLedgerRepository ledger;
    @Inject private GameWalletService wallet;

    static LocalDate date(final long time) { return Instant.ofEpochMilli(time).atZone(ZONE).toLocalDate(); }
    static long start(final LocalDate day) { return day.atStartOfDay(ZONE).toInstant().toEpochMilli(); }

    // 先算累计应得再减已领，小额多次领取不会产生额外的舍入收益。
    static int reward(final long total) {
        final int income = Math.toIntExact(Math.min(1500, Math.max(0, total)));
        return (Math.min(income, 500) * 3 + Math.max(0, income - 500)) / 10;
    }

    private record Week(String monday, long income, int paid) {
        int available() { return Math.max(0, reward(income) - paid); }
    }

    private Week week(final String actor, final LocalDate today) throws RepositoryException {
        final LocalDate monday = today.with(DayOfWeek.MONDAY);
        final var totals = ledger.select("SELECT operation,SUM(coinDelta) AS amount FROM `" + ledger.getName()
                + "` WHERE userId=? AND createdAt>=? AND createdAt<? AND operation IN "
                + "('parking-income','partner-income','pet-work','weekly-bonus') GROUP BY operation",
                actor, start(monday), start(today.plusDays(1)));
        long income = 0;
        int paid = 0;
        for (final var row : totals) {
            if ("weekly-bonus".equals(row.getString("operation"))) paid = row.getInt("amount");
            else income += row.getLong("amount");
        }
        if (paid < 0 || paid > 250 || income < 0) throw new IllegalStateException("本周流水异常");
        return new Week(monday.toString(), income, paid);
    }

    JSONObject state(final String actor, final int page, final long now) throws RepositoryException {
        final Long balance = wallet.balance(actor);
        final var today = date(now);
        final var week = week(actor, today);
        final var days = new JSONArray();
        for (int i = 6; i >= 0; --i) {
            days.put(new JSONObject().put("date", today.minusDays(i).toString()).put("income", 0).put("expense", 0));
        }
        final long begin = start(today.minusDays(6));
        final var totals = ledger.select("SELECT FLOOR((createdAt-?)*1.0E0/86400000) AS dayNo,operation,"
                + "SUM(CASE WHEN coinDelta>0 THEN coinDelta ELSE 0 END) AS inflow,"
                + "SUM(CASE WHEN coinDelta<0 THEN -coinDelta ELSE 0 END) AS outflow FROM `" + ledger.getName()
                + "` WHERE userId=? AND createdAt>=? AND createdAt<? GROUP BY dayNo,operation",
                begin, actor, begin, start(today.plusDays(1)));
        final var incoming = new TreeMap<String, Long>();
        for (final var row : totals) {
            final var day = days.getJSONObject(row.getInt("dayNo"));
            final long amount = row.getLong("inflow");
            day.put("income", day.getLong("income") + amount);
            day.put("expense", day.getLong("expense") + row.getLong("outflow"));
            if (amount > 0) incoming.merge(row.getString("operation"), amount, Long::sum);
        }
        final var sources = new JSONArray();
        incoming.forEach((op, amount) -> sources.put(new JSONObject().put("operation", op).put("amount", amount)));
        final String from = " FROM `" + ledger.getName() + "` WHERE userId=?";
        final int count = ledger.select("SELECT COUNT(*) AS n" + from, actor).getFirst().getInt("n");
        final var entries = ledger.select("SELECT oId AS id,operation,coinDelta AS amount,createdAt" + from
                + " ORDER BY createdAt DESC,oId DESC LIMIT ? OFFSET ?", actor, PAGE_SIZE, (page - 1) * PAGE_SIZE);
        return new JSONObject().put("balance", balance == null ? 0L : balance).put("serverNow", now)
                .put("days", days).put("sources", sources).put("ledger", new JSONArray(entries))
                .put("page", page).put("pageCount", (count + PAGE_SIZE - 1) / PAGE_SIZE)
                .put("petRemaining", wallet.dailyIncome(actor, now).getInt("remaining"))
                .put("weekStart", week.monday()).put("weekIncome", week.income())
                .put("bonusPaid", week.paid()).put("bonusAvailable", week.available());
    }

    JSONObject claim(final String actor, final JSONObject input, final long now) throws RepositoryException {
        if (!input.keySet().equals(Set.of("weekStart", "amount"))) throw ApiV3WriteInputs.invalid();
        final int amount = ApiV3WriteInputs.integer(input, "amount", 0, 1, 250);
        if (wallet.balance(actor) == null) throw new ApiV3Exception(409, "no_wallet", "请先参与游园玩法");
        final var week = week(actor, date(now));
        if (!week.monday().equals(input.opt("weekStart")) || week.available() != amount)
            throw new ApiV3Exception(409, "bonus_changed", "本周奖励有变化，请刷新后重新确认");
        wallet.change(actor, amount, "weekly-bonus", week.monday(), now);
        return new JSONObject().put("id", week.monday());
    }
}
