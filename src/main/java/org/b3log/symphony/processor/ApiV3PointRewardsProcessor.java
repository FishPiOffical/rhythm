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
import org.b3log.symphony.service.GrowthRewardService;
import org.b3log.symphony.service.PointRewardsService;
import org.b3log.symphony.service.ProfessionPointBudget;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3UserCapabilities;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

import java.util.Set;

@Singleton
public class ApiV3PointRewardsProcessor {
    @Inject private PointRewardsService rewards;
    @Inject private GrowthRewardService growth;
    @Inject private ProfessionPointBudget budget;

    public static void register() {
        final var beans = BeanManager.getInstance();
        final var p = beans.getReference(ApiV3PointRewardsProcessor.class);
        final var auth = beans.getReference(ApiV3AuthMidware.class);
        final var writes = beans.getReference(ApiV3WriteMidware.class);
        Dispatcher.get("/api/v3/me/point-rewards", p::status, auth::activityRead);
        Dispatcher.post("/api/v3/me/point-rewards/claim", p::claim, auth::activityWrite, writes::handle);
    }

    private static String actor(final RequestContext context) {
        if (!ApiV3UserCapabilities.website((JSONObject) context.attr(ApiV3Processor.IDENTITY)))
            throw ApiV3Requests.forbidden();
        return ApiV3Requests.viewer(context).getString(Keys.OBJECT_ID);
    }

    public void status(final RequestContext context) {
        ApiV3Requests.read(context, () -> {
            final String actor = actor(context);
            return growth.progress(actor).put("days", rewards.days(actor))
                    .put("professionMonth", budget.progress(actor, System.currentTimeMillis()));
        });
    }

    public void claim(final RequestContext context) {
        ApiV3Requests.respond(context, () -> {
            final String actor = actor(context);
            final JSONObject body = ApiV3WriteInputs.body(context, Set.of("date"), false, 128);
            return rewards.claim(actor, ApiV3WriteInputs.string(body, "date", 8, false),
                    ApiV3WriteInputs.idempotencyKey(context));
        });
    }
}
