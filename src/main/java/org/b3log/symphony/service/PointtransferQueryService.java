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

import org.apache.commons.lang.StringUtils;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.model.Pagination;
import org.b3log.latke.repository.*;
import org.b3log.latke.service.LangPropsService;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.*;
import org.b3log.symphony.repository.*;
import org.b3log.symphony.util.DateUtils;
import org.b3log.symphony.util.Emotions;
import org.b3log.symphony.util.Escapes;
import org.b3log.symphony.util.Symphonys;
import org.b3log.symphony.util.UserNamePointData;
import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Pointtransfer query service.
 *
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @version 1.21.4.3, Aug 19, 2019
 * @since 1.3.0
 */
@Service
public class PointtransferQueryService {

    /**
     * Logger.
     */
    private static final Logger LOGGER = LogManager.getLogger(PointtransferQueryService.class);

    /**
     * Pointtransfer repository.
     */
    @Inject
    private PointtransferRepository pointtransferRepository;

    /**
     * Article repository.
     */
    @Inject
    private ArticleRepository articleRepository;

    /**
     * User repository.
     */
    @Inject
    private UserRepository userRepository;

    /**
     * Comment repository.
     */
    @Inject
    private CommentRepository commentRepository;

    /**
     * Reward repository.
     */
    @Inject
    private RewardRepository rewardRepository;

    /**
     * Language service.
     */
    @Inject
    private LangPropsService langPropsService;

    /**
     * Avatar query service.
     */
    @Inject
    private AvatarQueryService avatarQueryService;

    /**
     * Gets the latest pointtransfers with the specified user id, type and fetch size.
     *
     * @param userId    the specified user id
     * @param type      the specified type
     * @param fetchSize the specified fetch size
     * @return pointtransfers, returns an empty list if not found
     */
    public List<JSONObject> getLatestPointtransfers(final String userId, final int type, final int fetchSize) {
        final List<JSONObject> ret = new ArrayList<>();

        final List<Filter> userFilters = new ArrayList<>();
        userFilters.add(new PropertyFilter(Pointtransfer.FROM_ID, FilterOperator.EQUAL, userId));
        userFilters.add(new PropertyFilter(Pointtransfer.TO_ID, FilterOperator.EQUAL, userId));

        final List<Filter> filters = new ArrayList<>();
        filters.add(new CompositeFilter(CompositeFilterOperator.OR, userFilters));
        filters.add(new PropertyFilter(Pointtransfer.TYPE, FilterOperator.EQUAL, type));
        final Query query = new Query().addSort(Keys.OBJECT_ID, SortDirection.DESCENDING).
                setPage(1, fetchSize).setFilter(new CompositeFilter(CompositeFilterOperator.AND, filters));
        try {
            return pointtransferRepository.getList(query);
        } catch (final RepositoryException e) {
            LOGGER.log(Level.ERROR, "Gets latest pointtransfers failed", e);
        }
        return ret;
    }

    /**
     * Gets the yesterday pointtransfers with the specified user id, type and fetch size.
     *
     * @param userId    the specified user id
     * @param type      the specified type
     * @param fetchSize the specified fetch size
     * @return pointtransfers, returns an empty list if not found
     */
    public List<JSONObject> getYesterdayPointtrasfers(final String userId, final int type, final int fetchSize, boolean isToId) {
        final List<JSONObject> ret = new ArrayList<>();

        long todayStart = DateUtils.getTodayStartMillis();
        long todayEnd = DateUtils.getTodayEndMillis();

        final List<Filter> filters = new ArrayList<>();
        if (isToId) {
            filters.add(new PropertyFilter(Pointtransfer.TO_ID, FilterOperator.EQUAL, userId));
        } else {
            filters.add(new PropertyFilter(Pointtransfer.FROM_ID, FilterOperator.EQUAL, userId));
        }

        filters.add(new PropertyFilter(Pointtransfer.TYPE, FilterOperator.EQUAL, type));
        filters.add(new PropertyFilter(Pointtransfer.TIME, FilterOperator.GREATER_THAN_OR_EQUAL, todayStart));
        filters.add(new PropertyFilter(Pointtransfer.TIME, FilterOperator.LESS_THAN_OR_EQUAL, todayEnd));
        final Query query = new Query().addSort(Keys.OBJECT_ID, SortDirection.DESCENDING).
                setPage(1, fetchSize).setFilter(new CompositeFilter(CompositeFilterOperator.AND, filters));
        try {
            return pointtransferRepository.getList(query);
        } catch (final RepositoryException e) {
            LOGGER.log(Level.ERROR, "Gets latest pointtransfers failed", e);
        }
        return ret;
    }

    /**
     * Gets the top balance users with the specified fetch size.
     *
     * @param fetchSize the specified fetch size
     * @return users, returns an empty list if not found
     */
    public List<JSONObject> getTopBalanceUsers(final int fetchSize) {
        final List<JSONObject> ret = new ArrayList<>();
        final Query query = new Query().addSort(UserExt.USER_POINT, SortDirection.DESCENDING).
                setPage(1, fetchSize).
                setFilter(new PropertyFilter(UserExt.USER_JOIN_POINT_RANK, FilterOperator.EQUAL, UserExt.USER_XXX_STATUS_C_ENABLED));
        final int moneyUnit = Symphonys.POINT_EXCHANGE_UNIT;
        try {
            final List<JSONObject> users = userRepository.getList(query);
            for (final JSONObject user : users) {
                if (UserExt.USER_APP_ROLE_C_HACKER == user.optInt(UserExt.USER_APP_ROLE)) {
                    user.put(UserExt.USER_T_POINT_HEX, Integer.toHexString(user.optInt(UserExt.USER_POINT)));
                } else {
                    user.put(UserExt.USER_T_POINT_CC, UserExt.toCCString(user.optInt(UserExt.USER_POINT)));
                }
                user.put(Common.MONEY, (int) Math.floor(user.optInt(UserExt.USER_POINT) / moneyUnit));
                avatarQueryService.fillUserAvatarURL(user);
                ret.add(user);
            }
        } catch (final RepositoryException e) {
            LOGGER.log(Level.ERROR, "Gets top balance users failed", e);
        }
        return ret;
    }

    /**
     * Gets the top consumption users with the specified fetch size.
     *
     * @param fetchSize the specified fetch size
     * @return users, returns an empty list if not found
     */
    public List<JSONObject> getTopConsumptionUsers(final int fetchSize) {
        final List<JSONObject> ret = new ArrayList<>();
        final Query query = new Query().addSort(UserExt.USER_USED_POINT, SortDirection.DESCENDING).
                setPage(1, fetchSize).
                setFilter(new PropertyFilter(UserExt.USER_JOIN_USED_POINT_RANK, FilterOperator.EQUAL, UserExt.USER_XXX_STATUS_C_ENABLED));
        final int moneyUnit = Symphonys.POINT_EXCHANGE_UNIT;
        try {
            final List<JSONObject> users = userRepository.getList(query);
            for (final JSONObject user : users) {
                if (UserExt.USER_APP_ROLE_C_HACKER == user.optInt(UserExt.USER_APP_ROLE)) {
                    user.put(UserExt.USER_T_POINT_HEX, Integer.toHexString(user.optInt(UserExt.USER_POINT)));
                } else {
                    user.put(UserExt.USER_T_POINT_CC, UserExt.toCCString(user.optInt(UserExt.USER_POINT)));
                }
                user.put(Common.MONEY, (int) Math.floor(user.optInt(UserExt.USER_USED_POINT) / moneyUnit));
                avatarQueryService.fillUserAvatarURL(user);
                ret.add(user);
            }
        } catch (final RepositoryException e) {
            LOGGER.log(Level.ERROR, "Gets top consumption users failed", e);
        }
        return ret;
    }

    /**
     * Gets the user points with the specified user id, page number and page size.
     *
     * @param userId         the specified user id
     * @param currentPageNum the specified page number
     * @param pageSize       the specified page size
     * @return result json object, for example,      <pre>
     * {
     *     "paginationRecordCount": int,
     *     "rslts": java.util.List[{
     *         Pointtransfer
     *     }, ....]
     * }
     * </pre>
     */
    public JSONObject getUserPoints(final String userId, final int currentPageNum, final int pageSize) {
        return getUserPoints(userId, currentPageNum, pageSize, true);
    }

    public JSONObject getUserPoints(final String userId, final int currentPageNum, final int pageSize, final boolean includeDescription) {
        try {
            final JSONObject ret = PointtransferRedcRepository.getPointtransferByUserId(userId, currentPageNum, pageSize);
            JSONArray arr = ret.optJSONArray("rslts");
            List<JSONObject> records = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    records.add(arr.getJSONObject(i));
                }
            }

            for (int i = 0; i < records.size(); i++) {
                final JSONObject record = records.get(i);
                record.put(Common.CREATE_TIME, new Date(record.optLong(Pointtransfer.TIME)));

                final String toId = record.optString(Pointtransfer.TO_ID);
                final String fromId = record.optString(Pointtransfer.FROM_ID);
                if (!includeDescription && !userId.equals(toId) && !userId.equals(fromId))
                    throw new RepositoryException("会员流水索引与用户不匹配");

                String typeStr = record.optString(Pointtransfer.TYPE);
                if (("3".equals(typeStr) && userId.equals(toId))
                        || ("5".equals(typeStr) && userId.equals(fromId))
                        || ("9".equals(typeStr) && userId.equals(toId))
                        || ("14".equals(typeStr) && userId.equals(toId))
                        || ("22".equals(typeStr) && userId.equals(toId))
                        || ("34".equals(typeStr) && userId.equals(toId))
                        || ("55".equals(typeStr) && userId.equals(toId))) {
                    typeStr += "In";
                }

                if (fromId.equals(userId)) {
                    record.put(Common.BALANCE, record.optInt(Pointtransfer.FROM_BALANCE));
                    record.put(Common.OPERATION, "-");
                } else {
                    record.put(Common.BALANCE, record.optInt(Pointtransfer.TO_BALANCE));
                    record.put(Common.OPERATION, "+");
                }

                final int type = record.optInt(Pointtransfer.TYPE);
                final String dataId = record.optString(Pointtransfer.DATA_ID);
                if (Pointtransfer.TRANSFER_TYPE_C_APPEARANCE_PURCHASE == type) {
                    // 外观购买没有对应的语言资源，必须在通用 key 查询前单独投影。
                    record.put(Common.DISPLAY_TYPE, "外观购买");
                } else if (Pointtransfer.TRANSFER_TYPE_C_CULTIVATION_PURCHASE == type) {
                    record.put(Common.DISPLAY_TYPE, "修仙坊市");
                } else if (Pointtransfer.TRANSFER_TYPE_C_PET_BRAWL_UPGRADE == type) {
                    record.put(Common.DISPLAY_TYPE, "宠物乱斗强化");
                } else if (Pointtransfer.TRANSFER_TYPE_C_PET_COFFEE == type) {
                    record.put(Common.DISPLAY_TYPE, "宠物咖啡");
                } else {
                    record.put(Common.DISPLAY_TYPE, langPropsService.get("pointType" + typeStr + "Label"));
                }

                if (!includeDescription) continue;

                String desTemplate;
                if (Pointtransfer.TRANSFER_TYPE_C_APPEARANCE_PURCHASE == type || Pointtransfer.TRANSFER_TYPE_C_PET_BRAWL_UPGRADE == type
                        || Pointtransfer.TRANSFER_TYPE_C_PET_COFFEE == type || Pointtransfer.TRANSFER_TYPE_C_CULTIVATION_PURCHASE == type) {
                    desTemplate = Escapes.escapeHTML(dataId);
                } else if (Pointtransfer.TRANSFER_TYPE_C_APP_ADJUST == type) {
                    desTemplate = buildAppPointDescription(record, userId.equals(toId));
                } else {
                    desTemplate = langPropsService.get("pointType" + typeStr + "DesLabel");
                }

                switch (type) {
                    case Pointtransfer.TRANSFER_TYPE_C_DATA_EXPORT:
                        desTemplate = desTemplate.replace("{num}", record.optString(Pointtransfer.DATA_ID));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_INIT:
                        desTemplate = desTemplate.replace("{point}", record.optString(Pointtransfer.SUM));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ADD_ARTICLE:
                        final JSONObject addArticle = articleRepository.get(dataId);
                        if (null == addArticle) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String addArticleLink = "<a href=\""
                                + addArticle.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(addArticle.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", addArticleLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_UPDATE_ARTICLE:
                        final JSONObject updateArticle = articleRepository.get(dataId);
                        if (null == updateArticle) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String updateArticleLink = "<a href=\""
                                + updateArticle.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(updateArticle.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", updateArticleLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ADD_COMMENT:
                        final JSONObject comment = commentRepository.get(dataId);

                        if (null == comment) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String articleId = comment.optString(Comment.COMMENT_ON_ARTICLE_ID);
                        final JSONObject commentArticle = articleRepository.get(articleId);

                        final String commentArticleLink = "<a href=\""
                                + commentArticle.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(commentArticle.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", commentArticleLink);

                        if ("3In".equals(typeStr)) {
                            final JSONObject commenter = userRepository.get(fromId);
                            final String commenterLink = UserExt.getUserLink(commenter);

                            desTemplate = desTemplate.replace("{user}", commenterLink);
                        }
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_UPDATE_COMMENT:
                        final JSONObject comment32 = commentRepository.get(dataId);

                        if (null == comment32) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String articleId32 = comment32.optString(Comment.COMMENT_ON_ARTICLE_ID);
                        final JSONObject commentArticle32 = articleRepository.get(articleId32);

                        final String commentArticleLink32 = "<a href=\""
                                + commentArticle32.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(commentArticle32.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", commentArticleLink32);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ADD_ARTICLE_REWARD:
                        final JSONObject addArticleReward = articleRepository.get(dataId);
                        if (null == addArticleReward) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String addArticleRewardLink = "<a href=\""
                                + addArticleReward.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(addArticleReward.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", addArticleRewardLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ARTICLE_REWARD:
                        final JSONObject reward = rewardRepository.get(dataId);
                        String senderId = reward.optString(Reward.SENDER_ID);
                        if ("5In".equals(typeStr)) {
                            senderId = toId;
                        }
                        final String rewardArticleId = reward.optString(Reward.DATA_ID);

                        final JSONObject sender = userRepository.get(senderId);
                        final String senderLink = UserExt.getUserLink(sender);
                        desTemplate = desTemplate.replace("{user}", senderLink);

                        final JSONObject articleReward = articleRepository.get(rewardArticleId);
                        if (null == articleReward) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String articleRewardLink = "<a href=\""
                                + articleReward.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(articleReward.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", articleRewardLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_COMMENT_REWARD:
                        JSONObject user14;
                        if ("14In".equals(typeStr)) {
                            user14 = userRepository.get(fromId);
                        } else {
                            user14 = userRepository.get(toId);
                        }
                        final String userLink14 = UserExt.getUserLink(user14);
                        desTemplate = desTemplate.replace("{user}", userLink14);
                        final String articleId14;
                        try {
                            articleId14 = dataId.split("-")[1];
                        } catch (Exception e) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }
                        final JSONObject article14 = articleRepository.get(articleId14);
                        if (null == article14) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }
                        final String articleLink14 = "<a href=\""
                                + article14.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(article14.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", articleLink14);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ARTICLE_THANK:
                        final JSONObject thank22 = rewardRepository.get(dataId);
                        JSONObject user22;
                        if ("22In".equals(typeStr)) {
                            user22 = userRepository.get(fromId);
                        } else {
                            user22 = userRepository.get(toId);
                        }
                        final String articleId22 = thank22.optString(Reward.DATA_ID);
                        final JSONObject article22 = articleRepository.get(articleId22);
                        if (null == article22) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String userLink22 = UserExt.getUserLink(user22);
                        desTemplate = desTemplate.replace("{user}", userLink22);

                        final String articleLink22 = "<a href=\""
                                + article22.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(article22.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", articleLink22);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_LONG_ARTICLE_READ_REWARD:
                        final JSONObject longArticle = articleRepository.get(dataId);
                        if (null == longArticle) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }
                        final String longArticleLink = "<a href=\""
                                + longArticle.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(longArticle.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", longArticleLink);
                        desTemplate = desTemplate.replace("{point}", String.valueOf(record.optInt(Pointtransfer.SUM)));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_NEWCOMER_REWARD:
                        desTemplate = desTemplate.replace("{step}", Escapes.escapeHTML(record.optString(Pointtransfer.MEMO)));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_PROFESSION_WEEKLY:
                    case Pointtransfer.TRANSFER_TYPE_C_LIVENESS_CATCHUP:
                        desTemplate = desTemplate.replace("{date}", Escapes.escapeHTML(dataId));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_TRANSFER_FEE:
                    case Pointtransfer.TRANSFER_TYPE_C_FUND_AWARD:
                    case Pointtransfer.TRANSFER_TYPE_C_PROFESSION_LEVEL_REWARD:
                    case Pointtransfer.TRANSFER_TYPE_C_APP_ADJUST:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_APPEARANCE_PURCHASE:
                    case Pointtransfer.TRANSFER_TYPE_C_PET_BRAWL_UPGRADE:
                    case Pointtransfer.TRANSFER_TYPE_C_PET_COFFEE:
                    case Pointtransfer.TRANSFER_TYPE_C_CULTIVATION_PURCHASE:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_INVITE_REGISTER:
                        final JSONObject newUser = userRepository.get(dataId);
                        final String newUserLink = UserExt.getUserLink(newUser);
                        desTemplate = desTemplate.replace("{user}", newUserLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_INVITED_REGISTER:
                        final JSONObject referralUser = userRepository.get(dataId);
                        final String referralUserLink = UserExt.getUserLink(referralUser);
                        desTemplate = desTemplate.replace("{user}", referralUserLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_INVITECODE_USED:
                        final JSONObject newUser1 = userRepository.get(dataId);
                        final String newUserLink1 = UserExt.getUserLink(newUser1);
                        desTemplate = desTemplate.replace("{user}", newUserLink1);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_CHECKIN:
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_YESTERDAY_LIVENESS_REWARD:
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_1A0001:
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_1A0001_COLLECT:
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_CHARACTER:
                    case Pointtransfer.TRANSFER_TYPE_C_BUY_INVITECODE:
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_EATINGSNAKE:
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_EATINGSNAKE_COLLECT:
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_GOBANG:
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_GOBANG_COLLECT:
                    case Pointtransfer.TRANSFER_TYPE_C_REPORT_HANDLED:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_AT_PARTICIPANTS:
                        final JSONObject comment20 = commentRepository.get(dataId);
                        if (null == comment20) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String articleId20 = comment20.optString(Comment.COMMENT_ON_ARTICLE_ID);
                        final JSONObject atParticipantsArticle = articleRepository.get(articleId20);
                        if (null == atParticipantsArticle) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String ArticleLink20 = "<a href=\""
                                + atParticipantsArticle.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(atParticipantsArticle.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", ArticleLink20);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_STICK_ARTICLE:
                        final JSONObject stickArticle = articleRepository.get(dataId);
                        if (null == stickArticle) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String stickArticleLink = "<a href=\""
                                + stickArticle.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(stickArticle.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", stickArticleLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACCOUNT2ACCOUNT:
                        JSONObject user9;
                        if ("9In".equals(typeStr)) {
                            user9 = userRepository.get(fromId);
                        } else {
                            user9 = userRepository.get(toId);
                        }

                        if (fromId.equals(Pointtransfer.ID_C_SYS)) {
                            desTemplate = desTemplate.replace("{user}", "系统");
                        } else {
                            final String userLink = UserExt.getUserLink(user9);
                            desTemplate = desTemplate.replace("{user}", userLink);
                        }
                        final String memo = record.optString(Pointtransfer.MEMO);
                        if (StringUtils.isNotBlank(memo)) {
                            desTemplate = desTemplate.replace("{memo}", memo);
                        } else {
                            desTemplate = desTemplate.replace("{memo}", langPropsService.get("noMemoLabel"));
                        }
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_CHECKIN_STREAK:
                        desTemplate = desTemplate.replace("{point}", record.optString(Pointtransfer.SUM));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_CHARGE:
                        final String yuan = dataId.split("-")[0];
                        desTemplate = desTemplate.replace("{yuan}", yuan);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_EXCHANGE:
                        final String exYuan = dataId;
                        desTemplate = desTemplate.replace("{yuan}", exYuan);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ABUSE_DEDUCT:
                        desTemplate = desTemplate.replace("{action}", dataId);
                        desTemplate = desTemplate.replace("{point}", record.optString(Pointtransfer.SUM));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ADD_ARTICLE_BROADCAST:
                        final JSONObject addArticleBroadcast = articleRepository.get(dataId);
                        if (null == addArticleBroadcast) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String addArticleBroadcastLink = "<a href=\""
                                + addArticleBroadcast.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(addArticleBroadcast.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", addArticleBroadcastLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_PERFECT_ARTICLE:
                        final JSONObject perfectArticle = articleRepository.get(dataId);
                        if (null == perfectArticle) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }

                        final String perfectArticleLink = "<a href=\""
                                + perfectArticle.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(perfectArticle.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", perfectArticleLink);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_QNA_OFFER:
                        final JSONObject reward34 = rewardRepository.get(dataId);
                        JSONObject user34;
                        if ("34In".equals(typeStr)) {
                            user34 = userRepository.get(fromId);
                        } else {
                            user34 = userRepository.get(toId);
                        }
                        final String userLink34 = UserExt.getUserLink(user34);
                        desTemplate = desTemplate.replace("{user}", userLink34);
                        final String articleId34 = reward34.optString(Reward.DATA_ID);
                        final JSONObject article34 = articleRepository.get(articleId34);
                        if (null == article34) {
                            desTemplate = langPropsService.get("removedLabel");
                            break;
                        }
                        final String articleLink34 = "<a href=\""
                                + article34.optString(Article.ARTICLE_PERMALINK) + "\">"
                                + Escapes.escapeHTML(article34.optString(Article.ARTICLE_TITLE)) + "</a>";
                        desTemplate = desTemplate.replace("{article}", articleLink34);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_CHANGE_USERNAME:
                        desTemplate = UserNamePointData.description(record, desTemplate);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_BLMZ:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_ADR:
                        desTemplate = desTemplate.replace("{score}", dataId);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_MOFISH:
                        desTemplate = desTemplate.replace("{time}", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(Long.valueOf(dataId))));
                        desTemplate = desTemplate.replace("{stage}", String.valueOf(record.optInt(Pointtransfer.SUM)));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_SMALLMOFISH:
                        desTemplate = desTemplate.replace("{time}", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(Long.valueOf(dataId))));
                        desTemplate = desTemplate.replace("{stage}", String.valueOf(record.optInt(Pointtransfer.SUM)));
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_SEND_RED_PACKET:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_RECEIVE_RED_PACKET:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_SEND_TGIF:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_PLAY_HANDLE:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_PLAY_EMOJI_PAIR:
                        if (dataId.isEmpty()) {
                            desTemplate = desTemplate.replace("{score}", "?");
                        } else {
                            desTemplate = desTemplate.replace("{score}", dataId);
                        }
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_SET_DISCUSS:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ACTIVITY_REDPACKET_FROM_SKY:
                        desTemplate = desTemplate.replace("{user}", dataId);
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_CHAT_ROOM_REVOKE:
                        // 消耗积分
                        int optInt = record.optInt(Pointtransfer.SUM);
                        if (optInt == 0){
                            desTemplate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(record.optLong(Pointtransfer.TIME))) + " 在聊天室撤回了一条消息, 每日首次免费";
                        }else {
                            desTemplate = desTemplate.replace("{time}", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(record.optLong(Pointtransfer.TIME))));
                            desTemplate = desTemplate.replace("{score}", String.valueOf(record.optInt(Pointtransfer.SUM)));
                        }
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_CHAT_ROOM_SEND_BARRAGER:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_DEL_COMMENT:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ANONYMOUS_COMMENT:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_ONLY_AUTHOR_VISIBLE_COMMENT:
                        break;
                    case Pointtransfer.TRANSFER_TYPE_C_TRADE:
                        JSONObject user10F = userRepository.get(fromId);
                        JSONObject user10T = userRepository.get(toId);

                        if (fromId.equals(Pointtransfer.ID_C_SYS)) {
                            desTemplate = desTemplate.replace("{userF}", "系统");
                        } else {
                            final String userLink = UserExt.getUserLink(user10F);
                            desTemplate = desTemplate.replace("{userF}", userLink);
                        }
                        if (toId.equals(Pointtransfer.ID_C_SYS)) {
                            desTemplate = desTemplate.replace("{userT}", "系统");
                        } else {
                            final String userLink = UserExt.getUserLink(user10T);
                            desTemplate = desTemplate.replace("{userT}", userLink);
                        }
                        final String memo2 = record.optString(Pointtransfer.MEMO);
                        if (StringUtils.isNotBlank(memo2)) {
                            desTemplate = desTemplate.replace("{memo}", memo2);
                        } else {
                            desTemplate = desTemplate.replace("{memo}", langPropsService.get("noMemoLabel"));
                        }
                        break;
                    default:
                        LOGGER.warn("Invalid point type [" + type + "]");
                }

                desTemplate = Emotions.convert(desTemplate);

                record.put(Common.DESCRIPTION, desTemplate);
                record.remove(Pointtransfer.SOURCE_APP_ID);
                record.remove(Pointtransfer.SOURCE_REQUEST_ID);
            }

            final int recordCnt = ret.optJSONObject(Pagination.PAGINATION).optInt(Pagination.PAGINATION_RECORD_COUNT);
            ret.remove(Pagination.PAGINATION);
            ret.put(Pagination.PAGINATION_RECORD_COUNT, recordCnt);
            return ret;
        } catch (final RepositoryException e) {
            LOGGER.log(Level.ERROR, "Gets user points failed", e);

            return null;
        }
    }

    /**
     * Builds a safe user-facing description for an external application point adjustment.
     */
    private String buildAppPointDescription(final JSONObject record, final boolean income) {
        final String sceneKey = switch (record.optString(Pointtransfer.SOURCE_SCENE)) {
            case "payment", "game_payment" -> "Payment";
            case "point_issue", "game_reward" -> "PointIssue";
            case "refund", "game_refund" -> "Refund";
            case "transfer" -> "Transfer";
            default -> "Transfer";
        };
        final String directionKey = income ? "In" : "Out";
        String description = langPropsService.get("pointApp" + sceneKey + directionKey + "DesLabel");
        final String appName = StringUtils.defaultIfBlank(
                record.optString(Pointtransfer.SOURCE_APP_NAME), langPropsService.get("systemLabel"));
        final String memo = StringUtils.defaultIfBlank(
                record.optString(Pointtransfer.MEMO), langPropsService.get("noMemoLabel"));
        description = description.replace("{app}", Escapes.escapeHTML(appName));
        description = description.replace("{point}", String.valueOf(record.optInt(Pointtransfer.SUM)));
        return description.replace("{memo}", Escapes.escapeHTML(memo));
    }
}
