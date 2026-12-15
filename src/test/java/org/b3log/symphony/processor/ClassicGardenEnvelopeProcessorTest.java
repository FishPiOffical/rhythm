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
import org.b3log.latke.model.User;
import org.b3log.symphony.processor.middleware.ApiV3WriteMidware;
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.service.GardenService;
import org.json.JSONObject;
import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.testng.Assert.*;

/** 在独立进程中核对真实 Latke 路由，不修改其他测试共用的路由表。 */
public class ClassicGardenEnvelopeProcessorTest {
    private static final String ID = "a".repeat(32);
    private static final String READ = "/api/garden/envelopes/" + ID;
    private static final String BODY = new JSONObject().put("id", ID).toString();
    private static final String SITE = "https://garden.invalid";
    private String cookie = "12", actor = "12", origin = SITE;
    private boolean csrf = true, legacy, bearer, key = true;
    private int claims;
    private final ClassicGardenEnvelopeProcessor processor = new ClassicGardenEnvelopeProcessor() {
        @Override JSONObject cookie(final RequestContext context) {
            return cookie == null ? null : new JSONObject().put("oId", cookie).put("websiteFamily", "f".repeat(32));
        }
        @Override String csrf(final JSONObject owner) { return "garden-test"; }
    };

    @Test
    public void envelopeRoutes() throws Exception {
        final String cp = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        final var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", cp, ClassicGardenEnvelopeProcessorTest.class.getName()).inheritIO().start();
        try {
            assertTrue(process.waitFor(40, TimeUnit.SECONDS));
            assertEquals(process.exitValue(), 0);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private void register() throws Exception {
        final var field = ClassicGardenEnvelopeProcessor.class.getDeclaredField("garden");
        field.setAccessible(true);
        field.set(processor, new GardenService() {
            @Override public JSONObject envelopeDetail(final EnvelopeSession session, final String id) {
                assertEquals(session.actor(), "12");
                assertEquals(session.family(), "f".repeat(32));
                assertEquals(id, ID);
                return new JSONObject().put("detail", new JSONObject().put("id", id));
            }

            @Override public JSONObject claimEnvelope(final EnvelopeSession session, final String id, final String originalKey) {
                assertEquals(session.actor(), "12");
                assertEquals(session.family(), "f".repeat(32));
                assertEquals(id, ID);
                assertEquals(originalKey, "same-key");
                claims++;
                return new JSONObject().put("id", id).put("action", "envelope-claim");
            }
        });
        ClassicGardenEnvelopeProcessor.registerRoutes(processor, new LoginCheckMidware() {
            @Override public void handle(final RequestContext context) {
                context.attr(User.USER, new JSONObject().put("oId", "12"));
                context.handle();
            }
        }, new ApiV3WriteMidware());
        Dispatcher.mapping();
    }

    private JSONObject call(final String body, final int status) throws Exception {
        final String path = body == null ? READ : READ + "/claim";
        final var raw = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, body == null ? HttpMethod.GET : HttpMethod.POST, path);
        try {
            if (actor != null) raw.headers().set("X-Garden-Actor", actor);
            if (csrf) raw.headers().set("csrfToken", "garden-test");
            if (bearer) raw.headers().set("Authorization", "Bearer fixture");
            if (origin != null) raw.headers().set(body == null ? "Referer" : "Origin",
                    body == null ? origin + "/cr" : origin);
            if (body != null) {
                raw.headers().set("Content-Type", "application/json");
                if (key) raw.headers().set("Idempotency-Key", "same-key");
                raw.content().writeBytes(body.getBytes(StandardCharsets.UTF_8));
            }
            final var request = new Request(null, raw) {
                @Override public String getRemoteAddr() { return "192.0.2.51"; }
            };
            final var parse = Request.class.getDeclaredMethod("parseForm");
            parse.setAccessible(true);
            parse.invoke(request);
            request.setParams(legacy ? Map.of("apiKey", "legacy") : Map.of());
            request.setCookies(Set.of());
            final var response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
            final var context = new RequestContext(request, new Response(null, response));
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
            assertEquals(response.status().code(), status, path);
            assertEquals(response.headers().get("Cache-Control"), "no-store");
            if (status == 200) assertEquals(response.headers().get("Vary"), "Cookie, X-Garden-Actor");
            return ((JsonRenderer) context.getRenderer()).getJSONObject();
        } finally {
            raw.release();
        }
    }

    private void exercise() throws Exception {
        register();
        cookie = null;
        call(null, 401);
        cookie = "13";
        call(BODY, 401);
        cookie = "12";
        legacy = true;
        call(null, 401);
        legacy = false;
        bearer = true;
        call(BODY, 401);
        bearer = false;
        call("{\"apiKey\":\"legacy\"}", 401);
        actor = null;
        call(null, 403);
        actor = "13";
        assertEquals(call(BODY, 403).getString("code"), "garden_session_changed");
        actor = "12";
        origin = "https://other.invalid";
        call(null, 403);
        call(BODY, 403);
        origin = SITE;
        csrf = false;
        assertEquals(call(null, 200).getJSONObject("data").getJSONObject("detail").getString("id"), ID);
        assertEquals(call(BODY, 403).getString("code"), "forbidden");
        csrf = true;
        key = false;
        call(BODY, 422);
        key = true;
        call("{}", 422);
        call(BODY.replace('a', 'b'), 422);
        call(new JSONObject(BODY).put("action", "envelope-send").toString(), 422);
        assertEquals(claims, 0);
        assertEquals(call(BODY, 200).getJSONObject("data").getString("action"), "envelope-claim");
        assertEquals(claims, 1);
    }

    public static void main(final String[] args) throws Exception {
        final var props = new Properties();
        props.setProperty("runtimeDatabase", "NONE");
        props.setProperty("runtimeCache", "NONE");
        props.setProperty("contextPath", "");
        Latkes.setLatkeProps(props);
        Latkes.setLocalProps(props);
        Latkes.setServerHost("garden.invalid");
        Latkes.setServerScheme("https");
        Latkes.setServerPort("443");
        new ClassicGardenEnvelopeProcessorTest().exercise();
    }
}
