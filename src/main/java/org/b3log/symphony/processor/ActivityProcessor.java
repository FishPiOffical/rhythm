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
package org.b3log.symphony.processor;

import org.apache.commons.lang.StringUtils;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.Latkes;
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.Request;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.http.renderer.AbstractFreeMarkerRenderer;
import org.b3log.latke.http.renderer.JsonRenderer;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.latke.model.User;
import org.b3log.latke.service.LangPropsService;
import org.b3log.symphony.model.Common;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.processor.middleware.CSRFMidware;
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.processor.middleware.validate.Activity1A0001CollectValidationMidware;
import org.b3log.symphony.processor.middleware.validate.Activity1A0001ValidationMidware;
import org.b3log.symphony.service.*;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.Sessions;
import org.b3log.symphony.util.StatusCodes;
import org.b3log.symphony.util.Symphonys;
import org.json.JSONObject;

import java.util.*;

/**
 * Activity processor.
 * <ul>
 * <li>Shows activities (/activities), GET</li>
 * <li>Daily checkin (/activity/daily-checkin), GET</li>
 * <li>Shows 1A0001 (/activity/1A0001), GET</li>
 * <li>Bets 1A0001 (/activity/1A0001/bet), POST</li>
 * <li>Collects 1A0001 (/activity/1A0001/collect), POST</li>
 * <li>Shows character (/activity/character), GET</li>
 * <li>Submit character (/activity/character/submit), POST</li>
 * <li>Shows eating snake (/activity/eating-snake), GET</li>
 * <li>Starts eating snake (/activity/eating-snake/start), POST</li>
 * <li>Collects eating snake(/activity/eating-snake/collect), POST</li>
 * <li>Shows gobang (/activity/gobang), GET</li>
 * <li>Starts gobang (/activity/gobang/start), POST</li>
 * </ul>
 *
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @author <a href="https://ld246.com/member/ZephyrJung">Zephyr</a>
 * @version 2.0.0.1, Jun 20, 2020
 * @since 1.3.0
 */
@Singleton
public class ActivityProcessor {

    /**
     * Logger.
     */
    private static final Logger LOGGER = LogManager.getLogger(ActivityProcessor.class);

    /**
     * Activity management service.
     */
    @Inject
    private ActivityMgmtService activityMgmtService;

    /**
     * Activity query service.
     */
    @Inject
    private ActivityQueryService activityQueryService;

    @Inject
    private FishGameQueryService fishGameQueryService;

    /**
     * Character query service.
     */
    @Inject
    private CharacterQueryService characterQueryService;

    /**
     * Pointtransfer query service.
     */
    @Inject
    private PointtransferQueryService pointtransferQueryService;

    /**
     * Data model service.
     */
    @Inject
    private DataModelService dataModelService;

    /**
     * Language service.
     */
    @Inject
    private LangPropsService langPropsService;

    @Inject
    private ClassicGameService classicGames;

    @Inject
    private MofishScoreService mofishScores;

    /**
     * User query service.
     */
    @Inject
    private UserQueryService userQueryService;

    /**
     * Liveness query service.
     */
    @Inject
    private LivenessQueryService livenessQueryService;

    /**
     * Register request handlers.
     */
    public static void register() {
        final BeanManager beanManager = BeanManager.getInstance();
        final LoginCheckMidware loginCheck = beanManager.getReference(LoginCheckMidware.class);
        final CSRFMidware csrfMidware = beanManager.getReference(CSRFMidware.class);
        final Activity1A0001ValidationMidware activity1A0001ValidationMidware = beanManager.getReference(Activity1A0001ValidationMidware.class);
        final Activity1A0001CollectValidationMidware activity1A0001CollectValidationMidware = beanManager.getReference(Activity1A0001CollectValidationMidware.class);

        final ActivityProcessor activityProcessor = beanManager.getReference(ActivityProcessor.class);
        Dispatcher.get("/activity/character", activityProcessor::showCharacter, loginCheck::handle, csrfMidware::fill);
        Dispatcher.post("/activity/character/submit", activityProcessor::submitCharacter, loginCheck::handle);
        Dispatcher.get("/activities", activityProcessor::showActivities, loginCheck::handle);
        ApiV3ContestProcessor.registerClassic();
        ClassicGardenEnvelopeProcessor.register();
        ApiV3EmojiMarketProcessor.registerClassic();
        // Dispatcher.get("/activity/daily-checkin-api", activityProcessor::dailyCheckinApi, loginCheck::handle);
        Dispatcher.get("/activity/yesterday-liveness-reward-api", activityProcessor::yesterdayLivenessRewardApi, loginCheck::handle);
        Dispatcher.post("/activity/yesterday-liveness-reward-api", activityProcessor::yesterdayLivenessRewardApiGold);
        // Dispatcher.get("/activity/1A0001", activityProcessor::show1A0001, csrfMidware::fill);
        // Dispatcher.post("/activity/1A0001/bet", activityProcessor::bet1A0001, loginCheck::handle, csrfMidware::check, activity1A0001ValidationMidware::handle);
        // Dispatcher.post("/activity/1A0001/collect", activityProcessor::collect1A0001, loginCheck::handle, activity1A0001CollectValidationMidware::handle);
        Dispatcher.get("/activity/eating-snake", activityProcessor::showEatingSnake, loginCheck::handle, csrfMidware::fill);
        Dispatcher.post("/activity/eating-snake/start", activityProcessor::startEatingSnake, loginCheck::handle, csrfMidware::check);
        Dispatcher.post("/activity/eating-snake/collect", activityProcessor::collectEatingSnake, loginCheck::handle, csrfMidware::check);
        Dispatcher.get("/activity/gobang", activityProcessor::showGobang, loginCheck::handle, csrfMidware::fill);
        Dispatcher.post("/activity/gobang/start", activityProcessor::startGobang, loginCheck::handle, csrfMidware::check);
        Dispatcher.post("/api/games/adarkroom/share", activityProcessor::shareADarkRoomScore, loginCheck::handle, csrfMidware::check);
        Dispatcher.post("/api/games/mofish/score", activityProcessor::shareMofishScore);
        Dispatcher.post("/api/games/smallmofish/score", activityProcessor::shareSmallMofishScore);
        Dispatcher.post("/api/games/emojiPair/score", activityProcessor::shareEmojiPairScore, loginCheck::handle, csrfMidware::check);
        Dispatcher.get("/activity/catch-the-cat", activityProcessor::showCatchTheCat, loginCheck::handle, csrfMidware::fill);
        Dispatcher.get("/activity/daxigua", activityProcessor::showDaxigua, loginCheck::handle, csrfMidware::fill);
        Dispatcher.get("/api/activity/is-collected-liveness", activityProcessor::isCollectedYesterdayLivenessRewardApi, loginCheck::handle);
        Dispatcher.get("/api/checkin/status", activityProcessor::checkinStatusApi, loginCheck::handle);
    }

    /**
     * 查询用户是否已经领取昨日奖励
     * @param context
     */
    public void isCollectedYesterdayLivenessRewardApi(final RequestContext context) {
        JSONObject currentUser = Sessions.getUser();
        try {
            currentUser = ApiProcessor.getUserByKey(context.param("apiKey"));
        } catch (NullPointerException ignored) {
        }
        final String userId = currentUser.optString(Keys.OBJECT_ID);
        boolean result = activityQueryService.isCollectedYesterdayLivenessReward(userId);
        context.renderJSON(StatusCodes.SUCC).renderJSON(new JSONObject().put("isCollectedYesterdayLivenessReward", result));
    }

    /**
     * Catch the cat game.
     *
     * @param context
     */
    public void showCatchTheCat(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "activity/catch-the-cat.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
        dataModelService.fillRandomArticles(dataModel);
        dataModelService.fillSideHotArticles(dataModel);
        dataModelService.fillSideTags(dataModel);
        dataModelService.fillLatestCmts(dataModel);

        final JSONObject user = Sessions.getUser();
        final String userId = user.optString(Keys.OBJECT_ID);
    }


    /**
     * 合成大西瓜 game.
     *
     * @param context
     */
    public void showDaxigua(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "activity/daxigua.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
        dataModelService.fillRandomArticles(dataModel);
        dataModelService.fillSideHotArticles(dataModel);
        dataModelService.fillSideTags(dataModel);
        dataModelService.fillLatestCmts(dataModel);

        final JSONObject user = Sessions.getUser();
        final String userId = user.optString(Keys.OBJECT_ID);
    }

    public void shareMofishScore(final RequestContext context) {
        shareStage(context, false);
    }

    public void shareSmallMofishScore(final RequestContext context) {
        shareStage(context, true);
    }

    private void shareStage(final RequestContext context, final boolean small) {
        try {
            final JSONObject input = context.requestJSON();
            final String gameKey = Symphonys.get("gold.finger.game");
            if (StringUtils.isBlank(gameKey) || !gameKey.equals(input.optString("goldFingerKey"))) {
                context.renderCodeMsg(StatusCodes.ERR, "金手指(game类型)不正确。");
                return;
            }
            final String name = input.getString("userName");
            if (!name.matches("[a-zA-Z0-9_-]{1,64}")) throw new IllegalArgumentException();
            final int stage = Math.toIntExact(gameNumber(input, "stage"));
            final long time = gameNumber(input, "time");
            final JSONObject user = userQueryService.getUserByName(name);
            if (user == null) throw new IllegalArgumentException();
            if (mofishScores.submit(user.getString(Keys.OBJECT_ID), name, small, stage, time)) {
                LogsService.simpleLog(context, small ? "上传摸鱼小闯关数据" : "上传摸鱼大闯关数据",
                        "用户: " + name + ", 通过关卡: " + stage + ", 通关时间: " + time);
            }
            context.renderJSON(StatusCodes.SUCC);
            context.renderMsg("数据上传成功！");
        } catch (final Exception failure) {
            LOGGER.warn("闯关成绩上报未确认，错误类型 {}", failure.getClass().getSimpleName());
            context.renderJSON(StatusCodes.ERR);
            context.renderMsg("存储数据失败，请核对成绩后重试。");
        }
    }

    public void shareEmojiPairScore(final RequestContext context) {
        try {
            final int found = Math.toIntExact(gameNumber(context.requestJSON(), "founds"));
            final int coins = classicGames.emoji(Sessions.getUser().getString(Keys.OBJECT_ID), found);
            gameResponse(context, coins > 0 ? StatusCodes.SUCC : StatusCodes.ERR,
                    coins > 0 ? "数据上传成功！" : "成绩已记录，今日已领奖", coins);
        } catch (final Exception failure) {
            gameFailure(context, failure);
        }
    }

    public void shareADarkRoomScore(final RequestContext context) {
        try {
            final int score = Math.toIntExact(gameNumber(context.requestJSON(), "score"));
            final int coins = classicGames.adr(Sessions.getUser().getString(Keys.OBJECT_ID), score);
            gameResponse(context, coins > 0 ? StatusCodes.SUCC : StatusCodes.ERR,
                    coins > 0 ? "数据上传成功，恭喜你通关了！你获得了奖励 " + coins + " 游园币！可以在总榜查看成绩。"
                            : "每 48 小时只允许提交一次成绩！", coins);
        } catch (final Exception failure) {
            gameFailure(context, failure);
        }
    }

    private static long gameNumber(final JSONObject body, final String key) {
        final String value = String.valueOf(body.get(key));
        if (!value.matches("[0-9]{1,19}")) throw new IllegalArgumentException();
        return Long.parseLong(value);
    }

    private static void gameResponse(final RequestContext context, final int code, final String message, final int coins) {
        context.renderJSON(new JSONObject().put(Keys.CODE, code).put(Keys.MSG, message).put("coins", coins));
    }

    private static void gameFailure(final RequestContext context, final Exception failure) {
        if (failure instanceof ApiV3Exception error) {
            context.renderCodeMsg(StatusCodes.ERR, error.getMessage());
        } else if (failure instanceof IllegalArgumentException || failure instanceof ArithmeticException
                || failure instanceof org.json.JSONException) {
            context.renderCodeMsg(StatusCodes.ERR, "游戏记录无效，请刷新页面");
        } else {
            LOGGER.error("经典游戏结算未确认，错误类型 {}", failure.getClass().getSimpleName());
            context.renderCodeMsg(StatusCodes.ERR, "游戏结算未确认，请核对游园币流水");
        }
    }

    /**
     * Shows 1A0001.
     *
     * @param context the specified context
     */
    public void showCharacter(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "activity/character.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        dataModelService.fillHeaderAndFooter(context, dataModel);
        dataModelService.fillRandomArticles(dataModel);
        dataModelService.fillSideHotArticles(dataModel);
        dataModelService.fillSideTags(dataModel);
        dataModelService.fillLatestCmts(dataModel);

        final JSONObject user = Sessions.getUser();
        final String userId = user.optString(Keys.OBJECT_ID);

        String activityCharacterGuideLabel = langPropsService.get("activityCharacterGuideLabel");

        final String character = characterQueryService.getUnwrittenCharacter(userId);
        if (StringUtils.isBlank(character)) {
            dataModel.put("noCharacter", true);
            return;
        }

        final int totalCharacterCount = characterQueryService.getTotalCharacterCount();
        final int writtenCharacterCount = characterQueryService.getWrittenCharacterCount();
        final String totalProgress = String.format("%.2f", (double) writtenCharacterCount / (double) totalCharacterCount * 100);
        dataModel.put("totalProgress", totalProgress);

        final int userWrittenCharacterCount = characterQueryService.getWrittenCharacterCount(userId);
        final String userProgress = String.format("%.2f", (double) userWrittenCharacterCount / (double) totalCharacterCount * 100);
        dataModel.put("userProgress", userProgress);

        activityCharacterGuideLabel = activityCharacterGuideLabel.replace("{character}", character);
        dataModel.put("activityCharacterGuideLabel", activityCharacterGuideLabel);
    }

    /**
     * Submits character.
     *
     * @param context the specified context
     */
    public void submitCharacter(final RequestContext context) {
        final Request request = context.getRequest();
        context.renderJSON(StatusCodes.ERR);

        JSONObject requestJSONObject;
        try {
            requestJSONObject = context.requestJSON();
            request.setAttribute(Keys.REQUEST, requestJSONObject);
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Submits character failed", e);
            context.renderMsg(langPropsService.get("activityCharacterRecognizeFailedLabel"));
            return;
        }

        final JSONObject currentUser = Sessions.getUser();
        final String userId = currentUser.optString(Keys.OBJECT_ID);
        final String dataURL = requestJSONObject.optString("dataURL");
        final String dataPart = StringUtils.substringAfter(dataURL, ",");
        final String character = requestJSONObject.optString("character");

        final JSONObject result = activityMgmtService.submitCharacter(userId, dataPart, character);
        context.renderJSON(result);
    }

    /**
     * Shows activity page.
     *
     * @param context the specified context
     */
    public void showActivities(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "home/activities.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
        dataModel.put("pointActivityCheckinMin", Pointtransfer.TRANSFER_SUM_C_ACTIVITY_CHECKIN_MIN);
        dataModel.put("pointActivityCheckinMax", Pointtransfer.TRANSFER_SUM_C_ACTIVITY_CHECKIN_MAX);
        dataModel.put("pointActivityCheckinStreak", Pointtransfer.TRANSFER_SUM_C_ACTIVITY_CHECKINT_STREAK);
        dataModel.put("activitYesterdayLivenessRewardMaxPoint", Symphonys.ACTIVITY_YESTERDAY_REWARD_MAX);
        dataModel.put("fishGames", fishGameQueryService.getApproved());
        final JSONObject currentUser = (JSONObject) context.attr(User.USER);
        final JSONObject sessionUser = currentUser == null ? Sessions.getUser() : currentUser;
        final String userId = sessionUser == null ? "" : sessionUser.optString(Keys.OBJECT_ID);
        dataModel.put("myFishGames", fishGameQueryService.getByAuthor(userId));
        dataModel.put("fishGameUserVotes", fishGameQueryService.getUserVotes(userId));
    }

    /**
     * Daily checkin.
     *
     * @param context the specified context
     */
    public void dailyCheckinApi(final RequestContext context) {
        final JSONObject user = Sessions.getUser();
        final String userId = user.optString(Keys.OBJECT_ID);
        context.renderJSON(new JSONObject().put("sum", activityMgmtService.dailyCheckin(userId)));
    }

    /**
     * Gets the current check-in status for SPA clients: checked-in flag, liveness percentage,
     * auto check-in threshold and current check-in streak. Read-only; no check-in is performed.
     *
     * @param context the specified context
     */
    public void checkinStatusApi(final RequestContext context) {
        final JsonRenderer renderer = new JsonRenderer();
        renderer.setJSONObject(new JSONObject());
        context.setRenderer(renderer);

        final JSONObject currentUser = (JSONObject) context.attr(User.USER);
        final String userId = currentUser.optString(Keys.OBJECT_ID);

        final boolean checkedIn = activityQueryService.isCheckedinToday(userId);

        context.setHeader("Cache-Control", "private, no-store");
        final JSONObject data;
        try {
            data = livenessQueryService.progress(userId).put("userId", userId).put("checkedIn", checkedIn);
        } catch (final RepositoryException e) {
            LOGGER.log(Level.ERROR, "读取今日活跃度失败", e);
            context.sendStatus(503);
            return;
        }
        data.put("streak", currentUser.optInt(UserExt.USER_CURRENT_CHECKIN_STREAK));
        context.renderData(data).renderCode(StatusCodes.SUCC).renderMsg("");
    }

    /**
     * Yesterday liveness reward.
     *
     * @param context the specified context
     */
    @Deprecated
    public void yesterdayLivenessReward(final RequestContext context) {
        final Request request = context.getRequest();
        final JSONObject user = Sessions.getUser();
        final String userId = user.optString(Keys.OBJECT_ID);

        activityMgmtService.yesterdayLivenessReward(userId);

        context.sendRedirect(Latkes.getServePath() + "/member/" + user.optString(User.USER_NAME) + "/points");
    }

    public void yesterdayLivenessRewardApiGold(final RequestContext context) {
        JSONObject requestJSONObject = context.requestJSON();
        final String goldFingerKey = requestJSONObject.optString("goldFingerKey");
        final String livenessKey = Symphonys.get("gold.finger.liveness");
        if (goldFingerKey.equals(livenessKey)) {
            final String userName = requestJSONObject.optString(User.USER_NAME);
            final JSONObject user = userQueryService.getUserByName(userName);
            if (null == user) {
                context.renderJSON(new JSONObject()).renderCode(StatusCodes.ERR).renderMsg("用户不存在");
                return;
            }
            final String userId = user.optString(Keys.OBJECT_ID);
            int sum = activityMgmtService.yesterdayLivenessRewardApi(userId);

            context.renderJSON(new JSONObject().put("sum", sum));
        } else {
            context.renderJSON(StatusCodes.ERR);
            context.renderMsg("金手指(liveness类型)不正确。");
        }
    }

    /**
     * Yesterday liveness reward.
     *
     * @param context the specified context
     */
    public void yesterdayLivenessRewardApi(final RequestContext context) {
        JSONObject user = Sessions.getUser();
        try {
            user = ApiProcessor.getUserByKey(context.param("apiKey"));
        } catch (NullPointerException ignored) {
        }
        final String userId = user.optString(Keys.OBJECT_ID);

        int sum = activityMgmtService.yesterdayLivenessRewardApi(userId);

        context.renderJSON(new JSONObject().put("sum", sum));
    }

    /**
     * Shows 1A0001.
     *
     * @param context the specified context
     */
    public void show1A0001(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "activity/1A0001.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject currentUser = Sessions.getUser();
        final String userId = currentUser.optString(Keys.OBJECT_ID);

        final boolean closed = Symphonys.ACTIVITY_1A0001_CLOSED;
        dataModel.put(Common.CLOSED, closed);

        final Calendar calendar = Calendar.getInstance();
        final int dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK);
        final boolean closed1A0001 = dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY;
        dataModel.put(Common.CLOSED_1A0001, closed1A0001);

        final int hour = calendar.get(Calendar.HOUR_OF_DAY);
        final int minute = calendar.get(Calendar.MINUTE);
        final boolean end = hour > 14 || (hour == 14 && minute > 55);
        dataModel.put(Common.END, end);

        final boolean collected = activityQueryService.isCollected1A0001Today(userId);
        dataModel.put(Common.COLLECTED, collected);

        final boolean participated = activityQueryService.is1A0001Today(userId);
        dataModel.put(Common.PARTICIPATED, participated);

        while (true) {
            if (closed) {
                dataModel.put(Keys.MSG, langPropsService.get("activityClosedLabel"));
                break;
            }

            if (closed1A0001) {
                dataModel.put(Keys.MSG, langPropsService.get("activity1A0001CloseLabel"));
                break;
            }

            if (collected) {
                dataModel.put(Keys.MSG, langPropsService.get("activityParticipatedLabel"));
                break;
            }

            if (participated) {
                dataModel.put(Common.HOUR, hour);

                final List<JSONObject> records = pointtransferQueryService.getLatestPointtransfers(userId,
                        Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_1A0001, 1);
                final JSONObject pointtransfer = records.get(0);
                final String data = pointtransfer.optString(Pointtransfer.DATA_ID);
                final String smallOrLarge = data.split("-")[1];
                final int sum = pointtransfer.optInt(Pointtransfer.SUM);
                String msg = langPropsService.get("activity1A0001BetedLabel");
                final String small = langPropsService.get("activity1A0001BetSmallLabel");
                final String large = langPropsService.get("activity1A0001BetLargeLabel");
                msg = msg.replace("{smallOrLarge}", StringUtils.equals(smallOrLarge, "0") ? small : large);
                msg = msg.replace("{point}", String.valueOf(sum));

                dataModel.put(Keys.MSG, msg);
                break;
            }

            if (end) {
                dataModel.put(Keys.MSG, langPropsService.get("activityEndLabel"));
                break;
            }
            break;
        }

        dataModelService.fillHeaderAndFooter(context, dataModel);
        dataModelService.fillRandomArticles(dataModel);
        dataModelService.fillSideHotArticles(dataModel);
        dataModelService.fillSideTags(dataModel);
        dataModelService.fillLatestCmts(dataModel);
    }

    /**
     * Bets 1A0001.
     *
     * @param context the specified context
     */
    public void bet1A0001(final RequestContext context) {
        context.renderJSON(StatusCodes.ERR);
        final JSONObject requestJSONObject = (JSONObject) context.attr(Keys.REQUEST);
        final int amount = requestJSONObject.optInt(Common.AMOUNT);
        final int smallOrLarge = requestJSONObject.optInt(Common.SMALL_OR_LARGE);
        final JSONObject currentUser = Sessions.getUser();
        final String fromId = currentUser.optString(Keys.OBJECT_ID);
        final JSONObject ret = activityMgmtService.bet1A0001(fromId, amount, smallOrLarge);
        if (StatusCodes.SUCC == ret.optInt(Keys.CODE)) {
            String msg = langPropsService.get("activity1A0001BetedLabel");
            final String small = langPropsService.get("activity1A0001BetSmallLabel");
            final String large = langPropsService.get("activity1A0001BetLargeLabel");
            msg = msg.replace("{smallOrLarge}", smallOrLarge == 0 ? small : large);
            msg = msg.replace("{point}", String.valueOf(amount));
            context.renderCodeMsg(StatusCodes.SUCC, msg);
        }
    }

    /**
     * Collects 1A0001.
     *
     * @param context the specified context
     */
    public void collect1A0001(final RequestContext context) {
        final JSONObject currentUser = Sessions.getUser();
        final String userId = currentUser.optString(Keys.OBJECT_ID);

        final JSONObject ret = activityMgmtService.collect1A0001(userId);

        context.renderJSON(ret);
    }

    /**
     * Shows eating snake.
     *
     * @param context the specified context
     */
    public void showEatingSnake(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "activity/eating-snake.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
        dataModelService.fillRandomArticles(dataModel);
        dataModelService.fillSideHotArticles(dataModel);
        dataModelService.fillSideTags(dataModel);
        dataModelService.fillLatestCmts(dataModel);

        final List<JSONObject> maxUsers = activityQueryService.getTopEatingSnakeUsersMax(10);
        dataModel.put("maxUsers", maxUsers);

        final List<JSONObject> sumUsers = activityQueryService.getTopEatingSnakeUsersSum(10);
        dataModel.put("sumUsers", sumUsers);

        final JSONObject user = Sessions.getUser();
        final String userId = user.optString(Keys.OBJECT_ID);
        final int startPoint = activityQueryService.getEatingSnakeAvgPoint(userId);

        String pointActivityEatingSnake = langPropsService.get("activityStartEatingSnakeTipLabel");
        pointActivityEatingSnake = pointActivityEatingSnake.replace("{point}", String.valueOf(startPoint));
        dataModel.put("activityStartEatingSnakeTipLabel", pointActivityEatingSnake);
        dataModel.put("snakeFee", startPoint);
    }

    public void startEatingSnake(final RequestContext context) {
        try {
            final JSONObject input = context.requestJSON();
            if (!"garden".equals(input.optString("currency"))) throw new IllegalArgumentException();
            classicGames.startSnake(Sessions.getUser().getString(Keys.OBJECT_ID), input.getString("roundId"),
                    Math.toIntExact(gameNumber(input, "fee")));
            context.renderCodeMsg(StatusCodes.SUCC, "started");
        } catch (final Exception failure) {
            gameFailure(context, failure);
        }
    }

    public void collectEatingSnake(final RequestContext context) {
        try {
            final JSONObject input = context.requestJSON();
            final String actor = Sessions.getUser().getString(Keys.OBJECT_ID);
            final int coins = classicGames.collectSnake(actor, input.getString("roundId"),
                    Math.toIntExact(gameNumber(input, "score")));
            final JSONObject result = new JSONObject().put(Keys.CODE, StatusCodes.SUCC)
                    .put(Keys.MSG, "本局获得 " + coins + " 游园币").put("coins", coins);
            try {
                final int nextFee = activityQueryService.getEatingSnakeAvgPoint(actor);
                result.put("fee", nextFee).put("prompt", langPropsService.get("activityStartEatingSnakeTipLabel")
                        .replace("{point}", String.valueOf(nextFee)));
            } catch (final RuntimeException failure) {
                LOGGER.warn("本局已结算，下局费用暂不可用");
            }
            context.renderJSON(result);
        } catch (final Exception failure) {
            gameFailure(context, failure);
        }
    }

    /**
     * Shows gobang.
     *
     * @param context the specified context
     */
    public void showGobang(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "activity/gobang.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
        dataModelService.fillRandomArticles(dataModel);
        dataModelService.fillSideHotArticles(dataModel);
        dataModelService.fillSideTags(dataModel);

        String pointActivityGobang = langPropsService.get("activityStartGobangTipLabel");
        pointActivityGobang = pointActivityGobang.replace("{point}", String.valueOf(Pointtransfer.TRANSFER_SUM_C_ACTIVITY_GOBANG_START));
        dataModel.put("activityStartGobangTipLabel", pointActivityGobang);
        dataModel.put("gobangFee", Pointtransfer.TRANSFER_SUM_C_ACTIVITY_GOBANG_START);
    }

    /**
     * Starts gobang.
     *
     * @param context the specified context
     */
    public void startGobang(final RequestContext context) {
        try {
            final JSONObject input = context.requestJSON();
            if (!"garden".equals(input.optString("currency"))) throw new IllegalArgumentException();
            final String match = classicGames.prepareGobang(Sessions.getUser().getString(Keys.OBJECT_ID),
                    Math.toIntExact(gameNumber(input, "fee")));
            context.renderJSON(new JSONObject().put(Keys.CODE, StatusCodes.SUCC).put(Keys.MSG, "started").put("match", match));
        } catch (final Exception failure) {
            gameFailure(context, failure);
        }
    }
}
