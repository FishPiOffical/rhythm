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
package org.b3log.symphony.processor.channel;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.http.WebSocketChannel;
import org.b3log.latke.http.WebSocketSession;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.latke.model.User;
import org.b3log.symphony.processor.AdminProcessor;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.service.ClassicGameService;
import org.b3log.symphony.service.ClassicGameService.Result;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.Sessions;
import org.json.JSONObject;

import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Gobang game channel.
 * <p>
 * 状态值约定（为取值方便不做enum或者常量值了，当然日后或许重构）
 * 1：聊天，2：下子，3：创建游戏，等待加入，4：加入游戏，游戏开始，5：断线重连，恢复棋盘，6：系统通知，7：请求和棋
 * </p>
 *
 * @author <a href="https://ld246.com/member/ZephyrJung">Zephyr</a>
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @version 2.0.0.0, Nov 6, 2019
 * @since 2.1.0
 */
@Singleton
public class GobangChannel implements WebSocketChannel {

    /**
     * Logger.
     */
    private static final Logger LOGGER = LogManager.getLogger(GobangChannel.class);

    /**
     * Session set.
     */
    public static final Map<String, WebSocketSession> SESSIONS = new ConcurrentHashMap<>();

    /**
     * 正在进行中的棋局.
     * String参数代表开局者（选手1）的userId
     * ChessGame参数代表棋局
     */
    public static final Map<String, ChessGame> chessPlaying = new ConcurrentHashMap<>();

    /**
     * 对手，与正在进行的棋局Map配套使用.
     * 第一个String代表player1,
     * 第二个String代表player2
     */
    public static final Map<String, String> antiPlayer = new ConcurrentHashMap<>();

    /**
     * 等待的棋局队列.
     */
    public static final Queue<ChessGame> chessRandomWait = new ConcurrentLinkedQueue<>();

    @Inject private ClassicGameService games;

    @Override
    public void onConnect(final WebSocketSession session) {
        try {
            if (Sessions.currentSocketUser(session) == null) session.close();
        } finally {
            ApiV3Transactions.releaseThreadResources();
        }
    }

    private static void send(final WebSocketSession session, final JSONObject data) {
        if (session == null) return;
        try {
            final String payload = data.toString();
            session.sendText(payload);
            AdminProcessor.manager.onMessageSent(5, payload.length());
        } catch (final RuntimeException error) {
            LOGGER.warn("五子棋提醒暂未送达，错误类型 {}", error.getClass().getSimpleName());
        }
    }

    private static void notice(final WebSocketSession session, final String message, final boolean ended) {
        send(session, new JSONObject().put("type", 6).put("message", message).put("ended", ended));
    }

    /** 匹配、落子、离线处理按本节点棋盘串行。第一帧须带已明确同意游园币扣款的匹配号。 */
    @Override
    public synchronized void onMessage(final Message message) {
        final WebSocketSession socket = message.session;
        try {
            final JSONObject user = Sessions.currentSocketUser(socket);
            if (user == null) {
                socket.close();
                return;
            }
            if ("zephyr test".equals(message.text)) return;
            final String actor = user.getString(Keys.OBJECT_ID);
            final JSONObject input = new JSONObject(message.text);
            final int type = input.optInt("type", -1);
            if (type == 0) {
                join(actor, user.getString(User.USER_NAME), socket, input.getString("match"));
                return;
            }
            if (SESSIONS.get(actor) != socket || !actor.equals(input.optString("player"))) return;
            final ChessGame game = gameFor(actor);
            if (game == null) return;
            if (game.pending != null) {
                settle(game, game.pending);
                return;
            }
            final String other = opponent(game, actor);
            if (!SESSIONS.containsKey(other)) {
                notice(socket, "请等待对手返回棋局", false);
                return;
            }
            switch (type) {
                case 1 -> send(SESSIONS.get(other), new JSONObject().put("type", 1)
                        .put("player", user.getString(User.USER_NAME)).put("message", input.optString("message")));
                case 2 -> move(game, actor, input);
                case 7 -> draw(game, actor, other, input.optString("drawType"));
                default -> { }
            }
        } catch (final ApiV3Exception error) {
            notice(socket, error.getMessage(), true);
        } catch (final Exception failure) {
            LOGGER.error("五子棋处理失败，错误类型 {}", failure.getClass().getSimpleName());
            notice(socket, "未确认棋局状态，请重新连接核对", true);
        } finally {
            ApiV3Transactions.releaseThreadResources();
        }
    }

    private static ChessGame gameFor(final String actor) {
        if (chessPlaying.containsKey(actor)) return chessPlaying.get(actor);
        for (final ChessGame game : chessPlaying.values()) {
            if (actor.equals(game.getPlayer2())) return game;
        }
        return null;
    }

    private static String opponent(final ChessGame game, final String actor) {
        return actor.equals(game.getPlayer1()) ? game.getPlayer2() : game.getPlayer1();
    }

    private void join(final String actor, final String name, final WebSocketSession session, final String match)
            throws RepositoryException {
        if (SESSIONS.containsKey(actor)) {
            if (SESSIONS.get(actor) != session) notice(session, "您已在匹配队列或棋局中，请勿重复开始", true);
            return;
        }
        final ChessGame playing = gameFor(actor);
        if (playing != null) {
            SESSIONS.put(actor, session);
            if (playing.pending != null) {
                settle(playing, playing.pending);
                return;
            }
            final String next = playing.getStep() == 1 ? playing.getName1() : playing.getName2();
            send(session, new JSONObject().put("type", 5).put("player", actor).put("playerName", name)
                    .put("message", "已恢复棋局，轮到 " + next + " 落子").put("chess", playing.getChess()));
            notice(SESSIONS.get(opponent(playing, actor)), "对手已返回，轮到 " + next + " 落子", false);
            return;
        }
        games.validateMatch(actor, match);
        ChessGame waiting;
        do {
            waiting = chessRandomWait.poll();
        } while (waiting != null && !SESSIONS.containsKey(waiting.getPlayer1()));
        if (waiting == null) {
            SESSIONS.put(actor, session);
            final ChessGame game = new ChessGame(actor, name);
            game.firstMatch = match;
            chessRandomWait.add(game);
            send(session, new JSONObject().put("type", 3).put("playerName", name).put("message", "请等待另一名玩家加入游戏"));
            return;
        }
        final String first = waiting.getPlayer1();
        final WebSocketSession owner = SESSIONS.get(first);
        try {
            final JSONObject current = Sessions.currentSocketUser(owner);
            if (current == null || !first.equals(current.optString(Keys.OBJECT_ID)))
                throw new ApiV3Exception(409, "player_left", "对方已离线，请重新匹配");
            try {
                games.startGobang(first, actor, waiting.roundKey, waiting.firstMatch, match);
            } catch (final IllegalStateException uncertain) {
                if (!games.gobangStarted(first, actor, waiting.roundKey)) throw uncertain;
            }
        } catch (final Exception failure) {
            SESSIONS.remove(first);
            final String explanation = failure instanceof ApiV3Exception error
                    ? error.getMessage() : "未确认开局，请核对游园币流水";
            notice(owner, explanation, true);
            notice(session, explanation, true);
            return;
        }
        SESSIONS.put(actor, session);
        waiting.setPlayer2(actor);
        waiting.setName2(name);
        waiting.setStep(1);
        chessPlaying.put(first, waiting);
        antiPlayer.put(first, actor);
        send(owner, new JSONObject().put("type", 4).put("player", first).put("message", name + " 已加入，游戏开始，请落子"));
        send(session, new JSONObject().put("type", 4).put("player", actor).put("message", "游戏开始，正在与 " + waiting.getName1() + " 对战"));
    }

    private void move(final ChessGame game, final String actor, final JSONObject input) {
        final int x = input.optInt("x"), y = input.optInt("y"), size = 30;
        if (input.optInt("size") != size || x <= 0 || y <= 0 || x >= 600 || y >= 600 || x % size != 0 || y % size != 0) return;
        final int color = actor.equals(game.getPlayer1()) ? 1 : 2;
        if (game.getStep() != color || game.getChess()[x / size][y / size] != 0) return;
        game.getChess()[x / size][y / size] = color;
        game.setStep(3 - color);
        game.requester = "";
        final JSONObject event = new JSONObject().put("type", 2).put("player", actor)
                .put("color", color == 1 ? "black" : "white").put("posX", x).put("posY", y)
                .put("chess", game.getChess()).put("step", game.getStep());
        send(SESSIONS.get(game.getPlayer1()), event);
        send(SESSIONS.get(game.getPlayer2()), event);
        if (game.chessCheck(color)) settle(game, color == 1 ? Result.FIRST_WINS : Result.SECOND_WINS);
    }

    private void draw(final ChessGame game, final String actor, final String other, final String response) {
        if ("request".equals(response)) {
            game.requester = actor;
            send(SESSIONS.get(other), new JSONObject().put("type", 7));
        } else if (other.equals(game.requester)) {
            game.requester = "";
            if ("yes".equals(response)) settle(game, Result.DRAW);
            else notice(SESSIONS.get(other), "对手拒绝和棋，请继续下棋", false);
        }
    }

    /** 有结算结果时冻结棋盘。只有同一局的同一结果可以重试，先提交再通知客户端。 */
    private void settle(final ChessGame game, final Result result) {
        final String first = game.getPlayer1(), second = game.getPlayer2();
        game.pending = result;
        final int award;
        try {
            award = games.finishGobang(first, second, game.roundKey, result);
        } catch (final Exception failure) {
            LOGGER.error("五子棋结算未确认，错误类型 {}", failure.getClass().getSimpleName());
            for (final String actor : List.of(first, second))
                notice(SESSIONS.get(actor), "结算未确认，请重新连接核对原棋局", true);
            return;
        }
        chessPlaying.remove(first);
        antiPlayer.remove(first);
        for (final String actor : List.of(first, second)) {
            final boolean won = result == Result.FIRST_WINS && actor.equals(first)
                    || result == Result.SECOND_WINS && actor.equals(second);
            final String message = result == Result.DRAW ? "双方和棋，已返还 " + award + " 游园币"
                    : result == Result.FIRST_LEFT || result == Result.SECOND_LEFT ? "棋局已结束，请核对游园币流水"
                    : won ? "恭喜你胜利啦！获得 " + award + " 游园币" : "你输啦！再接再厉吧～";
            notice(SESSIONS.remove(actor), message, true);
        }
    }

    @Override
    public void onClose(final WebSocketSession session) {
        removeSession(session);
    }

    @Override
    public void onError(final Error error) {
        removeSession(error.session);
    }

    private synchronized void removeSession(final WebSocketSession session) {
        try {
            for (final String actor : SESSIONS.keySet()) {
                if (!SESSIONS.remove(actor, session)) continue;
                chessRandomWait.removeIf(waiting -> actor.equals(waiting.getPlayer1()));
                final ChessGame game = gameFor(actor);
                if (game == null) return;
                final String other = opponent(game, actor);
                if (game.pending != null) settle(game, game.pending);
                else if (SESSIONS.containsKey(other)) notice(SESSIONS.get(other), "对手离开了棋局", false);
                else settle(game, actor.equals(game.getPlayer1()) ? Result.SECOND_LEFT : Result.FIRST_LEFT);
                return;
            }
        } finally {
            ApiV3Transactions.releaseThreadResources();
        }
    }
}

class ChessGame {
    final String roundKey = UUID.randomUUID().toString().replace("-", "");
    String firstMatch;
    String requester = "";
    Result pending;
    private long chessId;
    private String player1;
    private String player2;
    private String name1;
    private String name2;
    private boolean playState1;
    private boolean playState2;
    private int state;//0空桌，1，等待，2满员
    private int[][] chess = null;
    private int step;//1-player1,2-player2;
    private long starttime;

    public ChessGame(String player1, String name1) {
        this.chessId = System.currentTimeMillis();
        this.player1 = player1;
        this.name1 = name1;
        this.playState1 = true;
        this.playState2 = false;
        this.chess = new int[20][20];
        this.starttime = System.currentTimeMillis();
        for (int i = 0; i < 20; i++) {
            for (int j = 0; j < 20; j++) {
                chess[i][j] = 0;
            }
        }
    }

    public boolean chessCheck(int step) {
        //横向检查
        for (int i = 0; i < this.chess.length; i++) {
            int count = 0;
            for (int j = 0; j < this.chess[i].length; j++) {
                if (this.chess[i][j] == step) {
                    count++;
                } else if (this.chess[i][j] != step && count < 5) {
                    count = 0;
                }
            }
            if (count >= 5) {
                return true;
            }
        }
        //纵向检查
        for (int j = 0; j < this.chess[0].length; j++) {
            int count = 0;
            for (int i = 0; i < this.chess.length; i++) {
                if (this.chess[i][j] == step) {
                    count++;
                } else if (this.chess[i][j] != step && count < 5) {
                    count = 0;
                }
            }
            if (count >= 5) {
                return true;
            }
        }
        //左上右下检查，下一个检查点时上一个检查点横纵坐标均＋1
        //横向增长，横坐标先行出局
        for (int x = 0, y = 0; x < this.chess.length; x++) {
            int count = 0;
            for (int i = x, j = y; i < this.chess.length; i++, j++) {
                if (this.chess[i][j] == step) {
                    count++;
                } else if (this.chess[i][j] != step && count < 5) {
                    count = 0;
                }
            }
            if (count >= 5) {
                return true;
            }
        }
        //纵向增长，纵坐标先出局
        for (int x = 0, y = 0; y < this.chess[0].length; y++) {
            int count = 0;
            for (int i = x, j = y; j < this.chess.length; i++, j++) {
                if (this.chess[i][j] == step) {
                    count++;
                } else if (this.chess[i][j] != step && count < 5) {
                    count = 0;
                }
            }
            if (count >= 5) {
                return true;
            }
        }
        //左下右上检查x-1,y+1
        //横向增长，横坐标先行出局
        for (int x = 0, y = 0; x < this.chess.length; x++) {
            int count = 0;
            for (int i = x, j = y; i >= 0; i--, j++) {
                if (this.chess[i][j] == step) {
                    count++;
                } else if (this.chess[i][j] != step && count < 5) {
                    count = 0;
                }
            }
            if (count >= 5) {
                return true;
            }
        }
        //纵向增长，纵坐标先出局
        for (int x = this.chess.length - 1, y = 0; y < this.chess[0].length; y++) {
            int count = 0;
            for (int i = x, j = y; j < this.chess.length; i--, j++) {
                if (this.chess[i][j] == step) {
                    count++;
                } else if (this.chess[i][j] != step && count < 5) {
                    count = 0;
                }
            }
            if (count >= 5) {
                return true;
            }
        }
        return false;
    }

    public long getChessId() {
        return chessId;
    }

    public void setChessId(long chessId) {
        this.chessId = chessId;
    }

    public String getPlayer1() {
        return player1;
    }

    public void setPlayer1(String player1) {
        this.player1 = player1;
    }

    public String getPlayer2() {
        return player2;
    }

    public void setPlayer2(String player2) {
        this.player2 = player2;
    }

    public int getState() {
        return state;
    }

    public void setState(int state) {
        this.state = state;
    }

    public int getStep() {
        return step;
    }

    public void setStep(int step) {
        this.step = step;
    }

    public int[][] getChess() {
        return chess;
    }

    public void setChess(int[][] chess) {
        this.chess = chess;
    }

    public long getStarttime() {
        return starttime;
    }

    public void setStarttime(long starttime) {
        this.starttime = starttime;
    }

    public boolean isPlayState1() {
        return playState1;
    }

    public void setPlayState1(boolean playState1) {
        this.playState1 = playState1;
    }

    public boolean isPlayState2() {
        return playState2;
    }

    public void setPlayState2(boolean playState2) {
        this.playState2 = playState2;
    }

    public String getName1() {
        return name1;
    }

    public void setName1(String name1) {
        this.name1 = name1;
    }

    public String getName2() {
        return name2;
    }

    public void setName2(String name2) {
        this.name2 = name2;
    }
}
