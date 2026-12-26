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

import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.UUID;

public class ApiV3SettlementProcessorTest {
    private static final String ID = UUID.randomUUID().toString();

    private static byte[] bytes(String body) {
        return body.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    public void signatureBindsMethodPathTimeAndRawBody() throws Exception {
        final byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        final String key = HexFormat.of().formatHex(secret);
        final long now = System.currentTimeMillis() / 1000;
        final String time = Long.toString(now);
        final String path = "/api/v3/settlement/pay";
        final byte[] body = bytes("{\"appName\":\"商店\"}");
        final var signer = Mac.getInstance("HmacSHA256");
        signer.init(new SecretKeySpec(secret, "HmacSHA256"));
        signer.update(bytes("POST\n" + path + "\n" + time + "\n"));
        final String signature = HexFormat.of().formatHex(signer.doFinal(body));
        Assert.assertTrue(ApiV3SettlementProcessor.valid(key, "POST", path, time, signature, body, now));
        Assert.assertFalse(ApiV3SettlementProcessor.valid(null, "POST", path, time, signature, body, now));
        Assert.assertFalse(ApiV3SettlementProcessor.valid(key, "POST", path, time, signature, body, now + 91));
        Assert.assertFalse(ApiV3SettlementProcessor.valid(key, "POST", path + "x", time, signature, body, now));
        Assert.assertFalse(ApiV3SettlementProcessor.valid(key, "POST", path, time, signature, bytes("{}"), now));
        Assert.assertFalse(ApiV3SettlementProcessor.valid(key, "GET", path, time, signature, body, now));
        final String query = "/api/v3/settlement/orders/" + ID;
        final byte[] empty = new byte[0];
        final String read = HexFormat.of().formatHex(signer.doFinal(bytes("GET\n" + query + "\n" + time + "\n")));
        Assert.assertTrue(ApiV3SettlementProcessor.valid(key, "GET", query, time, read, empty, now));
        Assert.assertFalse(ApiV3SettlementProcessor.valid(key, "GET", query + "1", time, read, empty, now));
    }

    private static JSONObject payment() {
        return new JSONObject().put("orderId", ID).put("appId", "store").put("appName", "示例商店")
                .put("payerId", "10001").put("payeeId", "10002").put("amount", 100).put("payeeAmount", 98);
    }

    private static void reject(JSONObject command, boolean refund) {
        Assert.expectThrows(ApiV3Exception.class,
                () -> ApiV3SettlementProcessor.command(bytes(command.toString()), refund));
    }

    @Test
    public void refundAcceptsOnlyTheOriginalOrderAndApp() {
        final var refund = new JSONObject().put("orderId", ID).put("appId", "store");
        Assert.assertEquals(ApiV3SettlementProcessor.command(bytes(refund.toString()), true).getString("orderId"), ID);
        reject(refund.put("amount", 100), true);
        reject(payment(), true);
    }

    @Test
    public void rejectTypeCoercionAndInvalidOrderDetails() {
        Assert.assertEquals(ApiV3SettlementProcessor.command(bytes(payment().toString()), false).getInt("amount"), 100);
        reject(payment().put("payerId", 10001), false);
        reject(payment().put("payeeId", "10001"), false);
        reject(payment().put("amount", "100"), false);
        reject(payment().put("amount", 1.1), false);
        reject(payment().put("amount", 1_000_001), false);
        reject(payment().put("payeeAmount", 101), false);
        reject(payment().put("payeeAmount", -1), false);
        reject(payment().put("orderId", "123"), false);
        reject(payment().put("appName", "a\nb"), false);
        reject(payment().put("userName", "unsupported"), false);
    }
}
