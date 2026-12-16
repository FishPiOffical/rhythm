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
import org.b3log.symphony.repository.ApiV3ClientRedirectRepository;
import org.b3log.symphony.repository.ApiV3ClientRepository;
import org.b3log.symphony.repository.ApiV3CreditBindingRepository;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.ApiV3TokenRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

public class ApiV3CreditRegistryTest {
    @Test
    public void signedBody() throws Exception {
        final String key = "ab".repeat(32);
        final byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(HexFormat.of().parseHex(key), "HmacSHA256"));
        mac.update("POST\n/internal/credit/v1/clients\n1700000000\n".getBytes(StandardCharsets.UTF_8));
        final String signature = HexFormat.of().formatHex(mac.doFinal(bytes));
        Assert.assertTrue(ApiV3CreditRegistry.valid(key, "1700000000", signature, bytes, 1700000000));
        Assert.assertFalse(ApiV3CreditRegistry.valid(null, "1700000000", signature, bytes, 1700000000));
        Assert.assertFalse(ApiV3CreditRegistry.valid(key, "1700000000", signature, bytes, 1700000091));
        Assert.assertFalse(ApiV3CreditRegistry.valid(key, "1700000000", signature, new byte[]{1}, 1700000000));
    }

    static ApiV3CreditRegistry setup(F f) throws Exception {
        sql(f.db, "CREATE TABLE bindings(oId TEXT PRIMARY KEY,generation INT,digest TEXT,clientId TEXT,mode TEXT)");
        sql(f.db, "CREATE TABLE redirects(oId TEXT PRIMARY KEY,clientId TEXT,redirectUri TEXT,status INT)");
        sql(f.db, "ALTER TABLE clients ADD COLUMN oId TEXT");
        sql(f.db, "ALTER TABLE clients ADD COLUMN name TEXT");
        sql(f.db, "ALTER TABLE codes ADD COLUMN clientId TEXT");
        sql(f.db, "ALTER TABLE requests ADD COLUMN clientId TEXT");
        final var bindings = new ApiV3CreditBindingRepository() {
            public String getName() { return "bindings"; }
            public Transaction beginTransaction() { return f.begin(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return f.selectSQL(q, args); }
        };
        final var clients = new ApiV3ClientRepository() {
            public String getName() { return "clients"; }
            public boolean hasTransactionBegun() { return f.active(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return f.selectSQL(q, args); }
            public String add(JSONObject row) throws RepositoryException {
                sql(f.writer, "INSERT INTO clients(clientId,status,scope,oId,name) VALUES (?,0,?,?,?)",
                        row.getString("clientId"), row.getString("scope"), row.getString("oId"), row.getString("name"));
                return row.getString("oId");
            }
        };
        final var redirects = new ApiV3ClientRedirectRepository() {
            public String getName() { return "redirects"; }
            public boolean hasTransactionBegun() { return f.active(); }
            public List<JSONObject> select(String q, Object... args) throws RepositoryException { return f.selectSQL(q, args); }
            public String add(JSONObject row) throws RepositoryException {
                sql(f.writer, "INSERT INTO redirects VALUES (?,?,?,0)", row.getString("oId"), row.getString("clientId"), row.getString("redirectUri"));
                return row.getString("oId");
            }
        };
        final var registration = new ApiV3ClientRegistrationService() {
            protected boolean development() { return false; }
            protected String rowId() { return "123"; }
        };
        final var updates = new ApiV3ClientUpdateService();
        final var disables = new ApiV3ClientDisableService();
        final var registry = new ApiV3CreditRegistry();
        inject(registry, "bindings", bindings);
        inject(registry, "registration", registration);
        inject(registry, "updates", updates);
        inject(registry, "disables", disables);
        for (Object target : List.of(registration, updates, disables, registry)) inject(target, "clients", clients);
        for (Object target : List.of(registration, updates)) inject(target, "redirects", redirects);
        for (Object target : List.of(updates, disables)) {
            inject(target, "tokens", new ApiV3TokenRepository() { public String getName() { return "tokens"; } });
            inject(target, "requests", new ApiV3RequestRepository() { public boolean hasTransactionBegun() { return f.active(); } });
        }
        inject(updates, "codes", new ApiV3AuthorizationCodeRepository() { public String getName() { return "codes"; } });
        inject(updates, "consents", new ApiV3AuthorizationRequestRepository() { public String getName() { return "requests"; } });
        return registry;
    }

    private static byte[] command(JSONObject body, long generation, String mode) {
        return body.put("generation", generation).put("mode", mode).toString().getBytes(StandardCharsets.UTF_8);
    }

    // 以独立进程初始化 Latke 并使用真实 JDBC 根事务、保存点和撤销语句。
    public static void main(String[] args) throws Exception {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
        try (var f = new F()) {
            final var registry = setup(f);
            final var definition = new JSONObject().put("name", "示例").put("scope", "profile.basic articles.read")
                    .put("redirectUris", List.of("https://app.example/cb"));
            final var body = new JSONObject().put("binding", UUID.randomUUID().toString()).put("fence", 0).put("definition", definition);
            final byte[] first = command(body, 1, "publish");
            final String client = registry.apply(first).getString("clientId");
            Assert.assertEquals(registry.apply(first).getString("clientId"), client);
            error(409, () -> registry.apply(command(body, 1, "pause")));
            error(422, () -> registry.apply(command(body.put("clientId", "website_v3"), 2, "disable")));
            body.remove("clientId");
            definition.put("scope", "profile.basic settings.write");
            Assert.expectThrows(ApiV3Exception.class, () -> registry.apply(command(body, 2, "publish")));
            definition.put("scope", "profile.basic points.history.read");
            Assert.assertEquals(registry.apply(command(body, 2, "publish")).getString("clientId"), client);
            sql(f.db, "UPDATE tokens SET clientId=? WHERE oId='101'", client);
            registry.apply(command(body.put("fence", 3), 3, "pause"));
            Assert.assertTrue(rows(f.db, "SELECT * FROM redirects").isEmpty());
            Assert.assertEquals(rows(f.db, "SELECT state FROM tokens WHERE oId='101'").getFirst().getInt("state"), 2);
            error(409, () -> registry.apply(first));
            Assert.assertEquals(registry.apply(command(body, 4, "publish")).getString("clientId"), client);
            Assert.assertEquals(rows(f.db, "SELECT * FROM redirects").size(), 1);
            registry.apply(command(body, 5, "disable"));
            error(409, () -> registry.apply(command(body, 6, "publish")));
            Assert.assertEquals(rows(f.db, "SELECT status FROM clients WHERE clientId=?", client).getFirst().getInt("status"), 1);
            Assert.assertEquals(rows(f.db, "SELECT status FROM clients WHERE clientId='website_v3'").getFirst().getInt("status"), 0);
            System.out.println("通过：专属登记、同版本重试、权限边界、过期请求、暂停恢复和停用");
        }
    }
}
