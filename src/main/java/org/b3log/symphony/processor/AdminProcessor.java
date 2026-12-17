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


import cn.hutool.core.collection.CollectionUtil;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.math.RandomUtils;
import org.apache.commons.lang.time.DateUtils;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.Latkes;
import org.b3log.latke.http.*;
import org.b3log.latke.http.function.Handler;
import org.b3log.latke.http.renderer.AbstractFreeMarkerRenderer;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.latke.model.Pagination;
import org.b3log.latke.model.User;
import org.b3log.latke.repository.*;
import org.b3log.latke.service.LangPropsService;
import org.b3log.latke.service.ServiceException;
import org.b3log.latke.util.CollectionUtils;
import org.b3log.latke.util.Paginator;
import org.b3log.latke.util.Strings;
import org.b3log.symphony.Server;
import org.b3log.symphony.model.*;
import org.b3log.symphony.processor.bot.ChatRoomBot;
import org.b3log.symphony.processor.channel.*;
import org.b3log.symphony.processor.middleware.CSRFMidware;
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.processor.middleware.PermissionMidware;
import org.b3log.symphony.processor.middleware.validate.UserRegister2ValidationMidware;
import org.b3log.symphony.processor.middleware.validate.UserRegisterValidationMidware;
import org.b3log.symphony.repository.ReportRepository;
import org.b3log.symphony.repository.SystemSettingsRepository;
import org.b3log.symphony.repository.UploadRepository;
import org.b3log.symphony.service.*;
import org.b3log.symphony.util.*;
import org.b3log.symphony.util.Sessions;
import org.b3log.symphony.util.Firewall;
import org.b3log.symphony.util.AnonymousCaptchaShield;
import org.json.JSONArray;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Pattern;


/**
 * Admin processor.
 * <ul>
 * <li>Shows admin index (/admin), GET</li>
 * <li>Shows users (/admin/users), GET</li>
 * <li>Shows a user (/admin/user/{userId}), GET</li>
 * <li>Shows add user (/admin/add-user), GET</li>
 * <li>Adds a user (/admin/add-user), POST</li>
 * <li>Updates a user (/admin/user/{userId}), POST</li>
 * <li>永久停用用户 (/admin/user/{userId}/deactivate), POST</li>
 * <li>Updates a user's email (/admin/user/{userId}/email), POST</li>
 * <li>Updates a user's username (/admin/user/{userId}/username), POST</li>
 * <li>Charges a user's point (/admin/user/{userId}/charge-point), POST</li>
 * <li>Exchanges a user's point (/admin/user/{userId}/exchange-point), POST</li>
 * <li>Deducts a user's abuse point (/admin/user/{userId}/abuse-point), POST</li>
 * <li>Shows articles (/admin/articles), GET</li>
 * <li>Shows an article (/admin/article/{articleId}), GET</li>
 * <li>Updates an article (/admin/article/{articleId}), POST</li>
 * <li>Removes an article (/admin/remove-article), POST</li>
 * <li>Shows add article (/admin/add-article), GET</li>
 * <li>Adds an article (/admin/add-article), POST</li>
 * <li>Show comments (/admin/comments), GET</li>
 * <li>Shows a comment (/admin/comment/{commentId}), GET</li>
 * <li>Updates a comment (/admin/comment/{commentId}), POST</li>
 * <li>Removes a comment (/admin/remove-comment), POST</li>
 * <li>Show breezemoons (/admin/breezemoons), GET</li>
 * <li>Shows a breezemoon (/admin/breezemoon/{breezemoonId}), GET</li>
 * <li>Updates a breezemoon (/admin/breezemoon/{breezemoonId}), POST</li>
 * <li>Removes a breezemoon (/admin/remove-breezemoon), POST</li>
 * <li>Shows domains (/admin/domains, GET</li>
 * <li>Show a domain (/admin/domain/{domainId}, GET</li>
 * <li>Updates a domain (/admin/domain/{domainId}), POST</li>
 * <li>Shows tags (/admin/tags), GET</li>
 * <li>Removes unused tags (/admin/tags/remove-unused), POST</li>
 * <li>Show a tag (/admin/tag/{tagId}), GET</li>
 * <li>Shows add tag (/admin/add-tag), GET</li>
 * <li>Adds a tag (/admin/add-tag), POST</li>
 * <li>Updates a tag (/admin/tag/{tagId}), POST</li>
 * <li>Generates invitecodes (/admin/invitecodes/generate), POST</li>
 * <li>Shows invitecodes (/admin/invitecodes), GET</li>
 * <li>Show an invitecode (/admin/invitecode/{invitecodeId}), GET</li>
 * <li>Updates an invitecode (/admin/invitecode/{invitecodeId}), POST</li>
 * <li>Shows miscellaneous (/admin/misc), GET</li>
 * <li>Updates miscellaneous (/admin/misc), POST</li>
 * <li>Rebuilds article search index (/admin/search/index), POST</li>
 * <li>Rebuilds one article search index(/admin/search-index-article), POST</li>
 * <li>Shows ad (/admin/ad), GET</li>
 * <li>Updates ad (/admin/ad), POST</li>
 * <li>Shows role permissions (/admin/role/{roleId}/permissions), GET</li>
 * <li>Updates role permissions (/admin/role/{roleId}/permissions), POST</li>
 * <li>Removes an role (/admin/role/{roleId}/remove), POST</li>
 * <li>Adds an role (/admin/role), POST</li>
 * <li>Show reports (/admin/reports), GET</li>
 * <li>Makes a report as handled (/admin/report/{reportId}), GET</li>
 * <li>Shows audit log (/admin/auditlog), GET</li>
 * </ul>
 *
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @author Bill Ho
 * @author <a href="http://vanessa.b3log.org">Liyuan Li</a>
 * @author <a href="https://qiankunpingtai.cn">qiankunpingtai</a>
 * @version 3.0.0.1, May 16, 2020
 * @since 1.1.0
 */
@Singleton
public class AdminProcessor {

    /**
     * Logger.
     */
    private static final Logger LOGGER = LogManager.getLogger(AdminProcessor.class);

    /**
     * Pagination window size.
     */
    private static final int WINDOW_SIZE = 15;

    /**
     * Pagination page size.
     */
    private static final int PAGE_SIZE = 60;

    /**
     * 用户断开连接等待时间。
     */
    private static final long USER_DISCONNECT_DELAY_MILLIS = 2000L;

    /**
     * 用户 ID 格式。
     */
    private static final Pattern USER_ID_PATTERN = Pattern.compile("\\d{13,19}");

    /**
     * Language service.
     */
    @Inject
    private LangPropsService langPropsService;

    /**
     * User query service.
     */
    @Inject
    private UserQueryService userQueryService;

    /**
     * User management service.
     */
    @Inject
    private UserMgmtService userMgmtService;

    /**
     * Article query service.
     */
    @Inject
    private ArticleQueryService articleQueryService;

    /**
     * Article management service.
     */
    @Inject
    private ArticleMgmtService articleMgmtService;

    /**
     * Long article column query service.
     */
    @Inject
    private LongArticleColumnQueryService longArticleColumnQueryService;

    /**
     * Comment query service.
     */
    @Inject
    private CommentQueryService commentQueryService;

    /**
     * Comment management service.
     */
    @Inject
    private CommentMgmtService commentMgmtService;

    /**
     * Option query service.
     */
    @Inject
    private OptionQueryService optionQueryService;

    /**
     * Option management service.
     */
    @Inject
    private OptionMgmtService optionMgmtService;

    /**
     * Domain query service.
     */
    @Inject
    private DomainQueryService domainQueryService;

    /**
     * Tag query service.
     */
    @Inject
    private TagQueryService tagQueryService;

    /**
     * Domain management service.
     */
    @Inject
    private DomainMgmtService domainMgmtService;

    /**
     * Tag management service.
     */
    @Inject
    private TagMgmtService tagMgmtService;

    /**
     * Pointtransfer management service.
     */
    @Inject
    private PointtransferMgmtService pointtransferMgmtService;

    @Inject
    private AdminSalaryService salaryService;

    /**
     * Pointtransfer query service.
     */
    @Inject
    private PointtransferQueryService pointtransferQueryService;

    /**
     * Notification management service.
     */
    @Inject
    private NotificationMgmtService notificationMgmtService;

    /**
     * Search management service.
     */
    @Inject
    private SearchMgmtService searchMgmtService;

    /**
     * Invitecode query service.
     */
    @Inject
    private InvitecodeQueryService invitecodeQueryService;

    /**
     * Invitecode management service.
     */
    @Inject
    private InvitecodeMgmtService invitecodeMgmtService;

    /**
     * Role query service.
     */
    @Inject
    private RoleQueryService roleQueryService;

    /**
     * Role management service.
     */
    @Inject
    private RoleMgmtService roleMgmtService;

    /**
     * Data model service.
     */
    @Inject
    private DataModelService dataModelService;

    /**
     * Breezemoon query service.
     */
    @Inject
    private BreezemoonQueryService breezemoonQueryService;

    /**
     * Breezemoon management service.
     */
    @Inject
    private BreezemoonMgmtService breezemoonMgmtService;

    /**
     * Report management service.
     */
    @Inject
    private ReportMgmtService reportMgmtService;

    /**
     * Report query service.
     */
    @Inject
    private ReportQueryService reportQueryService;

    @Inject
    private RepeaterMgmtService repeaterMgmtService;

    /**
     * Operation management service.
     */
    @Inject
    private OperationMgmtService operationMgmtService;

    /**
     * Operation query service.
     */
    @Inject
    private OperationQueryService operationQueryService;


    @Inject
    private MilestoneMgmtService milestoneMgmtService;

    @Inject
    private MilestoneQueryService milestoneQueryService;

    /**
     * Report repository.
     */
    @Inject
    private ReportRepository reportRepository;

    /**
     * CLoud service.
     */
    @Inject
    private CloudService cloudService;

    @Inject
    private SponsorService sponsorService;

    @Inject
    private UploadRepository uploadRepository;

    @Inject
    private AdminImageReviewService imageReviewService;

    @Inject
    private AdminMiscSettingsService miscSettings;

    @Inject
    private SystemSettingsService settingsService;

    @Inject
    private SystemSettingsRepository settingsRepository;

    /**
     * Long article read service.
     */
    @Inject
    private LongArticleReadService longArticleReadService;

    @Inject
    private PetAdminLogQueryService petAdminLogQueryService;

    @Inject
    private PetAnalyticsService petAnalyticsService;

    /**
     * Register request handlers.
     */
    public static void register() {
        ContentModerationProcessor.register();
        final BeanManager beanManager = BeanManager.getInstance();
        final AdminProcessor adminProcessor = beanManager.getReference(AdminProcessor.class);
        final PermissionMidware permissionMidware = beanManager.getReference(PermissionMidware.class);
        final LoginCheckMidware loginCheck = beanManager.getReference(LoginCheckMidware.class);
        final CSRFMidware csrfMidware = beanManager.getReference(CSRFMidware.class);
        final Handler[] middlewares = new Handler[]{permissionMidware::check};

        Dispatcher.get("/cron/long-article/settle", adminProcessor::settleLongArticleReward, loginCheck::handle, permissionMidware::check);
        Dispatcher.get("/admin/auditlog", adminProcessor::showAuditlog, middlewares);
        Dispatcher.get("/admin/pet-logs", adminProcessor::showPetLogs);
        Dispatcher.get("/admin/pet-logs/export", adminProcessor::exportPetAnalytics);
        Dispatcher.get("/admin/report/ignore/{reportId}", adminProcessor::makeReportIgnored, middlewares);
        Dispatcher.get("/admin/report/{reportId}", adminProcessor::makeReportHandled, middlewares);
        Dispatcher.get("/admin/reports", adminProcessor::showReports, middlewares);
        Dispatcher.post("/admin/repeater/{id}/remove", adminProcessor::removeRepeater,
                loginCheck::handle, csrfMidware::check);
        Dispatcher.post("/admin/role/{roleId}/remove", adminProcessor::removeRole, middlewares);
        Dispatcher.get("/admin/breezemoons", adminProcessor::showBreezemoons, middlewares);
        Dispatcher.get("/admin/breezemoon/{breezemoonId}", adminProcessor::showBreezemoon, middlewares);
        Dispatcher.post("/admin/breezemoon/{breezemoonId}", adminProcessor::updateBreezemoon, middlewares);
        Dispatcher.post("/admin/remove-breezemoon", adminProcessor::removeBreezemoon, middlewares);
        Dispatcher.post("/admin/tags/remove-unused", adminProcessor::removeUnusedTags, middlewares);
        Dispatcher.post("/admin/role", adminProcessor::addRole, middlewares);
        Dispatcher.post("/admin/role/{roleId}/permissions", adminProcessor::updateRolePermissions, middlewares);
        Dispatcher.get("/admin/role/{roleId}/permissions", adminProcessor::showRolePermissions, middlewares);
        Dispatcher.get("/admin/roles", adminProcessor::showRoles, middlewares);
        Dispatcher.post("/admin/ad/side", adminProcessor::updateSideAd, middlewares);
        Dispatcher.post("/admin/ad/banner", adminProcessor::updateBanner, middlewares);
        Dispatcher.get("/admin/ad", adminProcessor::showAd, middlewares);
        Dispatcher.get("/admin/add-tag", adminProcessor::showAddTag, middlewares);
        Dispatcher.post("/admin/add-tag", adminProcessor::addTag, middlewares);
        Dispatcher.post("/admin/stick-article", adminProcessor::stickArticle, middlewares);
        Dispatcher.post("/admin/cancel-stick-article", adminProcessor::stickCancelArticle, middlewares);
        Dispatcher.post("/admin/invitecodes/generate", adminProcessor::generateInvitecodes, middlewares);
        Dispatcher.get("/admin/invitecodes", adminProcessor::showInvitecodes, middlewares);
        Dispatcher.get("/admin/invitecode/{invitecodeId}", adminProcessor::showInvitecode, middlewares);
        Dispatcher.post("/admin/invitecode/{invitecodeId}", adminProcessor::updateInvitecode, middlewares);
        Dispatcher.get("/admin/add-article", adminProcessor::showAddArticle, middlewares);
        Dispatcher.post("/admin/add-article", adminProcessor::addArticle, middlewares);
        Dispatcher.post("/admin/add-reserved-word", adminProcessor::addReservedWord, middlewares);
        Dispatcher.get("/admin/add-reserved-word", adminProcessor::showAddReservedWord, middlewares);
        Dispatcher.get("/admin/reserved-words", adminProcessor::showReservedWords, middlewares);
        Dispatcher.post("/admin/remove-reserved-word", adminProcessor::removeReservedWord, middlewares);
        Dispatcher.post("/admin/remove-comment", adminProcessor::removeComment, middlewares);
        Dispatcher.post("/admin/remove-article", adminProcessor::removeArticle, middlewares);
        Dispatcher.get("/admin", adminProcessor::showAdminIndex, middlewares);
        Dispatcher.get("/admin/users", adminProcessor::showUsers, middlewares);
        Dispatcher.get("/admin/user/{userId}", adminProcessor::showUser, middlewares);
        Dispatcher.get("/admin/add-user", adminProcessor::showAddUser, middlewares);
        Dispatcher.post("/admin/add-user", adminProcessor::addUser, middlewares);
        Dispatcher.post("/admin/user/{userId}", adminProcessor::updateUser, middlewares);
        Dispatcher.post("/admin/user/{userId}/deactivate", adminProcessor::deactivateUser,
                loginCheck::handle, csrfMidware::check);
        Dispatcher.post("/admin/user/{userId}/phone", adminProcessor::updateUserPhone, middlewares);
        Dispatcher.post("/admin/user/{userId}/email", adminProcessor::updateUserEmail, middlewares);
        Dispatcher.post("/admin/user/{userId}/username", adminProcessor::updateUserName, middlewares);
        Dispatcher.post("/admin/user/{userId}/charge-point", adminProcessor::chargePoint, middlewares);
        Dispatcher.post("/admin/user/{userId}/abuse-point", adminProcessor::abusePoint, middlewares);
        Dispatcher.post("/admin/user/{userId}/init-point", adminProcessor::initPoint, middlewares);
        Dispatcher.post("/admin/user/{userId}/exchange-point", adminProcessor::exchangePoint, middlewares);
        Dispatcher.post("/admin/user/{userId}/adjust-bag", adminProcessor::adjustBag, middlewares);
        Dispatcher.post("/admin/user/{userId}/give-metal", adminProcessor::giveMetal, middlewares);
        Dispatcher.post("/admin/user/{userId}/remove-metal", adminProcessor::removeMetal, middlewares);
        Dispatcher.post("/admin/user/{userId}/remove-mfa", adminProcessor::removeMFA, middlewares);
        Dispatcher.post("/admin/user/toggle-metal", adminProcessor::toggleMetal, loginCheck::handle);
        Dispatcher.get("/admin/articles", adminProcessor::showArticles, middlewares);
        Dispatcher.get("/admin/article/{articleId}", adminProcessor::showArticle, middlewares);
        Dispatcher.post("/admin/article/{articleId}", adminProcessor::updateArticle, middlewares);
        Dispatcher.get("/admin/comments", adminProcessor::showComments, middlewares);
        Dispatcher.get("/admin/comment/{commentId}", adminProcessor::showComment, middlewares);
        Dispatcher.post("/admin/comment/{commentId}", adminProcessor::updateComment, middlewares);
        Dispatcher.get("/admin/misc", adminProcessor::showMisc, middlewares);
        Dispatcher.post("/admin/misc", adminProcessor::updateMisc, middlewares);
        Dispatcher.get("/admin/tags", adminProcessor::showTags, middlewares);
        Dispatcher.get("/admin/tag/{tagId}", adminProcessor::showTag, middlewares);
        Dispatcher.post("/admin/tag/{tagId}", adminProcessor::updateTag, middlewares);
        Dispatcher.get("/admin/domains", adminProcessor::showDomains, middlewares);
        Dispatcher.get("/admin/domain/{domainId}", adminProcessor::showDomain, middlewares);
        Dispatcher.post("/admin/domain/{domainId}", adminProcessor::updateDomain, middlewares);
        Dispatcher.get("/admin/add-domain", adminProcessor::showAddDomain, middlewares);
        Dispatcher.post("/admin/add-domain", adminProcessor::addDomain, middlewares);
        Dispatcher.post("/admin/remove-domain", adminProcessor::removeDomain, middlewares);
        Dispatcher.post("/admin/domain/{domainId}/add-tag", adminProcessor::addDomainTag, middlewares);
        Dispatcher.post("/admin/domain/{domainId}/remove-tag", adminProcessor::removeDomainTag, middlewares);
        Dispatcher.post("/admin/search/index", adminProcessor::rebuildArticleSearchIndex, middlewares);
        Dispatcher.post("/admin/search-index-article", adminProcessor::rebuildOneArticleSearchIndex, middlewares);
        Dispatcher.post("/admin/broadcast/warn", adminProcessor::warnBroadcast, middlewares);
        Dispatcher.post("/admin/security/firewall", adminProcessor::toggleFirewall, permissionMidware::check, csrfMidware::check);
        Dispatcher.post("/admin/security/verification", adminProcessor::toggleVerificationShield, permissionMidware::check, csrfMidware::check);
        Dispatcher.post("/admin/security/verification-first", adminProcessor::toggleFirstVisitCaptcha, permissionMidware::check, csrfMidware::check);
        Dispatcher.post("/admin/security/save", adminProcessor::saveSecuritySwitches, permissionMidware::check, csrfMidware::check);
        Dispatcher.get("/admin/security/monitor", adminProcessor::securityMonitor, permissionMidware::check);
        Dispatcher.get("/admin/security/self-check", adminProcessor::securitySelfCheck, permissionMidware::check);
        Dispatcher.get("/admin/ip", adminProcessor::showIp, middlewares);
        Dispatcher.post("/admin/ip", adminProcessor::modifyIp, middlewares);
        Dispatcher.get("/admin/pic", adminProcessor::showPic, middlewares);
        Dispatcher.post("/admin/pic", adminProcessor::markPic, middlewares);
        Dispatcher.post("/admin/user/{userId}/cardBg", adminProcessor::setCardBg, middlewares);
        Dispatcher.get("/admin/stats", adminProcessor::getStats, middlewares);
        Dispatcher.post("/admin/pay-salary", adminProcessor::paySalary);
        Dispatcher.get("/admin/milestones", adminProcessor::showMilestones,middlewares);
        Dispatcher.post("/admin/milestone/approveOrReject", adminProcessor::approveMilestone,middlewares);
        Dispatcher.get("/admin/milestone/{milestoneId}", adminProcessor::showMilestone,middlewares);
        Dispatcher.post("/admin/milestone/{milestoneId}", adminProcessor::updateMilestone,middlewares);
        Dispatcher.post("/admin/remove-milestone", adminProcessor::removeMilestone, middlewares);
    }

    /**
     * Trigger long article incentive settlement manually for test.
     *
     * @param context the specified context
     */
    public void settleLongArticleReward(final RequestContext context) {
        JSONObject currentUser = Sessions.getUser();
        String userName = currentUser.optString(User.USER_NAME);
        if (userName.equals("adlered")) {
            final String articleId = StringUtils.trimToNull(context.param(Article.ARTICLE_T_ID));
            try {
                longArticleReadService.settle(articleId);
                context.renderJSON(StatusCodes.SUCC).renderMsg("ok");
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Manual long article settle failed", e);
                context.renderJSON(StatusCodes.ERR).renderMsg(e.getMessage());
            }
        } else {
            context.sendError(404);
        }
    }

    final public static ChannelStatsManager manager = new ChannelStatsManager();
    public void getStats(final RequestContext context) {
        JSONObject json = new JSONObject();
        int c1 = ArticleListChannel.SESSIONS.size();
        int c2 = ArticleChannel.SESSIONS.size();
        int c3 = ChatChannel.SESSIONS.size();
        int c4 = ChatroomChannel.SESSIONS.size();
        int c5 = GobangChannel.SESSIONS.size();
        int c6 = LogsChannel.SESSIONS.size();
        int c7 = ShopChannel.SESSIONS.size();
        int c8 = UserChannel.SESSIONS.size();

        json.put("c1", c1);
        json.put("c2", c2);
        json.put("c3", c3);
        json.put("c4", c4);
        json.put("c5", c5);
        json.put("c6", c6);
        json.put("c7", c7);
        json.put("c8", c8);

        json.put("c1c", manager.getMessageCount(1));
        json.put("c2c", manager.getMessageCount(2));
        json.put("c3c", manager.getMessageCount(3));
        json.put("c4c", manager.getMessageCount(4));
        json.put("c5c", manager.getMessageCount(5));
        json.put("c6c", manager.getMessageCount(6));
        json.put("c7c", manager.getMessageCount(7));
        json.put("c8c", manager.getMessageCount(8));

        json.put("c1b", manager.getAverageUploadBandwidth(1));
        json.put("c2b", manager.getAverageUploadBandwidth(2));
        json.put("c3b", manager.getAverageUploadBandwidth(3));
        json.put("c4b", manager.getAverageUploadBandwidth(4));
        json.put("c5b", manager.getAverageUploadBandwidth(5));
        json.put("c6b", manager.getAverageUploadBandwidth(6));
        json.put("c7b", manager.getAverageUploadBandwidth(7));
        json.put("c8b", manager.getAverageUploadBandwidth(8));

        context.renderJSON(json);
    }

    public void setCardBg(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final String cardBg = context.param("cardBg");
        try {
            final JSONObject settings = settingsRepository.getByUsrId(userId);
            if (Objects.isNull(settings)) {
                final JSONObject settingsJSON = new JSONObject();
                settingsJSON.put("cardBg", cardBg);
                settingsService.initSettings(userId, settingsJSON);
            } else {
                final String settingsStr = settings.optString(SystemSettings.SETTINGS);
                final JSONObject settingsJSON = new JSONObject(settingsStr);
                settingsJSON.put("cardBg", cardBg);
                settingsService.updateSettings(settings, settingsJSON);
            }
        } catch (Exception ignored) {
        }
        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    public void markPic(final RequestContext context) {
        final JSONObject actor = Sessions.getUser();
        if (actor == null) {
            context.sendError(401);
            return;
        }
        try {
            final JSONObject accepted = imageReviewService.reserveLegacy(context.param("oId"), context.param("type"),
                    context.getRequest(), actor);
            final JSONObject result = imageReviewService.complete(accepted, actor.getString(Keys.OBJECT_ID));
            if (result.optInt("reviewed") != 1) {
                context.renderJSON(StatusCodes.ERR).renderMsg("图片云端审核结果待核对，请勿重复处理");
                return;
            }
            context.renderJSON(StatusCodes.SUCC).renderMsg("审核成功，奖励已发放！");
        } catch (final ApiV3Exception e) {
            context.renderJSON(StatusCodes.ERR).renderMsg(e.getMessage());
        } catch (final Exception e) {
            LOGGER.error("图片审核未确认", e);
            context.renderJSON(StatusCodes.ERR).renderMsg("图片审核未确认，请核对原审核记录");
        }
    }

    public void showPic(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/pic.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final int pageNum = Paginator.getPage(request);
        final int pageSize = 50;
        final int windowSize = WINDOW_SIZE;
        String month = String.valueOf(System.currentTimeMillis() - AdminImageReviewService.WINDOW);
        final List<Filter> filters = new ArrayList<>();
        filters.add(new PropertyFilter(Keys.OBJECT_ID, FilterOperator.GREATER_THAN_OR_EQUAL, month));
        filters.add(new PropertyFilter("public", FilterOperator.EQUAL, 1));
        final Query query = new Query().addSort(Keys.OBJECT_ID, SortDirection.DESCENDING).setPage(pageNum, pageSize)
                .setFilter(new CompositeFilter(CompositeFilterOperator.AND, filters));
        JSONObject result = new JSONObject();
        try {
            result = uploadRepository.get(query);
        } catch (Exception e) {
            LOGGER.log(Level.ERROR, "Gets uploads failed", e);
        }

        final int pageCount = result.optJSONObject(Pagination.PAGINATION).optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONObject pagination = new JSONObject();
        final List<Integer> pageNums = Paginator.paginate(pageNum, pageSize, pageCount, windowSize);
        pagination.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        pagination.put(Pagination.PAGINATION_PAGE_NUMS, pageNums);
        var firstPageNum = 0;
        var lastPageNum = 0;
        if (CollectionUtil.isNotEmpty(pageNums)) {
            firstPageNum = pageNums.get(0);
            lastPageNum = pageNums.get(pageNums.size() - 1);
        }
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, firstPageNum);
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, lastPageNum);
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, pageNums);

        dataModel.put("files", result.opt("rslts"));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    // [验证码链路指纹开始：modifyIp]
    public void modifyIp(final RequestContext context) {
        JSONObject currentUser = Sessions.getUser();
        try {
            currentUser = ApiProcessor.getUserByKey(context.param("apiKey"));
        } catch (NullPointerException ignored) {
        }
        String operatorUserName = currentUser.optString(User.USER_NAME);
        String type = context.param("type");
        String ipListStr = context.param("ipList").replaceAll("\r\n", "\n");
        List<String> ipList = new ArrayList<>(Arrays.asList(ipListStr.split("\n")));
        Thread.startVirtualThread(() -> {
            switch (type) {
                case "unban":
                    for (String ip : ipList) {
                        ip = ip.trim();
                        if (ip.isEmpty()) {
                            continue;
                        }
                        Firewall.unbanIp(ip);
                        // 验证码盾解封须在系统解封之后；未经阿达明确允许，不得修改、移动、删除或绕过此调用。
                        AnonymousCaptchaShield.administratorUnban(ip);
                        LogsService.simpleLog(context, "解封IP", "操作员: " + operatorUserName + ", IP: " + ip);
                    }
                    break;
                case "ban":
                    for (String ip : ipList) {
                        ip = ip.trim();
                        if (ip.isEmpty()) {
                            continue;
                        }
                        // 系统封禁前撤销验证码豁免；未经阿达明确允许，不得修改、移动、删除或绕过此调用。
                        AnonymousCaptchaShield.removeWhitelist(ip);
                        Firewall.banIp(ip);
                        LogsService.simpleLog(context, "封禁IP", "操作员: " + operatorUserName + ", IP: " + ip);
                    }
                    break;
            }
        });
        context.sendRedirect(Latkes.getServePath() + "/admin/ip");
    }
    // [验证码链路指纹结束：modifyIp]

    public void showIp(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/ip.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Warn broadcast.
     * @param context
     */
    public void warnBroadcast(final RequestContext context) {
        final Request request = context.getRequest();
        JSONObject currentUser = Sessions.getUser();
        try {
            currentUser = ApiProcessor.getUserByKey(context.param("apiKey"));
        } catch (NullPointerException ignored) {
        }
        String username = currentUser.optString(User.USER_NAME);
        String warnBroadcastText = context.param("warnBroadcastText");

        // 发布紧急公告
        // 弹窗警告
        final JSONObject cmd = new JSONObject();
        cmd.put(Common.COMMAND, "warnBroadcast");
        cmd.put("warnBroadcastText", warnBroadcastText);
        cmd.put("who", username);
        UserChannel.sendCmdToAll(cmd);
        // 聊天室消息警告
        ChatRoomBot.sendBotMsg("## :warning::warning::warning::warning::warning::warning::warning::warning::warning::warning:\n### 摸鱼派社区紧急公告\n\n\n" + warnBroadcastText + "\n\n\n——紧急公告发布人：" + username + "\n## :warning::warning::warning::warning::warning::warning::warning::warning::warning::warning:");

        LOGGER.log(Level.WARN, "{} has sent a warning broadcast [warnBroadcastText={}]", username, warnBroadcastText);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_MISC, "Type=Broadcast"));
        context.sendRedirect(Latkes.getServePath() + "/admin/misc");
    }

    /**
     * Adjust bag item.
     *
     * @param context
     */
    public void adjustBag(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final String item = context.param("item");
        final int sum = Integer.parseInt(context.param("sum"));
        final BeanManager beanManager = BeanManager.getInstance();
        final CloudService cloudService = beanManager.getReference(CloudService.class);
        cloudService.putBag(userId, item, sum, Integer.MAX_VALUE);
        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    public void giveMetal(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final String name = context.param("name");
        final String description = context.param("description");
        final String attr = context.param("attr");
        final String data = context.param("data");
        final String expireDate = context.param("expireDate");
        final BeanManager beanManager = BeanManager.getInstance();
        final CloudService cloudService = beanManager.getReference(CloudService.class);
        cloudService.giveMedal(userId, name, description, attr, data, Dates.calExpire(expireDate));
        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    public void removeMFA(final RequestContext context) {
        final String userId = context.pathVar("userId");
        try {
            final JSONObject user = userQueryService.getUser(userId);
            user.put("secret2fa", "");
            userMgmtService.updateUser(userId, user);
        } catch (Exception ignored) {
        }
        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    public void removeMetal(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final String name = context.param("name");
        final BeanManager beanManager = BeanManager.getInstance();
        final CloudService cloudService = beanManager.getReference(CloudService.class);
        cloudService.removeMedal(userId, name);
        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    public void toggleMetal(final RequestContext context) {
        JSONObject currentUser = Sessions.getUser();
        try {
            currentUser = ApiProcessor.getUserByKey(context.param("apiKey"));
        } catch (NullPointerException ignored) {
        }
        final String userId = currentUser.optString(Keys.OBJECT_ID);
        final String name = context.param("name");
        final boolean enabled = Boolean.parseBoolean(context.param("enabled"));
        final BeanManager beanManager = BeanManager.getInstance();
        final CloudService cloudService = beanManager.getReference(CloudService.class);
        cloudService.toggleMedal(userId, name, enabled);
        context.renderJSON(StatusCodes.SUCC);
    }

    /**
     * Shows audit log.
     *
     * @param context the specified context
     */
    public void showAuditlog(final RequestContext context) {
        final Request request = context.getRequest();
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/auditlog.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);

        final JSONObject result = operationQueryService.getAuditlogs(requestJSONObject);
        dataModel.put(Operation.OPERATIONS, result.opt(Operation.OPERATIONS));

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /** 分析导出沿用宠物日志的管理员网页会话权限。 */
    public void exportPetAnalytics(final RequestContext context) {
        final var response = context.getResponse();
        response.setHeader("Cache-Control", "private, no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!petLogsAuthorized(context)) return;
        final LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        try {
            final var range = PetAdminLogQueryService.filters("activity", null, context.param("from"), context.param("to"), null, null, today);
            final byte[] archive = petAnalyticsService.export(LocalDate.parse(range.from()), LocalDate.parse(range.to()));
            response.setHeader("Content-Type", "application/zip");
            response.setHeader("Content-Disposition", "attachment; filename=pet-analytics-" + range.from() + "-" + range.to() + ".zip");
            response.sendBytes(archive);
        } catch (final IllegalArgumentException error) {
            context.setStatus(400);
            response.setHeader("Content-Type", "text/plain; charset=utf-8");
            response.sendBytes(error.getMessage().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (final Exception error) {
            LOGGER.warn("导出宠物分析失败 ({})", error.getClass().getSimpleName());
            context.setStatus(503);
            response.setHeader("Content-Type", "text/plain; charset=utf-8");
            response.sendBytes("宠物分析暂不可导出，请核对导出配置、数据迁移和日期范围。".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private boolean petLogsAuthorized(final RequestContext context) {
        final JSONObject admin = Sessions.getUser();
        if (admin != null && Role.ROLE_ID_C_ADMIN.equals(admin.optString(User.USER_ROLE))
                && admin.optInt(UserExt.USER_STATUS, -1) == UserExt.USER_STATUS_C_VALID && !isApiKeyRequest(context)) return true;
        context.sendError(admin == null ? 401 : 403);
        context.abort();
        return false;
    }

    /** 只使用已校验的网页会话，旧 apiKey 不可读取宠物日志。 */
    public void showPetLogs(final RequestContext context) {
        context.getResponse().setHeader("Cache-Control", "private, no-store");
        if (!petLogsAuthorized(context)) return;

        final LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        final var renderer = new SkinRenderer(context, "admin/pet-logs.ftl");
        final Map<String, Object> data = renderer.getDataModel();
        final String tab = "risk".equals(context.param("tab")) ? "risk" : "activity";
        var filters = PetAdminLogQueryService.filters(tab, null, null, null, null, null, today);
        var result = new PetAdminLogQueryService.Page(List.of(), false);
        try {
            filters = PetAdminLogQueryService.filters(context.param("tab"), context.param("user"),
                    context.param("from"), context.param("to"), context.param("operation"), context.param("p"), today);
            result = petAdminLogQueryService.list(filters);
        } catch (final IllegalArgumentException error) {
            context.setStatus(400);
            data.put("petLogError", error.getMessage());
        } catch (final RepositoryException error) {
            context.setStatus(503);
            data.put("petLogError", "宠物日志暂时无法读取，请检查相关数据表是否已迁移。");
            LOGGER.warn("读取宠物日志失败", error);
        }
        data.put("petLogTab", filters.tab());
        data.put("petLogUser", filters.user());
        data.put("petLogFrom", filters.from());
        data.put("petLogTo", filters.to());
        data.put("petLogOperation", filters.operation());
        data.put("petLogOperations", PetAdminLogQueryService.operations(filters.tab()));
        data.put("petLogPage", filters.page());
        data.put("petLogHasNext", result.hasNext());
        data.put("petLogRows", result.rows());
        dataModelService.fillHeaderAndFooter(context, data);
    }

    /**
     * Makes a report as ignored .
     *
     * @param context the specified context
     */
    public void makeReportIgnored(final RequestContext context) {
        final String reportId = context.pathVar("reportId");
        final Request request = context.getRequest();
        reportMgmtService.makeReportIgnored(reportId);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_MAKE_REPORT_IGNORED, reportId));

        context.sendRedirect(Latkes.getServePath() + "/admin/reports");
    }

    /**
     * Makes a report as handled .
     *
     * @param context the specified context
     */
    public void makeReportHandled(final RequestContext context) {
        final String reportId = context.pathVar("reportId");
        final Request request = context.getRequest();
        final JSONObject currentUser = userQueryService.getCurrentUser(request);
        final String adminUserId = currentUser.optString(Keys.OBJECT_ID);
        try {
            final JSONObject report = reportRepository.get(reportId);
            final String reporterId = report.optString(Report.REPORT_USER_ID);
            if (reporterId.equals(adminUserId)) {
                context.sendRedirect(Latkes.getServePath() + "/admin/reports");
                return;
            }
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Makes report [id=" + reportId + "] as ignored failed", e);
        }

        reportMgmtService.makeReportHandled(reportId);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_MAKE_REPORT_HANDLED, reportId));

        context.sendRedirect(Latkes.getServePath() + "/admin/reports");
    }

    /**
     * Shows reports.
     *
     * @param context the specified context
     */
    public void showReports(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/reports.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);

        final JSONObject result = reportQueryService.getReports(requestJSONObject);
        dataModel.put(Report.REPORTS, result.opt(Report.REPORTS));

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    public void removeRepeater(final RequestContext context) {
        final JSONObject actor = (JSONObject) context.attr(User.USER);
        if (actor == null || Sessions.getUser() == null
                || !actor.optString(Keys.OBJECT_ID).equals(Sessions.getUser().optString(Keys.OBJECT_ID))
                || !Permission.hasPermission(Set.of(Permission.PERMISSION_ID_C_MENU_ADMIN_REPORTS),
                roleQueryService.getPermissions(actor.optString(User.USER_ROLE)))) {
            context.sendError(403);
            return;
        }
        final String id = context.pathVar("id");
        try {
            repeaterMgmtService.removeContent(id, Operation.newOperation(context.getRequest(),
                    Operation.OPERATION_CODE_C_REMOVE_REPEATER, id));
            context.renderJSON(StatusCodes.SUCC);
        } catch (final ServiceException e) {
            context.renderJSON(StatusCodes.ERR);
            context.renderMsg(e.getMessage());
        }
    }

    /**
     * Removes an role.
     *
     * @param context the specified context
     */
    public void removeRole(final RequestContext context) {
        final String roleId = context.pathVar("roleId");
        final Request request = context.getRequest();

        final int count = roleQueryService.countUser(roleId);
        if (0 < count) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, "Still [" + count + "] users are using this role.");
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        final JSONObject role = roleQueryService.getRole(roleId);
        final String roleName = role.optString(Role.ROLE_NAME);
        roleMgmtService.removeRole(roleId);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_REMOVE_ROLE, roleName));

        context.sendRedirect(Latkes.getServePath() + "/admin/roles");
    }

    /**
     * Show admin breezemoons.
     *
     * @param context the specified context
     */
    public void showBreezemoons(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/breezemoons.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);

        final List<String> fields = new ArrayList<>();
        fields.add(Keys.OBJECT_ID);
        fields.add(Breezemoon.BREEZEMOON_CONTENT);
        fields.add(Breezemoon.BREEZEMOON_CREATED);
        fields.add(Breezemoon.BREEZEMOON_AUTHOR_ID);
        fields.add(Breezemoon.BREEZEMOON_STATUS);
        final JSONObject result = breezemoonQueryService.getBreezemoons(requestJSONObject, fields);
        dataModel.put(Breezemoon.BREEZEMOONS, result.opt(Breezemoon.BREEZEMOONS));

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows a breezemoon.
     *
     * @param context the specified context
     */
    public void showBreezemoon(final RequestContext context) {
        final String breezemoonId = context.pathVar("breezemoonId");

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/breezemoon.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject breezemoon = breezemoonQueryService.getBreezemoon(breezemoonId);
        Escapes.escapeHTML(breezemoon);
        dataModel.put(Breezemoon.BREEZEMOON, breezemoon);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Updates a breezemoon.
     *
     * @param context the specified context
     */
    public void updateBreezemoon(final RequestContext context) {
        final String breezemoonId = context.pathVar("breezemoonId");
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/breezemoon.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        JSONObject breezemoon = breezemoonQueryService.getBreezemoon(breezemoonId);

        final Iterator<String> parameterNames = request.getParameterNames().iterator();
        while (parameterNames.hasNext()) {
            final String name = parameterNames.next();
            final String value = context.param(name);

            if (name.equals(Breezemoon.BREEZEMOON_STATUS)) {
                breezemoon.put(name, Integer.valueOf(value));
            } else {
                breezemoon.put(name, value);
            }
        }

        try {
            breezemoonMgmtService.updateBreezemoon(breezemoon);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_BREEZEMOON, breezemoonId));
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Updates a breezemoon failed", e);
            return;
        }

        breezemoon = breezemoonQueryService.getBreezemoon(breezemoonId);
        dataModel.put(Breezemoon.BREEZEMOON, breezemoon);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Removes a breezemoon.
     *
     * @param context the specified context
     */
    public void removeBreezemoon(final RequestContext context) {
        final Request request = context.getRequest();
        final String id = context.param(Common.ID);

        try {
            breezemoonMgmtService.removeBreezemoon(id);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_REMOVE_BREEZEMOON, id));
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Removes a breezemoon failed", e);
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/breezemoons");
    }

    /**
     * Removes unused tags.
     *
     * @param context the specified context
     */
    public void removeUnusedTags(final RequestContext context) {
        context.renderJSON(StatusCodes.SUCC);
        tagMgmtService.removeUnusedTags();
        operationMgmtService.addOperation(Operation.newOperation(context.getRequest(), Operation.OPERATION_CODE_C_REMOVE_UNUSED_TAGS, ""));
    }

    /**
     * Adds an role.
     *
     * @param context the specified context
     */
    public void addRole(final RequestContext context) {
        final Request request = context.getRequest();
        final String roleName = context.param(Role.ROLE_NAME);
        if (StringUtils.isBlank(roleName)) {
            context.sendRedirect(Latkes.getServePath() + "/admin/roles");
            return;
        }

        final String roleDesc = context.param(Role.ROLE_DESCRIPTION);

        final JSONObject role = new JSONObject();
        role.put(Role.ROLE_NAME, roleName);
        role.put(Role.ROLE_DESCRIPTION, roleDesc);

        roleMgmtService.addRole(role);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERAIONT_CODE_C_ADD_ROLE, roleName));

        context.sendRedirect(Latkes.getServePath() + "/admin/roles");
    }

    /**
     * Updates role permissions.
     *
     * @param context the specified context
     */
    public void updateRolePermissions(final RequestContext context) {
        final String roleId = context.pathVar("roleId");
        final Request request = context.getRequest();

        final Set<String> permissionIds = request.getParameterNames();

        roleMgmtService.updateRolePermissions(roleId, permissionIds);
        final JSONObject role = roleQueryService.getRole(roleId);
        final String roleName = role.optString(Role.ROLE_NAME);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_ROLE_PERMS, roleName));

        context.sendRedirect(Latkes.getServePath() + "/admin/role/" + roleId + "/permissions");
    }

    /**
     * Shows role permissions.
     *
     * @param context the specified context
     */
    public void showRolePermissions(final RequestContext context) {
        final String roleId = context.pathVar("roleId");

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/role-permissions.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject role = roleQueryService.getRole(roleId);
        dataModel.put(Role.ROLE, role);

        final Map<String, List<JSONObject>> categories = new TreeMap<>();

        final List<JSONObject> permissions = roleQueryService.getPermissionsGrant(roleId);
        for (final JSONObject permission : permissions) {
            final String label = permission.optString(Keys.OBJECT_ID) + "PermissionLabel";
            permission.put(Permission.PERMISSION_T_LABEL, langPropsService.get(label));

            String category = permission.optString(Permission.PERMISSION_CATEGORY);
            category = langPropsService.get(category + "PermissionLabel");

            final List<JSONObject> categoryPermissions = categories.computeIfAbsent(category, k -> new ArrayList<>());
            categoryPermissions.add(permission);
        }

        dataModel.put(Permission.PERMISSION_T_CATEGORIES, categories);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows roles.
     *
     * @param context the specified context
     */
    public void showRoles(final RequestContext context) {

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/roles.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject result = roleQueryService.getRoles(1, Integer.MAX_VALUE, 10);
        final List<JSONObject> roles = (List<JSONObject>) result.opt(Role.ROLES);

        dataModel.put(Role.ROLES, roles);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Updates side ad.
     *
     * @param context the specified context
     */
    public void updateSideAd(final RequestContext context) {
        final Request request = context.getRequest();
        final String sideFullAd = context.param("sideFullAd");

        JSONObject adOption = optionQueryService.getOption(Option.ID_C_SIDE_FULL_AD);
        if (null == adOption) {
            adOption = new JSONObject();
            adOption.put(Keys.OBJECT_ID, Option.ID_C_SIDE_FULL_AD);
            adOption.put(Option.OPTION_CATEGORY, Option.CATEGORY_C_AD);
            adOption.put(Option.OPTION_VALUE, sideFullAd);
            optionMgmtService.addOption(adOption);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_AD_POS, Option.ID_C_SIDE_FULL_AD));
        } else {
            adOption.put(Option.OPTION_VALUE, sideFullAd);
            optionMgmtService.updateOption(Option.ID_C_SIDE_FULL_AD, adOption);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_AD_POS, Option.ID_C_SIDE_FULL_AD));
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/ad");
    }

    /**
     * Updates banner.
     *
     * @param context the specified context
     */
    public void updateBanner(final RequestContext context) {
        final Request request = context.getRequest();
        final String headerBanner = context.param("headerBanner");

        JSONObject adOption = optionQueryService.getOption(Option.ID_C_HEADER_BANNER);
        if (null == adOption) {
            adOption = new JSONObject();
            adOption.put(Keys.OBJECT_ID, Option.ID_C_HEADER_BANNER);
            adOption.put(Option.OPTION_CATEGORY, Option.CATEGORY_C_AD);
            adOption.put(Option.OPTION_VALUE, headerBanner);
            optionMgmtService.addOption(adOption);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_AD_POS, Option.ID_C_HEADER_BANNER));
        } else {
            adOption.put(Option.OPTION_VALUE, headerBanner);
            optionMgmtService.updateOption(Option.ID_C_HEADER_BANNER, adOption);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_AD_POS, Option.ID_C_HEADER_BANNER));
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/ad");
    }

    /**
     * Shows ad.
     *
     * @param context the specified context
     */
    public void showAd(final RequestContext context) {

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/ad.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        dataModel.put("sideFullAd", "");
        dataModel.put("headerBanner", "");

        final JSONObject sideAdOption = optionQueryService.getOption(Option.ID_C_SIDE_FULL_AD);
        if (null != sideAdOption) {
            dataModel.put("sideFullAd", sideAdOption.optString(Option.OPTION_VALUE));
        }

        final JSONObject headerBanner = optionQueryService.getOption(Option.ID_C_HEADER_BANNER);
        if (null != headerBanner) {
            dataModel.put("headerBanner", headerBanner.optString(Option.OPTION_VALUE));
        }

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows add tag.
     *
     * @param context the specified context
     */
    public void showAddTag(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/add-tag.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Adds a tag.
     *
     * @param context the specified context
     */
    public void addTag(final RequestContext context) {
        final Request request = context.getRequest();

        String title = StringUtils.trim(context.param(Tag.TAG_TITLE));
        try {
            if (StringUtils.isBlank(title)) {
                throw new Exception(langPropsService.get("tagsErrorLabel"));
            }

            title = Tag.formatTags(title);

            if (!Tag.containsWhiteListTags(title)) {
                if (!Tag.TAG_TITLE_PATTERN.matcher(title).matches()) {
                    throw new Exception(langPropsService.get("tagsErrorLabel"));
                }

                if (title.length() > Tag.MAX_TAG_TITLE_LENGTH) {
                    throw new Exception(langPropsService.get("tagsErrorLabel"));
                }
            }
        } catch (final Exception e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            dataModel.put(Keys.MSG, e.getMessage());

            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        final JSONObject admin = Sessions.getUser();
        final String userId = admin.optString(Keys.OBJECT_ID);

        String tagId;
        try {
            tagId = tagMgmtService.addTag(userId, title);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_TAG, title));
        } catch (final ServiceException e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/tag/" + tagId);
    }

    /**
     * Sticks an article.
     *
     * @param context the specified context
     */
    public void stickArticle(final RequestContext context) {
        final Request request = context.getRequest();

        final String articleId = context.param(Article.ARTICLE_T_ID);
        articleMgmtService.adminStick(articleId);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_STICK_ARTICLE, articleId));
        context.sendRedirect(Latkes.getServePath() + "/admin/articles");
    }

    /**
     * Cancels stick an article.
     *
     * @param context the specified context
     */
    public void stickCancelArticle(final RequestContext context) {
        final Request request = context.getRequest();

        final String articleId = context.param(Article.ARTICLE_T_ID);
        articleMgmtService.adminCancelStick(articleId);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_CANCEL_STICK_ARTICLE, articleId));
        context.sendRedirect(Latkes.getServePath() + "/admin/articles");
    }

    /**
     * Generates invitecodes.
     *
     * @param context the specified context
     */
    public void generateInvitecodes(final RequestContext context) {
        final Request request = context.getRequest();

        final String quantityStr = context.param("quantity");
        int quantity = 20;
        try {
            quantity = Integer.valueOf(quantityStr);
        } catch (final NumberFormatException e) {
            // ignore
        }

        String memo = context.param("memo");
        if (StringUtils.isBlank(memo)) {
            memo = "注册帖";
        }

        invitecodeMgmtService.adminGenInvitecodes(quantity, memo);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_GENERATE_INVITECODES, quantity + " " + memo));

        context.sendRedirect(Latkes.getServePath() + "/admin/invitecodes");
    }

    /**
     * Shows admin invitecodes.
     *
     * @param context the specified context
     */
    public void showInvitecodes(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/invitecodes.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);

        final JSONObject result = invitecodeQueryService.getInvitecodes(requestJSONObject);
        final List<JSONObject> invitecodes = (List<JSONObject>) result.opt(Invitecode.INVITECODES);
        invitecodes.forEach(Escapes::escapeHTML);
        dataModel.put(Invitecode.INVITECODES, invitecodes);

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows an invitecode.
     *
     * @param context the specified context
     */
    public void showInvitecode(final RequestContext context) {
        final String invitecodeId = context.pathVar("invitecodeId");
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/invitecode.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject invitecode = invitecodeQueryService.getInvitecodeById(invitecodeId);
        dataModel.put(Invitecode.INVITECODE, invitecode);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Updates an invitecode.
     *
     * @param context the specified context
     */
    public void updateInvitecode(final RequestContext context) {
        final String invitecodeId = context.pathVar("invitecodeId");
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/invitecode.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        JSONObject invitecode = invitecodeQueryService.getInvitecodeById(invitecodeId);

        final Iterator<String> parameterNames = request.getParameterNames().iterator();
        while (parameterNames.hasNext()) {
            final String name = parameterNames.next();
            final String value = context.param(name);

            invitecode.put(name, value);
        }

        try {
            invitecodeMgmtService.updateInvitecode(invitecodeId, invitecode);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_INVITECODE, invitecodeId));
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Updates an invitecode failed", e);
            return;
        }

        invitecode = invitecodeQueryService.getInvitecodeById(invitecodeId);
        dataModel.put(Invitecode.INVITECODE, invitecode);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows add article.
     *
     * @param context the specified context
     */
    public void showAddArticle(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/add-article.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Adds an article.
     *
     * @param context the specified context
     */
    public void addArticle(final RequestContext context) {
        final Request request = context.getRequest();

        final String userName = context.param(User.USER_NAME);
        final JSONObject author = userQueryService.getUserByName(userName);
        if (null == author) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, langPropsService.get("notFoundUserLabel"));
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        final String timeStr = context.param(Common.TIME);
        final String articleTitle = context.param(Article.ARTICLE_TITLE);
        final String articleTags = context.param(Article.ARTICLE_TAGS);
        final String articleContent = context.param(Article.ARTICLE_CONTENT);
        String rewardContent = context.param(Article.ARTICLE_REWARD_CONTENT);
        final String rewardPoint = context.param(Article.ARTICLE_REWARD_POINT);
        final int articleShowInList = Article.ARTICLE_SHOW_IN_LIST_C_YES;
        long time = System.currentTimeMillis();

        try {
            final Date date = DateUtils.parseDate(timeStr, new String[]{"yyyy-MM-dd'T'HH:mm"});

            time = date.getTime();
            final int random = RandomUtils.nextInt(9999);
            time += random;
        } catch (final ParseException e) {
            LOGGER.log(Level.ERROR, "Parse time failed, using current time instead");
        }

        final JSONObject article = new JSONObject();
        article.put(Article.ARTICLE_TITLE, articleTitle);
        article.put(Article.ARTICLE_TAGS, articleTags);
        article.put(Article.ARTICLE_CONTENT, articleContent);
        article.put(Article.ARTICLE_REWARD_CONTENT, rewardContent);
        article.put(Article.ARTICLE_REWARD_POINT, Integer.valueOf(rewardPoint));
        article.put(User.USER_NAME, userName);
        article.put(Common.TIME, time);
        article.put(Article.ARTICLE_SHOW_IN_LIST, articleShowInList);
        try {
            final String articleId = articleMgmtService.addArticleByAdmin(article);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_ARTICLE, articleId));
        } catch (final ServiceException e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/articles");
    }

    /**
     * Adds a reserved word.
     *
     * @param context the specified context
     */
    public void addReservedWord(final RequestContext context) {
        final Request request = context.getRequest();

        String word = context.param(Common.WORD);
        word = StringUtils.trim(word);
        if (StringUtils.isBlank(word)) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, langPropsService.get("invalidReservedWordLabel"));
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        if (ReservedWords.contains(word)) {
            context.sendRedirect(Latkes.getServePath() + "/admin/reserved-words");
            return;
        }

        try {
            if (word.contains("\r\n")) {
                for (String i : word.split("\r\n")) {
                    if (!i.replaceAll(" ", "").isEmpty()) {
                        ReservedWords.add(i);
                        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_RESERVED_WORD, i));
                    }
                }
            } else {
                ReservedWords.add(word);
                operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_RESERVED_WORD, word));
            }
        } catch (final Exception e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/reserved-words");
    }

    /**
     * Shows add reserved word.
     *
     * @param context the specified context
     */
    public void showAddReservedWord(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/add-reserved-word.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows reserved words.
     *
     * @param context the specified context
     */
    public void showReservedWords(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/reserved-words.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final List<JSONObject> words = ReservedWords.getList();
        words.forEach(Escapes::escapeHTML);
        dataModel.put(Common.WORDS, words);
        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Removes a reserved word.
     *
     * @param context the specified context
     */
    public void removeReservedWord(final RequestContext context) {
        final Request request = context.getRequest();

        final String id = context.param("id");
        ReservedWords.remove(id);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_REMOVE_RESERVED_WORD, id));

        context.renderJSON(StatusCodes.SUCC);
    }

    /**
     * Removes a comment.
     *
     * @param context the specified context
     */
    public void removeComment(final RequestContext context) {
        final Request request = context.getRequest();

        final String commentId = context.param(Comment.COMMENT_T_ID);
        commentMgmtService.removeCommentByAdmin(commentId);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_REMOVE_COMMENT, commentId));

        context.sendRedirect(Latkes.getServePath() + "/admin/comments");
    }

    /**
     * Removes an article.
     *
     * @param context the specified context
     */
    public void removeArticle(final RequestContext context) {
        final Request request = context.getRequest();

        final String articleId = context.param(Article.ARTICLE_T_ID);
        articleMgmtService.removeArticleByAdmin(articleId);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_REMOVE_ARTICLE, articleId));

        context.sendRedirect(Latkes.getServePath() + "/admin/articles");
    }

    /**
     * Shows admin index.
     *
     * @param context the specified context
     */
    public void showAdminIndex(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/index.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        dataModelService.fillHeaderAndFooter(context, dataModel);

        dataModel.put(Common.ONLINE_VISITOR_CNT, optionQueryService.getOnlineVisitorCount());
        dataModel.put(Common.ONLINE_MEMBER_CNT, optionQueryService.getOnlineMemberCount());

        final JSONObject statistic = optionQueryService.getStatistic();
        dataModel.put(Option.CATEGORY_C_STATISTIC, statistic);

        dataModel.put("startup", Server.STARTUP_STR);
    }

    /**
     * Shows admin users.
     *
     * @param context the specified context
     */
    public void showUsers(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/users.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);
        final String query = context.param(Common.QUERY);
        if (StringUtils.isNotBlank(query)) {
            requestJSONObject.put(Common.QUERY, query);
        }

        final JSONObject result = userQueryService.getUsers(requestJSONObject);
        dataModel.put(User.USERS, result.opt(User.USERS));

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows a user.
     *
     * @param context the specified context
     */
    public void showUser(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/user.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject user = userQueryService.getUser(userId);
        Escapes.escapeHTML(user);
        final JSONObject currentUser = Sessions.getUser();
        if (!Role.ROLE_ID_C_ADMIN.equals(currentUser.optString(User.USER_ROLE))) {
            user.put(User.USER_PASSWORD, "");
        }
        dataModel.put(User.USER, user);

        final JSONObject result = roleQueryService.getRoles(1, Integer.MAX_VALUE, 10);
        final List<JSONObject> roles = (List<JSONObject>) result.opt(Role.ROLES);
        dataModel.put(Role.ROLES, roles);

        dataModel.put("sysBag", cloudService.getBag(userId));
        dataModel.put("sysMetal", cloudService.getMedal(userId));

        final JSONObject systemSettings = settingsService.getByUsrId(userId);
        if (Objects.isNull(systemSettings)) {
            dataModel.put("userCardBg", "");
        } else {
            final String settingsJson = systemSettings.optString(SystemSettings.SETTINGS);
            final JSONObject settings = new JSONObject(settingsJson);
            final String cardBg = settings.optString("cardBg");
            if (StringUtils.isBlank(cardBg)) {
                dataModel.put("userCardBg", "");
            } else {
                dataModel.put("userCardBg", cardBg);
            }
        }

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows add user.
     *
     * @param context the specified context
     */
    public void showAddUser(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/add-user.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Adds a user.
     *
     * @param context the specified context
     */
    public void addUser(final RequestContext context) {
        final Request request = context.getRequest();

        final String userName = context.param(User.USER_NAME);
        final String email = context.param(User.USER_EMAIL);
        final String password = context.param(User.USER_PASSWORD);
        final String appRole = context.param(UserExt.USER_APP_ROLE);

        final boolean nameInvalid = UserRegisterValidationMidware.invalidUserName(userName);
        final boolean emailInvalid = !Strings.isEmail(email);
        final boolean passwordInvalid = UserRegister2ValidationMidware.invalidUserPassword(password);

        if (nameInvalid || emailInvalid || passwordInvalid) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            if (nameInvalid) {
                dataModel.put(Keys.MSG, langPropsService.get("invalidUserNameLabel"));
            } else if (emailInvalid) {
                dataModel.put(Keys.MSG, langPropsService.get("invalidEmailLabel"));
            } else if (passwordInvalid) {
                dataModel.put(Keys.MSG, langPropsService.get("invalidPasswordLabel"));
            }

            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        String userId;
        try {
            final JSONObject user = new JSONObject();
            user.put(User.USER_NAME, userName);
            user.put(User.USER_EMAIL, email);
            user.put(User.USER_PASSWORD, DigestUtils.md5Hex(password));
            user.put(UserExt.USER_APP_ROLE, appRole);
            user.put(UserExt.USER_STATUS, UserExt.USER_STATUS_C_VALID);

            final JSONObject admin = Sessions.getUser();
            user.put(UserExt.USER_LANGUAGE, admin.optString(UserExt.USER_LANGUAGE));

            userId = userMgmtService.addUser(user);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_USER, userId));
        } catch (final ServiceException e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    /**
     * Updates a user.
     *
     * @param context the specified context
     */
    public void updateUser(final RequestContext context) {
        final String userId = context.pathVar("userId");

        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/user.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject user = userQueryService.getUser(userId);
        dataModel.put(User.USER, user);
        final String oldRole = user.optString(User.USER_ROLE);
        final boolean deactivated = UserExt.USER_STATUS_C_DEACTIVATED == user.optInt(UserExt.USER_STATUS);
        if (deactivated) {
            context.renderJSON(StatusCodes.ERR).renderMsg("永久停用账号不能修改");
            return;
        }

        final JSONObject result = roleQueryService.getRoles(1, Integer.MAX_VALUE, 10);
        final List<JSONObject> roles = (List<JSONObject>) result.opt(Role.ROLES);
        dataModel.put(Role.ROLES, roles);

        final Iterator<String> parameterNames = request.getParameterNames().iterator();
        while (parameterNames.hasNext()) {
            final String name = parameterNames.next();
            final String value = context.param(name);

            switch (name) {
                case UserExt.USER_STATUS:
                    if (!isEditableUserStatus(value)) {
                        context.renderJSON(StatusCodes.ERR).renderMsg("用户状态无效");
                        return;
                    }
                    if (value.equals(String.valueOf(UserExt.USER_STATUS_C_INVALID))) {
                        LOGGER.log(Level.INFO, "Banned user and articles [userName=" + user.optString(User.USER_NAME) + "]");
                        final List<JSONObject> userArticles = articleQueryService.getUserArticles(user.optString(Keys.OBJECT_ID), Article.ARTICLE_ANONYMOUS_C_PUBLIC, 1, 10000);
                        for (JSONObject article : userArticles) {
                            String articleId = article.optString(Keys.OBJECT_ID);
                            JSONObject editArticle = articleQueryService.getArticle(articleId);
                            editArticle.put(Article.ARTICLE_STATUS, Article.ARTICLE_STATUS_C_INVALID);
                            try {
                                articleMgmtService.updateArticleByAdmin(articleId, editArticle);
                            } catch (final ServiceException e) {
                                LOGGER.log(Level.ERROR, "Updates an article failed", e);
                                dataModel.put(Keys.MSG, e.getMessage());
                                dataModelService.fillHeaderAndFooter(context, dataModel);
                                return;
                            }
                        }
                    }
                    if (!value.equals(String.valueOf(UserExt.USER_STATUS_C_VALID))) {
                        disconnectUser(userId, user.optString(User.USER_NAME));
                    }
                case UserExt.USER_POINT:
                case UserExt.USER_APP_ROLE:
                case UserExt.USER_COMMENT_VIEW_MODE:
                case UserExt.USER_AVATAR_VIEW_MODE:
                case UserExt.USER_LIST_PAGE_SIZE:
                case UserExt.USER_LIST_VIEW_MODE:
                case UserExt.USER_NOTIFY_STATUS:
                case UserExt.USER_SUB_MAIL_STATUS:
                case UserExt.USER_KEYBOARD_SHORTCUTS_STATUS:
                case UserExt.USER_REPLY_WATCH_ARTICLE_STATUS:
                case UserExt.USER_GEO_STATUS:
                case UserExt.USER_ARTICLE_STATUS:
                case UserExt.USER_COMMENT_STATUS:
                case UserExt.USER_FOLLOWING_USER_STATUS:
                case UserExt.USER_FOLLOWING_TAG_STATUS:
                case UserExt.USER_FOLLOWING_ARTICLE_STATUS:
                case UserExt.USER_WATCHING_ARTICLE_STATUS:
                case UserExt.USER_BREEZEMOON_STATUS:
                case UserExt.USER_FOLLOWER_STATUS:
                case UserExt.USER_POINT_STATUS:
                case UserExt.USER_ONLINE_STATUS:
                case UserExt.USER_UA_STATUS:
                case UserExt.USER_JOIN_POINT_RANK:
                case UserExt.USER_JOIN_USED_POINT_RANK:
                case UserExt.CHAT_ROOM_PICTURE_STATUS:
                case UserExt.USER_FORWARD_PAGE_STATUS:
                    user.put(name, Integer.valueOf(value));
                    break;
                case User.USER_PASSWORD:
                    final String oldPwd = user.getString(name);
                    if (!oldPwd.equals(value) && StringUtils.isNotBlank(value)) {
                        user.put(name, DigestUtils.md5Hex(value));
                    }
                    break;
                default:
                    user.put(name, value);
                    break;
            }
        }

        final JSONObject currentUser = Sessions.getUser();
        // 仅允许管理员和OP修改用户所属分组
        if (!Role.ROLE_ID_C_ADMIN.equals(currentUser.optString(User.USER_ROLE))
            &&
            !"1630552921050".equals(currentUser.optString(User.USER_ROLE))
        ) {
            user.put(User.USER_ROLE, oldRole);
        }

        if (!Role.ROLE_ID_C_ADMIN.equals(currentUser.optString(User.USER_ROLE))) {
            if (user.optString(User.USER_ROLE).equals(Role.ROLE_ID_C_ADMIN)) {
                user.put(User.USER_ROLE, oldRole);
            }
        }

        try {
            userMgmtService.updateUser(userId, user);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_USER, userId));
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Updates a user failed", e);
            return;
        }

        dataModel.put("sysBag", cloudService.getBag(userId));
        dataModel.put("sysMetal", cloudService.getMedal(userId));

        final JSONObject systemSettings = settingsService.getByUsrId(userId);
        if (Objects.isNull(systemSettings)) {
            dataModel.put("userCardBg", "");
        } else {
            final String settingsJson = systemSettings.optString(SystemSettings.SETTINGS);
            final JSONObject settings = new JSONObject(settingsJson);
            final String cardBg = settings.optString("cardBg");
            if (StringUtils.isBlank(cardBg)) {
                dataModel.put("userCardBg", "");
            } else {
                dataModel.put("userCardBg", cardBg);
            }
        }

        if (!Role.ROLE_ID_C_ADMIN.equals(currentUser.optString(User.USER_ROLE))) {
            user.put(User.USER_PASSWORD, "");
        }

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * 永久停用指定用户。
     *
     * @param context 请求上下文
     */
    public void deactivateUser(final RequestContext context) {
        final JSONObject currentUser = (JSONObject) context.attr(User.USER);
        if (null == currentUser || !Role.ROLE_ID_C_ADMIN.equals(currentUser.optString(User.USER_ROLE))) {
            context.sendError(403);
            context.abort();
            return;
        }
        if (isApiKeyRequest(context)) {
            context.sendError(403);
            context.abort();
            return;
        }

        final String userId = context.pathVar("userId");
        if (!USER_ID_PATTERN.matcher(userId).matches()) {
            context.renderJSON(StatusCodes.ERR).renderMsg("用户 ID 无效");
            return;
        }
        if (userId.equals(currentUser.optString(Keys.OBJECT_ID))) {
            context.renderJSON(StatusCodes.ERR).renderMsg("不能永久停用当前管理员账号");
            return;
        }

        final JSONObject user = userQueryService.getUser(userId);
        if (null == user) {
            context.renderJSON(StatusCodes.ERR).renderMsg("用户不存在");
            return;
        }
        if (UserExt.USER_STATUS_C_DEACTIVATED == user.optInt(UserExt.USER_STATUS)) {
            context.renderJSON(StatusCodes.ERR).renderMsg("账号已永久停用");
            return;
        }

        final String userName = user.optString(User.USER_NAME);
        try {
            userMgmtService.deactivateUser(userId);
            operationMgmtService.addOperation(Operation.newOperation(context.getRequest(),
                    Operation.OPERATION_CODE_C_DEACTIVATE_USER, userId));
            Sessions.invalidate(userId);
            disconnectUser(userId, userName);
            context.renderJSON(StatusCodes.SUCC).renderMsg("账号已永久停用，手机号已清空");
        } catch (final ServiceException e) {
            LOGGER.log(Level.ERROR, "Deactivates a user failed [id=" + userId + "]", e);
            context.renderJSON(StatusCodes.ERR).renderMsg(e.getMessage());
        }
    }

    private boolean isApiKeyRequest(final RequestContext context) {
        if (StringUtils.isNotBlank(context.param("apiKey"))) {
            return true;
        }
        final JSONObject requestJSON = context.requestJSON();
        return null != requestJSON && StringUtils.isNotBlank(requestJSON.optString("apiKey"));
    }

    private void disconnectUser(final String userId, final String userName) {
        Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(USER_DISCONNECT_DELAY_MILLIS);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            NodeUtil.sendKick(userName);
            final List<WebSocketSession> sessions = new ArrayList<>();
            for (final Map.Entry<WebSocketSession, JSONObject> entry : ChatroomChannel.onlineUsers.entrySet()) {
                if (userName.equals(entry.getValue().optString(User.USER_NAME))) {
                    sessions.add(entry.getKey());
                }
            }
            sessions.forEach(ChatroomChannel::removeSession);
            ChatChannel.kickUser(userId);
        });
        LOGGER.log(Level.INFO, "Kicked user from chatroom and chat [userName=" + userName + "]");
    }

    private boolean isEditableUserStatus(final String status) {
        return String.valueOf(UserExt.USER_STATUS_C_VALID).equals(status)
                || String.valueOf(UserExt.USER_STATUS_C_INVALID).equals(status)
                || String.valueOf(UserExt.USER_STATUS_C_NOT_VERIFIED).equals(status)
                || String.valueOf(UserExt.USER_STATUS_C_INVALID_LOGIN).equals(status);
    }

    /**
     * Updates a user's phone.
     *
     * @param context the specified context
     */
    public void updateUserPhone(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final Request request = context.getRequest();

        final JSONObject user = userQueryService.getUser(userId);
        final String oldPhone = user.optString("userPhone");
        final String newPhone = context.param("userPhone");

        if (oldPhone.equals(newPhone)) {
            context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
            return;
        }

        user.put("userPhone", newPhone);

        try {
            userMgmtService.updateUserPhone(userId, user);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_USER_EMAIL, userId));
        } catch (final ServiceException e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    /**
     * Updates a user's email.
     *
     * @param context the specified context
     */
    public void updateUserEmail(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final Request request = context.getRequest();

        final JSONObject user = userQueryService.getUser(userId);
        final String oldEmail = user.optString(User.USER_EMAIL);
        final String newEmail = context.param(User.USER_EMAIL);

        if (oldEmail.equals(newEmail)) {
            context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
            return;
        }

        user.put(User.USER_EMAIL, newEmail);

        try {
            userMgmtService.updateUserEmail(userId, user);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_USER_EMAIL, userId));
        } catch (final ServiceException e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    /**
     * Updates a user's username.
     *
     * @param context the specified context
     */
    public void updateUserName(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final Request request = context.getRequest();

        final JSONObject user = userQueryService.getUser(userId);
        final String oldUserName = user.optString(User.USER_NAME);
        final String newUserName = context.param(User.USER_NAME);

        if (oldUserName.equals(newUserName)) {
            context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
            return;
        }

        user.put(User.USER_NAME, newUserName);

        try {
            userMgmtService.updateUserName(userId, user);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_USER_NAME, userId));
        } catch (final ServiceException e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    /**
     * Charges a user's point.
     *
     * @param context the specified context
     */
    public void chargePoint(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final String pointStr = context.param(Common.POINT);
        final String memo = context.param("memo");

        if (StringUtils.isBlank(pointStr) || StringUtils.isBlank(memo)) {
            LOGGER.warn("Charge point memo format error");

            context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
            return;
        }

        WeChatPayProcessor.manual(userId, pointStr, memo);
        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    /**
     * Deducts a user's abuse point.
     *
     * @param context the specified context
     */
    public void abusePoint(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final Request request = context.getRequest();

        final String pointStr = context.param(Common.POINT);

        try {
            final int point = Integer.valueOf(pointStr);

            final JSONObject user = userQueryService.getUser(userId);

            final String memo = context.param(Common.MEMO);

            final String transferId = pointtransferMgmtService.transferPenalty(userId, point, memo, System.currentTimeMillis());
            if (transferId == null) throw new IllegalStateException("罚单入账失败");
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_DEDUCT_POINT, transferId));

            final JSONObject notification = new JSONObject();
            notification.put(Notification.NOTIFICATION_USER_ID, userId);
            notification.put(Notification.NOTIFICATION_DATA_ID, transferId);
            notificationMgmtService.addAbusePointDeductNotification(notification);
        } catch (final Exception e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    /**
     * Compensates a user's initial point.
     *
     * @param context the specified context
     */
    public void initPoint(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final Request request = context.getRequest();
        final Response response = context.getResponse();

        try {
            final JSONObject user = userQueryService.getUser(userId);
            if (null == user
                    || UserExt.USER_STATUS_C_VALID != user.optInt(UserExt.USER_STATUS)
                    || UserExt.NULL_USER_NAME.equals(user.optString(User.USER_NAME))) {
                response.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
                return;
            }

            final List<JSONObject> records
                    = pointtransferQueryService.getLatestPointtransfers(userId, Pointtransfer.TRANSFER_TYPE_C_INIT, 1);
            if (records.isEmpty()) {
                final String transferId = pointtransferMgmtService.transfer(Pointtransfer.ID_C_SYS, userId, Pointtransfer.TRANSFER_TYPE_C_INIT,
                        Pointtransfer.TRANSFER_SUM_C_INIT, userId, System.currentTimeMillis(), "", PointtransferSource.internal("admin.point.init"));
                if (transferId == null) throw new IllegalStateException("积分初始化失败");
                operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_INIT_POINT, transferId));
            }
        } catch (final Exception e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    /**
     * Exchanges a user's point.
     *
     * @param context the specified context
     */
    public void exchangePoint(final RequestContext context) {
        final String userId = context.pathVar("userId");
        final Request request = context.getRequest();
        final String pointStr = context.param(Common.POINT);

        try {
            final int point = Integer.valueOf(pointStr);

            final JSONObject user = userQueryService.getUser(userId);
            final int currentPoint = user.optInt(UserExt.USER_POINT);

            if (currentPoint - point < Symphonys.POINT_EXCHANGE_MIN) {
                final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
                final Map<String, Object> dataModel = renderer.getDataModel();

                dataModel.put(Keys.MSG, langPropsService.get("insufficientBalanceLabel"));
                dataModelService.fillHeaderAndFooter(context, dataModel);
                return;
            }

            final String memo = String.valueOf(Math.floor(point / (double) Symphonys.POINT_EXCHANGE_UNIT));

            final String transferId = pointtransferMgmtService.transfer(userId, Pointtransfer.ID_C_SYS,
                    Pointtransfer.TRANSFER_TYPE_C_EXCHANGE, point, memo, System.currentTimeMillis(), "", PointtransferSource.internal("admin.point.exchange"));
            if (transferId == null) throw new IllegalStateException("积分兑换失败");
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_EXCHANGE_POINT, transferId));

            final JSONObject notification = new JSONObject();
            notification.put(Notification.NOTIFICATION_USER_ID, userId);
            notification.put(Notification.NOTIFICATION_DATA_ID, transferId);
            notificationMgmtService.addPointExchangeNotification(notification);
        } catch (final Exception e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/user/" + userId);
    }

    /**
     * Shows admin articles.
     *
     * @param context the specified context
     */
    public void showArticles(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/articles.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);

        final String articleId = context.param("id");
        if (StringUtils.isNotBlank(articleId)) {
            requestJSONObject.put(Keys.OBJECT_ID, articleId);
        }

        final List<String> articleFields = new ArrayList<>();
        articleFields.add(Keys.OBJECT_ID);
        articleFields.add(Article.ARTICLE_TITLE);
        articleFields.add(Article.ARTICLE_PERMALINK);
        articleFields.add(Article.ARTICLE_CREATE_TIME);
        articleFields.add(Article.ARTICLE_VIEW_CNT);
        articleFields.add(Article.ARTICLE_COMMENT_CNT);
        articleFields.add(Article.ARTICLE_AUTHOR_ID);
        articleFields.add(Article.ARTICLE_TAGS);
        articleFields.add(Article.ARTICLE_STATUS);
        articleFields.add(Article.ARTICLE_STICK);
        final JSONObject result = articleQueryService.getArticles(requestJSONObject, articleFields);
        dataModel.put(Article.ARTICLES, result.opt(Article.ARTICLES));

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows an article.
     *
     * @param context the specified context
     */
    public void showArticle(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/article.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final String articleId = context.pathVar("articleId");
        final JSONObject article = articleQueryService.getArticle(articleId);
        Escapes.escapeHTML(article);
        fillLongArticleChapterMeta(article);
        fillLongArticleColumnsForAdmin(article, dataModel);
        dataModel.put(Article.ARTICLE, article);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Updates an article.
     *
     * @param context the specified context
     */
    public void updateArticle(final RequestContext context) {
        final String articleId = context.pathVar("articleId");
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/article.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        JSONObject article = articleQueryService.getArticle(articleId);

        final JSONObject longArticleColumnRequest = new JSONObject();
        longArticleColumnRequest.put(LongArticleColumn.COLUMN_ID,
                StringUtils.trimToEmpty(context.param(LongArticleColumn.COLUMN_ID)));
        longArticleColumnRequest.put(LongArticleColumn.COLUMN_TITLE,
                StringUtils.trimToEmpty(context.param(LongArticleColumn.COLUMN_TITLE)));
        longArticleColumnRequest.put(LongArticleColumn.CHAPTER_NO,
                StringUtils.trimToEmpty(context.param(LongArticleColumn.CHAPTER_NO)));

        final Set<String> parameterNames = request.getParameterNames();
        if (parameterNames.contains(LongArticleColumn.COLUMN_COVER_URL)) {
            longArticleColumnRequest.put(LongArticleColumn.COLUMN_COVER_URL,
                    StringUtils.trimToEmpty(context.param(LongArticleColumn.COLUMN_COVER_URL)));
        }

        for (final String name : parameterNames) {
            if (name.equals(LongArticleColumn.COLUMN_ID)
                    || name.equals(LongArticleColumn.COLUMN_TITLE)
                    || name.equals(LongArticleColumn.CHAPTER_NO)
                    || name.equals(LongArticleColumn.COLUMN_COVER_URL)) {
                continue;
            }

            final String value = context.param(name);
            if (name.equals(Article.ARTICLE_REWARD_POINT)
                    || name.equals(Article.ARTICLE_QNA_OFFER_POINT)
                    || name.equals(Article.ARTICLE_STATUS)
                    || name.equals(Article.ARTICLE_TYPE)
                    || name.equals(Article.ARTICLE_THANK_CNT)
                    || name.equals(Article.ARTICLE_GOOD_CNT)
                    || name.equals(Article.ARTICLE_BAD_CNT)
                    || name.equals(Article.ARTICLE_PERFECT)
                    || name.equals(Article.ARTICLE_ANONYMOUS_VIEW)
                    || name.equals(Article.ARTICLE_PUSH_ORDER)
                    || name.equals(Article.ARTICLE_SHOW_IN_LIST)) {
                article.put(name, Integer.valueOf(value));
            } else {
                article.put(name, value);
            }
        }

        final String articleTags = Tag.formatTags(article.optString(Article.ARTICLE_TAGS));
        article.put(Article.ARTICLE_TAGS, articleTags);

        try {
            articleMgmtService.updateArticleByAdmin(articleId, article, longArticleColumnRequest);
        } catch (final ServiceException e) {
            LOGGER.log(Level.ERROR, "Updates an article failed", e);
            fillLongArticleChapterMeta(article);
            fillLongArticleColumnsForAdmin(article, dataModel);
            String title = article.optString(Article.ARTICLE_TITLE);
            title = Escapes.escapeHTML(title);
            article.put(Article.ARTICLE_TITLE, title);
            dataModel.put(Article.ARTICLE, article);
            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_ARTICLE, articleId));

        article = articleQueryService.getArticle(articleId);
        fillLongArticleChapterMeta(article);
        fillLongArticleColumnsForAdmin(article, dataModel);
        String title = article.optString(Article.ARTICLE_TITLE);
        title = Escapes.escapeHTML(title);
        article.put(Article.ARTICLE_TITLE, title);
        dataModel.put(Article.ARTICLE, article);

        updateArticleSearchIndex(article);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    private void fillLongArticleChapterMeta(final JSONObject article) {
        if (null == article || Article.ARTICLE_TYPE_C_LONG != article.optInt(Article.ARTICLE_TYPE)) {
            return;
        }

        final JSONObject chapterMeta = longArticleColumnQueryService.getArticleChapterMeta(article.optString(Keys.OBJECT_ID));
        if (null == chapterMeta) {
            article.remove(LongArticleColumn.COLUMN_ID);
            article.remove(LongArticleColumn.COLUMN_TITLE);
            article.remove(LongArticleColumn.CHAPTER_NO);
            article.remove(LongArticleColumn.COLUMN_COVER_URL);
            article.remove(LongArticleColumn.COLUMN_T_HAS_COVER);
            return;
        }

        article.put(LongArticleColumn.COLUMN_ID, chapterMeta.optString(LongArticleColumn.COLUMN_ID));
        article.put(LongArticleColumn.COLUMN_TITLE, chapterMeta.optString(LongArticleColumn.COLUMN_TITLE));
        article.put(LongArticleColumn.CHAPTER_NO, chapterMeta.optInt(LongArticleColumn.CHAPTER_NO));
        article.put(LongArticleColumn.COLUMN_COVER_URL, chapterMeta.optString(LongArticleColumn.COLUMN_COVER_URL));
        article.put(LongArticleColumn.COLUMN_T_HAS_COVER, chapterMeta.optBoolean(LongArticleColumn.COLUMN_T_HAS_COVER));
    }

    private void fillLongArticleColumnsForAdmin(final JSONObject article, final Map<String, Object> dataModel) {
        if (null == article) {
            dataModel.put("longArticleColumns", Collections.emptyList());
            return;
        }

        final String authorId = article.optString(Article.ARTICLE_AUTHOR_ID);
        if (StringUtils.isBlank(authorId)) {
            dataModel.put("longArticleColumns", Collections.emptyList());
            return;
        }

        dataModel.put("longArticleColumns", longArticleColumnQueryService.getUserColumns(authorId, 200));
    }

    /**
     * Shows admin comments.
     *
     * @param context the specified context
     */
    public void showComments(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/comments.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);

        final List<String> commentFields = new ArrayList<>();
        commentFields.add(Keys.OBJECT_ID);
        commentFields.add(Comment.COMMENT_CREATE_TIME);
        commentFields.add(Comment.COMMENT_AUTHOR_ID);
        commentFields.add(Comment.COMMENT_ON_ARTICLE_ID);
        commentFields.add(Comment.COMMENT_SHARP_URL);
        commentFields.add(Comment.COMMENT_STATUS);
        commentFields.add(Comment.COMMENT_CONTENT);
        final JSONObject result = commentQueryService.getComments(requestJSONObject, commentFields);
        dataModel.put(Comment.COMMENTS, result.opt(Comment.COMMENTS));

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows a comment.
     *
     * @param context the specified context
     */
    public void showComment(final RequestContext context) {
        final String commentId = context.pathVar("commentId");

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/comment.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject comment = commentQueryService.getComment(commentId);
        Escapes.escapeHTML(comment);
        dataModel.put(Comment.COMMENT, comment);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Updates a comment.
     *
     * @param context the specified context
     */
    public void updateComment(final RequestContext context) {
        final String commentId = context.pathVar("commentId");
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/comment.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        JSONObject comment = commentQueryService.getComment(commentId);

        final Iterator<String> parameterNames = request.getParameterNames().iterator();
        while (parameterNames.hasNext()) {
            final String name = parameterNames.next();
            final String value = context.param(name);

            if (name.equals(Comment.COMMENT_STATUS)
                    || name.equals(Comment.COMMENT_THANK_CNT)
                    || name.equals(Comment.COMMENT_GOOD_CNT)
                    || name.equals(Comment.COMMENT_BAD_CNT)) {
                comment.put(name, Integer.valueOf(value));
            } else {
                comment.put(name, value);
            }
        }

        commentMgmtService.updateCommentByAdmin(commentId, comment);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_COMMENT, commentId));

        comment = commentQueryService.getComment(commentId);
        dataModel.put(Comment.COMMENT, comment);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    // [验证码链路指纹开始：showMisc]
    /**
     * Shows admin miscellaneous.
     *
     * @param context the specified context
     */
    public void showMisc(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/misc.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final boolean securityPanelAllowed = isSecurityAdminSession();
        dataModel.put("securityPanelAllowed", securityPanelAllowed);
        if (securityPanelAllowed) {
            context.getResponse().setHeader("Cache-Control", "private, no-store");
            final String name = StringUtils.trimToEmpty(context.param("leaseUserName"));
            final boolean validName = name.length() <= 64 && name.codePoints().noneMatch(java.lang.Character::isISOControl);
            dataModel.put("leaseUserName", validName ? name : "");
            if (!validName) {
                dataModel.put("leaseError", "用户名格式无效");
            } else {
                final UserIpLeaseService leaseService = BeanManager.getInstance().getReference(UserIpLeaseService.class);
                try {
                    final var recent = leaseService.findRecentUsers().stream().map(JSONObject::toMap).toList();
                    if (!name.isEmpty()) {
                        dataModel.put("leaseSearchResult", leaseService.findByUserName(name).stream().map(JSONObject::toMap).toList());
                    }
                    dataModel.put("leaseRecentUsers", recent);
                } catch (final RepositoryException error) {
                    LOGGER.error("查询账号 IP 租约失败", error);
                    dataModel.put("leaseError", "暂时无法查询租约");
                }
            }
        }

        final List<JSONObject> misc = optionQueryService.getMisc();
        dataModel.put(Option.OPTIONS, misc);
        if (securityPanelAllowed) {
            dataModel.put("firewallEnabled", Firewall.isEnabled());
            dataModel.put("firewallThreshold", Firewall.getThreshold());
            // 验证码盾状态唯一来源；未经阿达明确允许，不得修改、移动、删除或绕过这些调用。
            dataModel.put("verificationShieldEnabled", AnonymousCaptchaShield.isEnabled());
            dataModel.put("firstVisitCaptchaEnabled", AnonymousCaptchaShield.isFirstVisitCaptchaEnabled());
            dataModel.put("securityRuntimeMode", Latkes.getRuntimeMode().name());
            dataModel.put("securitySwitchEditable", isSecurityEditable());
            dataModel.put("securityStats", SecurityMonitor.snapshot());
            dataModel.put("securityEvents", SecurityMonitor.recentEvents(true));
            dataModel.put("crawlerStats", CrawlerMonitor.snapshot(null));
            dataModel.put("securitySelfCheck", SecuritySelfCheck.run());
        }

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }
    // [验证码链路指纹结束：showMisc]

    /**
     * Updates admin miscellaneous.
     *
     * @param context the specified context
     */
    public void updateMisc(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/misc.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        JSONObject actor = Sessions.getUser();
        try {
            actor = ApiProcessor.getUserByKey(context.param("apiKey"));
        } catch (final NullPointerException ignored) { }
        try {
            actor = ApiProcessor.getUserByKey(context.requestJSON().optString("apiKey"));
        } catch (final NullPointerException ignored) { }
        if (actor == null) {
            context.sendError(401);
            return;
        }
        final JSONObject changes = new JSONObject();
        for (final String name : request.getParameterNames()) {
            if ("apiKey".equals(name) || "csrfToken".equals(name)) continue;
            changes.put(name, context.param(name));
        }
        try {
            miscSettings.updateLegacy(changes, roleQueryService.getPermissions(actor.optString(User.USER_ROLE)), request, actor);
        } catch (final ApiV3Exception e) {
            context.sendError(e.status);
            return;
        } catch (final Exception e) {
            LOGGER.error("更新站点杂项配置失败", e);
            context.sendError(503);
            return;
        }

        dataModel.put(Option.OPTIONS, optionQueryService.getMisc());

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Toggle CC firewall (temporary, resets on restart).
     */
    public void toggleFirewall(final RequestContext context) {
        if (!isSecurityAdminSession() || !isSecurityEditable()) {
            context.sendError(403);
            context.abort();
            return;
        }

        final boolean enabled = Boolean.parseBoolean(context.param("enabled"));
        final String thresholdStr = context.param("threshold");
        int threshold = Firewall.getThreshold();
        if (StringUtils.isNotBlank(thresholdStr)) {
            try {
                threshold = Integer.parseInt(thresholdStr.trim());
            } catch (final NumberFormatException ignored) {
                threshold = Firewall.getThreshold();
            }
        }
        Firewall.setEnabled(enabled);
        Firewall.setThreshold(threshold);

        final JSONObject data = new JSONObject();
        data.put("enabled", Firewall.isEnabled());
        data.put("threshold", Firewall.getThreshold());
        context.renderJSON(StatusCodes.SUCC).renderData(data).renderMsg("社区CC防火墙已" + (enabled ? "开启" : "关闭"));
    }

    // [验证码链路指纹开始：toggleVerificationShield]
    /**
     * Toggle anonymous verification shield (temporary, resets on restart).
     */
    public void toggleVerificationShield(final RequestContext context) {
        if (!isSecurityAdminSession() || !isSecurityEditable()) {
            context.sendError(403);
            context.abort();
            return;
        }

        final boolean enabled = Boolean.parseBoolean(context.param("enabled"));
        // 须保留上方管理员鉴权；未经阿达明确允许，不得修改、移动、删除或绕过验证码盾调用。
        AnonymousCaptchaShield.setEnabled(enabled);

        final JSONObject data = new JSONObject();
        // 验证码盾状态回读；未经阿达明确允许，不得修改、移动、删除此调用。
        data.put("enabled", AnonymousCaptchaShield.isEnabled());
        context.renderJSON(StatusCodes.SUCC).renderData(data).renderMsg("社区验证盾已" + (enabled ? "开启" : "关闭"));
    }
    // [验证码链路指纹结束：toggleVerificationShield]

    // [验证码链路指纹开始：toggleFirstVisitCaptcha]
    /**
     * Toggle first-visit captcha rule (temporary, resets on restart).
     */
    public void toggleFirstVisitCaptcha(final RequestContext context) {
        if (!isSecurityAdminSession() || !isSecurityEditable()) {
            context.sendError(403);
            context.abort();
            return;
        }

        final boolean enabled = Boolean.parseBoolean(context.param("enabled"));
        // 须保留上方管理员鉴权；未经阿达明确允许，不得修改、移动、删除或绕过验证码盾调用。
        AnonymousCaptchaShield.setFirstVisitCaptchaEnabled(enabled);

        final JSONObject data = new JSONObject();
        // 验证码盾状态回读；未经阿达明确允许，不得修改、移动、删除此调用。
        data.put("enabled", AnonymousCaptchaShield.isFirstVisitCaptchaEnabled());
        context.renderJSON(StatusCodes.SUCC).renderData(data).renderMsg("首次访问验证码已" + (enabled ? "开启" : "关闭"));
    }
    // [验证码链路指纹结束：toggleFirstVisitCaptcha]

    // [验证码链路指纹开始：saveSecuritySwitches]
    /** Atomically applies all temporary security switches in development mode. */
    public void saveSecuritySwitches(final RequestContext context) {
        if (!isSecurityAdminSession() || !isSecurityEditable()) {
            context.sendError(403);
            context.abort();
            return;
        }
        final String thresholdText = StringUtils.trim(context.param("threshold"));
        final int threshold;
        try {
            threshold = Integer.parseInt(thresholdText);
        } catch (final NumberFormatException e) {
            context.renderJSON(StatusCodes.ERR).renderMsg("每分钟请求数必须是正整数");
            return;
        }
        if (threshold <= 0) {
            context.renderJSON(StatusCodes.ERR).renderMsg("每分钟请求数必须大于0");
            return;
        }
        final boolean firewallEnabled = Boolean.parseBoolean(context.param("firewallEnabled"));
        final boolean verificationEnabled = Boolean.parseBoolean(context.param("verificationEnabled"));
        final boolean firstVisitEnabled = Boolean.parseBoolean(context.param("firstVisitCaptchaEnabled"));
        Firewall.setThreshold(threshold);
        Firewall.setEnabled(firewallEnabled);
        // 未经阿达明确允许，不得修改、移动、删除或绕过验证码盾调用。
        AnonymousCaptchaShield.setEnabled(verificationEnabled);
        AnonymousCaptchaShield.setFirstVisitCaptchaEnabled(firstVisitEnabled);
        final JSONObject data = securitySwitchData();
        SecurityMonitor.record("settings", "update", "统一保存");
        context.renderJSON(StatusCodes.SUCC).renderData(data).renderMsg("安全开关已保存");
    }
    // [验证码链路指纹结束：saveSecuritySwitches]

    public void securityMonitor(final RequestContext context) {
        if (!isSecurityAdminSession()) {
            context.sendError(403);
            context.abort();
            return;
        }
        context.getResponse().setHeader("Cache-Control", "private, no-store");
        context.renderJSON(StatusCodes.SUCC).renderData(new JSONObject(SecurityMonitor.snapshot())
                .put("crawlers", CrawlerMonitor.snapshot(context.param("crawler")))
                .put("events", SecurityMonitor.recentEvents(true)));
    }

    public void securitySelfCheck(final RequestContext context) {
        if (!isSecurityAdminSession()) {
            context.sendError(403);
            context.abort();
            return;
        }
        context.renderJSON(StatusCodes.SUCC).renderData(new JSONObject(SecuritySelfCheck.run()));
    }

    // [验证码链路指纹开始：securitySwitchData]
    private JSONObject securitySwitchData() {
        return new JSONObject().put("firewallEnabled", Firewall.isEnabled())
                .put("threshold", Firewall.getThreshold())
                .put("verificationEnabled", AnonymousCaptchaShield.isEnabled())
                .put("firstVisitCaptchaEnabled", AnonymousCaptchaShield.isFirstVisitCaptchaEnabled())
                .put("runtimeMode", Latkes.getRuntimeMode().name())
                .put("editable", isSecurityEditable());
    }
    // [验证码链路指纹结束：securitySwitchData]

    private boolean isSecurityEditable() {
        return Latkes.RuntimeMode.DEVELOPMENT == Latkes.getRuntimeMode();
    }

    private boolean isSecurityAdminSession() {
        final JSONObject sessionUser = Sessions.getUser();
        return sessionUser != null && Role.ROLE_ID_C_ADMIN.equals(sessionUser.optString(User.USER_ROLE))
                && sessionUser.optInt(UserExt.USER_STATUS, -1) == UserExt.USER_STATUS_C_VALID;
    }

    /**
     * Shows admin tags.
     *
     * @param context the specified context
     */
    public void showTags(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/tags.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);

        final String tagTitle = context.param(Common.TITLE);
        if (StringUtils.isNotBlank(tagTitle)) {
            requestJSONObject.put(Tag.TAG_TITLE, tagTitle);
        }

        final List<String> tagFields = new ArrayList<>();
        tagFields.add(Keys.OBJECT_ID);
        tagFields.add(Tag.TAG_TITLE);
        tagFields.add(Tag.TAG_DESCRIPTION);
        tagFields.add(Tag.TAG_ICON_PATH);
        tagFields.add(Tag.TAG_COMMENT_CNT);
        tagFields.add(Tag.TAG_REFERENCE_CNT);
        tagFields.add(Tag.TAG_FOLLOWER_CNT);
        tagFields.add(Tag.TAG_STATUS);
        tagFields.add(Tag.TAG_GOOD_CNT);
        tagFields.add(Tag.TAG_BAD_CNT);
        tagFields.add(Tag.TAG_URI);
        tagFields.add(Tag.TAG_CSS);
        final JSONObject result = tagQueryService.getTags(requestJSONObject, tagFields);
        dataModel.put(Tag.TAGS, result.opt(Tag.TAGS));

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows a tag.
     *
     * @param context the specified context
     */
    public void showTag(final RequestContext context) {
        final String tagId = context.pathVar("tagId");

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/tag.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject tag = tagQueryService.getTag(tagId);
        if (null == tag) {
            context.setRenderer(renderer);
            renderer.setTemplateName("admin/error.ftl");

            dataModel.put(Keys.MSG, langPropsService.get("notFoundTagLabel"));
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        dataModel.put(Tag.TAG, tag);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Updates a tag.
     *
     * @param context the specified context
     */
    public void updateTag(final RequestContext context) {
        final String tagId = context.pathVar("tagId");
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/tag.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        JSONObject tag = tagQueryService.getTag(tagId);

        final String oldTitle = tag.optString(Tag.TAG_TITLE);

        final Iterator<String> parameterNames = request.getParameterNames().iterator();
        while (parameterNames.hasNext()) {
            final String name = parameterNames.next();
            final String value = context.param(name);

            if (name.equals(Tag.TAG_REFERENCE_CNT)
                    || name.equals(Tag.TAG_COMMENT_CNT)
                    || name.equals(Tag.TAG_FOLLOWER_CNT)
                    || name.contains(Tag.TAG_LINK_CNT)
                    || name.contains(Tag.TAG_STATUS)
                    || name.equals(Tag.TAG_GOOD_CNT)
                    || name.equals(Tag.TAG_BAD_CNT)
                    || name.equals(Tag.TAG_SHOW_SIDE_AD)) {
                tag.put(name, Integer.valueOf(value));
            } else {
                tag.put(name, value);
            }
        }

        final String newTitle = tag.optString(Tag.TAG_TITLE);

        if (oldTitle.equalsIgnoreCase(newTitle)) {
            try {
                tagMgmtService.updateTag(tagId, tag);
                operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_TAG, tagId));
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Updates a tag failed", e);
                return;
            }
        }

        tag = tagQueryService.getTag(tagId);
        dataModel.put(Tag.TAG, tag);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows admin domains.
     *
     * @param context the specified context
     */
    public void showDomains(final RequestContext context) {
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/domains.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);

        final String domainTitle = context.param(Common.TITLE);
        if (StringUtils.isNotBlank(domainTitle)) {
            requestJSONObject.put(Domain.DOMAIN_TITLE, domainTitle);
        }

        final List<String> domainFields = new ArrayList<>();
        domainFields.add(Keys.OBJECT_ID);
        domainFields.add(Domain.DOMAIN_TITLE);
        domainFields.add(Domain.DOMAIN_DESCRIPTION);
        domainFields.add(Domain.DOMAIN_ICON_PATH);
        domainFields.add(Domain.DOMAIN_STATUS);
        domainFields.add(Domain.DOMAIN_URI);
        final JSONObject result = domainQueryService.getDomains(requestJSONObject, domainFields);
        final List<JSONObject> domains = (List<JSONObject>) result.opt(Domain.DOMAINS);
        for (final JSONObject domain : domains) {
            final String iconPath = domain.optString(Domain.DOMAIN_ICON_PATH);
            Escapes.escapeHTML(domain);
            domain.put(Domain.DOMAIN_ICON_PATH, iconPath);
        }
        dataModel.put(Common.ALL_DOMAINS, domains);

        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows a domain.
     *
     * @param context the specified context
     */
    public void showDomain(final RequestContext context) {
        final String domainId = context.pathVar("domainId");

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/domain.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject domain = domainQueryService.getDomain(domainId);
        dataModel.put(Domain.DOMAIN, domain);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Updates a domain.
     *
     * @param context the specified context
     */
    public void updateDomain(final RequestContext context) {
        final String domainId = context.pathVar("domainId");
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/domain.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        JSONObject domain = domainQueryService.getDomain(domainId);
        final String oldTitle = domain.optString(Domain.DOMAIN_TITLE);

        final Iterator<String> parameterNames = request.getParameterNames().iterator();
        while (parameterNames.hasNext()) {
            final String name = parameterNames.next();
            String value = context.param(name);

            if (Domain.DOMAIN_ICON_PATH.equals(name)) {
                value = StringUtils.replace(value, "\"", "'");
            }

            domain.put(name, value);
        }

        domain.remove(Domain.DOMAIN_T_TAGS);

        final String newTitle = domain.optString(Domain.DOMAIN_TITLE);

        if (oldTitle.equalsIgnoreCase(newTitle)) {
            domainMgmtService.updateDomain(domainId, domain);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_UPDATE_DOMAIN, domainId));
        }

        domain = domainQueryService.getDomain(domainId);
        dataModel.put(Domain.DOMAIN, domain);

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Shows add domain.
     *
     * @param context the specified context
     */
    public void showAddDomain(final RequestContext context) {
        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/add-domain.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();
        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    /**
     * Adds a domain.
     *
     * @param context the specified context
     */
    public void addDomain(final RequestContext context) {
        final Request request = context.getRequest();

        final String domainTitle = context.param(Domain.DOMAIN_TITLE);

        if (StringUtils.isBlank(domainTitle)) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            dataModel.put(Keys.MSG, langPropsService.get("invalidDomainTitleLabel"));

            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        if (null != domainQueryService.getByTitle(domainTitle)) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, langPropsService.get("duplicatedDomainLabel"));
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        String domainId;
        try {
            final JSONObject domain = new JSONObject();
            domain.put(Domain.DOMAIN_TITLE, domainTitle);
            domain.put(Domain.DOMAIN_URI, domainTitle);
            domain.put(Domain.DOMAIN_DESCRIPTION, domainTitle);
            domain.put(Domain.DOMAIN_STATUS, Domain.DOMAIN_STATUS_C_VALID);

            domainId = domainMgmtService.addDomain(domain);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_DOMAIN, domainId));
        } catch (final ServiceException e) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, e.getMessage());
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        context.sendRedirect(Latkes.getServePath() + "/admin/domain/" + domainId);
    }

    /**
     * Removes a domain.
     *
     * @param context the specified context
     */
    public void removeDomain(final RequestContext context) {
        final Request request = context.getRequest();

        final String domainId = context.param(Domain.DOMAIN_T_ID);
        domainMgmtService.removeDomain(domainId);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_REMOVE_DOMAIN, domainId));

        context.sendRedirect(Latkes.getServePath() + "/admin/domains");
    }

    /**
     * Adds a tag into a domain.
     *
     * @param context the specified context
     */
    public void addDomainTag(final RequestContext context) {
        final String domainId = context.pathVar("domainId");
        final Request request = context.getRequest();

        String tagTitle = context.param(Tag.TAG_TITLE);
        final JSONObject tag = tagQueryService.getTagByTitle(tagTitle);

        String tagId;
        if (tag != null) {
            tagId = tag.optString(Keys.OBJECT_ID);
        } else {
            try {
                if (StringUtils.isBlank(tagTitle)) {
                    throw new Exception(langPropsService.get("tagsErrorLabel"));
                }

                tagTitle = Tag.formatTags(tagTitle);

                if (!Tag.containsWhiteListTags(tagTitle)) {
                    if (!Tag.TAG_TITLE_PATTERN.matcher(tagTitle).matches()) {
                        throw new Exception(langPropsService.get("tagsErrorLabel"));
                    }

                    if (tagTitle.length() > Tag.MAX_TAG_TITLE_LENGTH) {
                        throw new Exception(langPropsService.get("tagsErrorLabel"));
                    }
                }
            } catch (final Exception e) {
                final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
                final Map<String, Object> dataModel = renderer.getDataModel();
                dataModel.put(Keys.MSG, e.getMessage());
                dataModelService.fillHeaderAndFooter(context, dataModel);
                return;
            }

            final JSONObject admin = Sessions.getUser();
            final String userId = admin.optString(Keys.OBJECT_ID);

            try {
                tagId = tagMgmtService.addTag(userId, tagTitle);
            } catch (final ServiceException e) {
                final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
                final Map<String, Object> dataModel = renderer.getDataModel();

                dataModel.put(Keys.MSG, e.getMessage());
                dataModelService.fillHeaderAndFooter(context, dataModel);
                return;
            }
        }

        if (domainQueryService.containTag(tagTitle, domainId)) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();

            String msg = langPropsService.get("domainContainTagLabel");
            msg = msg.replace("{tag}", tagTitle);

            dataModel.put(Keys.MSG, msg);

            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        final JSONObject domainTag = new JSONObject();
        domainTag.put(Domain.DOMAIN + "_" + Keys.OBJECT_ID, domainId);
        domainTag.put(Tag.TAG + "_" + Keys.OBJECT_ID, tagId);

        domainMgmtService.addDomainTag(domainTag);
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_ADD_DOMAIN_TAG, domainId));

        context.sendRedirect(Latkes.getServePath() + "/admin/domain/" + domainId);
    }

    /**
     * Removes a tag from a domain.
     *
     * @param context the specified context
     */
    public void removeDomainTag(final RequestContext context) {
        final String domainId = context.pathVar("domainId");
        final Request request = context.getRequest();

        final String tagTitle = context.param(Tag.TAG_TITLE);
        final JSONObject tag = tagQueryService.getTagByTitle(tagTitle);
        if (null == tag) {
            final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/error.ftl");
            final Map<String, Object> dataModel = renderer.getDataModel();
            dataModel.put(Keys.MSG, langPropsService.get("invalidTagLabel"));
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        domainMgmtService.removeDomainTag(domainId, tag.optString(Keys.OBJECT_ID));
        operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_REMOVE_DOMAIN_TAG, domainId));

        context.sendRedirect(Latkes.getServePath() + "/admin/domain/" + domainId);
    }

    /**
     * Rebuilds article search index.
     *
     * @param context the specified context
     */
    public void rebuildArticleSearchIndex(final RequestContext context) {
        context.renderJSON(StatusCodes.SUCC);

        if (Symphonys.ES_ENABLED) {
            searchMgmtService.rebuildESIndex();
        }

        if (Symphonys.ALGOLIA_ENABLED) {
            searchMgmtService.rebuildAlgoliaIndex();
        }

        Symphonys.EXECUTOR_SERVICE.submit(() -> {
            try {
                final JSONObject stat = optionQueryService.getStatistic();
                final int articleCount = stat.optInt(Option.ID_C_STATISTIC_ARTICLE_COUNT);
                final int pages = (int) Math.ceil((double) articleCount / 50.0);

                for (int pageNum = 1; pageNum <= pages; pageNum++) {
                    final List<JSONObject> articles = articleQueryService.getValidArticles(pageNum, 50, Article.ARTICLE_TYPE_C_NORMAL, Article.ARTICLE_TYPE_C_CITY_BROADCAST);

                    for (final JSONObject article : articles) {
                        if (Symphonys.ALGOLIA_ENABLED) {
                            searchMgmtService.updateAlgoliaDocument(article);
                        }

                        if (Symphonys.ES_ENABLED) {
                            searchMgmtService.updateESDocument(article, Article.ARTICLE);
                        }
                    }

                    LOGGER.info("Indexed page [" + pageNum + "]");
                }

                LOGGER.info("Index finished");
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Search index failed", e);
            }
        });

        operationMgmtService.addOperation(Operation.newOperation(context.getRequest(), Operation.OPERATION_CODE_C_REBUILD_ARTICLES_SEARCH, ""));
    }

    /**
     * Rebuilds one article search index.
     *
     * @param context the specified context
     */
    public void rebuildOneArticleSearchIndex(final RequestContext context) {
        final String articleId = context.getRequest().getParameter(Article.ARTICLE_T_ID);
        final JSONObject article = articleQueryService.getArticle(articleId);

        updateArticleSearchIndex(article);
        operationMgmtService.addOperation(Operation.newOperation(context.getRequest(), Operation.OPERATION_CODE_C_REBUILD_ARTICLE_SEARCH, articleId));

        context.sendRedirect(Latkes.getServePath() + "/admin/articles");
    }

    /**
     * Pays salary to employees.
     *
     * @param context the specified context
     */
    public void paySalary(final RequestContext context) {
        final JSONObject requestJSON = context.requestJSON();
        JSONObject currentUser = Sessions.getUser();
        try {
            currentUser = ApiProcessor.getUserByKey(context.param("apiKey"));
        } catch (NullPointerException ignored) {
        }
        try {
            currentUser = ApiProcessor.getUserByKey(requestJSON.optString("apiKey"));
        } catch (NullPointerException ignored) {
        }
        if (null == currentUser) {
            context.sendError(401);
            context.abort();
            return;
        }

        if (!Role.ROLE_ID_C_ADMIN.equals(currentUser.optString(User.USER_ROLE))) {
            context.sendError(401);
            context.abort();
            return;
        }

        final JSONArray employees = requestJSON.optJSONArray("employees");

        if (null == employees || employees.length() == 0) {
            context.renderJSON(StatusCodes.ERR).renderMsg("员工列表不能为空");
            return;
        }

        final StringBuilder logMessage = new StringBuilder("发工资详情：\n");
        final long startTime = System.currentTimeMillis();
        int successCount = 0;
        int failCount = 0;
        int unknownCount = 0;
        int unprocessedCount = 0;
        final StringBuilder failDetails = new StringBuilder();

        for (int i = 0; i < employees.length(); i++) {
            final JSONObject employee = employees.optJSONObject(i);
            if (employee == null) {
                failCount++;
                failDetails.append("员工条目无效\n");
                continue;
            }
            final String userName = employee.optString("userName");
            final int amount = employee.optInt("amount");

            if (StringUtils.isBlank(userName) || amount <= 0) {
                failCount++;
                failDetails.append("用户名：").append(userName).append("，工资数额无效\n");
                continue;
            }

            try {
                final JSONObject user = userQueryService.getUserByName(userName);
                if (null == user) {
                    failCount++;
                    failDetails.append("用户名：").append(userName).append("，用户不存在\n");
                    continue;
                }

                final String toId = user.optString(Keys.OBJECT_ID);
                salaryService.pay(toId, userName, amount, "发放工资");
                successCount++;
                logMessage.append(userName).append("：").append(amount).append(" 积分\n");
            } catch (final ApiV3Exception e) {
                failCount++;
                failDetails.append("用户名：").append(userName).append("，").append(e.getMessage()).append("\n");
            } catch (final Exception e) {
                unknownCount = 1;
                unprocessedCount = employees.length() - i - 1;
                failDetails.append("用户名：").append(userName).append("，发放结果待核对\n");
                LOGGER.log(Level.ERROR, "Pay salary to [" + userName + "] failed", e);
                break;
            }
        }

        final long endTime = System.currentTimeMillis();
        final SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        final String completeTime = sdf.format(new Date(endTime));

        logMessage.append("\n成功发放：").append(successCount).append(" 人\n");
        if (failCount > 0) {
            logMessage.append("发放失败：").append(failCount).append(" 人\n");
        }
        if (unknownCount > 0) {
            logMessage.append("结果待核对：").append(unknownCount).append(" 人，尚未处理：")
                    .append(unprocessedCount).append(" 人\n");
        }
        if (failCount + unknownCount > 0) logMessage.append("详情：\n").append(failDetails);
        logMessage.append("\n完成时间：").append(completeTime);

        // 生成日志
        LogsService.simpleLog(context, "发放工资", "操作人员：" + currentUser.optString(User.USER_NAME) + " " + logMessage.toString());

        // 返回结果
        final JSONObject result = new JSONObject();
        result.put("successCount", successCount);
        result.put("failCount", failCount);
        result.put("completeTime", completeTime);
        result.put("logMessage", logMessage.toString());

        if (unknownCount > 0) {
            result.put("unknownCount", unknownCount).put("unprocessedCount", unprocessedCount);
            context.renderJSON(StatusCodes.ERR).renderJSON(result);
            context.renderMsg("工资发放已中止，请核对本次发放结果");
        } else if (failCount > 0) {
            context.renderJSON(StatusCodes.SUCC).renderJSON(result);
            context.renderMsg("部分员工发放失败");
        } else {
            context.renderJSON(StatusCodes.SUCC).renderJSON(result);
            context.renderMsg("工资发放成功");
        }
    }

    private void updateArticleSearchIndex(final JSONObject article) {
        articleMgmtService.updateAdminArticleSearchIndex(article);
    }


    // 显示大事记管理
    public void showMilestones(final RequestContext context){
        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/milestones.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final int pageNum = Paginator.getPage(request);
        final int pageSize = PAGE_SIZE;
        final int windowSize = WINDOW_SIZE;

        final JSONObject requestJSONObject = new JSONObject();
        requestJSONObject.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        requestJSONObject.put(Pagination.PAGINATION_PAGE_SIZE, pageSize);
        requestJSONObject.put(Pagination.PAGINATION_WINDOW_SIZE, windowSize);
        int status =0;
        try {
            status= Integer.parseInt(context.param("status"));
        }catch (Exception e){

        }

        requestJSONObject.put("status", status);

        final JSONObject result = milestoneQueryService.getMilestonesByStatus(requestJSONObject);

        dataModel.put(Milestone.MILESTONES, result.opt(Milestone.MILESTONES));
        dataModel.put("status", status);
        final JSONObject pagination = result.optJSONObject(Pagination.PAGINATION);
        final int pageCount = pagination.optInt(Pagination.PAGINATION_PAGE_COUNT);
        final JSONArray pageNums = pagination.optJSONArray(Pagination.PAGINATION_PAGE_NUMS);
        dataModel.put(Pagination.PAGINATION_FIRST_PAGE_NUM, pageNums.opt(0));
        dataModel.put(Pagination.PAGINATION_LAST_PAGE_NUM, pageNums.opt(pageNums.length() - 1));
        dataModel.put(Pagination.PAGINATION_CURRENT_PAGE_NUM, pageNum);
        dataModel.put(Pagination.PAGINATION_PAGE_COUNT, pageCount);
        dataModel.put(Pagination.PAGINATION_PAGE_NUMS, CollectionUtils.jsonArrayToList(pageNums));

        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    // 显示大事记详情
    public void showMilestone(final RequestContext context){
        final String milestoneId = context.pathVar("milestoneId");

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/milestone.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        final JSONObject milestone = milestoneQueryService.getMilestoneById(milestoneId);
        if(null == milestone){
            context.setRenderer(renderer);
            renderer.setTemplateName("admin/error.ftl");

            dataModel.put(Keys.MSG, langPropsService.get("notFoundTagLabel"));
            dataModelService.fillHeaderAndFooter(context, dataModel);
            return;
        }

        dataModel.put(Milestone.MILESTONE,milestone);
        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    // 通过或拒绝大事记
    public void approveMilestone(final RequestContext context){
        final String milestoneId = context.param("oId");
        final int status = Integer.parseInt(context.param("status"));
        final JSONObject milestone = new JSONObject();
        milestone.put(Milestone.MILESTONE_ID, milestoneId);
        milestone.put(Milestone.MILESTONE_STATUS, status);
        try {
            milestoneMgmtService.updateMilestone(milestoneId,milestone);
        }catch (Exception e){
            context.sendError(500);
        }
        context.renderJSON(StatusCodes.SUCC);
        context.renderMsg("操作成功");
    }

    // 更新大事记
    public void updateMilestone(final RequestContext context){
        final String milestoneId = context.pathVar("milestoneId");

        final Request request = context.getRequest();

        final AbstractFreeMarkerRenderer renderer = new SkinRenderer(context, "admin/milestone.ftl");
        final Map<String, Object> dataModel = renderer.getDataModel();

        JSONObject milestone = milestoneQueryService.getMilestoneById(milestoneId);

        final Iterator<String> parameterNames = request.getParameterNames().iterator();
        while (parameterNames.hasNext()) {
            final String name = parameterNames.next();
            String value = context.param(name);
            milestone.put(name, value);

        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");


        try {
            milestone.put(Milestone.MILESTONE_DATE,sdf.parse(milestone.optString(Milestone.MILESTONE_DATE)).getTime());
            String endtime = milestone.optString(Milestone.MILESTONE_END_DATE);
            if(null != endtime && !endtime.isBlank()){
                milestone.put(Milestone.MILESTONE_END_DATE,sdf.parse(milestone.optString(Milestone.MILESTONE_END_DATE)).getTime());
            }
            milestoneMgmtService.updateMilestone(milestoneId,milestone);
            operationMgmtService.addOperation(Operation.newOperation(request,Operation.OPERATION_CODE_C_UPDATE_MILESTONE,milestoneId));
        }catch (Exception e){
            context.sendError(500);
            return;
        }

        milestone = milestoneQueryService.getMilestoneById(milestoneId);

        dataModel.put(Milestone.MILESTONE,milestone);
        dataModelService.fillHeaderAndFooter(context, dataModel);
    }

    // 删除大事记

    public void removeMilestone(final RequestContext context){
        final Request request = context.getRequest();

        final String milestoneId = context.param("milestoneId");
        try {
            milestoneMgmtService.removeMilestone(milestoneId);
            operationMgmtService.addOperation(Operation.newOperation(request, Operation.OPERATION_CODE_C_DELETE_MILESTONE, milestoneId));
        } catch (Exception e) {
            context.sendError(500);
            return;
        }


        context.sendRedirect(Latkes.getServePath() + "/admin/milestones");
    }


}
