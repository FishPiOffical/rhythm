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
import org.b3log.symphony.processor.middleware.AnonymousViewCheckMidware;
import org.b3log.symphony.processor.middleware.ApiV3AuthMidware;
import org.b3log.symphony.processor.middleware.ApiV3WriteMidware;
import org.b3log.symphony.service.ApiV3PersonalQueryService;
import org.b3log.symphony.service.ApiV3YearbookService;
import org.b3log.symphony.service.FrontendUsageService;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3UserCapabilities;
import org.b3log.symphony.util.ApiV3WebsiteOAuth;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 本人资源从认证读取用户身份，会员积分记录按目标用户的公开设置判断权限。
 */
@Singleton
public class ApiV3PersonalProcessor {
    @Inject
    private ApiV3PersonalQueryService personal;
    @Inject
    private FrontendUsageService frontendUsage;
    @Inject
    private ApiV3YearbookService yearbook;

    public static void register() {
        final BeanManager beans = BeanManager.getInstance();
        final ApiV3PersonalProcessor processor = beans.getReference(ApiV3PersonalProcessor.class);
        final ApiV3AuthMidware auth = beans.getReference(ApiV3AuthMidware.class);
        final AnonymousViewCheckMidware anonymous = beans.getReference(AnonymousViewCheckMidware.class);
        registerMemberPoints(processor, auth, anonymous);
        final ApiV3WriteMidware writes = beans.getReference(ApiV3WriteMidware.class);
        registerYearbook(processor, auth, writes);
        Dispatcher.put("/api/v3/me/frontend-usage", processor::recordFrontendUsage, auth::profileRead, writes::handle);
        Dispatcher.get("/api/v3/me/settings", processor::settings, auth::profileRead);
        Dispatcher.get("/api/v3/open/me/checkin", processor::openCheckin, auth::checkinRead);
        Dispatcher.get("/api/v3/me/checkin", processor::checkin, auth::activityRead);
        Dispatcher.get("/api/v3/me/bag", processor::bag, auth::activityRead);
        Dispatcher.get("/api/v3/open/me/points", processor::openPoints, auth::pointHistoryRead);
        Dispatcher.get("/api/v3/me/points", processor::points, auth::activityRead);
        Dispatcher.get("/api/v3/me/drafts", processor::drafts, auth::contentRead);
        Dispatcher.get("/api/v3/me/drafts/{draftId}", processor::draft, auth::contentRead);
        Dispatcher.get("/api/v3/me/columns", processor::columns, auth::contentRead);
        Dispatcher.get("/api/v3/me/articles/{articleId}/source", processor::articleSource, auth::contentRead);
    }

    public static void registerYearbook(final ApiV3PersonalProcessor processor, final ApiV3AuthMidware auth,
                                        final ApiV3WriteMidware writes) {
        Dispatcher.get("/api/v3/me/yearbook/2026", processor::yearbookStatus, auth::profileRead);
        Dispatcher.put("/api/v3/me/yearbook/2026/reservation", processor::reserveYearbook, auth::settingsWrite, writes::handle);
    }

    public void yearbookStatus(final RequestContext context) {
        ApiV3Requests.read(context, () -> yearbook.status((JSONObject) context.attr(ApiV3Processor.IDENTITY)));
    }

    public void reserveYearbook(final RequestContext context) {
        ApiV3Requests.respond(context, () -> {
            ApiV3WriteInputs.objectBody(context, true, 0);
            return yearbook.reserve((JSONObject) context.attr(ApiV3Processor.IDENTITY),
                    ApiV3WriteInputs.idempotencyKey(context));
        });
    }

    public static void registerMemberPoints(final ApiV3PersonalProcessor processor, final ApiV3AuthMidware auth,
                                            final AnonymousViewCheckMidware anonymous) {
        Dispatcher.get("/api/v3/users/{userName}/points", processor::memberPoints, auth::optionalProfile, anonymous::handle);
    }

    public void memberPoints(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.memberPoints(
                ApiV3Requests.text(context.pathVar("userName"), 64, true),
                (JSONObject) context.attr(ApiV3Processor.IDENTITY),
                ApiV3Requests.page(context), ApiV3Requests.size(context)));
    }

    public void settings(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.settings(ApiV3Requests.viewer(context)));
    }

    /** 只记新版网页本人当天的使用。日期、账号及渠道均由服务端决定。 */
    public void recordFrontendUsage(final RequestContext context) {
        ApiV3Requests.respond(context, () -> {
            final JSONObject identity = (JSONObject) context.attr(ApiV3Processor.IDENTITY);
            final boolean development = Latkes.getRuntimeMode() == Latkes.RuntimeMode.DEVELOPMENT;
            if (!ApiV3UserCapabilities.website(identity)
                    || !ApiV3WebsiteOAuth.allowedOrigin(context.header("Origin"), development)) {
                throw ApiV3Requests.forbidden();
            }
            return new JSONObject().put("date", frontendUsage.record(userId(context), FrontendUsageService.Frontend.MODERN).toString());
        });
    }

    public void openCheckin(final RequestContext context) {
        ApiV3Requests.read(context, () -> new JSONObject(personal.checkin(ApiV3Requests.viewer(context)),
                new String[]{"date", "checkedIn", "streak"}));
    }

    public void openPoints(final RequestContext context) {
        ApiV3Requests.read(context, () -> {
            final var page = personal.points(userId(context), ApiV3Requests.page(context), ApiV3Requests.size(context));
            final var items = new JSONArray();
            for (final Object row : page.getJSONArray("list")) {
                // 余额需要单独授权，备注及交易对方不对第三方返回。
                items.put(new JSONObject((JSONObject) row, new String[]{"time", "amount", "type", "operation", "displayType"}));
            }
            return new JSONObject().put("list", items).put("pagination", page.getJSONObject("pagination"));
        });
    }

    public void checkin(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.checkin(ApiV3Requests.viewer(context)));
    }

    public void bag(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.bag(userId(context)));
    }

    public void points(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.points(userId(context), ApiV3Requests.page(context), ApiV3Requests.size(context)));
    }

    public void drafts(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.drafts(userId(context), ApiV3Requests.page(context), ApiV3Requests.size(context)));
    }

    public void draft(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.draft(userId(context), ApiV3Requests.id(context, "draftId")));
    }

    public void columns(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.columns(userId(context), ApiV3Requests.page(context), ApiV3Requests.size(context)));
    }

    public void articleSource(final RequestContext context) {
        ApiV3Requests.read(context, () -> personal.articleSource(userId(context), ApiV3Requests.id(context, "articleId")));
    }

    private static String userId(final RequestContext context) {
        return ApiV3Requests.viewer(context).optString(Keys.OBJECT_ID);
    }
}
