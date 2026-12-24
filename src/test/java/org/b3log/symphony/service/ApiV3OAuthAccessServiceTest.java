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

import org.b3log.latke.Latkes;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.symphony.repository.ApiV3AuthorizationCodeRepository;
import org.b3log.symphony.repository.ApiV3AuthorizationRequestRepository;
import org.b3log.symphony.repository.ApiV3ClientRepository;
import org.b3log.symphony.repository.ApiV3TokenRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.model.ApiV3Client;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.util.ApiV3ClientManagementDto;
import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Set;
import java.util.Properties;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

public class ApiV3OAuthAccessServiceTest {
    private static final String CLIENT = "app_" + "a".repeat(43);

    private JSONObject identity(String scope) {
        final var user = new JSONObject().put("oId", "123").put(UserExt.USER_POINT, 18)
                .put(UserExt.USER_NICKNAME, "昵称").put(UserExt.USER_AVATAR_URL, "https://example.com/a.png")
                .put("userEmail", "private@example.com").put("userRole", "private");
        return new JSONObject().put("user", user).put("scope", scope).put("clientId", CLIENT);
    }

    @Test
    public void independentFields() throws Exception {
        final var service = new ApiV3OAuthAccessService();
        final var field = ApiV3OAuthAccessService.class.getDeclaredField("memberships");
        field.setAccessible(true);
        field.set(service, new ApiV3MembershipQueryService() {
            @Override public JSONObject me(JSONObject viewer) {
                return new JSONObject().put("active", true).put("levelCode", "VIP").put("config", "private");
            }
        });
        Assert.assertEquals(service.profile(identity("profile.basic")).keySet(), Set.of("id", "nickname", "avatarUrl"));
        Assert.assertEquals(service.profile(identity("points.balance.read")).keySet(), Set.of("balance"));
        final var member = service.profile(identity("membership.read"));
        Assert.assertEquals(member.keySet(), Set.of("membership"));
        Assert.assertEquals(member.getJSONObject("membership").keySet(), Set.of("active", "levelCode"));
        Assert.expectThrows(ApiV3Exception.class, () -> service.profile(identity("profile.read activity.read")));
        for (String client : List.of(ApiV3Client.APP_CLIENT, ApiV3TokenMgmtService.WEBSITE_CLIENT)) {
            Assert.expectThrows(ApiV3Exception.class, () -> service.profile(identity("profile.basic").put("clientId", client)));
        }
    }

    @Test
    public void registrationAndRoundTrip() {
        final var service = new ApiV3ClientRegistrationService() {
            @Override protected boolean development() { return false; }
        };
        final var uris = List.of("https://example.com/callback");
        final var input = service.normalizeDefinition("示例", "profile.basic membership.read points.balance.read", uris);
        final var row = new JSONObject().put("clientId", CLIENT).put("status", 0)
                .put("name", input.name()).put("scope", input.scope());
        Assert.assertEquals(ApiV3ClientManagementDto.client(row).getString("scope"), input.scope());
        Assert.assertFalse(ApiV3TokenMgmtService.DEFAULT_SCOPES.contains("profile.basic"));
        Assert.expectThrows(IllegalArgumentException.class, () -> service.normalizeDefinition("示例", "unknown.read", uris));
    }

    @Test
    public void stableUntilNewGrant() throws Exception {
        final var grant = new ApiV3OAuthAccessService.Grant(CLIENT, "示例");
        grant.add("t:first", "profile.basic", 1);
        final String before = grant.handle("1");
        grant.add("t:first", "profile.basic", 2);
        Assert.assertEquals(grant.handle("1"), before);
        Assert.assertNotEquals(grant.handle("2"), before);
        grant.add("c:next", "membership.read", 3);
        Assert.assertNotEquals(grant.handle("1"), before);
        Assert.assertEquals(grant.render("1").getJSONArray("scopes").length(), 2);
        Assert.assertFalse(grant.render("1").toString().contains("t:first"));
    }

    /** 与设备测试相同，在独立 JVM 初始化 Latke，避免覆盖其他套件的全局配置。 */
    public static void main(String[] args) throws Exception {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
        try (final var f = new F()) {
            sql(f.db, "ALTER TABLE clients ADD COLUMN name TEXT DEFAULT '示例'");
            sql(f.db, "ALTER TABLE tokens ADD COLUMN familyId TEXT DEFAULT 'first'");
            sql(f.db, "ALTER TABLE tokens ADD COLUMN createdAt INT DEFAULT 1");
            sql(f.db, "ALTER TABLE tokens ADD COLUMN lastUsedAt INT DEFAULT 0");
            sql(f.db, "UPDATE tokens SET expiresAt=?", Long.MAX_VALUE);
            sql(f.db, "ALTER TABLE requests ADD COLUMN clientId TEXT DEFAULT 'third'");
            sql(f.db, "ALTER TABLE requests ADD COLUMN expiresAt INT DEFAULT 9223372036854775807");
            sql(f.db, "ALTER TABLE codes ADD COLUMN clientId TEXT DEFAULT 'third'");
            sql(f.db, "ALTER TABLE codes ADD COLUMN scope TEXT DEFAULT 'profile.basic'");
            sql(f.db, "ALTER TABLE codes ADD COLUMN createdAt INT DEFAULT 2");
            sql(f.db, "ALTER TABLE codes ADD COLUMN expiresAt INT DEFAULT 9223372036854775807");
            final var service = new ApiV3OAuthAccessService();
            inject(service, "proofs", f.proof);
            inject(service, "clients", new ApiV3ClientRepository() {
                public String getName() { return "clients"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return f.selectSQL(q, args);
                }
            });
            inject(service, "codes", new ApiV3AuthorizationCodeRepository() {
                public String getName() { return "codes"; }
            });
            inject(service, "consents", new ApiV3AuthorizationRequestRepository() {
                public String getName() { return "requests"; }
                public List<JSONObject> select(String query, Object... args) throws RepositoryException {
                    return f.selectSQL(query, args);
                }
            });
            inject(service, "tokens", new ApiV3TokenRepository() {
                public String getName() { return "tokens"; }
                public Transaction beginTransaction() { return ApiV3Transactions.strict(f.begin()); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException {
                    return f.selectSQL(q.replace("GREATEST(", "MAX("), args);
                }
            });
            final var owner = ApiV3SecurityTest.identity();
            final var other = new JSONObject().put("tokenId", "102").put("user", new JSONObject().put("oId", "2"));
            final var list = service.list(owner).getJSONArray("list");
            Assert.assertEquals(list.length(), 1);
            final String old = list.getJSONObject(0).getString("id");
            Assert.assertEquals(list.getJSONObject(0).getJSONArray("scopes").length(), 2);
            error(403, () -> service.revoke(other, old));
            error(422, () -> service.revoke(owner, "website_v3." + "a".repeat(43)));
            sql(f.db, "UPDATE tokens SET expiresAt=0 WHERE oId='101'");
            sql(f.db, "UPDATE codes SET expiresAt=0 WHERE oId='1'");
            Assert.assertEquals(service.list(owner).getJSONArray("list").length(), 0);
            error(409, () -> service.revoke(owner, old));
            Assert.assertEquals(rows(f.db, "SELECT oId FROM requests WHERE oId='1' AND decision='pending'").size(), 1);
            sql(f.db, "UPDATE requests SET expiresAt=0 WHERE oId='1'");
            Assert.assertTrue(service.revoke(owner, old).getBoolean("revoked"));
            sql(f.db, "UPDATE tokens SET expiresAt=? WHERE oId='101'", Long.MAX_VALUE);
            sql(f.db, "UPDATE codes SET expiresAt=? WHERE oId='1'", Long.MAX_VALUE);
            sql(f.db, "UPDATE requests SET expiresAt=? WHERE oId='1'", Long.MAX_VALUE);
            sql(f.db, "INSERT INTO codes(oId,userId,consumedAt) VALUES('4','1',0)");
            error(409, () -> service.revoke(owner, old));
            final String fresh = service.list(owner).getJSONArray("list").getJSONObject(0).getString("id");
            Assert.assertNotEquals(old, fresh);
            service.revoke(owner, fresh);
            service.revoke(owner, fresh);
            Assert.assertEquals(service.list(owner).getJSONArray("list").length(), 0);
            Assert.assertEquals(service.list(other).getJSONArray("list").length(), 1);
            Assert.assertEquals(rows(f.db, "SELECT state FROM tokens WHERE oId='101'").getFirst().getInt("state"), 2);
            Assert.assertEquals(rows(f.db, "SELECT * FROM requests ORDER BY oId").size(), 2);
            Assert.assertEquals(rows(f.db, "SELECT * FROM codes ORDER BY oId").size(), 2);
            System.out.println("通过：授权到期、待确认申请、重新授权冲突、权限隔离、重复解除与授权清理");
        }
    }
}
