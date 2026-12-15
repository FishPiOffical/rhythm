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

import org.b3log.symphony.model.Pointtransfer;
import org.json.JSONArray;
import org.json.JSONObject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Bounded, aggregate-only ledger scan. The caller owns one consistent read snapshot. */
final class PointEconomyReport {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int PAGE = 4096;
    private static final int MAX_ROWS = 1_000_000;
    private static final int MAX_ACCOUNTS = 100_000;
    private static final int TIMEOUT_SECONDS = 30;
    private static final int LARGE = 100_000;
    private static final int FREQUENT = 30;

    private final Map<String, Account> accounts = new HashMap<>();
    private final Map<Source, Totals> sources = new EnumMap<>(Source.class);
    private final Totals totals = new Totals();
    private int highFrequencyAccounts;
    private int largeTransfers;
    private int balanceGaps;

    static JSONObject read(final Connection connection, final String ledger, final String users,
                           final int days, final long now) throws SQLException {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        final var end = Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate();
        final var start = end.minusDays(days - 1L);
        final var report = new PointEconomyReport();
        report.scan(connection, ledger, start.atStartOfDay(ZONE).toInstant().toEpochMilli(), now, deadline);
        final var alerts = new JSONObject().put("highFrequencyAccounts", report.highFrequencyAccounts)
                .put("largeTransfers", report.largeTransfers).put("balanceGaps", report.balanceGaps);
        try (var statement = connection.prepareStatement(
                "SELECT COUNT(*),COALESCE(SUM(userPoint),0) FROM `" + users + "` WHERE userPoint<0")) {
            limitTime(statement, deadline);
            try (var result = statement.executeQuery()) {
                if (!result.next()) throw new SQLException("Missing balance statistics");
                alerts.put("negativeAccounts", result.getLong(1)).put("negativeBalance", result.getLong(2));
            }
        }
        final JSONArray breakdown = new JSONArray();
        report.sources.forEach((source, value) -> breakdown.put(value.json()
                .put("code", source.name().toLowerCase(Locale.ROOT)).put("label", source.label)));
        return new JSONObject().put("days", days).put("startDate", start.toString()).put("endDate", end.toString())
                .put("generatedAt", now).put("totals", report.totals.json()).put("sources", breakdown).put("alerts", alerts);
    }

    // Page at a stable composite cursor, even if many transfers share a timestamp.
    private void scan(final Connection connection, final String ledger, final long start, final long end,
                      final long deadline) throws SQLException {
        final String sql = "SELECT oId,`time`,fromId,toId,`type`,`sum`,fromBalance,toBalance,sourceScene FROM `"
                + ledger + "` WHERE (`time`>? OR (`time`=? AND oId>?)) AND `time`<=? ORDER BY `time`,oId LIMIT " + PAGE;
        try (var statement = connection.prepareStatement(sql)) {
            long cursor = start;
            String id = "";
            while (true) {
                statement.setLong(1, cursor);
                statement.setLong(2, cursor);
                statement.setString(3, id);
                statement.setLong(4, end);
                limitTime(statement, deadline);
                int pageSize = 0;
                try (var rows = statement.executeQuery()) {
                    while (rows.next()) {
                        if (totals.count >= MAX_ROWS) throw new SQLException("Ledger report limit exceeded");
                        cursor = rows.getLong("time");
                        id = rows.getString("oId");
                        accept(cursor, rows.getString("fromId"), rows.getString("toId"), rows.getInt("type"),
                                rows.getLong("sum"), rows.getLong("fromBalance"), rows.getLong("toBalance"),
                                rows.getString("sourceScene"));
                        pageSize++;
                    }
                }
                if (pageSize < PAGE) return;
            }
        }
    }

    private static void limitTime(final PreparedStatement statement, final long deadline) throws SQLException {
        final long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw new SQLException("Ledger report timed out");
        statement.setQueryTimeout((int) Math.max(1, TimeUnit.NANOSECONDS.toSeconds(remaining)));
    }

    private void accept(final long time, final String from, final String to, final int type, final long sum,
                        final long fromBalance, final long toBalance, final String scene) throws SQLException {
        final boolean fromSystem = Pointtransfer.ID_C_SYS.equals(from);
        final boolean toSystem = Pointtransfer.ID_C_SYS.equals(to);
        if (from == null || to == null || from.isBlank() || to.isBlank() || from.equals(to)
                || sum < Integer.MIN_VALUE || sum > Integer.MAX_VALUE) throw new SQLException("Invalid ledger row");
        // Signed historic claims represent a payment in the opposite direction.
        final long amount = Math.abs(sum);
        final boolean peer = !fromSystem && !toSystem;
        final boolean issued = sum < 0 ? toSystem : fromSystem;
        totals.record(amount, peer, issued);
        sources.computeIfAbsent(Source.of(type, scene, peer), ignored -> new Totals()).record(amount, peer, issued);
        if (amount >= LARGE) largeTransfers++;
        if (!fromSystem) observe(from, time, fromBalance, -sum);
        if (!toSystem) observe(to, time, toBalance, sum);
    }

    private void observe(final String id, final long time, final long balance, final long delta) throws SQLException {
        final var account = accounts.computeIfAbsent(id, ignored -> new Account());
        if (accounts.size() > MAX_ACCOUNTS) throw new SQLException("Account report limit exceeded");
        if (account.seen && balance - account.balance != delta) balanceGaps++;
        account.seen = true;
        account.balance = balance;
        if (delta >= 0 || account.frequent) return;
        if (account.debits == null) account.debits = new ArrayDeque<>();
        final var debits = account.debits;
        while (!debits.isEmpty() && debits.getFirst() <= time - 60_000) debits.removeFirst();
        debits.addLast(time);
        if (debits.size() >= FREQUENT) {
            account.frequent = true;
            account.debits = null;
            highFrequencyAccounts++;
        }
    }

    private static final class Account {
        boolean seen;
        boolean frequent;
        long balance;
        ArrayDeque<Long> debits;
    }

    private static final class Totals {
        int count;
        long issued;
        long recovered;
        long peer;

        void record(final long amount, final boolean betweenUsers, final boolean income) {
            count++;
            if (betweenUsers) peer += amount;
            else if (income) issued += amount;
            else recovered += amount;
        }

        JSONObject json() {
            return new JSONObject().put("count", count).put("issued", issued).put("recovered", recovered)
                    .put("net", issued - recovered).put("peer", peer);
        }
    }

    /** No memo parsing and no free-form strings on the wire. */
    private enum Source {
        REGISTER("注册初始积分"), NEWCOMER("新人奖励"), INVITE("邀请注册"), CHECKIN("签到"),
        LIVE("活跃奖励"), LIVE_RECOVERY("活跃补领"), PROFESSION("职业升级"), PROFESSION_WEEK("职业周奖"),
        READING("长文阅读"), GAME("站内游戏"), PACKET("聊天室红包"), SKY_PACKET("天降红包"),
        TRANSFER_FEE("转账手续费"), FUND_AWARD("社区基金发放"),
        USER_TRANSFER("用户转账"), CONTENT("内容互动"), CHAT("聊天室消费"), PURCHASE("购买与服务"),
        SALARY("工资"), IMAGE_REVIEW("图片审核奖励"), REPORT("举报奖励"), PENALTY("违规扣分"),
        MEMBERSHIP("会员开通"), MEMBERSHIP_REFUND("会员退款"), TRADE("商店交易"),
        SPONSOR("捐助"), ADMIN_CHARGE("后台充值"), ADMIN_INIT("后台补发初始积分"), EXCHANGE("积分兑换"),
        GAME_REWARD("外部游戏奖励"), GAME_PAYMENT("外部游戏扣款"), GAME_REFUND("外部游戏退款"),
        APP_ISSUE("应用发放"), APP_PAYMENT("应用支付"), APP_REFUND("应用退款"), APP_TRANSFER("应用转账"),
        LEGACY_ADJUST("旧接口调整"), MIXED_TRANSFER("未细分系统划转"), MIXED_DEDUCT("未细分扣款"),
        MIXED_CHARGE("未细分充值"), OTHER("其他");

        private final String label;
        Source(final String label) { this.label = label; }

        static Source of(final int type, final String rawScene, final boolean peer) {
            final String scene = rawScene == null ? "" : rawScene;
            return switch (type) {
                case 0 -> "admin.point.init".equals(scene) ? ADMIN_INIT : REGISTER;
                case 1, 2, 3, 4, 5, 14, 15, 19, 20, 22, 29, 32, 34, 51, 52, 53 -> CONTENT;
                case 6, 7, 25, 28 -> INVITE;
                case 8, 11 -> CHECKIN;
                case 9 -> switch (scene) {
                    case "admin.salary" -> SALARY;
                    case "admin.image-review" -> IMAGE_REVIEW;
                    case "legacy.adjust" -> LEGACY_ADJUST;
                    case "membership.refund" -> MEMBERSHIP_REFUND;
                    case "chat.red-packets.create" -> PACKET;
                    default -> peer ? USER_TRANSFER : MIXED_TRANSFER;
                };
                case 10, 12, 21, 26, 27, 30, 31, 37, 38, 39, 43, 44, 47 -> GAME;
                case 13 -> switch (scene) {
                    case "sponsor" -> SPONSOR;
                    case "admin.point.charge" -> ADMIN_CHARGE;
                    default -> MIXED_CHARGE;
                };
                case 16 -> EXCHANGE;
                case 17 -> switch (scene) {
                    case "membership.open" -> MEMBERSHIP;
                    case "legacy.adjust" -> LEGACY_ADJUST;
                    case "chat.penalty", "admin.penalty", "admin.point.deduct" -> PENALTY;
                    default -> MIXED_DEDUCT;
                };
                case 18 -> LIVE;
                case 23, 24, 36, 57, 58, 59, 60 -> PURCHASE;
                case 35 -> REPORT;
                case 40, 41 -> PACKET;
                case 45, 48, 49 -> CHAT;
                case 46 -> SKY_PACKET;
                case 50 -> TRADE;
                case 54 -> READING;
                case 55 -> switch (scene) {
                    case "game_reward" -> GAME_REWARD;
                    case "game_payment" -> GAME_PAYMENT;
                    case "game_refund" -> GAME_REFUND;
                    case "payment" -> APP_PAYMENT;
                    case "point_issue" -> APP_ISSUE;
                    case "refund" -> APP_REFUND;
                    case "transfer" -> APP_TRANSFER;
                    default -> OTHER;
                };
                case 56 -> PROFESSION;
                case 61 -> NEWCOMER;
                case 62 -> PROFESSION_WEEK;
                case 63 -> LIVE_RECOVERY;
                case 64 -> TRANSFER_FEE;
                case 65 -> FUND_AWARD;
                default -> OTHER;
            };
        }
    }
}
