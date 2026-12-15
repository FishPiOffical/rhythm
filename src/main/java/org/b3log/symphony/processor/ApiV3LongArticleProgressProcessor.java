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

import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.latke.model.User;
import org.b3log.symphony.processor.middleware.ApiV3AuthMidware;
import org.b3log.symphony.processor.middleware.ApiV3WriteMidware;
import org.b3log.symphony.processor.middleware.CSRFMidware;
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.service.LongArticleReadCaptureService;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.b3log.symphony.util.Sessions;
import org.json.JSONObject;

import java.util.Set;

@Singleton
public class ApiV3LongArticleProgressProcessor {
    @Inject private LongArticleReadCaptureService reads;

    public static void register() {
        final var beans = BeanManager.getInstance();
        final var p = beans.getReference(ApiV3LongArticleProgressProcessor.class);
        final var auth = beans.getReference(ApiV3AuthMidware.class);
        final var writes = beans.getReference(ApiV3WriteMidware.class);
        Dispatcher.post("/api/v3/articles/{articleId}/reading-progress", p::progress,
                auth::contentRead, auth::activityWrite, writes::handle);
        Dispatcher.post("/article/{articleId}/reading-start", p::classicStart,
                beans.getReference(LoginCheckMidware.class)::handle, beans.getReference(CSRFMidware.class)::check);
        Dispatcher.post("/article/{articleId}/reading-progress", p::classic,
                beans.getReference(LoginCheckMidware.class)::handle, beans.getReference(CSRFMidware.class)::check);
    }

    private String classicActor(final RequestContext context) {
        final JSONObject session = Sessions.getUser();
        final JSONObject viewer = (JSONObject) context.attr(User.USER);
        if (session == null || viewer == null || !session.getString("oId").equals(viewer.optString("oId")))
            throw ApiV3Requests.forbidden();
        return session.getString("oId");
    }

    // 经典站旧访问统计可能按 IP 去重或延迟执行。正文展示后单独确认本账号的登记再开始计时。
    public void classicStart(final RequestContext context) {
        ApiV3Requests.respond(context, () -> {
            final String id = ApiV3Requests.id(context, "articleId");
            ApiV3WriteInputs.body(context, Set.of(), true, 128);
            return new JSONObject().put("articleId", id).put("recorded", reads.recordCurrent(id, classicActor(context)));
        });
    }

    public void classic(final RequestContext context) {
        ApiV3Requests.respond(context, () -> record(context, classicActor(context)));
    }

    public void progress(final RequestContext context) {
        ApiV3Requests.respond(context, () -> record(context, ApiV3Requests.viewer(context).getString("oId")));
    }

    private JSONObject record(final RequestContext context, final String actor) {
        final String id = ApiV3Requests.id(context, "articleId");
        final JSONObject body = ApiV3WriteInputs.body(context, Set.of("visibleSeconds", "progress"), false, 128);
        final boolean counted = reads.qualify(id, actor,
                ApiV3WriteInputs.integer(body, "visibleSeconds", 0, 15, 86400),
                ApiV3WriteInputs.integer(body, "progress", 0, 20, 100));
        return new JSONObject().put("articleId", id).put("counted", counted);
    }
}
