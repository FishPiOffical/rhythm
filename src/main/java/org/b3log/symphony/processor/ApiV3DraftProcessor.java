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
import org.b3log.symphony.service.ApiV3DraftMgmtService;
import org.b3log.symphony.service.ApiV3DraftScheduleService;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3DraftInputs;
import org.b3log.symphony.util.ApiV3DraftScheduleInputs;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

import java.util.Set;

@Singleton
public class ApiV3DraftProcessor {
    @Inject
    private ApiV3DraftMgmtService drafts;
    @Inject
    private ApiV3DraftScheduleService schedules;

    public static void register() {
        final BeanManager beans = BeanManager.getInstance();
        final ApiV3DraftProcessor processor = beans.getReference(ApiV3DraftProcessor.class);
        final ApiV3AuthMidware auth = beans.getReference(ApiV3AuthMidware.class);
        final ApiV3WriteMidware writes = beans.getReference(ApiV3WriteMidware.class);
        Dispatcher.post("/api/v3/me/drafts/schedule", processor::schedule, auth::contentWrite, writes::handle);
        Dispatcher.post("/api/v3/me/drafts", processor::create, auth::contentWrite, writes::handle);
        Dispatcher.put("/api/v3/me/drafts/{draftId}", processor::update, auth::contentWrite, writes::handle);
        Dispatcher.delete("/api/v3/me/drafts/{draftId}", processor::remove, auth::contentWrite, writes::handle);
    }

    public void schedule(final RequestContext context) {
        ApiV3Requests.respond(context, () -> {
            final JSONObject body = ApiV3WriteInputs.body(context, ApiV3DraftScheduleInputs.FIELDS, false);
            return schedules.schedule(ApiV3Requests.viewer(context), body, ApiV3WriteInputs.idempotencyKey(context));
        });
    }

    public void create(final RequestContext context) {
        ApiV3Requests.respond(context, () -> saveResult(context, null));
    }

    public void update(final RequestContext context) {
        ApiV3Requests.respond(context, () -> saveResult(context, ApiV3Requests.id(context, "draftId")));
    }

    private JSONObject saveResult(final RequestContext context, final String id) throws Exception {
        final JSONObject body = ApiV3WriteInputs.body(context, ApiV3DraftInputs.FIELDS, false);
        return drafts.save(userId(context), id, ApiV3WriteInputs.idempotencyKey(context), body);
    }

    public void remove(final RequestContext context) {
        ApiV3Requests.respond(context, () -> {
            ApiV3WriteInputs.body(context, Set.of(), true);
            return drafts.remove(userId(context), ApiV3Requests.id(context, "draftId"), ApiV3WriteInputs.idempotencyKey(context));
        });
    }

    private static String userId(final RequestContext context) {
        return ApiV3Requests.viewer(context).optString(Keys.OBJECT_ID);
    }
}
