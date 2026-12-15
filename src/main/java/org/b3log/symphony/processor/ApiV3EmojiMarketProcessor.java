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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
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
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.service.ApiV3EmojiTransferService;
import org.b3log.symphony.service.DataModelService;
import org.b3log.symphony.service.EmojiMarketService;
import org.b3log.symphony.util.ApiV3ConsentSecurity;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3UserCapabilities;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.b3log.symphony.util.Sessions;
import org.json.JSONObject;
import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Singleton
public class ApiV3EmojiMarketProcessor {
    private static final Logger LOGGER = LogManager.getLogger(ApiV3EmojiMarketProcessor.class);
    @Inject private EmojiMarketService market;
    @Inject private ApiV3EmojiTransferService transfer;
    @Inject private DataModelService dataModel;

    public static void register() {
        final var beans = BeanManager.getInstance();
        final var p = beans.getReference(ApiV3EmojiMarketProcessor.class);
        final var auth = beans.getReference(ApiV3AuthMidware.class);
        final var writes = beans.getReference(ApiV3WriteMidware.class);
        final var anonymous = beans.getReference(AnonymousViewCheckMidware.class);
        Dispatcher.get("/api/v3/emoji-market", p::list, auth::optionalContent, anonymous::handle);
        Dispatcher.get("/api/v3/emoji-market/{packId}", p::detail, auth::optionalContent, anonymous::handle);
        Dispatcher.get("/api/v3/me/settings/emoji-market-submissions", p::owned, auth::profileRead);
        Dispatcher.post("/api/v3/me/settings/emoji-groups/{groupId}/market-submissions", p::submit, auth::settingsWrite, writes::handle);
        Dispatcher.post("/api/v3/me/settings/emoji-market/{packId}/import", p::install, auth::settingsWrite, writes::handle);
        Dispatcher.delete("/api/v3/me/settings/emoji-market-submissions/{packId}", p::withdraw, auth::settingsWrite, writes::handle);
    }

    public static void registerClassic() {
        final var beans = BeanManager.getInstance();
        final var p = beans.getReference(ApiV3EmojiMarketProcessor.class);
        final var login = beans.getReference(LoginCheckMidware.class);
        Dispatcher.get("/admin/emoji-market", p::adminPage, login::handle);
        Dispatcher.post("/admin/emoji-market/{packId}", p::review, login::handle);
    }

    private static String owner(final RequestContext context) {
        if (!ApiV3UserCapabilities.website((JSONObject) context.attr(ApiV3Processor.IDENTITY))) throw ApiV3Requests.forbidden();
        return ApiV3Requests.viewer(context).getString(Keys.OBJECT_ID);
    }

    private void list(final RequestContext c) {
        ApiV3Requests.read(c, () -> market.list(ApiV3Requests.page(c), ApiV3Requests.size(c), "approved", null));
    }

    private void detail(final RequestContext c) {
        ApiV3Requests.read(c, () -> market.detail(ApiV3Requests.id(c, "packId"), false));
    }

    private void owned(final RequestContext c) {
        ApiV3Requests.read(c, () -> market.list(ApiV3Requests.page(c), ApiV3Requests.size(c), "", owner(c)));
    }

    private void submit(final RequestContext c) {
        ApiV3Requests.respond(c, () -> {
            ApiV3WriteInputs.body(c, Set.of(), true, 16);
            return transfer.submitMarket(owner(c), ApiV3Requests.id(c, "groupId"), ApiV3WriteInputs.idempotencyKey(c));
        });
    }

    private void install(final RequestContext c) {
        ApiV3Requests.respond(c, () -> {
            ApiV3WriteInputs.body(c, Set.of(), true, 16);
            return transfer.importMarket(owner(c), ApiV3Requests.id(c, "packId"), ApiV3WriteInputs.idempotencyKey(c));
        });
    }

    private void withdraw(final RequestContext c) {
        ApiV3Requests.respond(c, () -> market.withdraw(owner(c), ApiV3Requests.id(c, "packId")));
    }

    private static JSONObject classicOwner(final RequestContext c) {
        final JSONObject owner = Sessions.currentCookieUser(c.getRequest());
        if (owner == null) throw new ApiV3Exception(401, "unauthorized", "请先在本站登录");
        return owner;
    }

    private void adminPage(final RequestContext c) {
        c.setHeader("Cache-Control", "no-store");
        c.setHeader("X-Frame-Options", "DENY");
        try {
            final JSONObject owner = classicOwner(c);
            market.requireAdministrator(owner.getString(Keys.OBJECT_ID), false);
            final String status = ApiV3Requests.choice(c, "status", "pending", Set.of("pending", "approved", "rejected", "withdrawn"));
            final int page = ApiV3Requests.page(c);
            final String pack = ApiV3Requests.text(c.param("pack"), 19, false);
            if (!pack.isEmpty() && !pack.matches("[1-9][0-9]{0,18}")) throw ApiV3Requests.invalid();
            final var result = market.list(page, 20, status, null);
            final var model = new SkinRenderer(c, "admin/emoji-market.ftl").getDataModel();
            dataModel.fillHeaderAndFooter(c, model);
            model.put("packs", templateItems(result.getJSONArray("list")));
            model.put("status", status);
            model.put("pageNumber", page);
            model.put("pageCount", result.getJSONObject("pagination").getLong("pageCount"));
            model.put("reviewCsrf", Sessions.getCSRFTokenForUser(owner));
            if (!pack.isEmpty()) model.put("pack", templateItem(market.detail(pack, true)));
        } catch (final ApiV3Exception error) {
            c.sendError(error.status);
        } catch (final Exception failure) {
            LOGGER.warn("读取表情包审核页失败", failure);
            c.sendError(503);
        }
    }

    private static Map<String, Object> templateItem(final JSONObject value) {
        final Map<String,Object> fields = new HashMap<>();
        for (final String key : value.keySet()) {
            final Object field = value.get(key);
            fields.put(key, field instanceof JSONArray items ? templateItems(items) : field);
        }
        return fields;
    }

    private static List<Map<String,Object>> templateItems(final JSONArray items) {
        final List<Map<String,Object>> result = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) result.add(templateItem(items.getJSONObject(i)));
        return result;
    }

    private void review(final RequestContext c) {
        c.setHeader("Cache-Control", "no-store");
        try {
            final JSONObject owner = classicOwner(c);
            if (!ApiV3ConsentSecurity.sameOrigin(Latkes.getServePath(), c.header("Origin"), c.header("Referer"), c.header("Sec-Fetch-Site"))
                    || !ApiV3ConsentSecurity.validCsrf(Sessions.getCSRFTokenForUser(owner), c.param("reviewCsrf")))
                throw ApiV3Requests.forbidden();
            final String previous = ApiV3Requests.text(c.param("previous"), 16, true);
            market.review(owner.getString(Keys.OBJECT_ID), ApiV3Requests.id(c, "packId"), previous,
                    ApiV3Requests.text(c.param("decision"), 16, true));
            c.sendRedirect(Latkes.getServePath() + "/admin/emoji-market?status=" + previous);
        } catch (final ApiV3Exception error) {
            c.sendError(error.status);
        } catch (final Exception failure) {
            LOGGER.warn("表情包审核失败", failure);
            c.sendError(503);
        }
    }
}
