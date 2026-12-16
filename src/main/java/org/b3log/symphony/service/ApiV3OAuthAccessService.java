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
import org.b3log.symphony.model.ApiV3AuthorizationRequest;
import org.b3log.symphony.model.ApiV3Client;
import org.b3log.symphony.model.ApiV3Token;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.ApiV3AuthorizationCodeRepository;
import org.b3log.symphony.repository.ApiV3AuthorizationRequestRepository;
import org.b3log.symphony.repository.ApiV3ClientRepository;
import org.b3log.symphony.repository.ApiV3TokenRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3TokenUtil;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** 第三方按授权取值，用户通过第一方网站管理自己的应用授权。 */
@Service
public class ApiV3OAuthAccessService {
    @Inject private ApiV3TokenRepository tokens;
    @Inject private ApiV3ClientRepository clients;
    @Inject private ApiV3AuthorizationCodeRepository codes;
    @Inject private ApiV3AuthorizationRequestRepository consents;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private ApiV3MembershipQueryService memberships;

    static boolean thirdParty(final String client) {
        return client.matches("[A-Za-z0-9_-]{1,64}")
                && !ApiV3TokenMgmtService.WEBSITE_CLIENT.equalsIgnoreCase(client)
                && !ApiV3Client.APP_CLIENT.equalsIgnoreCase(client);
    }

    public JSONObject profile(final JSONObject identity) {
        if (!thirdParty(identity.optString("clientId"))) throw ApiV3Requests.forbidden();
        final var user = identity.getJSONObject("user");
        final String scope = identity.optString("scope");
        final var result = new JSONObject();
        if (ApiV3TokenMgmtService.hasScope(scope, "profile.basic")) {
            result.put("id", user.getString("oId"))
                    .put("nickname", user.optString(UserExt.USER_NICKNAME))
                    .put("avatarUrl", user.optString(UserExt.USER_AVATAR_URL));
        }
        if (ApiV3TokenMgmtService.hasScope(scope, "points.balance.read")) {
            result.put("balance", user.getInt(UserExt.USER_POINT));
        }
        if (ApiV3TokenMgmtService.hasScope(scope, "membership.read")) {
            final var membership = memberships.me(user);
            result.put("membership", new JSONObject().put("active", membership.getBoolean("active"))
                    .put("levelCode", membership.getString("levelCode")));
        }
        if (result.length() == 0) throw new ApiV3Exception(403, "insufficient_scope", "缺少所需权限");
        return result;
    }

    // 同一应用多次登录合并展示。续期保留家族，新授权则改变操作编号。
    static final class Grant {
        final String client;
        final String name;
        final TreeSet<String> sessions = new TreeSet<>();
        final TreeSet<String> permissions = new TreeSet<>();
        long lastActive;

        Grant(final String client, final String name) {
            this.client = client;
            this.name = name;
        }

        void add(final String session, final String scope, final long activity) {
            sessions.add(session);
            permissions.addAll(Arrays.asList(scope.split(" ")));
            lastActive = Math.max(lastActive, activity);
        }

        String handle(final String actor) throws Exception {
            return client + "." + ApiV3TokenUtil.hash(actor + ":" + client + ":" + String.join(",", sessions));
        }

        JSONObject render(final String actor) throws Exception {
            return new JSONObject().put("id", handle(actor)).put("name", name)
                    .put("scopes", new JSONArray(permissions)).put("lastActiveAt", lastActive);
        }
    }

    private Map<String, Grant> grants(final String actor, final long now) throws Exception {
        final Map<String, Grant> result = new TreeMap<>();
        // 尚未换取令牌的授权码也属于已同意的授权，撤销时一并作废。
        final var rows = tokens.select("SELECT g.clientId,c.name,g.scope,g.sessionKey,g.activity FROM ("
                + " SELECT clientId,scope,CONCAT('t:',familyId) AS sessionKey,GREATEST(createdAt,lastUsedAt) AS activity"
                + " FROM `" + tokens.getName() + "` WHERE userId=? AND state=? AND expiresAt>?"
                + " UNION ALL SELECT clientId,scope,CONCAT('c:',oId),createdAt FROM `" + codes.getName()
                + "` WHERE userId=? AND consumedAt=0 AND expiresAt>?) g"
                + " JOIN `" + clients.getName() + "` c ON c.clientId=g.clientId WHERE c.status=?",
                actor, ApiV3Token.STATE_ACTIVE, now, actor, now, ApiV3Client.STATUS_ACTIVE);
        for (final var row : rows) {
            final String client = row.getString("clientId");
            if (!thirdParty(client)) continue;
            result.computeIfAbsent(client, key -> new Grant(key, row.getString("name")))
                    .add(row.getString("sessionKey"), row.getString("scope"), row.getLong("activity"));
        }
        return result;
    }

    public JSONObject list(final JSONObject identity) throws Exception {
        final var tx = ApiV3Transactions.strict(tokens.beginTransaction());
        try {
            final String actor = proofs.read(identity).getString("oId");
            final var list = new JSONArray();
            for (final var grant : grants(actor, System.currentTimeMillis()).values()) list.put(grant.render(actor));
            tx.commit();
            return new JSONObject().put("list", list);
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public JSONObject revoke(final JSONObject identity, final String handle) throws Exception {
        if (handle == null || !handle.matches("[A-Za-z0-9_-]{1,64}\\.[A-Za-z0-9_-]{43}")) throw ApiV3Requests.invalid();
        final String client = handle.substring(0, handle.indexOf('.'));
        if (!thirdParty(client)) throw ApiV3Requests.invalid();
        final var tx = ApiV3Transactions.strict(tokens.beginTransaction());
        try {
            // 先锁定两个客户端，再核对第一方身份，防止换码和刷新与撤销交错。
            clients.select("SELECT clientId FROM `" + clients.getName()
                    + "` WHERE clientId IN (?,?) ORDER BY clientId FOR UPDATE", client, ApiV3TokenMgmtService.WEBSITE_CLIENT);
            final String actor = proofs.authorizeWebsiteDeviceInCurrentTransaction(identity).getString("oId");
            final long now = System.currentTimeMillis();
            final Grant grant = grants(actor, now).get(client);
            if (grant == null ? hasPendingConsent(actor, client, now) : !handle.equals(grant.handle(actor))) {
                throw new ApiV3Exception(409, "authorization_changed", "授权已更新，请刷新");
            }
            if (grant != null) {
                ApiV3TransactionStatements.execute("UPDATE `" + tokens.getName()
                                + "` SET state=?,updatedAt=? WHERE userId=? AND clientId=? AND state=?",
                        ApiV3Token.STATE_REVOKED, now, actor, client, ApiV3Token.STATE_ACTIVE);
                ApiV3TransactionStatements.execute("DELETE FROM `" + codes.getName()
                        + "` WHERE userId=? AND clientId=? AND consumedAt=0", actor, client);
                ApiV3TransactionStatements.execute("DELETE FROM `" + consents.getName()
                        + "` WHERE userId=? AND clientId=? AND decision=?", actor, client, ApiV3AuthorizationRequest.PENDING);
            }
            tx.commit();
            return new JSONObject().put("revoked", true);
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    private boolean hasPendingConsent(final String actor, final String client, final long now) throws RepositoryException {
        return !consents.select("SELECT oId FROM `" + consents.getName()
                + "` WHERE userId=? AND clientId=? AND decision=? AND expiresAt>? LIMIT 1",
                actor, client, ApiV3AuthorizationRequest.PENDING, now).isEmpty();
    }
}
