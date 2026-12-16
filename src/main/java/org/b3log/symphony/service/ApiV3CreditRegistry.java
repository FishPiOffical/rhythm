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
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.ApiV3ClientRepository;
import org.b3log.symphony.repository.ApiV3CreditBindingRepository;
import org.b3log.symphony.util.ApiV3ClientManagementInputs;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Json;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** 专用登记通道，只管理本通道签发的客户端。 */
@Service
public class ApiV3CreditRegistry {
    @Inject private ApiV3CreditBindingRepository bindings;
    @Inject private ApiV3ClientRepository clients;
    @Inject private ApiV3ClientRegistrationService registration;
    @Inject private ApiV3ClientUpdateService updates;
    @Inject private ApiV3ClientDisableService disables;

    private static final Set<String> SCOPES = Set.of("profile.basic", "membership.read", "points.balance.read",
            "articles.read", "comments.read", "notifications.read", "chat.read", "checkin.read", "points.history.read");

    public static boolean valid(String key, String time, String signature, byte[] body, long now) {
        if (key == null || !key.matches("[a-f0-9]{64}") || time == null || !time.matches("[0-9]{10}")
                || Math.abs(now - Long.parseLong(time)) > 90 || body == null || body.length == 0 || body.length > 8192
                || signature == null || !signature.matches("[a-f0-9]{64}")) return false;
        try {
            final var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HexFormat.of().parseHex(key), "HmacSHA256"));
            mac.update(("POST\n/internal/credit/v1/clients\n" + time + "\n").getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(mac.doFinal(body), HexFormat.of().parseHex(signature));
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    record Command(String binding, long generation, long fence, String mode,
                   ApiV3ClientRegistrationService.Definition definition) {}

    Command parse(byte[] bytes) {
        try {
            final var json = ApiV3Json.parse(bytes, 8192);
            if (!json.keySet().equals(Set.of("binding", "generation", "fence", "mode", "definition")))
                throw ApiV3Requests.invalid();
            final var binding = json.optString("binding");
            final var mode = json.optString("mode");
            if (!binding.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")
                    || !Set.of("publish", "pause", "disable").contains(mode)
                    || !json.optString("generation").matches("[1-9][0-9]{0,14}")
                    || !json.optString("fence").matches("0|[1-9][0-9]{0,14}")) throw ApiV3Requests.invalid();
            final long generation = json.getLong("generation"), fence = json.getLong("fence");
            if (fence > generation) throw ApiV3Requests.invalid();
            final var raw = json.optJSONObject("definition");
            if (raw == null || !raw.keySet().equals(Set.of("name", "scope", "redirectUris"))) throw ApiV3Requests.invalid();
            final var input = ApiV3ClientManagementInputs.registration(raw);
            final var definition = registration.normalizeDefinition(input.name(), input.scope(), input.redirectUris());
            final var scopes = Arrays.asList(definition.scope().split(" "));
            if (!SCOPES.containsAll(scopes) || !scopes.contains("profile.basic")
                    || definition.redirectUris().size() != 1 || !definition.redirectUris().getFirst().startsWith("https://"))
                throw ApiV3Requests.invalid();
            return new Command(binding, generation, fence, mode, definition);
        } catch (IllegalArgumentException e) {
            throw ApiV3Requests.invalid();
        }
    }

    public JSONObject apply(final byte[] bytes) throws Exception {
        final var command = parse(bytes);
        final String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        final var tx = ApiV3Transactions.strict(bindings.beginTransaction());
        try {
            final String table = "`" + bindings.getName() + "`";
            final var rows = bindings.select("SELECT generation,digest,clientId,mode FROM " + table
                    + " WHERE oId=? FOR UPDATE", command.binding());
            final JSONObject row;
            if (rows.isEmpty()) {
                // 首次登记并发时主键冲突的一方回滚，之后用相同版本重试。
                ApiV3TransactionStatements.execute("INSERT INTO " + table
                        + " (oId,generation,digest,clientId,mode) VALUES (?,0,'','','pause')", command.binding());
                row = new JSONObject().put("generation", 0).put("clientId", "").put("mode", "pause");
            } else {
                row = rows.getFirst();
            }
            final long previous = row.getLong("generation");
            String client = row.getString("clientId");
            if (previous > command.generation() || (previous == command.generation() && !digest.equals(row.getString("digest")))
                    || ("disable".equals(row.getString("mode")) && !"disable".equals(command.mode()))) throw conflict();
            if (previous < command.generation()) {
                client = change(command, previous, client);
                if (ApiV3TransactionStatements.execute("UPDATE " + table
                        + " SET generation=?,digest=?,clientId=?,mode=? WHERE oId=?",
                        command.generation(), digest, client, command.mode(), command.binding()) != 1) throw conflict();
            }
            tx.commit();
            return new JSONObject().put("binding", command.binding()).put("generation", command.generation())
                    .put("clientId", client).put("mode", command.mode());
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    private String change(Command command, long previous, String client) throws Exception {
        final var d = command.definition();
        if (client.isEmpty()) {
            return "publish".equals(command.mode())
                    ? registration.createApprovedInCurrentTransaction(d.name(), d.scope(), d.redirectUris()).clientId() : "";
        }
        if (!client.matches("app_[A-Za-z0-9_-]{43}")) throw conflict();
        final var current = clients.getByClientIdForUpdate(client);
        if (current == null || !client.equals(current.optString("clientId"))) throw conflict();
        if ("disable".equals(command.mode())) {
            disables.disableInCurrentTransaction(client);
        } else {
            // 管理员永久停用优先。暂停时清空回调并撤销授权，恢复时保持登录编号。
            if (current.getInt("status") != 0) throw conflict();
            if ("pause".equals(command.mode()) || command.fence() > previous)
                updates.updateInCurrentTransaction(client, d, List.of());
            if ("publish".equals(command.mode()))
                updates.updateInCurrentTransaction(client, d, d.redirectUris());
        }
        return client;
    }

    private static ApiV3Exception conflict() {
        return new ApiV3Exception(409, "registration_changed", "请核对当前登记");
    }
}
