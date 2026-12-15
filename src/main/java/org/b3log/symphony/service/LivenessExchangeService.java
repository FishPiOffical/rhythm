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
import org.b3log.symphony.model.GrowthReward;
import org.b3log.symphony.model.Liveness;
import org.b3log.symphony.repository.GrowthRewardRepository;
import org.b3log.symphony.repository.LivenessRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.LivenessRewardClaim;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.NavigableMap;
import java.util.TreeMap;

/** 只改变活跃分兑换的积分。昨日、补领和读取共用同一活跃日及其已结束的账期。 */
@Service
public class LivenessExchangeService {
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int DAYS = 30;
    @Inject private GrowthRewardRepository growth;
    @Inject private LivenessRepository activity;
    @Inject private PointtransferRepository transfers;
    @Inject private UserRepository users;

    record Quote(int score, int percent) {
        int amount() {
            return score == 0 ? 0 : Math.max(1, Math.toIntExact((long) score * percent / 100));
        }
    }

    static int percent(final long average) {
        if (average < 1_000) return 100;
        if (average < 5_000) return 90;
        if (average < 10_000) return 75;
        if (average < 50_000) return 50;
        if (average < 100_000) return 30;
        return 15;
    }

    /** 积分页的三个日期只取一次历史。没有可领分数时不读积分账本。 */
    final class Window {
        private final String actor;
        private final LocalDate last;
        private LocalDate enabled;
        private NavigableMap<LocalDate, Integer> history;

        Window(final String actor, final LocalDate last) {
            this.actor = actor;
            this.last = last;
        }

        Quote quote(final LocalDate day, final boolean lock) throws RepositoryException {
            if (day.isAfter(last) || day.isBefore(last.minusDays(2))) throw new IllegalArgumentException("活跃日期超出范围");
            final var rows = activity.select(LivenessRewardClaim.livenessSql(activity.getName(), lock),
                    actor, day.format(DateTimeFormatter.BASIC_ISO_DATE));
            final int score = rows.isEmpty() ? 0 : Math.max(0, Liveness.calcPoint(rows.getFirst()));
            if (score == 0) return new Quote(0, 100);
            if (enabled == null) {
                final var launch = growth.read("reward_limits_launch", false);
                if (launch == null || launch.optLong("startedAt") <= 0)
                    throw new RepositoryException("缺少活跃兑换启用时间");
                enabled = GrowthReward.date(launch.getLong("startedAt")).plusDays(1);
            }
            if (day.isBefore(enabled)) return new Quote(score, 100);
            if (history == null) history = closingBalances(actor, last.minusDays(DAYS + 1), last);
            // 站点以账号 oId 的毫秒时间表示注册日期。兼容历史非时间编号。
            LocalDate start = day.minusDays(DAYS - 1);
            if (actor.matches("[0-9]{13}")) {
                final LocalDate created = GrowthReward.date(Long.parseLong(actor));
                if (created.isAfter(start) && !created.isAfter(day)) start = created;
            }
            long total = 0;
            int count = 0;
            for (LocalDate cursor = start; !cursor.isAfter(day); cursor = cursor.plusDays(1)) {
                total += Math.max(0, history.floorEntry(cursor).getValue());
                count++;
            }
            return new Quote(score, percent(total / count));
        }
    }

    Window window(final String actor, final LocalDate last) {
        return new Window(actor, last);
    }

    /** 每个北京时间自然日仅返回最后一笔的交易后余额。两侧独立按账号、时间查主账，避免异步索引延迟。 */
    private NavigableMap<LocalDate, Integer> closingBalances(final String actor, final LocalDate first,
                                                             final LocalDate last) throws RepositoryException {
        final String table = "`" + transfers.getName() + "`";
        final long start = first.atStartOfDay(ZONE).toInstant().toEpochMilli();
        final long end = last.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
        final String sql = """
                SELECT `time`,balance FROM (
                  SELECT `time`,balance,ROW_NUMBER() OVER (
                    PARTITION BY `time` - ((`time` + 28800000) %% 86400000)
                    ORDER BY `time` DESC,oId DESC
                  ) AS dayRank FROM (
                    SELECT oId,`time`,fromBalance AS balance FROM %s WHERE fromId=? AND `time`>=? AND `time`<?
                    UNION ALL
                    SELECT oId,`time`,toBalance AS balance FROM %s WHERE toId=? AND `time`>=? AND `time`<?
                  ) entries
                ) ranked WHERE dayRank=1
                """.formatted(table, table);
        final var balances = new TreeMap<LocalDate, Integer>();
        for (final JSONObject row : transfers.select(sql, actor, start, end, actor, start, end)) {
            balances.put(GrowthReward.date(row.getLong("time")), row.getInt("balance"));
        }
        if (!balances.containsKey(first)) balances.put(first, openingBalance(actor, table, start));
        return balances;
    }

    /** 先找窗口之前最近一笔。若账号历史从窗口内或之后才开始，用首笔变动前余额，还原无流水日。 */
    private int openingBalance(final String actor, final String table, final long start) throws RepositoryException {
        final String prior = """
                SELECT balance FROM (
                  SELECT * FROM (SELECT oId,`time`,fromBalance AS balance FROM %s
                                 WHERE fromId=? AND `time`<? ORDER BY `time` DESC,oId DESC LIMIT 1) debit
                  UNION ALL
                  SELECT * FROM (SELECT oId,`time`,toBalance AS balance FROM %s
                                 WHERE toId=? AND `time`<? ORDER BY `time` DESC,oId DESC LIMIT 1) credit
                ) entries ORDER BY `time` DESC,oId DESC LIMIT 1
                """.formatted(table, table);
        final var previous = transfers.select(prior, actor, start, actor, start);
        if (!previous.isEmpty()) return previous.getFirst().getInt("balance");

        // 无任何流水的老账号才用用户表。首笔与余额同一次读取，避免并发首次转账改变历史。
        final String opening = """
                SELECT COALESCE((
                  SELECT balance FROM (
                    SELECT * FROM (SELECT oId,`time`,fromBalance+`sum` AS balance FROM %s
                                   WHERE fromId=? ORDER BY `time`,oId LIMIT 1) debit
                    UNION ALL
                    SELECT * FROM (SELECT oId,`time`,toBalance-`sum` AS balance FROM %s
                                   WHERE toId=? ORDER BY `time`,oId LIMIT 1) credit
                  ) entries ORDER BY `time`,oId LIMIT 1
                ),userPoint) AS balance FROM `%s` WHERE oId=?
                """.formatted(table, table, users.getName());
        final var base = transfers.select(opening, actor, actor, actor);
        if (base.isEmpty()) throw new RepositoryException("无法核对活跃奖励账号");
        return Math.toIntExact(base.getFirst().getLong("balance"));
    }
}
