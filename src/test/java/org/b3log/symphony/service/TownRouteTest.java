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
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.Request;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.http.Response;
import org.b3log.latke.http.handler.RouteHandler;
import org.b3log.latke.http.handler.RouteResolution;
import org.b3log.latke.http.renderer.JsonRenderer;
import org.b3log.symphony.processor.ApiV3FarmProcessor;
import org.b3log.symphony.processor.ApiV3TownPondProcessor;
import org.b3log.symphony.processor.ApiV3TownProcessor;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.testng.Assert.*;

/** 在单独进程里用真实路由、原始 JSON、授权中间件和临时账号库验证接口。 */
public class TownRouteTest extends PondFixture {
    static final String TOWN = "/api/v3/me/town";
    static final String POND = TOWN + "/pond";
    final ApiV3TownPondProcessor pondProcessor = new ApiV3TownPondProcessor();
    final ApiV3TownProcessor townProcessor = new ApiV3TownProcessor();
    static final String FARM = "/api/v3/me/farm";
    final ApiV3FarmProcessor processor = new ApiV3FarmProcessor();

    TownRouteTest() throws Exception {
        ApiV3SecurityTest.inject(processor, "farm", farm);
        ApiV3FarmProcessor.registerRoutes(processor, auth, writes);
        ApiV3SecurityTest.inject(townProcessor, "town", town);
        ApiV3TownProcessor.registerRoutes(townProcessor, auth, writes);
        ApiV3SecurityTest.inject(pondProcessor, "pond", pond);
        ApiV3TownPondProcessor.registerRoutes(pondProcessor, auth, writes);
        Dispatcher.mapping();
    }

    JSONObject call(String path, String token, String body, String key, Map<String, String> query, int expected) throws Exception {
        var method = body == null ? HttpMethod.GET : HttpMethod.POST;
        var raw = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, method, path);
        try {
            if (token != null) raw.headers().set("Authorization", "Bearer " + token);
            if (key != null) raw.headers().set("Idempotency-Key", key);
            if (body != null) {
                raw.headers().set("Content-Type", "application/json");
                raw.content().writeBytes(body.getBytes(StandardCharsets.UTF_8));
            }
            var request = new Request(null, raw) {
                @Override public String getRemoteAddr() { return "192.0.2.39"; }
            };
            var parse = Request.class.getDeclaredMethod("parseForm");
            parse.setAccessible(true);
            parse.invoke(request);
            request.setParams(query);
            request.setCookies(Set.of());
            var response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
            var context = new RequestContext(request, new Response(null, response));
            context.attr("user", new JSONObject().put("oId", "2"));
            context.addHandler(new RouteHandler());
            context.addHandler(current -> {
                var match = (RouteResolution) current.attr("MATCH_RESULT");
                try {
                    Object handler = path.startsWith(POND) ? pondProcessor : path.startsWith(TOWN) ? townProcessor : processor;
                    match.getContextHandlerMeta().getInvokeHolder().invoke(handler, current);
                } catch (ReflectiveOperationException error) {
                    throw new AssertionError(error);
                }
            });
            context.handle();
            if (expected != 0) assertEquals(response.status().code(), expected, path);
            assertEquals(response.headers().get("Cache-Control"), "no-store");
            final JSONObject json = ((JsonRenderer) context.getRenderer()).getJSONObject();
            if (response.status().code() >= 400) assertTrue(json.isNull("data"));
            else assertEquals(json.getInt("code"), 0);
            return new JSONObject().put("status", response.status().code()).put("json", json);
        } finally {
            raw.release();
        }
    }

    public static void main(String[] args) throws Exception {
        initialize();
        try (var f = new TownRouteTest()) {
            f.call(TOWN, null, null, null, Map.of("apiKey", "legacy"), 401);
            f.call(TOWN, "wrong", null, null, Map.of(), 403);
            f.call(TOWN, "owner", null, null, Map.of(), 200);
            f.call(TOWN + "/pinwheel", "owner", "{}", null, Map.of(), 422);
            f.call(TOWN + "/pinwheel", "owner", "{", "one", Map.of(), 400);
            f.call(TOWN + "/pinwheel", "owner", "{\"revision\":0,\"place\":true}", "one", Map.of(), 200);
            assertTrue(f.home().getBoolean("pinwheel"));
            String stamp = TOWN + "/stamp";
            String first = "{\"revision\":1,\"stop\":\"farm\"}";
            f.call(stamp, null, first, "seal", Map.of("apiKey", "legacy"), 401);
            f.call(stamp, "wrong", first, "seal", Map.of(), 403);
            f.call(stamp, "owner", first, null, Map.of(), 422);
            f.call(stamp, "owner", first.replace("farm", "void"), "seal", Map.of(), 422);
            f.call(stamp, "owner", first, "seal", Map.of(), 200);
            f.call(stamp, "owner", first, "seal", Map.of(), 200);
            f.call(stamp, "owner", first, "other", Map.of(), 409);
            var page = f.call(TOWN, "owner", null, null, Map.of(), 200).getJSONObject("json").getJSONObject("data");
            assertEquals(page.getInt("revision"), 2);
            assertEquals(page.getJSONArray("stamps").getJSONObject(0).getString("stop"), "farm");
            assertTrue(page.getJSONObject("harvest").isNull("shift"));
            var kitchen = Map.of("harvest-open", "{\"revision\":2,\"car\":\"\"}",
                    "harvest-serve", "{\"revision\":3,\"guest\":\"boat\",\"dish\":\"soup\",\"crop\":\"\"}",
                    "harvest-banner", "{\"revision\":4,\"banner\":\"boat\"}");
            for (var action : List.of("harvest-open", "harvest-serve", "harvest-banner")) {
                var path = TOWN + "/" + action;
                var input = kitchen.get(action);
                f.call(path, null, input, action, Map.of("apiKey", "legacy"), 401);
                f.call(path, "wrong", input, action, Map.of(), 403);
                f.call(path, "owner", input, null, Map.of(), 422);
                f.call(path, "owner", input, action, Map.of(), 200);
                f.call(path, "owner", input, action, Map.of(), 200);
                f.call(path, "owner", input, "other", Map.of(), 409);
            }
            assertEquals(f.home().getJSONObject("harvest").getString("banner"), "boat");
            assertEquals(f.home().getInt("revision"), 5);
            f.call(POND, null, null, null, Map.of("apiKey", "legacy"), 401);
            f.call(POND, "wrong", null, null, Map.of(), 403);
            f.call(POND, "owner", null, null, Map.of(), 200);
            f.call(POND + "/friends", "owner", null, null, Map.of(), 403);
            f.call(POND + "/visits", "owner", "{}", null, Map.of(), 422);
            f.call(POND + "/visits", "owner", "{", "bad", Map.of(), 400);
            f.call(POND + "/visits", "owner", "{\"revision\":0,\"allow\":true}", "first", Map.of(), 200);
            f.call(POND + "/friends", "owner", null, null, Map.of("p", "1"), 200);
            f.call(POND + "/friends", "owner", null, null, Map.of("peerId", "2"), 403);
            f.call(POND + "/friends", "owner", null, null, Map.of("p", "0"), 422);
            f.call(POND + "/gather", "owner", "{\"revision\":1,\"spot\":\"bridge\"}", "gather", Map.of(), 200);
            assertEquals(f.pondState().getInt("revision"), 2);
            f.call(FARM, null, null, null, Map.of("apiKey", "legacy"), 401);
            f.call(FARM, "wrong", null, null, Map.of(), 403);
            f.call(FARM, "owner", null, null, Map.of(), 200);
            f.call(FARM + "/friends", "owner", null, null, Map.of("p", "1"), 200);
            f.call(FARM + "/open", "owner", "{}", null, Map.of(), 422);
            f.call(FARM + "/open", "owner", "{", "one", Map.of(), 400);
            f.call(FARM + "/open", "owner", "{\"revision\":0}", "one", Map.of(), 200);
            f.call(FARM + "/sow", "owner", "{\"revision\":1,\"plot\":0,\"crop\":\"rice\"}", "two", Map.of(), 200);
            assertEquals(f.stored().getInt("revision"), 2);
        }
        System.out.println("小镇、池塘和农场路由验证通过");
    }
}
