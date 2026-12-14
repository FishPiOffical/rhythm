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
import org.b3log.latke.http.handler.RouteResolution;
import org.b3log.latke.http.renderer.JsonRenderer;
import org.b3log.symphony.processor.middleware.ApiV3AuthMidware;
import org.b3log.symphony.processor.middleware.ApiV3WriteMidware;
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.service.ApiV3TokenMgmtService;
import org.b3log.symphony.service.ContestService;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.testng.Assert.*;

/** 在独立进程中使用真实 Latke 路由与原始 Netty 请求，不访问用户库或写入业务数据。 */
public class ApiV3ContestProcessorTest {
    private static final String VOTE = "/api/v3/contests/55/ballot";
    private static final String BODY = "{\"choices\":[1],\"version\":1}";
    private final ApiV3ContestProcessor processor = new ApiV3ContestProcessor();

    private void register() throws Exception {
        final var auth = new ApiV3AuthMidware();
        final var service = ApiV3AuthMidware.class.getDeclaredField("apiV3TokenMgmtService");
        service.setAccessible(true);
        service.set(auth, new ApiV3TokenMgmtService() {
            @Override
            public JSONObject authenticate(final String token) {
                return new JSONObject().put("clientId", "other".equals(token) ? "third" : WEBSITE_CLIENT)
                        .put("scope", "read".equals(token) ? "profile.read" : "profile.read settings.write")
                        .put("user", new JSONObject().put("oId", token));
            }
        });
        final var field = ApiV3ContestProcessor.class.getDeclaredField("contests");
        field.setAccessible(true);
        field.set(processor, new ContestService() {
            @Override
            public JSONObject list(final Actor actor, final int page, final String phase) {
                return new JSONObject().put("actor", actor.id()).put("p", page).put("phase", phase);
            }

            @Override
            public JSONObject write(final Actor actor, final String id, final String action, final String key,
                                    final JSONObject body) {
                assertNotNull(actor.identity());
                assertEquals(id, "55");
                assertEquals(action, "ballot");
                assertTrue(body.similar(new JSONObject(BODY)));
                return new JSONObject().put("actor", actor.id()).put("shared", actor.sharedOrigin());
            }
        });
        ApiV3ContestProcessor.registerRoutes(processor, auth, new ApiV3WriteMidware());
        ApiV3ContestProcessor.registerClassicRoutes(processor, new LoginCheckMidware() {
            @Override public void handle(final RequestContext context) {
                // 模拟旧版登录已基于 apiKey 找到用户，但实际没有 Cookie 会话。
                context.handle();
            }
        });
        Dispatcher.mapping();
    }

    private JSONObject call(final String path, final String principal, final String body, final String key,
                            final int expected) throws Exception {
        final HttpMethod method = body == null ? HttpMethod.GET : HttpMethod.POST;
        final var raw = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, method, path);
        try {
            if (principal != null) raw.headers().set("Authorization", "Bearer " + principal);
            if (key != null) raw.headers().set("Idempotency-Key", key);
            if (body != null) {
                raw.headers().set("Content-Type", "application/json");
                raw.content().writeBytes(body.getBytes(StandardCharsets.UTF_8));
            }
            final var request = new Request(null, raw) {
                @Override public String getRemoteAddr() { return "192.0.2.47"; }
            };
            final var parse = Request.class.getDeclaredMethod("parseForm");
            parse.setAccessible(true);
            parse.invoke(request);
            request.setParams(Map.of("apiKey", "legacy", "p", "2", "phase", "VOTING"));
            request.setCookies(Set.of());
            final var response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
            final var context = new RequestContext(request, new Response(null, response));
            context.attr("user", new JSONObject().put("oId", "99"));
            context.addHandler(new RouteHandler());
            context.addHandler(current -> {
                final var match = (RouteResolution) current.attr("MATCH_RESULT");
                try {
                    match.getContextHandlerMeta().getInvokeHolder().invoke(processor, current);
                } catch (final ReflectiveOperationException error) {
                    throw new AssertionError(error);
                }
            });
            context.handle();
            assertEquals(response.status().code(), expected, method + " " + path);
            assertEquals(response.headers().get("Cache-Control"), "no-store");
            final JSONObject json = ((JsonRenderer) context.getRenderer()).getJSONObject();
            if (expected >= 400) {
                assertTrue(json.isNull("data"));
                return json;
            }
            assertEquals(json.getInt("code"), 0);
            return json.getJSONObject("data");
        } finally {
            raw.release();
        }
    }

    public static void main(final String[] args) throws Exception {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("runtimeCache", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
        final var test = new ApiV3ContestProcessorTest();
        test.register();
        test.call("/api/contests", "12", null, null, 401);
        test.call("/api/admin/contests/55/review", "12", "{}", "review", 401);
        test.call("/api/v3/contests", null, null, null, 401);
        test.call("/api/v3/contests", "other", null, null, 403);
        final var list = test.call("/api/v3/contests", "12", null, null, 200);
        assertEquals(list.getString("actor"), "12");
        assertEquals(list.getInt("p"), 2);
        assertEquals(list.getString("phase"), "VOTING");
        test.call(VOTE, "read", BODY, "vote", 403);
        test.call(VOTE, "other", BODY, "vote", 403);
        test.call(VOTE, "12", BODY, null, 422);
        for (final String invalid : List.of("", "[]", "{", "{\"version\":1,\"version\":2}")) {
            test.call(VOTE, "12", invalid, "bad", 400);
        }
        test.call(VOTE, "12", " ".repeat(65535) + "{}", "bad", 413);
        for (final String voter : List.of("12", "12", "12", "13", "14")) {
            final var receipt = test.call(VOTE, voter, BODY, "vote", 200);
            assertEquals(receipt.getString("actor"), voter);
            assertFalse(receipt.getBoolean("shared"));
        }
        assertTrue(test.call(VOTE, "15", BODY, "vote", 200).getBoolean("shared"));
        assertFalse(ApiV3ContestProcessor.RecentVoters.from("56", "192.0.2.47").shared("other"));
        assertFalse(ApiV3ContestProcessor.RecentVoters.from("55", "192.0.2.48").shared("other"));
    }
}
