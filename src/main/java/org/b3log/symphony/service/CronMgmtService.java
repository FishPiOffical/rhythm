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

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Stopwatchs;
import org.b3log.symphony.processor.bot.ChatRoomBot;
import org.b3log.symphony.processor.channel.ChatroomChannel;
import org.b3log.symphony.util.NodeUtil;
import org.b3log.symphony.util.Symphonys;
import org.b3log.symphony.util.Vocation;
import org.b3log.symphony.util.ApiV3Transactions;

import java.util.concurrent.TimeUnit;

/**
 * Cron management service.
 *
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @version 1.0.0.2, Nov 5, 2019
 * @since 3.4.5
 */
@Service
public class CronMgmtService {
    @Inject
    private GrowthRewardService growthRewards;

    /**
     * Logger.
     */
    private static final Logger LOGGER = LogManager.getLogger(CronMgmtService.class);

    /**
     * Article management service.
     */
    @Inject
    private ArticleMgmtService articleMgmtService;

    /**
     * Verifycode management service.
     */
    @Inject
    private VerifycodeMgmtService verifycodeMgmtService;

    /**
     * User query service.
     */
    @Inject
    private UserQueryService userQueryService;

    /**
     * Notification management service.
     */
    @Inject
    private NotificationMgmtService notificationMgmtService;

    /**
     * Notification query service.
     */
    @Inject
    private NotificationQueryService notificationQueryService;

    /**
     * Comment management service.
     */
    @Inject
    private CommentMgmtService commentMgmtService;

    /**
     * Invitecode management service.
     */
    @Inject
    private InvitecodeMgmtService invitecodeMgmtService;

    /**
     * Mail management service.
     */
    @Inject
    private MailMgmtService mailMgmtService;

    @Inject
    private NotificationMailService notificationMail;

    /**
     * User management service.
     */
    @Inject
    private UserMgmtService userMgmtService;

    /**
     * Cache management service.
     */
    @Inject
    private CacheMgmtService cacheMgmtService;

    /**
     * Liveness management service.
     */
    @Inject
    private LivenessMgmtService livenessMgmtService;

    @Inject
    private ArticleQueryService articleQueryService;

    /**
     * Long article read service.
     */
    @Inject
    private LongArticleReadService longArticleReadService;

    @Inject
    private ProfessionAutomationExecutionService professionAutomationExecutionService;

    @Inject
    private ProfessionEffectApplyService professionEffectApplyService;

    @Inject
    private ProfessionLevelMigrationService professionLevelMigrationService;

    @Inject
    private ApiV3PetSeasons petSeasons;

    @Inject
    private CultivationBossTicker cultivationBossTicker;

    @Inject
    private YearbookQueueService yearbookQueue;

    @Inject
    private ApiV3ScheduledArticlePublishService scheduledArticlePublishService;


    /**
     * Start all cron tasks.
     */
    public void start() {
        long delay = 10000;
        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleWithFixedDelay(() -> {
            try {
                notificationMail.sendDue();
            } catch (final RuntimeException failure) {
                LOGGER.warn("邮件提醒调度失败 ({})", failure.getClass().getSimpleName());
            } finally {
                try { ApiV3Transactions.releaseThreadResources(); } finally { Stopwatchs.release(); }
            }
        }, 1, 1, TimeUnit.MINUTES);

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleWithFixedDelay(() -> {
            try {
                yearbookQueue.tick();
            } finally {
                try { ApiV3Transactions.releaseThreadResources(); } finally { Stopwatchs.release(); }
            }
        }, delay, 10_000, TimeUnit.MILLISECONDS);

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleWithFixedDelay(() -> {
            try {
                scheduledArticlePublishService.publishDue();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "定时发帖巡检失败", e);
            } finally {
                try { ApiV3Transactions.releaseThreadResources(); } finally { Stopwatchs.release(); }
            }
        }, delay, 30 * 1000, TimeUnit.MILLISECONDS);

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleWithFixedDelay(() -> {
            try {
                cultivationBossTicker.tick();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "修仙首领巡查失败", e);
            } finally {
                try { ApiV3Transactions.releaseThreadResources(); } finally { Stopwatchs.release(); }
            }
        }, delay, CultivationWorld.BOSS_TURN_MS, TimeUnit.MILLISECONDS);

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleWithFixedDelay(() -> {
            try {
                petSeasons.settle();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "宠物乱斗赛季结算失败", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleWithFixedDelay(() -> {
            try {
                growthRewards.tick();
            } catch (final Exception e) {
                LOGGER.error("成长任务结算调度失败", e);
            } finally {
                try { ApiV3Transactions.releaseThreadResources(); } finally { Stopwatchs.release(); }
            }
        }, delay, 15_000, TimeUnit.MILLISECONDS);

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                ChatRoomBot.nightDisableCheck();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                ChatroomChannel.sendOnlineMsg();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 30 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                livenessMgmtService.checkLiveness();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                livenessMgmtService.autoCheckin();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                if (!Vocation.refresh()) {
                    Vocation.refresh();
                }
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Get vocation data failed");
            } finally {
                Stopwatchs.release();
            }
        }, delay, 30 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                articleMgmtService.expireStick();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                verifycodeMgmtService.sendEmailVerifycode();
                verifycodeMgmtService.removeExpiredVerifycodes();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 5 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;


        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                cacheMgmtService.refreshIndexCache();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                articleQueryService.refreshHotArticlesCache();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 5 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                cacheMgmtService.refreshCache();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 5 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                invitecodeMgmtService.expireInvitecodes();
                // mailMgmtService.sendWeeklyNewsletter();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 5 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                userMgmtService.resetUnverifiedUsers();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 2 * 60 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                //ChatRoomBot.notice();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 15 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        /*Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                AlipayProcessor.checkTrades();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;*/

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                ChatRoomBot.refreshSiGuo();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                Thread.startVirtualThread(() -> {
                    NodeUtil.init();
                    NodeUtil.initOnline();
                });
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 1 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                longArticleReadService.settleAll();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes cron failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 6 * 60 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                professionAutomationExecutionService.processPendingEvents();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes profession automation failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                professionLevelMigrationService.migratePending();
                professionEffectApplyService.applyPending();
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Applies profession effects failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;

        // 清理防火墙计数过期桶，避免 Map/BANNED 长期膨胀
        Symphonys.SCHEDULED_EXECUTOR_SERVICE.scheduleAtFixedRate(() -> {
            try {
                final long bucket = System.currentTimeMillis() / TimeUnit.MINUTES.toMillis(1);
                org.b3log.symphony.util.Firewall.cleanupOldBuckets(bucket);
            } catch (final Exception e) {
                LOGGER.log(Level.ERROR, "Executes firewall cleanup failed", e);
            } finally {
                Stopwatchs.release();
            }
        }, delay, 5 * 60 * 1000, TimeUnit.MILLISECONDS);
        delay += 2000;
    }

    /**
     * Stop all cron tasks.
     */
    public void stop() {
        Symphonys.SCHEDULED_EXECUTOR_SERVICE.shutdown();
    }
}
