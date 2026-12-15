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

import org.b3log.latke.Keys;
import org.b3log.latke.Latkes;
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.latke.model.User;
import org.b3log.symphony.model.Common;
import org.b3log.symphony.processor.middleware.ApiV3WriteMidware;
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.service.GardenService;
import org.b3log.symphony.service.GardenService.EnvelopeSession;
import org.b3log.symphony.util.ApiV3ConsentSecurity;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.b3log.symphony.util.Sessions;
import org.json.JSONObject;

import java.util.Set;

/** 经典聊天室的游园红包。只允许查看和领取一个已知编号的红包。 */
@Singleton
public class ClassicGardenEnvelopeProcessor {
    private static final String SESSION = "gardenEnvelopeSession";
    @Inject private GardenService garden;

    public static void register() {
        final var beans = BeanManager.getInstance();
        registerRoutes(beans.getReference(ClassicGardenEnvelopeProcessor.class),
                beans.getReference(LoginCheckMidware.class), beans.getReference(ApiV3WriteMidware.class));
    }

    static void registerRoutes(final ClassicGardenEnvelopeProcessor p, final LoginCheckMidware login,
                               final ApiV3WriteMidware writes) {
        Dispatcher.get("/api/garden/envelopes/{id}", p::detail, login::handle, p::cookieOnly);
        Dispatcher.post("/api/garden/envelopes/{id}/claim", p::claim, login::handle, p::cookieOnly, writes::handle);
    }

    JSONObject cookie(final RequestContext context) {
        return Sessions.currentCookieUser(context.getRequest());
    }

    String csrf(final JSONObject owner) {
        return Sessions.getCSRFTokenForUser(owner);
    }

    public void cookieOnly(final RequestContext context) {
        final JSONObject body = context.requestJSON();
        final JSONObject owner = cookie(context);
        if (owner == null || !(context.attr(User.USER) instanceof JSONObject user)
                || !owner.optString(Keys.OBJECT_ID).matches("[1-9][0-9]{0,18}")
                || !owner.getString(Keys.OBJECT_ID).equals(user.optString(Keys.OBJECT_ID))
                || context.param("apiKey") != null || context.header("apiKey") != null
                || context.header("Authorization") != null || body != null && body.has("apiKey")) {
            ApiV3Processor.error(context, 401, "unauthorized", "请先在本站登录");
            context.abort();
            return;
        }
        if (!ApiV3ConsentSecurity.sameOrigin(Latkes.getServePath(), context.header("Origin"),
                context.header("Referer"), context.header("Sec-Fetch-Site"))) {
            ApiV3Processor.error(context, 403, "forbidden", "请从本站聊天室查看红包");
            context.abort();
            return;
        }
        final String actor = owner.getString(Keys.OBJECT_ID);
        if (!actor.equals(context.header("X-Garden-Actor"))) {
            ApiV3Processor.error(context, 403, "garden_session_changed", "登录账号已变化，请刷新页面");
            context.abort();
            return;
        }
        if ("POST".equals(context.method())) {
            if (!ApiV3ConsentSecurity.validCsrf(csrf(owner), context.header(Common.CSRF_TOKEN))) {
                ApiV3Processor.error(context, 403, "forbidden", "请刷新页面后重试");
                context.abort();
                return;
            }
            // 仅提供共享写入额度需要的用户编号，不授予任何 Bearer 权限。
            context.attr(ApiV3Processor.IDENTITY, new JSONObject().put("user", new JSONObject().put(Keys.OBJECT_ID, actor)));
        }
        context.attr(SESSION, new EnvelopeSession(actor, owner.optString("websiteFamily")));
        try {
            context.handle();
        } finally {
            context.setHeader("Vary", "Cookie, X-Garden-Actor");
        }
    }

    private static String id(final RequestContext context) {
        final String value = context.pathVar("id");
        if (value == null || !value.matches("[a-f0-9]{32}")) throw ApiV3WriteInputs.invalid();
        return value;
    }

    public void detail(final RequestContext context) {
        ApiV3Requests.read(context, () -> garden.envelopeDetail((EnvelopeSession) context.attr(SESSION), id(context)));
    }

    public void claim(final RequestContext context) {
        ApiV3Requests.respond(context, () -> {
            final String id = id(context);
            final JSONObject input = ApiV3WriteInputs.body(context, Set.of("id"), false, 1024);
            if (!id.equals(input.opt("id"))) throw ApiV3WriteInputs.invalid();
            return garden.claimEnvelope((EnvelopeSession) context.attr(SESSION), id, ApiV3WriteInputs.idempotencyKey(context));
        });
    }
}
