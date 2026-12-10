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
import org.b3log.symphony.service.CultivationService;
import org.b3log.symphony.service.CultivationEconomyService;
import org.b3log.symphony.service.CultivationRankingService;
import org.b3log.symphony.service.CultivationDrawReportService;
import org.b3log.symphony.service.CultivationSparService;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONObject;

@Singleton
public class ApiV3CultivationProcessor {
    @Inject private CultivationService cultivation;
    @Inject private CultivationRankingService rankings;
    @Inject private CultivationEconomyService economy;
    @Inject private CultivationDrawReportService drawReports;
    @Inject private CultivationSparService sparring;

    public static void register() {
        final var beans = BeanManager.getInstance();
        final var processor = beans.getReference(ApiV3CultivationProcessor.class);
        final var auth = beans.getReference(ApiV3AuthMidware.class);
        final var writes = beans.getReference(ApiV3WriteMidware.class);
        registerRoutes(processor, auth, writes);
    }

    public static void registerRoutes(final ApiV3CultivationProcessor processor, final ApiV3AuthMidware auth,
                                      final ApiV3WriteMidware writes) {
        Dispatcher.get("/api/v3/admin/cultivation/economy", processor::economy, auth::profileRead);
        Dispatcher.get("/api/v3/admin/cultivation/draws", processor::drawReport, auth::profileRead);
        Dispatcher.get("/api/v3/cultivation/ranking", processor::ranking, auth::profileRead);
        Dispatcher.get("/api/v3/cultivation/catalog", processor::catalog, auth::profileRead);
        Dispatcher.get("/api/v3/me/cultivation", processor::state, auth::profileRead);
        Dispatcher.get("/api/v3/me/cultivation/portrait-style", processor::portraitStyle, auth::profileRead);
        Dispatcher.put("/api/v3/me/cultivation/portrait-style", processor::setPortraitStyle, auth::settingsWrite, writes::handle);
        Dispatcher.get("/api/v3/me/cultivation/spar", processor::spar, auth::profileRead);
        Dispatcher.get("/api/v3/me/cultivation/{action}/receipt", processor::paidReceipt, auth::profileRead);
        Dispatcher.post("/api/v3/me/cultivation/{action}", processor::command, auth::settingsWrite, writes::handle);
    }

    public void economy(final RequestContext context) {
        ApiV3Requests.read(context, () -> economy.report(identity(context), context.param("from"), context.param("to"), context.param("realm")));
    }

    public void drawReport(final RequestContext context) {
        ApiV3Requests.read(context, () -> drawReports.report(identity(context), context.param("from"), context.param("to"),
                ApiV3Requests.text(context.param("player"), 64, false), ApiV3Requests.text(context.param("target"), 32, false),
                ApiV3Requests.text(context.param("result"), 12, false),
                ApiV3Requests.choice(context, "view", "detail", java.util.Set.of("detail", "player")),
                ApiV3Requests.number(context, "page", 1, Integer.MAX_VALUE / 100), ApiV3Requests.number(context, "pageSize", 20, 100)));
    }

    public void ranking(final RequestContext context) {
        ApiV3Requests.read(context, () -> rankings.read(identity(context), ApiV3Requests.page(context), ApiV3Requests.size(context)));
    }

    public void catalog(final RequestContext context) {
        ApiV3Requests.read(context, () -> cultivation.catalog(identity(context)));
    }

    public void state(final RequestContext context) {
        ApiV3Requests.read(context, () -> cultivation.state(identity(context), "2".equals(context.param("facePalette"))));
    }

    public void portraitStyle(final RequestContext context) {
        ApiV3Requests.read(context, () -> cultivation.portraitStyle(identity(context)));
    }

    public void setPortraitStyle(final RequestContext context) {
        ApiV3Requests.respond(context, () -> cultivation.setPortraitStyle(identity(context),
                ApiV3WriteInputs.idempotencyKey(context), ApiV3WriteInputs.objectBody(context, false, 128)));
    }

    public void spar(final RequestContext context) {
        ApiV3Requests.read(context, () -> sparring.read(identity(context), context.param("itemId"),
                context.param("target"), context.param("seal"), context.param("scenario"), context.param("region"),
                context.param("comparison"), context.param("mark"), context.param("discipline"), context.param("oath")));
    }

    public void paidReceipt(final RequestContext context) {
        ApiV3Requests.read(context, () -> cultivation.paidReceipt(identity(context), context.pathVar("action"),
                ApiV3WriteInputs.idempotencyKey(context)));
    }

    public void command(final RequestContext context) {
        final String action = context.pathVar("action");
        ApiV3Requests.respond(context, () -> cultivation.command(identity(context), action,
                ApiV3WriteInputs.idempotencyKey(context),
                ApiV3WriteInputs.objectBody(context, false, "recycle".equals(action) ? 4096 : 1024)));
    }

    private static JSONObject identity(final RequestContext context) {
        return (JSONObject) context.attr(ApiV3Processor.IDENTITY);
    }
}
