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

import org.apache.logging.log4j.LogManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.CommunityFund;
import org.b3log.symphony.model.GrowthReward;
import org.b3log.symphony.model.LimitedAppearance;
import org.b3log.symphony.model.Permission;
import org.b3log.symphony.model.Pointtransfer;
import org.b3log.symphony.model.Role;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.ArticleRepository;
import org.b3log.symphony.repository.CommentRepository;
import org.b3log.symphony.repository.CommunityFundEntryRepository;
import org.b3log.symphony.repository.CommunityFundRepository;
import org.b3log.symphony.repository.GrowthRewardRepository;
import org.b3log.symphony.repository.PointtransferRedcRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3TransactionSavepoint;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/** 先锁业务账户和凭证，再锁基金总账。费用、发放和审计均使用调用方的严格根事务。 */
@Service
public class CommunityFundService {
    @Inject private CommunityFundRepository funds;
    @Inject private CommunityFundEntryRepository entries;
    @Inject private ApiV3AdminService admin;
    @Inject private PointtransferMgmtService points;
    @Inject private PointtransferRedcRepository index;
    @Inject private UserRepository users;
    @Inject private CommentRepository comments;
    @Inject private ArticleRepository articles;
    @Inject private GrowthRewardRepository growth;
    @Inject private NotificationMgmtService notifications;

    private CommunityFund balance(final boolean lock) throws RepositoryException {
        if (!funds.hasTransactionBegun()) throw new IllegalStateException("Fund transaction required");
        if (lock) funds.ensureTotal();
        final var rows = funds.select("SELECT received,taskPaid,rewardPaid FROM `" + funds.getName()
                + "` WHERE oId='total'" + (lock ? " FOR UPDATE" : ""));
        if (rows.isEmpty() && !lock) return new CommunityFund(0, 0, 0);
        final JSONObject row = rows.getFirst();
        return new CommunityFund(row.getLong("received"), row.getLong("taskPaid"), row.getLong("rewardPaid"));
    }

    private void record(final CommunityFund next, final String key, final String kind, final String reference,
                        final String transferId, final String actor, final String user, final int amount, final long time)
            throws RepositoryException {
        if (ApiV3TransactionStatements.execute("INSERT INTO `" + entries.getName()
                + "` (oId,kind,referenceId,transferId,actorId,userId,amount,createdAt) VALUES (?,?,?,?,?,?,?,?)",
                key, kind, reference, transferId, actor, user, amount, time) != 1
                || ApiV3TransactionStatements.execute("UPDATE `" + funds.getName()
                + "` SET received=?,taskPaid=?,rewardPaid=? WHERE oId='total'",
                next.received(), next.taskPaid(), next.rewardPaid()) != 1) {
            throw new RepositoryException("Fund entry failed");
        }
    }

    /** 仅由本次已成功写入的转账扣费流水或红包本金流水调用。 */
    void collect(final boolean packet, final String transferId, final String actor, final int amount, final long time)
            throws RepositoryException {
        if (amount <= 0 || !transferId.matches("[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
        record(balance(true).collect(amount), "fee:" + transferId, packet ? "packet" : "transfer",
                transferId, transferId, actor, actor, amount, time);
    }

    /** 赞助与手续费共同进入累计分配，同一笔赞助只收取一次全款。 */
    void sponsor(final String purchaseId, final String transferId, final String actor, final long time)
            throws RepositoryException {
        final int amount = LimitedAppearance.LIGHTHOUSE.price;
        record(balance(true).collect(amount), "lighthouse:" + purchaseId, "lighthouse",
                purchaseId, transferId, actor, actor, amount, time);
    }

    public JSONObject report(final JSONObject identity) {
        final var tx = admin.begin();
        try {
            admin.authorizeInCurrentTransaction(identity, "profile.read", Permission.PERMISSION_ID_C_MENU_ADMIN, true);
            final JSONObject summary = balance(false).summary();
            tx.commit();
            return summary;
        } catch (final ApiV3Exception e) {
            throw e;
        } catch (final Exception e) {
            throw ApiV3AdminService.unavailable();
        } finally {
            ApiV3AdminService.rollbackIfActive(tx);
        }
    }

    record Award(String kind, String referenceId, String userId, int amount) {
        static Award parse(final JSONObject body) {
            if (body == null || !body.keySet().equals(Set.of("kind", "referenceId", "userId", "amount"))
                    || !(body.opt("kind") instanceof String kind) || !Set.of("task", "quality", "newcomer").contains(kind)
                    || !(body.opt("referenceId") instanceof String ref) || !ref.matches("[1-9][0-9]{0,18}")
                    || !(body.opt("userId") instanceof String target) || !target.matches("[1-9][0-9]{0,18}")
                    || "newcomer".equals(kind) && !ref.equals(target)) throw ApiV3WriteInputs.invalid();
            return new Award(kind, ref, target, ApiV3WriteInputs.integer(body, "amount", 0, 1, Integer.MAX_VALUE));
        }

        String voucher() { return kind + ":" + referenceId; }

        String label() {
            return switch (kind) {
                case "task" -> "社区任务奖励";
                case "quality" -> "优质内容奖励";
                default -> "社区新人奖励";
            };
        }

        JSONObject json() {
            return new JSONObject().put("kind", kind).put("referenceId", referenceId).put("userId", userId).put("amount", amount);
        }
    }

    public JSONObject pay(final JSONObject identity, final String key, final JSONObject body) {
        final Award award = Award.parse(body);
        final String actor = ApiV3AdminService.actorId(identity);
        if (actor.equals(award.userId())) throw ApiV3WriteInputs.invalid();
        try {
            final var result = points.executeWithTransferLock(Pointtransfer.ID_C_SYS, award.userId(), () ->
                    ApiV3IdempotencyMgmtService.runAtomicWithOutcome(
                            admin.guardedWrite(identity, Permission.PERMISSION_ID_C_MENU_ADMIN, true, new AtomicReference<>()),
                            actor, "admin.community-fund.pay", key, award.json(),
                            () -> ApiV3TransactionSavepoint.run(() -> settle(actor, award))));
            if (result.applied()) {
                try {
                    users.evictSettingsCaches(award.userId());
                    notifications.publishRefreshNotification(award.userId());
                } catch (final RuntimeException ignored) {
                    LogManager.getLogger(getClass()).warn("Community fund refresh delayed");
                }
            }
            return result.result();
        } catch (final ApiV3Exception e) {
            throw e;
        } catch (final Exception e) {
            throw ApiV3AdminService.unavailable();
        }
    }

    private JSONObject settle(final String actor, final Award award) throws RepositoryException {
        final var rows = users.select("SELECT userPoint,userName,userRole,userStatus FROM `" + users.getName()
                + "` WHERE oId=? FOR UPDATE", award.userId());
        if (rows.size() != 1 || rows.getFirst().getInt("userStatus") != UserExt.USER_STATUS_C_VALID
                || Role.ROLE_ID_C_ADMIN.equals(rows.getFirst().getString("userRole"))
                || UserExt.COM_BOT_NAME.equals(rows.getFirst().getString("userName"))
                || "admin".equals(rows.getFirst().getString("userName"))
                || rows.getFirst().getLong("userPoint") + award.amount() > Integer.MAX_VALUE) {
            throw new ApiV3Exception(409, "fund_target_invalid", "该账户无法接收基金奖励");
        }
        if (!verified(award)) throw new ApiV3Exception(409, "fund_proof_invalid", "凭证无效或与收款人不匹配");
        final CommunityFund current = balance(true);
        if (!entries.select("SELECT oId FROM `" + entries.getName() + "` WHERE oId=? FOR UPDATE", award.voucher()).isEmpty()) {
            throw new ApiV3Exception(409, "fund_already_paid", "此凭证已发放");
        }
        final boolean task = "task".equals(award.kind());
        if (current.available(task) < award.amount()) {
            throw new ApiV3Exception(409, "fund_insufficient", "这一类基金的可用余额不足");
        }
        final long time = System.currentTimeMillis();
        final String transfer = points.transferAdminInCurrentTransaction(Pointtransfer.ID_C_SYS, award.userId(),
                Pointtransfer.TRANSFER_TYPE_C_FUND_AWARD, award.amount(), award.referenceId(), time, award.label(), "community.fund");
        if (transfer == null || !transfer.matches("[1-9][0-9]{0,18}")) throw ApiV3AdminService.unavailable();
        record(current.pay(task, award.amount()), award.voucher(), award.kind(), award.referenceId(), transfer,
                actor, award.userId(), award.amount(), time);
        if (ApiV3TransactionStatements.execute("INSERT INTO `" + index.getName()
                + "` (oId,userId,rawId) VALUES (?,?,?)", Ids.genTimeMillisId(), award.userId(), transfer) != 1) {
            throw new RepositoryException("Fund transfer index failed");
        }
        notifications.addPointTransferNotificationInCurrentTransaction(award.userId(), transfer);
        return award.json().put("transferId", transfer);
    }

    private boolean verified(final Award award) throws RepositoryException {
        if ("newcomer".equals(award.kind())) {
            final var row = growth.read(GrowthReward.newcomerKey(award.userId()), true);
            return row != null && award.userId().equals(row.getString("userId")) && (row.getInt("grantedMask") & 31) != 0;
        }
        if ("quality".equals(award.kind())) {
            final var rows = articles.select("SELECT articleStatus,articleAnonymous,articleShowInList,articleType,articleTags,"
                    + "isGoodArticle FROM `" + articles.getName() + "` WHERE oId=? AND articleAuthorId=? FOR UPDATE",
                    award.referenceId(), award.userId());
            return rows.size() == 1 && GrowthReward.goodArticle(rows.getFirst());
        }
        final var rows = comments.select("SELECT c.commentContent,c.commentStatus,c.commentAnonymous,c.commentVisible,"
                + "a.articleStatus,a.articleAnonymous,a.articleShowInList,a.articleType FROM `" + comments.getName()
                + "` c JOIN `" + articles.getName() + "` a ON a.oId=c.commentOnArticleId"
                + " WHERE c.oId=? AND c.commentAuthorId=? AND a.articleAuthorId<>c.commentAuthorId"
                + " AND a.articleType=? FOR UPDATE", award.referenceId(), award.userId(), Article.ARTICLE_TYPE_C_QNA);
        return rows.size() == 1 && GrowthReward.validComment(rows.getFirst(), rows.getFirst());
    }
}
