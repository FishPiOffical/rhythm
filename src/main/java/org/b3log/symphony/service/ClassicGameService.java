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

import org.apache.commons.codec.digest.DigestUtils;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.ClassicGameRoundRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.Symphonys;
import org.json.JSONObject;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** 旧游戏规则沿用原数值，成绩和实付独立存储。此处的类型编号只用于关联历史榜单。 */
@Service
public class ClassicGameService {
    @Inject private UserRepository users;
    @Inject private ClassicGameRoundRepository rounds;
    @Inject private GameWalletService wallet;
    @Inject private ClassicGameScores scores;

    private static final int SNAKE = Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_EATINGSNAKE_COLLECT;
    private static final int MATCH = Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_GOBANG;
    private static final int GOBANG = Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_GOBANG_COLLECT;
    private static final long ADR_WINDOW = Duration.ofHours(48).toMillis();
    private static final long SNAKE_WINDOW = Duration.ofHours(12).toMillis();

    protected long now() { return System.currentTimeMillis(); }

    @FunctionalInterface
    private interface Settlement<T> {
        T execute(long time) throws RepositoryException;
    }

    /** 先锁账号再锁回执与钱包。多人局统一按账号 ID 顺序，结算时即使账号受限也须退还已托管款。 */
    private <T> T run(final List<String> actors, final boolean settling, final Settlement<T> action)
            throws RepositoryException {
        if (rounds.hasTransactionBegun()) throw new IllegalStateException("经典游戏需要独立事务");
        final Transaction tx = ApiV3Transactions.strict(rounds.beginTransaction());
        try {
            for (final String actor : actors.stream().sorted().toList()) {
                final var user = users.getForUpdate(actor);
                if (user == null || !actor.equals(user.optString("oId"))
                        || !settling && user.optInt("userStatus", -1) != UserExt.USER_STATUS_C_VALID)
                    throw new ApiV3Exception(403, "invalid_player", "玩家账号不可用");
            }
            final T result = action.execute(now());
            tx.commit();
            return result;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    private static String id(final String actor, final int game, final String key) {
        return DigestUtils.sha256Hex(actor + "/" + game + "/" + key);
    }

    private static JSONObject round(final String actor, final int game, final String key, final long now) {
        return new JSONObject().put("oId", id(actor, game, key)).put("userId", actor).put("opponentId", "")
                .put("gameType", game).put("entryFee", 0).put("score", 0).put("award", 0)
                .put("passTime", now).put("startedAt", now).put("settledAt", 0L).put("outcome", "");
    }

    private JSONObject find(final String id) throws RepositoryException {
        final var records = rounds.select("SELECT * FROM `" + rounds.getName() + "` WHERE oId=? FOR UPDATE", id);
        return records.isEmpty() ? null : records.getFirst();
    }

    private void pay(final JSONObject row, final String actor, final int delta, final String operation, final long now)
            throws RepositoryException {
        if (delta == 0) return;
        wallet.open(actor);
        wallet.change(actor, delta, operation, row.getString("oId"), now);
    }

    private int record(final JSONObject row, final int score, final int award, final String operation)
            throws RepositoryException {
        final long now = row.getLong("startedAt");
        rounds.add(row.put("score", score).put("award", award).put("settledAt", now));
        pay(row, row.getString("userId"), award, operation, now);
        return award;
    }

    private boolean rewardedSince(final String actor, final int game, final long since) throws RepositoryException {
        return !rounds.select("SELECT oId FROM `" + rounds.getName()
                + "` WHERE userId=? AND gameType=? AND startedAt>=? AND award>0 LIMIT 1", actor, game, since).isEmpty()
                || scores.legacyAward(actor, game, since);
    }

    public int handle(final String actor) throws RepositoryException {
        return run(List.of(actor), false, now -> {
            final int game = Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_PLAY_HANDLE;
            final long today = GardenWalletService.start(GardenWalletService.date(now));
            if (rewardedSince(actor, game, today)) return 0;
            return record(round(actor, game, Long.toString(today), now), 0, 60, "classic-handle");
        });
    }

    public int emoji(final String actor, final int found) throws RepositoryException {
        if (found <= 0) throw invalid();
        return run(List.of(actor), false, now -> {
            final int game = Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_PLAY_EMOJI_PAIR;
            final long today = GardenWalletService.start(GardenWalletService.date(now));
            final var row = round(actor, game, today + "/" + found, now);
            // 同日同分不重复入榜。首局后仍记录新成绩，不创建零额钱包流水。
            if (find(row.getString("oId")) != null) return 0;
            final int award = rewardedSince(actor, game, today) ? 0 : Math.min(30, found);
            return record(row, found, award, "classic-emoji");
        });
    }

    public int adr(final String actor, final int score) throws RepositoryException {
        if (score < 0) throw invalid();
        return run(List.of(actor), false, now -> {
            final int game = Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_ADR;
            if (rewardedSince(actor, game, now - ADR_WINDOW + 1)) return 0;
            final int award = score > 1000 ? Math.min(200, score / 1000) : 10;
            return record(round(actor, game, Long.toString(now), now), score, award, "classic-adr");
        });
    }

    private static ApiV3Exception invalid() {
        return new ApiV3Exception(422, "invalid_game", "游戏记录无效，请刷新页面");
    }

    private static void checkKey(final String key) {
        if (key == null || !key.matches("[a-f0-9]{32}")) throw invalid();
    }

    public void startSnake(final String actor, final String key, final int confirmedFee) throws RepositoryException {
        checkKey(key);
        run(List.of(actor), false, now -> {
            final var row = round(actor, SNAKE, key, now);
            final var prior = find(row.getString("oId"));
            if (prior != null) {
                if (prior.getInt("entryFee") != confirmedFee || prior.getLong("settledAt") != 0) throw invalid();
                return null;
            }
            final int fee = scores.snakeFee(actor);
            if (fee != confirmedFee) throw new ApiV3Exception(409, "price_changed", "开局费用已更新，请刷新页面后重新确认");
            final int played = rounds.select("SELECT COUNT(*) AS n FROM `" + rounds.getName()
                    + "` WHERE userId=? AND gameType=? AND startedAt>?", actor, SNAKE, now - SNAKE_WINDOW).getFirst().getInt("n");
            if (played >= 5 || scores.legacySnakeStarts(actor, now - SNAKE_WINDOW) >= 5 - played)
                throw new ApiV3Exception(429, "snake_limit", "每12个小时只能玩5次哦！休息一下吧。");
            rounds.add(row.put("entryFee", fee));
            pay(row, actor, -fee, "classic-snake-start", now);
            return null;
        });
    }

    public int collectSnake(final String actor, final String key, final int score) throws RepositoryException {
        checkKey(key);
        if (score < 0) throw invalid();
        return run(List.of(actor), false, now -> {
            final var row = find(id(actor, SNAKE, key));
            if (row == null || row.getInt("entryFee") <= 0) throw invalid();
            if (row.getLong("settledAt") != 0) {
                if (row.getInt("score") != score) throw invalid();
                return row.getInt("award");
            }
            final long elapsed = now - row.getLong("startedAt");
            if (elapsed < 0 || score > 4 && elapsed / 1000 <= 10) throw invalid();
            final int award = Math.min(score, Symphonys.POINT_ACTIVITY_EATINGSNAKE_COLLECT_MAX);
            // 旧榜按封顶后的成绩统计。保留原始分数用于核对同一局的重试。
            rounds.update(row.getString("oId"), row.put("settledAt", now).put("award", award)
                    .put("score", score).put("passTime", now), "settledAt", "award", "score", "passTime");
            pay(row, actor, award, "classic-snake", now);
            return award;
        });
    }

    /** 已登录玩家明确确认币种和金额后取得本次匹配号。只在匹配成功时扣款，恢复棋盘不再收费。 */
    public String prepareGobang(final String actor, final int confirmedFee) throws RepositoryException {
        if (confirmedFee != Pointtransfer.TRANSFER_SUM_C_ACTIVITY_GOBANG_START) throw invalid();
        return run(List.of(actor), false, now -> {
            final String key = UUID.randomUUID().toString().replace("-", "");
            rounds.add(round(actor, MATCH, key, now).put("entryFee", confirmedFee));
            return key;
        });
    }

    public void validateMatch(final String actor, final String key) throws RepositoryException {
        run(List.of(actor), false, now -> {
            final int fee = Pointtransfer.TRANSFER_SUM_C_ACTIVITY_GOBANG_START;
            match(actor, key, fee, now);
            final Long coins = wallet.balance(actor);
            if (coins == null || coins < fee)
                throw new ApiV3Exception(409, "not_enough_coins", "游园币不足");
            return null;
        });
    }

    private JSONObject match(final String actor, final String key, final int fee, final long now) throws RepositoryException {
        checkKey(key);
        final var row = find(id(actor, MATCH, key));
        if (row == null || row.getLong("settledAt") != 0 || row.getInt("entryFee") != fee
                || now - row.getLong("startedAt") > Duration.ofHours(1).toMillis()) throw invalid();
        return row;
    }

    private void consumeMatch(final String actor, final String key, final int fee, final long now) throws RepositoryException {
        final var row = match(actor, key, fee, now);
        rounds.update(row.getString("oId"), row.put("settledAt", now), "settledAt");
    }

    public void startGobang(final String first, final String second, final String key,
                            final String firstMatch, final String secondMatch) throws RepositoryException {
        checkKey(key);
        if (first.equals(second)) throw invalid();
        run(List.of(first, second), false, now -> {
            final int fee = Pointtransfer.TRANSFER_SUM_C_ACTIVITY_GOBANG_START;
            final var row = round(first, GOBANG, key, now).put("opponentId", second).put("entryFee", fee);
            final var prior = find(row.getString("oId"));
            if (prior != null) {
                if (!second.equals(prior.getString("opponentId")) || prior.getLong("settledAt") != 0) throw invalid();
                return null;
            }
            for (final String actor : List.of(first, second)) {
                if (!rounds.select("SELECT oId FROM `" + rounds.getName()
                        + "` WHERE gameType=? AND settledAt=0 AND (userId=? OR opponentId=?) LIMIT 1",
                        GOBANG, actor, actor).isEmpty())
                    throw new ApiV3Exception(409, "gobang_pending", "玩家有未结清的五子棋对局");
            }
            consumeMatch(first, firstMatch, fee, now);
            consumeMatch(second, secondMatch, fee, now);
            rounds.add(row);
            pay(row, first, -fee, "classic-gobang-start", now);
            pay(row, second, -fee, "classic-gobang-start", now);
            return null;
        });
    }

    /** 提交回包丢失时只核对原局，禁止另建棋局或重复扣费。 */
    public boolean gobangStarted(final String first, final String second, final String key) throws RepositoryException {
        checkKey(key);
        return !rounds.select("SELECT oId FROM `" + rounds.getName() + "` "
                + "WHERE oId=? AND gameType=? AND userId=? AND opponentId=? AND settledAt=0 LIMIT 1",
                id(first, GOBANG, key), GOBANG, first, second).isEmpty();
    }

    public enum Result { FIRST_WINS, SECOND_WINS, DRAW, FIRST_LEFT, SECOND_LEFT }

    /** 和棋各退一份。双方均离线时按旧规则仅补偿后离开的一方。 */
    public int finishGobang(final String first, final String second, final String key, final Result result)
            throws RepositoryException {
        checkKey(key);
        if (first.equals(second) || result == null) throw invalid();
        return run(List.of(first, second), true, now -> {
            final var row = find(id(first, GOBANG, key));
            if (row == null || !second.equals(row.getString("opponentId"))) throw invalid();
            if (row.getLong("settledAt") != 0) {
                if (!result.name().equals(row.getString("outcome"))) throw invalid();
                return row.getInt("award");
            }
            final int fee = row.getInt("entryFee");
            final int award = switch (result) {
                case FIRST_WINS, SECOND_WINS -> Math.multiplyExact(fee, 2);
                default -> fee;
            };
            if (result == Result.DRAW || result == Result.FIRST_WINS || result == Result.SECOND_LEFT)
                pay(row, first, award, "classic-gobang", now);
            if (result == Result.DRAW || result == Result.SECOND_WINS || result == Result.FIRST_LEFT)
                pay(row, second, award, "classic-gobang", now);
            rounds.update(row.getString("oId"), row.put("settledAt", now).put("award", award)
                    .put("outcome", result.name()), "settledAt", "award", "outcome");
            return award;
        });
    }
}
