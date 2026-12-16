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
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.ServiceException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.model.ApiV3Token;
import org.b3log.symphony.model.ApiV3Client;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.ApiV3ClientRepository;
import org.b3log.symphony.repository.ApiV3TokenRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3TokenUtil;
import org.b3log.symphony.util.WebsiteDevice;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.PartnerTransactions;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3TransactionSavepoint;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.IntStream;

/**
 * 签发、验证、轮换及撤销 API v3 凭据。
 */
@Service
public class ApiV3TokenMgmtService {
    private static final Logger LOGGER = LogManager.getLogger(ApiV3TokenMgmtService.class);
    private static final long ACCESS_TTL = TimeUnit.MINUTES.toMillis(15);
    private static final long REFRESH_TTL = TimeUnit.DAYS.toMillis(30);
    private final Cache<String, Long> accessActivity = Caffeine.newBuilder()
            .maximumSize(100_000).expireAfterWrite(1, TimeUnit.MINUTES).build();
    private final ReentrantLock[] activityLocks = IntStream.range(0, 64).mapToObj(ignored -> new ReentrantLock())
            .toArray(ReentrantLock[]::new);
    public static final String WEBSITE_CLIENT = "website_v3";
    public static final String DEFAULT_SCOPES = "profile.read content.read activity.read content.write comments.write reactions.write follows.write notifications.read notifications.write activity.write settings.write uploads.write messages.read messages.write";
    // 仅扩充可登记权限，网页登录和官方应用的默认权限保持不变。
    public static final String REGISTRABLE_SCOPES = DEFAULT_SCOPES + " profile.basic membership.read points.balance.read articles.read comments.read chat.read checkin.read points.history.read";

    @Inject
    private ApiV3TokenRepository apiV3TokenRepository;
    @Inject
    private ApiV3ClientRepository apiV3ClientRepository;
    @Inject
    private UserRepository userRepository;

    protected long now() {
        return System.currentTimeMillis();
    }

    private Transaction beginRoot() {
        if (apiV3TokenRepository.hasTransactionBegun())
            throw new IllegalStateException("use current-transaction token primitive");
        return ApiV3Transactions.strict(apiV3TokenRepository.beginTransaction());
    }

    public JSONObject issue(final String userId) throws ServiceException {
        final Transaction transaction = beginRoot();
        try {
            final JSONObject client = ensureWebsiteClient();
            final var expected = org.b3log.symphony.util.AccountCredentialVersions.snapshot(userId);
            if (expected == null || org.b3log.symphony.util.AccountCredentialVersions.issuance(userId, null) == null)
                throw new ServiceException("unauthorized");
            final JSONObject result = issueInternal(userId, WEBSITE_CLIENT, client.optString(ApiV3Client.SCOPE), null, null);
            recordSuccessfulLoginInCurrentTransaction(userId, now());
            transaction.commit();
            evictLoginCacheAfterTransaction(userId);
            return result;
        } catch (final Exception e) {
            rollback(transaction);
            throw new ServiceException(e);
        }
    }

    /** 第一方网页会话同时绑定旧版 Cookie 与 V3 令牌家族，不向客户端 JSON 暴露家族标识。 */
    public record WebsiteLogin(JSONObject tokens, String actor, String family, String deviceId) { }

    public WebsiteLogin issueWebsite(final String userId, final WebsiteDevice device, final String sourceFamily) throws ServiceException {
        final Transaction transaction = beginRoot();
        try {
            final JSONObject client = ensureWebsiteClient();
            if (org.b3log.symphony.util.AccountCredentialVersions.issuance(userId, null) == null)
                throw new ServiceException("unauthorized");
            final String family = UUID.randomUUID().toString().replace("-", "");
            String deviceId = device.id(userId);
            if (sourceFamily != null) {
                final var source = activeWebsiteBinding(userId, sourceFamily);
                if (source != null) {
                    final String known = source.optString(ApiV3Token.DEVICE_ID);
                    if (known.isEmpty()) tagWebsiteFamily(userId, sourceFamily, deviceId, "早期网页登录");
                    else deviceId = known;
                }
            }
            final JSONObject tokens = issueInternal(userId, WEBSITE_CLIENT, client.getString(ApiV3Client.SCOPE),
                    family, null, deviceId, device.label());
            recordSuccessfulLoginInCurrentTransaction(userId, now());
            transaction.commit();
            evictLoginCacheAfterTransaction(userId);
            return new WebsiteLogin(tokens, userId, family, deviceId);
        } catch (final Exception error) {
            rollback(transaction);
            throw new ServiceException(error);
        }
    }

    /** 在登录或授权码交换的同一事务，给已锁定的令牌家族记上浏览器来源。 */
    void tagWebsiteFamily(String actor, String family, String id, String label) throws Exception {
        if (ApiV3TransactionStatements.execute("UPDATE `" + apiV3TokenRepository.getName()
                + "` SET websiteDeviceId=?,websiteDeviceLabel=? WHERE clientId=? AND userId=? AND familyId=?"
                + " AND websiteDeviceId='' AND state=?",
                id, label, WEBSITE_CLIENT, actor, family, ApiV3Token.STATE_ACTIVE) < 1)
            throw new ServiceException("unauthorized");
    }

    JSONObject activeWebsiteBinding(String actor, String family) throws Exception {
        final var rows = apiV3TokenRepository.select("SELECT t.websiteDeviceId,t.websiteDeviceLabel FROM `"
                + apiV3TokenRepository.getName() + "` t JOIN `" + apiV3ClientRepository.getName() + "` c ON c.clientId=t.clientId"
                + " WHERE t.clientId=? AND t.userId=? AND t.familyId=? AND t.tokenType=? AND t.state=?"
                + " AND t.expiresAt>? AND c.status=? LIMIT 1", WEBSITE_CLIENT, actor, family,
                ApiV3Token.TYPE_REFRESH, ApiV3Token.STATE_ACTIVE, now(), ApiV3Client.STATUS_ACTIVE);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** 仅在新旧站绑定和账号凭据都已核验后，识别升级前的当前浏览器。 */
    public String recognizeWebsiteFamily(String actor, String family, WebsiteDevice device) throws Exception {
        final var prior = activeWebsiteBinding(actor, family);
        if (prior == null) return null;
        if (!prior.optString(ApiV3Token.DEVICE_ID).isEmpty()) return prior.getString(ApiV3Token.DEVICE_ID);
        final Transaction transaction = beginRoot();
        try {
            apiV3ClientRepository.getByClientIdForUpdate(WEBSITE_CLIENT);
            final var current = activeWebsiteBinding(actor, family);
            if (current == null) return null;
            if (!current.optString(ApiV3Token.DEVICE_ID).isEmpty()) return current.getString(ApiV3Token.DEVICE_ID);
            final String id = device.id(actor);
            tagWebsiteFamily(actor, family, id, "早期网页登录");
            transaction.commit();
            return id;
        } finally {
            rollback(transaction);
        }
    }

    /** 每次旧版 Cookie 校验都读取服务端撤销状态，缓存不能让已经退出的会话复活。 */
    public boolean websiteFamilyActive(final String actor, final String family) throws Exception {
        if (actor == null || !actor.matches("[1-9][0-9]{0,18}") || family == null || !family.matches("[a-f0-9]{32}")) return false;
        return !apiV3TokenRepository.select("SELECT t.oId FROM `" + apiV3TokenRepository.getName()
                + "` t JOIN `" + apiV3ClientRepository.getName() + "` c ON c.clientId=t.clientId"
                + " WHERE t.clientId=? AND t.userId=? AND t.familyId=? AND t.tokenType=? AND t.state=? AND t.expiresAt>? AND c.status=? LIMIT 1",
                WEBSITE_CLIENT, actor, family, ApiV3Token.TYPE_REFRESH, ApiV3Token.STATE_ACTIVE, now(), ApiV3Client.STATUS_ACTIVE).isEmpty();
    }

    /** 刷新前核对两种 Cookie 是否属于同一个会话，不用另一账号的刷新结果延长旧 Cookie。 */
    public boolean websiteRefreshMatches(final String token, final String actor, final String family) throws Exception {
        if (!ApiV3TokenUtil.isValidFormat(token)) return false;
        final JSONObject row = apiV3TokenRepository.getByHash(ApiV3TokenUtil.hash(token));
        return row != null && WEBSITE_CLIENT.equals(row.optString(ApiV3Token.CLIENT_ID))
                && ApiV3Token.TYPE_REFRESH.equals(row.optString(ApiV3Token.TOKEN_TYPE))
                && ApiV3Token.STATE_ACTIVE == row.optInt(ApiV3Token.STATE) && row.optLong(ApiV3Token.EXPIRES_AT) > now()
                && actor.equals(row.optString(ApiV3Token.USER_ID)) && family.equals(row.optString(ApiV3Token.FAMILY_ID));
    }

    /** 旧版退出只撤销当前浏览器绑定的网页家族，其他设备和第三方授权不受影响。 */
    public void revokeWebsiteFamily(final String actor, final String family) throws ServiceException {
        if (actor == null || !actor.matches("[1-9][0-9]{0,18}") || family == null || !family.matches("[a-f0-9]{32}"))
            throw new ServiceException("unauthorized");
        final Transaction transaction = beginRoot();
        try {
            apiV3ClientRepository.getByClientIdForUpdate(WEBSITE_CLIENT);
            apiV3TokenRepository.revokeFamilyInCurrentTransaction(WEBSITE_CLIENT, actor, family, now());
            transaction.commit();
        } catch (final Exception error) {
            rollback(transaction);
            throw new ServiceException(error);
        }
    }

    /**
     * 仅在显式第一方登录时记录，凭据轮换和 OAuth 授权跳过此步骤。
     */
    public void recordSuccessfulLoginInCurrentTransaction(final String userId, final long time) throws Exception {
        if (!apiV3TokenRepository.hasTransactionBegun()) throw new IllegalStateException("login transaction required");
        if (userId == null || !userId.matches("[1-9][0-9]{0,18}") || time <= 0)
            throw new IllegalArgumentException("login activity");
        final var rows = userRepository.select("SELECT oId,userStatus,userLatestLoginTime FROM `"
                + userRepository.getName() + "` WHERE oId=? FOR UPDATE", userId);
        if (rows.size() != 1 || rows.getFirst().optInt(UserExt.USER_STATUS, -1) != UserExt.USER_STATUS_C_VALID)
            throw new ServiceException("unauthorized");
        // 部分 JDBC 配置会对匹配但未变化的行返回零，先跳过相同时间的写入。
        if (rows.getFirst().getLong(UserExt.USER_LATEST_LOGIN_TIME) == time) return;
        if (ApiV3TransactionStatements.execute("UPDATE `" + userRepository.getName()
                + "` SET userLatestLoginTime=? WHERE oId=? AND userStatus=?", time, userId, UserExt.USER_STATUS_C_VALID) != 1)
            throw new ServiceException("login_activity_unavailable");
    }

    /**
     * 登录提交后再清理缓存，清理失败只记日志。
     */
    public void evictLoginCacheAfterTransaction(final String userId) {
        if (apiV3TokenRepository.hasTransactionBegun())
            throw new IllegalStateException("login cache eviction before commit");
        try {
            userRepository.evictSettingsCaches(userId);
        } catch (final RuntimeException error) {
            LOGGER.warn("Cannot evict committed login activity cache", error);
        }
    }

    /**
     * Existing website cookie refresh cannot be used to refresh a different registered client's grant.
     */
    public RefreshedGrant refreshWebsite(final String refreshToken) throws ServiceException {
        return refreshGrant(WEBSITE_CLIENT, refreshToken, null);
    }

    public record RefreshedGrant(JSONObject tokens, JSONObject user) {
    }

    public JSONObject refreshForClient(final String clientId, final String refreshToken) throws ServiceException {
        return refreshForClient(clientId, refreshToken, null);
    }

    public JSONObject refreshForClient(final String clientId, final String refreshToken, final String requestedScope) throws ServiceException {
        return refreshGrant(clientId, refreshToken, requestedScope).tokens();
    }

    private RefreshedGrant refreshGrant(final String clientId, final String refreshToken, final String requestedScope) throws ServiceException {
        if (clientId == null || clientId.isBlank() || clientId.length() > 64 || !ApiV3TokenUtil.isValidFormat(refreshToken)) {
            throw new ServiceException("unauthorized");
        }
        final Transaction transaction = beginRoot();
        boolean committed = false;
        try {
            final JSONObject client = apiV3ClientRepository.getByClientIdForUpdate(clientId);
            final JSONObject current = apiV3TokenRepository.getByHashForUpdate(ApiV3TokenUtil.hash(refreshToken));
            if (null == current || !clientId.equals(current.optString(ApiV3Token.CLIENT_ID))
                    || !ApiV3Token.TYPE_REFRESH.equals(current.optString(ApiV3Token.TOKEN_TYPE))) {
                throw new ServiceException("unauthorized");
            }
            final long now = now();
            if (null == client || ApiV3Client.STATUS_ACTIVE != client.optInt(ApiV3Client.STATUS)) {
                revokeFamily(current, now);
                transaction.commit();
                committed = true;
                throw new ServiceException("unauthorized");
            }
            if (ApiV3Token.STATE_ROTATED == current.optInt(ApiV3Token.STATE)) {
                revokeFamily(current, now);
                transaction.commit();
                committed = true;
                throw new ServiceException("unauthorized");
            }
            if (ApiV3Token.STATE_ACTIVE != current.optInt(ApiV3Token.STATE) || current.optLong(ApiV3Token.EXPIRES_AT) <= now) {
                if (ApiV3Token.STATE_ACTIVE == current.optInt(ApiV3Token.STATE)) {
                    current.put(ApiV3Token.STATE, ApiV3Token.STATE_EXPIRED).put(ApiV3Token.UPDATED_AT, now);
                    apiV3TokenRepository.update(current.optString(Keys.OBJECT_ID), current);
                    transaction.commit();
                    committed = true;
                }
                throw new ServiceException("unauthorized");
            }
            // Every client, including the website, must use the current locked account status.
            final var rows = userRepository.select("SELECT oId,userStatus,userRole"
                    + (WEBSITE_CLIENT.equals(clientId) ? ",userName" : "")
                    + " FROM `" + userRepository.getName() + "` WHERE oId=? FOR UPDATE", current.getString(ApiV3Token.USER_ID));
            final JSONObject user = rows.size() == 1 ? rows.getFirst() : null;
            if (null == user || UserExt.USER_STATUS_C_VALID != user.optInt(UserExt.USER_STATUS)) {
                current.put(ApiV3Token.STATE, ApiV3Token.STATE_REVOKED).put(ApiV3Token.UPDATED_AT, now);
                apiV3TokenRepository.update(current.optString(Keys.OBJECT_ID), current);
                transaction.commit();
                committed = true;
                throw new ServiceException("unauthorized");
            }
            current.put(ApiV3Token.STATE, ApiV3Token.STATE_ROTATED)
                    .put(ApiV3Token.LAST_USED_AT, now).put(ApiV3Token.UPDATED_AT, now);
            apiV3TokenRepository.update(current.optString(Keys.OBJECT_ID), current);
            String scope;
            if (WEBSITE_CLIENT.equals(clientId)) scope = current.optString(ApiV3Token.SCOPE);
            else {
                final var permitted = new java.util.TreeSet<String>();
                for (final String granted : StringUtils.split(current.optString(ApiV3Token.SCOPE), ' '))
                    if (hasScope(client.optString(ApiV3Client.SCOPE), granted)) permitted.add(granted);
                scope = StringUtils.join(permitted, " ");
            }
            if (!WEBSITE_CLIENT.equals(clientId) && scope.isEmpty()) throw new ServiceException("invalid_scope");
            if (requestedScope != null) {
                if (requestedScope.isBlank() || requestedScope.length() > 255 || requestedScope.codePoints().anyMatch(Character::isISOControl))
                    throw new ServiceException("invalid_scope");
                final String narrowed = normalizeScope(requestedScope);
                for (String item : StringUtils.split(narrowed, ' ')) {
                    if (!item.matches("[\\x21\\x23-\\x5B\\x5D-\\x7E]+") || !hasScope(scope, item))
                        throw new ServiceException("invalid_scope");
                }
                scope = narrowed;
            }
            final JSONObject result = issueInternal(current.optString(ApiV3Token.USER_ID), clientId, scope,
                    current.optString(ApiV3Token.FAMILY_ID), current.optString(Keys.OBJECT_ID),
                    current.optString(ApiV3Token.DEVICE_ID), current.optString(ApiV3Token.DEVICE_LABEL));
            transaction.commit();
            committed = true;
            return new RefreshedGrant(result, user);
        } catch (final ServiceException e) {
            if (!committed) rollback(transaction);
            throw e;
        } catch (final Exception e) {
            rollback(transaction);
            LOGGER.error("Refreshes API v3 token failed", e);
            throw new ServiceException(e);
        }
    }

    public JSONObject authenticate(final String token) {
        return authenticate(token, false);
    }

    public JSONObject authenticatePartner(final String token) {
        return authenticate(token, true);
    }

    private JSONObject authenticate(final String token, final boolean partner) {
        if (!ApiV3TokenUtil.isValidFormat(token)) return null;
        // 单独的短读事务在进入业务前归还连接，也能区分借连接失败和令牌无效。
        final Transaction read = partner ? PartnerTransactions.begin(this::beginRoot) : null;
        try {
            final JSONObject row = apiV3TokenRepository.getByHash(ApiV3TokenUtil.hash(token));
            if (null == row || !ApiV3Token.TYPE_ACCESS.equals(row.optString(ApiV3Token.TOKEN_TYPE))
                    || ApiV3Token.STATE_ACTIVE != row.optInt(ApiV3Token.STATE)
                    || row.optLong(ApiV3Token.EXPIRES_AT) <= now()) return null;
            final JSONObject client = apiV3ClientRepository.getByClientId(row.optString(ApiV3Token.CLIENT_ID));
            if (null == client || ApiV3Client.STATUS_ACTIVE != client.optInt(ApiV3Client.STATUS)) return null;
            // UserRepository.get/UserQueryService.getUser may return a stale per-node cache entry.
            final var users = userRepository.select("SELECT * FROM `" + userRepository.getName() + "` WHERE oId=? LIMIT 2", row.optString(ApiV3Token.USER_ID));
            final JSONObject user = users.size() == 1 ? users.getFirst() : null;
            if (null == user || UserExt.USER_STATUS_C_VALID != user.optInt(UserExt.USER_STATUS)) return null;
            if (read != null) read.commit();
            markAccessUsed(row, partner);
            return new JSONObject().put("user", user).put("scope", row.optString(ApiV3Token.SCOPE))
                    .put("tokenId", row.optString(Keys.OBJECT_ID)).put("clientId", row.optString(ApiV3Token.CLIENT_ID));
        } catch (final ApiV3Exception e) {
            if (partner) throw e;
            return null;
        } catch (final Exception e) {
            if (partner) throw partnerAuthUnavailable(e);
            return null;
        } finally {
            if (read != null) {
                try {
                    rollback(read);
                } catch (final RuntimeException e) {
                    throw partnerAuthUnavailable(e);
                }
            }
        }
    }

    private ApiV3Exception partnerAuthUnavailable(final Exception failure) {
        LOGGER.warn("搭子鉴权存储暂不可用，异常类型：{}", failure.getClass().getSimpleName());
        return new ApiV3Exception(503, "partner_busy", "服务繁忙，请稍后再试");
    }

    public void revokeRefresh(final String refreshToken) throws ServiceException {
        revokeForClient(WEBSITE_CLIENT, refreshToken);
    }

    public void revokeForClient(final String clientId, final String refreshToken) throws ServiceException {
        if (clientId == null || clientId.isBlank() || clientId.length() > 64)
            throw new ServiceException("unauthorized");
        if (!ApiV3TokenUtil.isValidFormat(refreshToken)) return;
        final Transaction transaction = beginRoot();
        try {
            apiV3ClientRepository.getByClientIdForUpdate(clientId);
            final JSONObject row = apiV3TokenRepository.getByHashForUpdate(ApiV3TokenUtil.hash(refreshToken));
            if (null != row && clientId.equals(row.optString(ApiV3Token.CLIENT_ID))
                    && ApiV3Token.TYPE_REFRESH.equals(row.optString(ApiV3Token.TOKEN_TYPE))) revokeFamily(row, now());
            transaction.commit();
        } catch (final Exception e) {
            rollback(transaction);
            throw new ServiceException(e);
        }
    }

    /**
     * OAuth 撤销可用客户端令牌家族中的访问令牌或刷新令牌，旧撤销入口保持仅接受刷新令牌。
     */
    public void revokeTokenForClient(final String clientId, final String credential) throws ServiceException {
        if (clientId == null || clientId.isBlank() || clientId.length() > 64)
            throw new ServiceException("unauthorized");
        if (!ApiV3TokenUtil.isValidFormat(credential))
            return;
        final Transaction transaction = beginRoot();
        try {
            // 先锁客户端，再锁令牌记录，只有归属匹配时才撤销家族。
            apiV3ClientRepository.getByClientIdForUpdate(clientId);
            final JSONObject row = apiV3TokenRepository.getByHashForUpdate(ApiV3TokenUtil.hash(credential));
            if (row != null && clientId.equals(row.optString(ApiV3Token.CLIENT_ID))
                    && (ApiV3Token.TYPE_REFRESH.equals(row.optString(ApiV3Token.TOKEN_TYPE))
                    || ApiV3Token.TYPE_ACCESS.equals(row.optString(ApiV3Token.TOKEN_TYPE))))
                revokeFamily(row, now());
            transaction.commit();
        } catch (Exception e) {
            rollback(transaction);
            throw new ServiceException(e);
        }
    }

    public static boolean hasScope(final String scopes, final String required) {
        return new HashSet<>(Arrays.asList(StringUtils.split(StringUtils.trimToEmpty(scopes), ' '))).contains(required);
    }

    /**
     * 授权码交换加入消费授权码的事务，由调用方统一提交。
     */
    public JSONObject issueForClientInCurrentTransaction(final String userId, final String clientId, final String scope) throws Exception {
        if (!apiV3TokenRepository.hasTransactionBegun())
            throw new IllegalStateException("client grant transaction required");
        if (userId == null || !userId.matches("[0-9]{1,19}") || clientId == null || clientId.isBlank() || clientId.length() > 64
                || scope == null || scope.length() > 255) throw new IllegalArgumentException("client grant");
        return ApiV3TransactionSavepoint.run(() -> {
            final JSONObject client = apiV3ClientRepository.getByClientIdForUpdate(clientId);
            if (client == null || client.optInt(ApiV3Client.STATUS, -1) != ApiV3Client.STATUS_ACTIVE)
                throw new ServiceException("client_disabled");
            // 使用当前数据库投影确认用户状态，避免信任缓存或请求携带的用户快照。
            final var users = userRepository.select("SELECT oId,userStatus FROM `" + userRepository.getName() + "` WHERE oId=? FOR UPDATE", userId);
            if (users.size() != 1 || users.getFirst().optInt(UserExt.USER_STATUS, -1) != UserExt.USER_STATUS_C_VALID)
                throw new ServiceException("unauthorized");
            final String normalized = normalizeScope(scope);
            for (final String required : StringUtils.split(normalized, ' ')) {
                if (!required.matches("[\\x21\\x23-\\x5B\\x5D-\\x7E]+") || !hasScope(client.optString(ApiV3Client.SCOPE), required))
                    throw new ServiceException("invalid_scope");
            }
            return issueInternal(userId, clientId, normalized, null, null);
        });
    }

    private JSONObject issueInternal(final String userId, final String clientId, final String scope, final String existingFamily, final String parentId)
            throws Exception {
        return issueInternal(userId, clientId, scope, existingFamily, parentId, "", "");
    }

    private JSONObject issueInternal(final String userId, final String clientId, final String scope, final String existingFamily,
                                     final String parentId, final String deviceId, final String deviceLabel) throws Exception {
        final long now = now();
        final String familyId = StringUtils.isBlank(existingFamily) ? UUID.randomUUID().toString().replace("-", "") : existingFamily;
        final String normalizedScope = normalizeScope(scope);
        final String access = ApiV3TokenUtil.generate();
        final String refresh = ApiV3TokenUtil.generate();
        add(access, ApiV3Token.TYPE_ACCESS, userId, clientId, normalizedScope, familyId, parentId, now + ACCESS_TTL, now, deviceId, deviceLabel);
        add(refresh, ApiV3Token.TYPE_REFRESH, userId, clientId, normalizedScope, familyId, parentId, now + REFRESH_TTL, now, deviceId, deviceLabel);
        return new JSONObject().put("accessToken", access).put("expiresIn", TimeUnit.MILLISECONDS.toSeconds(ACCESS_TTL))
                .put("refreshToken", refresh).put("refreshExpiresIn", TimeUnit.MILLISECONDS.toSeconds(REFRESH_TTL))
                .put("scope", normalizedScope).put("tokenType", "Bearer");
    }

    private JSONObject ensureWebsiteClient() throws Exception {
        final JSONObject existing = apiV3ClientRepository.getByClientIdForUpdate(WEBSITE_CLIENT);
        if (null != existing) {
            if (ApiV3Client.STATUS_ACTIVE != existing.optInt(ApiV3Client.STATUS)) {
                throw new ServiceException("client_disabled");
            }
            return existing;
        }
        final JSONObject client = new JSONObject().put(Keys.OBJECT_ID, Ids.genTimeMillisId())
                .put(ApiV3Client.CLIENT_ID, WEBSITE_CLIENT).put(ApiV3Client.NAME, "website_v3")
                .put(ApiV3Client.SCOPE, DEFAULT_SCOPES).put(ApiV3Client.STATUS, ApiV3Client.STATUS_ACTIVE);
        apiV3ClientRepository.add(client);
        return client;
    }

    private static String normalizeScope(final String scope) {
        return StringUtils.join(new java.util.TreeSet<>(Arrays.asList(StringUtils.split(StringUtils.trimToEmpty(scope), ' '))), " ");
    }

    private void add(final String token, final String type, final String userId, final String clientId, final String scope, final String familyId,
                     final String parentId, final long expiresAt, final long now, final String deviceId, final String deviceLabel) throws Exception {
        apiV3TokenRepository.add(new JSONObject().put(Keys.OBJECT_ID, Ids.genTimeMillisId())
                .put(ApiV3Token.TOKEN_HASH, ApiV3TokenUtil.hash(token)).put(ApiV3Token.TOKEN_TYPE, type)
                .put(ApiV3Token.USER_ID, userId).put(ApiV3Token.CLIENT_ID, clientId).put(ApiV3Token.SCOPE, scope)
                .put(ApiV3Token.DEVICE_ID, deviceId).put(ApiV3Token.DEVICE_LABEL, deviceLabel)
                .put(ApiV3Token.FAMILY_ID, familyId).put(ApiV3Token.PARENT_ID, StringUtils.defaultString(parentId))
                .put(ApiV3Token.STATE, ApiV3Token.STATE_ACTIVE).put(ApiV3Token.CREATED_AT, now)
                .put(ApiV3Token.UPDATED_AT, now).put(ApiV3Token.LAST_USED_AT, 0L).put(ApiV3Token.EXPIRES_AT, expiresAt));
    }

    private void revokeFamily(final JSONObject token, final long now) throws Exception {
        apiV3TokenRepository.revokeFamilyInCurrentTransaction(token.getString(ApiV3Token.CLIENT_ID),
                token.getString(ApiV3Token.USER_ID), token.getString(ApiV3Token.FAMILY_ID), now);
    }

    private void markAccessUsed(final JSONObject token, final boolean partner) {
        final String id = token.getString(Keys.OBJECT_ID);
        final long time = now();
        if (!activityDue(token.optLong(ApiV3Token.LAST_USED_AT), time)) return;
        final ReentrantLock lock = activityLocks[Math.floorMod(id.hashCode(), activityLocks.length)];
        // 只合并活动记录，不缓存身份或等待其他请求；下次鉴权仍读取当前状态。
        if (!lock.tryLock()) return;
        try {
            final Long recorded = accessActivity.getIfPresent(id);
            if (recorded != null && !activityDue(recorded, time)) return;
            final Transaction transaction = partner ? PartnerTransactions.begin(this::beginRoot) : beginRoot();
            try {
                apiV3TokenRepository.markAccessUsedInCurrentTransaction(id, time);
                transaction.commit();
                accessActivity.put(id, time);
            } catch (final Exception e) {
                rollback(transaction);
                LOGGER.warn("Updates API v3 access token activity failed", e);
            }
        } finally {
            lock.unlock();
        }
    }

    private static boolean activityDue(final long recorded, final long time) {
        return recorded == 0 || time - recorded >= ApiV3TokenRepository.ACCESS_USAGE_INTERVAL_MILLIS;
    }

    private void rollback(final Transaction transaction) {
        if (transaction.isActive()) transaction.rollback();
    }
}
