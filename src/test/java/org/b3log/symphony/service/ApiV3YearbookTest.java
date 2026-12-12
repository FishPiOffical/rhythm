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

import io.netty.handler.codec.http.DefaultFullHttpRequest;
import io.netty.handler.codec.http.DefaultHttpResponse;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import org.b3log.latke.Latkes;
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.Request;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.http.Response;
import org.b3log.latke.http.handler.RouteHandler;
import org.b3log.latke.http.renderer.JsonRenderer;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.symphony.processor.ApiV3PersonalProcessor;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.json.JSONObject;
import org.testng.Assert;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 走真实路由、授权、幂等和严格提交。队列在本测试中只记录授权后的账号。 */
public class ApiV3YearbookTest {
    private static class Fixture extends F {
        final ApiV3PersonalProcessor processor = new ApiV3PersonalProcessor();
        final ApiV3YearbookService yearbook = new ApiV3YearbookService();
        int attempts;
        boolean available;

        Fixture() throws Exception {
            sql(db, "CREATE TABLE receipts(oId TEXT PRIMARY KEY,responseJson TEXT,requestHash TEXT)");
            sql(db, "CREATE TABLE bookings(userId TEXT PRIMARY KEY)");
            inject(yearbook, "proofs", proof);
            inject(yearbook, "requests", new ApiV3RequestRepository() {
                public Transaction beginTransaction() { return begin(); }
                public boolean hasTransactionBegun() { return active(); }
                public JSONObject getForUpdate(final String id) throws RepositoryException {
                    final var found = selectSQL("SELECT * FROM receipts WHERE oId=? FOR UPDATE", id);
                    return found.isEmpty() ? null : found.getFirst();
                }
                public String add(final JSONObject row) throws RepositoryException {
                    sql(writer, "INSERT INTO receipts VALUES (?,?,?)", row.getString("oId"),
                            row.getString("responseJson"), row.getString("requestHash"));
                    return row.getString("oId");
                }
                public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                    sql(writer, "UPDATE receipts SET responseJson=? WHERE oId=?", row.getString("responseJson"), id);
                }
            });
            inject(yearbook, "queue", new YearbookQueueService() {
                @Override
                public JSONObject status(final String actor) throws RepositoryException {
                    final boolean reserved = !selectSQL("SELECT userId FROM bookings WHERE userId=?", actor).isEmpty();
                    return new JSONObject().put("state", reserved ? "reserved" : "available");
                }

                @Override
                public JSONObject request(final String actor) throws RepositoryException {
                    Assert.assertTrue(active());
                    if (!available) return new JSONObject().put("state", "upcoming");
                    attempts++;
                    sql(writer, "INSERT INTO bookings VALUES (?)", actor);
                    return new JSONObject().put("state", "ready").put("report", new JSONObject().put("activeDays", 40));
                }
            });
            inject(processor, "yearbook", yearbook);
            ApiV3PersonalProcessor.registerYearbook(processor, auth, writes);
            Dispatcher.mapping();
        }

        @Override
        List<JSONObject> selectSQL(final String query, final Object... params) throws RepositoryException {
            return super.selectSQL(query.replace(" FOR SHARE", ""), params);
        }

        JSONObject call(final String principal, final String body, final String key, final int expected) throws Exception {
            final boolean read = body == null;
            final String path = "/api/v3/me/yearbook/2026" + (read ? "" : "/reservation");
            final var raw = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, read ? HttpMethod.GET : HttpMethod.PUT, path);
            try {
                if (principal != null) raw.headers().set("Authorization", "Bearer " + principal);
                if (key != null) raw.headers().set("Idempotency-Key", key);
                raw.headers().set("X-Real-IP", "127.0.0.1");
                if (!read) {
                    raw.headers().set("Content-Type", "application/json");
                    raw.content().writeBytes(body.getBytes(StandardCharsets.UTF_8));
                }
                final var req = new Request(null, raw);
                final var parse = Request.class.getDeclaredMethod("parseForm");
                parse.setAccessible(true);
                parse.invoke(req);
                req.setParams(Map.of("userId", "2", "apiKey", "legacy"));
                final var response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
                final var context = new RequestContext(req, new Response(null, response));
                context.attr("user", new JSONObject().put("oId", "2"));
                context.addHandler(new RouteHandler());
                if (read) context.addHandler(processor::yearbookStatus);
                else context.addHandler(processor::reserveYearbook);
                context.handle();
                Assert.assertEquals(response.status().code(), expected);
                Assert.assertEquals(response.headers().get("Cache-Control"), "no-store");
                return ((JsonRenderer) context.getRenderer()).getJSONObject();
            } finally {
                raw.release();
            }
        }
    }

    public static void main(final String[] args) throws Exception {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
        try (var f = new Fixture()) {
            f.call(null, null, null, 401);
            f.call(null, "", "a", 401);
            f.call("wrong", null, null, 403);
            f.call("wrong", "", "a", 403);
            f.call("owner", "", null, 422);
            f.call("owner", "{\"userId\":\"2\"}", "a", 413);
            Assert.assertEquals(f.call("owner", "", "a", 409).getString("code"), "yearbook_not_open");
            Assert.assertTrue(rows(f.db, "SELECT * FROM receipts").isEmpty());

            f.available = true;
            Assert.assertEquals(f.call("owner", null, null, 200).getJSONObject("data").getString("state"), "available");
            Assert.assertTrue(rows(f.db, "SELECT * FROM bookings").isEmpty());
            f.fault = "commit";
            Assert.expectThrows(IllegalStateException.class, () -> f.yearbook.reserve(identity(), "a"));
            Assert.assertTrue(rows(f.db, "SELECT * FROM bookings").isEmpty());
            Assert.assertTrue(rows(f.db, "SELECT * FROM receipts").isEmpty());
            f.fault = "ack";
            Assert.expectThrows(IllegalStateException.class, () -> f.yearbook.reserve(identity(), "a"));
            f.fault = "";
            final var receipt = f.call("owner", "", "a", 200).getJSONObject("data");
            Assert.assertEquals(receipt.keySet(), Set.of("year"));
            Assert.assertEquals(receipt.getInt("year"), 2026);
            Assert.assertEquals(f.attempts, 2, "提交后断线重试不再登记");
            Assert.assertEquals(rows(f.db, "SELECT userId FROM bookings").getFirst().getString("userId"), "1");
            Assert.assertEquals(f.call("owner", null, null, 200).getJSONObject("data").getString("state"), "reserved");
            final var other = new JSONObject().put("tokenId", "102").put("user", new JSONObject().put("oId", "2"));
            Assert.assertEquals(f.yearbook.status(other).getString("state"), "available");
            error(403, () -> f.yearbook.reserve(other, "a"));
            sql(f.db, "UPDATE tokens SET clientId='third' WHERE oId='100'");
            f.call("owner", null, null, 403);
            f.call("owner", "", "a", 403);
            Assert.assertEquals(f.attempts, 2);
        }
    }
}
