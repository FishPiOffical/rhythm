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
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.PointtransferSource;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.LivenessRewardClaim;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** 原渠道仍然只处理昨日。积分页同时展示最近三个完整自然日。 */
@Service
public class PointRewardsService {
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    @Inject private LivenessRewardMgmtService rewards;
    @Inject private ApiV3IdempotencyMgmtService receipts;
    @Inject private PointtransferMgmtService points;
    @Inject private PointtransferRepository transfers;
    @Inject private PointtransferRedcRepository indexes;
    @Inject private LivenessExchangeService exchange;
    @Inject private UserRepository users;

    protected long now() { return System.currentTimeMillis(); }

    static LocalDate target(final LocalDate today, final String date) {
        if (!LivenessRewardClaim.validExpectedDate(date)) throw ApiV3Requests.invalid();
        final LocalDate day = LocalDate.parse(date, DAY);
        if (!day.isBefore(today) || day.isBefore(today.minusDays(3)))
            throw new ApiV3Exception(409, "reward_date_changed", "奖励日期已过期，请刷新");
        return day;
    }

    public JSONArray days(final String actor) throws RepositoryException {
        final ZoneId zone = LivenessExchangeService.ZONE;
        final LocalDate today = java.time.Instant.ofEpochMilli(now()).atZone(zone).toLocalDate();
        final JSONArray result = new JSONArray();
        final var window = exchange.window(actor, today.minusDays(1));
        for (int ago = 1; ago <= 3; ago++) {
            final LocalDate day = today.minusDays(ago);
            final Integer paid = paidAmount(actor, day, zone, false);
            final boolean taken = paid != null;
            // 领取后即使规则调整，页面也显示当时真实到账值。
            final JSONObject item = new JSONObject().put("date", day.format(DAY)).put("claimed", taken);
            if (taken) {
                item.put("amount", paid).put("claimable", false);
            } else {
                final var quote = window.quote(day, false);
                item.put("amount", quote.amount()).put("claimable", quote.amount() > 0);
                if (quote.amount() > 0) item.put("score", quote.score()).put("percent", quote.percent());
            }
            result.put(item);
        }
        return result;
    }

    public JSONObject claim(final String actor, final String date, final String key) throws Exception {
        if (!LivenessRewardClaim.validExpectedDate(date)) throw ApiV3Requests.invalid();
        return rewards.withTransferLock(actor, () -> {
            final var result = new AtomicReference<Claim>();
            // 跨午夜重放先查原回执，不能重新按今天的日期挑选奖励。
            final var execution = receipts.executeWithOutcome(actor, "points.activity-claim", key,
                    new JSONObject().put("date", date), () -> {
                        final JSONObject user = users.getForUpdate(actor);
                        if (user == null || user.optInt(UserExt.USER_STATUS, -1) != UserExt.USER_STATUS_C_VALID)
                            throw ApiV3Requests.forbidden();
                        result.set(apply(actor, date));
                        return result.get().receipt().dto();
                    });
            if (execution.applied() && result.get().yesterday()) rewards.afterCommit(actor, result.get().receipt());
            return execution.result();
        });
    }

    private record Claim(LivenessRewardClaim.Result receipt, boolean yesterday) { }

    private Claim apply(final String actor, final String date) throws Exception {
        final ZoneId zone = LivenessExchangeService.ZONE;
        final long time = now();
        final LocalDate today = java.time.Instant.ofEpochMilli(time).atZone(zone).toLocalDate();
        final LocalDate day = target(today, date);
        if (day.equals(today.minusDays(1))) {
            try {
                return new Claim(rewards.claimInCurrentTransaction(actor, date), true);
            } catch (LivenessRewardClaim.Unavailable | LivenessRewardClaim.DateChanged ignored) {
                throw unavailable();
            }
        }
        if (paidAmount(actor, day, zone, true) != null) throw unavailable();
        final int amount = exchange.window(actor, day).quote(day, true).amount();
        if (amount <= 0) throw unavailable();
        final String id = points.transferInCurrentTransaction(Pointtransfer.ID_C_SYS, actor,
                Pointtransfer.TRANSFER_TYPE_C_LIVENESS_CATCHUP, amount, date, time, "", PointtransferSource.EMPTY, false);
        if (id == null || id.isBlank()) throw new RepositoryException("补领积分未入账");
        // 补领在同一事务内写齐双方索引。即使提交回执丢失，重放也无需再次补索引。
        for (final String account : List.of(Pointtransfer.ID_C_SYS, actor)) {
            indexes.add(new JSONObject().put("userId", account).put("rawId", id));
        }
        return new Claim(new LivenessRewardClaim.Result(date, amount, id), false);
    }

    private static ApiV3Exception unavailable() {
        return new ApiV3Exception(409, "reward_unavailable", "这一天没有可领的奖励，请刷新");
    }

    private Integer paidAmount(final String actor, final LocalDate day, final ZoneId zone,
                            final boolean lock) throws RepositoryException {
        // 原流水按实际领取时刻存储，补领流水按活跃日存储。锁住同一账号后同时查两种记录。
        final long from = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        final long until = day.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli();
        final String base = "SELECT `sum` FROM `" + transfers.getName() + "` WHERE fromId=? AND toId=? AND type=? AND ";
        final String end = " ORDER BY time DESC,oId DESC LIMIT 1" + (lock ? " FOR UPDATE" : "");
        final var original = transfers.select(base + "time>=? AND time<?" + end, Pointtransfer.ID_C_SYS, actor,
                Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_YESTERDAY_LIVENESS_REWARD, from, until);
        if (!original.isEmpty()) return original.getFirst().getInt(Pointtransfer.SUM);
        // 只有第 2、3 天可以写补领流水，第 1 天始终沿用昨日领取。
        final long expires = day.plusDays(4).atStartOfDay(zone).toInstant().toEpochMilli();
        final var catchup = transfers.select(base + "dataId=? AND time>=? AND time<?" + end, Pointtransfer.ID_C_SYS, actor,
                Pointtransfer.TRANSFER_TYPE_C_LIVENESS_CATCHUP, day.format(DAY), until, expires);
        return catchup.isEmpty() ? null : catchup.getFirst().getInt(Pointtransfer.SUM);
    }
}
