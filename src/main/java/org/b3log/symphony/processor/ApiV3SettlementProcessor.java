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

import org.b3log.latke.http.ApiV3GameSaveRawBody;
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.symphony.service.ApiV3SettlementService;
import org.b3log.symphony.util.ApiV3Json;
import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONObject;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Pattern;

/** 仅接受开放平台后台签发的订单命令，所有入口共用独立的服务身份。 */
@Singleton
public class ApiV3SettlementProcessor {
    private static final Pattern ORDER_ID = Pattern.compile("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    private static final Set<String> PAY_FIELDS = Set.of("orderId", "appId", "appName", "payerId", "payeeId",
            "amount", "payeeAmount");
    private static final Set<String> REFUND_FIELDS = Set.of("orderId", "appId");
    private static final int MAX_BYTES = 2048;
    @Inject private ApiV3SettlementService service;

    public static void register() {
        final var p = BeanManager.getInstance().getReference(ApiV3SettlementProcessor.class);
        Dispatcher.post("/api/v3/settlement/pay", p::pay, p::authenticate);
        Dispatcher.post("/api/v3/settlement/refund", p::refund, p::authenticate);
        Dispatcher.get("/api/v3/settlement/orders/{id}", p::order, p::authenticate);
    }

    public void authenticate(final RequestContext c) {
        c.getResponse().setHeader("Cache-Control", "no-store");
        final byte[] bytes;
        try {
            bytes = ApiV3GameSaveRawBody.copy(c.getRequest(), MAX_BYTES);
        } catch (ApiV3GameSaveRawBody.TooLarge e) {
            ApiV3Processor.error(c, 413, "payload_too_large", "请求内容过长");
            c.abort();
            return;
        }
        if (!valid(System.getenv("FISHPI_SETTLEMENT_KEY"), c.method(), c.requestURI(),
                c.header("X-Credit-Timestamp"), c.header("X-Credit-Signature"), bytes,
                System.currentTimeMillis() / 1000)) {
            ApiV3Processor.error(c, 401, "unauthorized", "服务凭据无效");
            c.abort();
            return;
        }
        c.attr("settlementBody", bytes);
        c.handle();
    }

    static boolean valid(String key, String method, String path, String time, String signature, byte[] body, long now) {
        if (key == null || !key.matches("[a-f0-9]{64}") || time == null || !time.matches("[0-9]{10}")
                || Math.abs(now - Long.parseLong(time)) > 90 || signature == null || !signature.matches("[a-f0-9]{64}")
                || body.length > MAX_BYTES || (method.equals("GET") ? body.length != 0 : body.length == 0)) return false;
        try {
            final var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HexFormat.of().parseHex(key), "HmacSHA256"));
            mac.update((method + "\n" + path + "\n" + time + "\n").getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(mac.doFinal(body), HexFormat.of().parseHex(signature));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static JSONObject command(final byte[] body, final boolean refund) {
        final JSONObject input;
        try {
            input = ApiV3Json.parse(body, MAX_BYTES);
        } catch (IllegalArgumentException e) {
            throw ApiV3Requests.invalid();
        }
        if (!input.keySet().equals(refund ? REFUND_FIELDS : PAY_FIELDS)
                || !(input.opt("orderId") instanceof String id) || !ORDER_ID.matcher(id).matches()
                || !(input.opt("appId") instanceof String app) || !app.matches("[a-zA-Z0-9_.-]{1,64}"))
            throw ApiV3Requests.invalid();
        if (!refund && (!(input.opt("payerId") instanceof String payer) || !payer.matches("[1-9][0-9]{0,18}")
                || !(input.opt("payeeId") instanceof String payee) || !payee.matches("[1-9][0-9]{0,18}")
                || payer.equals(payee) || !(input.opt("amount") instanceof Integer amount) || amount < 1 || amount > 1_000_000
                || !(input.opt("payeeAmount") instanceof Integer income) || income < 0 || income > amount
                || !(input.opt("appName") instanceof String name) || name.isBlank()
                || name.codePointCount(0, name.length()) > 40 || name.codePoints().anyMatch(Character::isISOControl)))
            throw ApiV3Requests.invalid();
        return input;
    }

    public void pay(final RequestContext c) {
        ApiV3Requests.respond(c, () -> {
            final var p = command((byte[]) c.attr("settlementBody"), false);
            return service.pay(c, p.getString("orderId"), p.getString("appId"), p.getString("appName"),
                    p.getString("payerId"), p.getString("payeeId"), p.getInt("amount"), p.getInt("payeeAmount"));
        });
    }

    public void refund(final RequestContext c) {
        ApiV3Requests.respond(c, () -> {
            final var p = command((byte[]) c.attr("settlementBody"), true);
            return service.refund(c, p.getString("orderId"), p.getString("appId"));
        });
    }

    public void order(final RequestContext c) {
        ApiV3Requests.read(c, () -> {
            final var id = c.pathVar("id");
            if (id == null || !ORDER_ID.matcher(id).matches()) throw ApiV3Requests.invalid();
            return service.order(id);
        });
    }
}
