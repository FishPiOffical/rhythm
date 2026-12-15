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
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.symphony.processor.middleware.ApiV3AuthMidware;
import org.b3log.symphony.processor.middleware.ApiV3WriteMidware;
import org.b3log.symphony.service.ApiV3ActivityMgmtService;
import org.b3log.symphony.service.ApiV3TokenMgmtService;
import org.json.JSONObject;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;

import java.util.Set;

@Singleton
public class ApiV3ActivityProcessor {
    @Inject
    private ApiV3ActivityMgmtService management;

    public static void register() {
        final BeanManager beans = BeanManager.getInstance();
        final ApiV3ActivityProcessor p = beans.getReference(ApiV3ActivityProcessor.class);
        final ApiV3AuthMidware auth = beans.getReference(ApiV3AuthMidware.class);
        final ApiV3WriteMidware writes = beans.getReference(ApiV3WriteMidware.class);
        Dispatcher.get("/api/v3/me/activity/yesterday-reward", p::status, auth::activityRead);
        Dispatcher.post("/api/v3/me/activity/yesterday-reward", p::claim, auth::activityWrite, writes::handle);
        Dispatcher.post("/api/v3/me/activity/article-views", p::articleView, auth::activityWrite, writes::handle);
        ApiV3ContestProcessor.register();
    }

    public void status(final RequestContext c) {
        ApiV3Requests.read(c, () -> management.status(actor(c)));
    }

    public void articleView(final RequestContext c) {
        ApiV3Requests.respond(c, () -> {
            final JSONObject identity = (JSONObject) c.attr(ApiV3Processor.IDENTITY);
            if (identity == null || !ApiV3TokenMgmtService.hasScope(identity.optString("scope"), "content.read"))
                throw ApiV3Requests.forbidden();
            final var body = ApiV3WriteInputs.body(c, Set.of("articleId"), false, 1024);
            return management.articleView(ApiV3Requests.viewer(c),
                    ApiV3WriteInputs.string(body, "articleId", 32, false), ApiV3WriteInputs.idempotencyKey(c));
        });
    }

    public void claim(final RequestContext c) {
        ApiV3Requests.respond(c, () -> {
            final var body = ApiV3WriteInputs.body(c, Set.of("expectedDate"), true);
            final String expectedDate = body.has("expectedDate") ? ApiV3WriteInputs.string(body, "expectedDate", 8, false) : null;
            return management.claim(actor(c), ApiV3WriteInputs.idempotencyKey(c), expectedDate);
        });
    }

    private static String actor(final RequestContext c) {
        return ApiV3Requests.viewer(c).optString(Keys.OBJECT_ID);
    }
}
