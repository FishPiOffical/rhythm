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
import org.b3log.symphony.processor.middleware.ApiV3AuthMidware;
import org.b3log.symphony.processor.middleware.ApiV3WriteMidware;
import org.b3log.symphony.service.FarmService;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

@Singleton
public class ApiV3FarmProcessor {
    @Inject private FarmService farm;

    public static void register() {
        final var beans = BeanManager.getInstance();
        registerRoutes(beans.getReference(ApiV3FarmProcessor.class), beans.getReference(ApiV3AuthMidware.class),
                beans.getReference(ApiV3WriteMidware.class));
    }

    public static void registerRoutes(ApiV3FarmProcessor processor, ApiV3AuthMidware auth, ApiV3WriteMidware writes) {
        Dispatcher.get("/api/v3/me/farm", processor::state, auth::profileRead);
        Dispatcher.get("/api/v3/me/farm/friends", processor::friends, auth::profileRead);
        Dispatcher.get("/api/v3/me/farm/challenges", processor::challenges, auth::profileRead);
        Dispatcher.post("/api/v3/me/farm/{action}", processor::write, auth::settingsWrite, writes::handle);
    }

    public void state(final RequestContext context) {
        ApiV3Requests.read(context, () -> farm.state((JSONObject) context.attr(ApiV3Processor.IDENTITY)));
    }

    public void friends(final RequestContext context) {
        ApiV3Requests.read(context, () -> farm.friends((JSONObject) context.attr(ApiV3Processor.IDENTITY),
                ApiV3Requests.number(context, "p", 1, 100000)));
    }

    public void challenges(final RequestContext context) {
        ApiV3Requests.read(context, () -> farm.challenges((JSONObject) context.attr(ApiV3Processor.IDENTITY),
                ApiV3Requests.number(context, "p", 1, 100000)));
    }

    public void write(final RequestContext context) {
        ApiV3Requests.respond(context, () -> farm.command((JSONObject) context.attr(ApiV3Processor.IDENTITY),
                context.pathVar("action"), ApiV3WriteInputs.idempotencyKey(context),
                ApiV3WriteInputs.objectBody(context, false, 1024)));
    }
}
