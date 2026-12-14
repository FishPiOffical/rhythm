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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.Latkes;
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.latke.model.User;
import org.b3log.latke.util.Requests;
import org.b3log.symphony.model.Common;
import org.b3log.symphony.processor.middleware.ApiV3AuthMidware;
import org.b3log.symphony.processor.middleware.ApiV3WriteMidware;
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.service.ContestService;
import org.b3log.symphony.service.ContestService.Actor;
import org.b3log.symphony.service.DataModelService;
import org.b3log.symphony.util.ApiV3ConsentSecurity;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3UserCapabilities;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.b3log.symphony.util.Sessions;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 两种网站分别核验登录凭据，随后只使用服务端绑定的参评人和同一套评选服务。 */
@Singleton
public class ApiV3ContestProcessor {
    private static final Logger LOGGER = LogManager.getLogger(ApiV3ContestProcessor.class);
    private static final String ACTOR = "contestActor";
    private static final Set<String> SECTIONS = Set.of("entries", "ballots", "audit");
    private static final Cache<String, AtomicInteger> WRITES = Caffeine.newBuilder()
            .maximumSize(100_000).expireAfterWrite(1, TimeUnit.MINUTES).build();
    private static final String SALT = UUID.randomUUID().toString();
    private static final Cache<String, RecentVoters> ORIGINS = Caffeine.newBuilder()
            .maximumSize(20_000).expireAfterWrite(10, TimeUnit.MINUTES).build();

    @Inject private ContestService contests;
    @Inject private DataModelService dataModel;

    public static void registerClassic() {
        final BeanManager beans = BeanManager.getInstance();
        registerClassicRoutes(beans.getReference(ApiV3ContestProcessor.class), beans.getReference(LoginCheckMidware.class));
    }

    static void registerClassicRoutes(final ApiV3ContestProcessor p, final LoginCheckMidware login) {
        Dispatcher.get("/vote", p::votePage, login::handle, p::cookieOnly);
        Dispatcher.get("/admin/vote", p::adminPage, login::handle, p::cookieOnly);
        Dispatcher.get("/api/contests", p::list, login::handle, p::cookieOnly);
        Dispatcher.get("/api/contests/{contestId}", p::detail, login::handle, p::cookieOnly);
        Dispatcher.post("/api/contests/{contestId}/entry", p::entry, login::handle, p::cookieOnly);
        Dispatcher.post("/api/contests/{contestId}/draw", p::draw, login::handle, p::cookieOnly);
        Dispatcher.post("/api/contests/{contestId}/ballot", p::ballot, login::handle, p::cookieOnly);
        Dispatcher.post("/api/contests/{contestId}/appeal", p::appeal, login::handle, p::cookieOnly);
        Dispatcher.post("/api/admin/contests", p::create, login::handle, p::cookieOnly);
        Dispatcher.get("/api/admin/contests/{contestId}", p::manage, login::handle, p::cookieOnly);
        Dispatcher.post("/api/admin/contests/{contestId}/review", p::review, login::handle, p::cookieOnly);
        Dispatcher.post("/api/admin/contests/{contestId}/moderate", p::moderate, login::handle, p::cookieOnly);
        Dispatcher.post("/api/admin/contests/{contestId}/settle", p::settle, login::handle, p::cookieOnly);
    }

    public static void register() {
        final BeanManager beans = BeanManager.getInstance();
        registerRoutes(beans.getReference(ApiV3ContestProcessor.class), beans.getReference(ApiV3AuthMidware.class),
                beans.getReference(ApiV3WriteMidware.class));
    }

    static void registerRoutes(final ApiV3ContestProcessor p, final ApiV3AuthMidware auth,
                               final ApiV3WriteMidware writes) {
        Dispatcher.get("/api/v3/contests", p::list, auth::profileRead, p::website);
        Dispatcher.get("/api/v3/contests/{contestId}", p::detail, auth::profileRead, p::website);
        Dispatcher.post("/api/v3/contests/{contestId}/entry", p::entry, auth::settingsWrite, p::website, writes::handle);
        Dispatcher.post("/api/v3/contests/{contestId}/draw", p::draw, auth::settingsWrite, p::website, writes::handle);
        Dispatcher.post("/api/v3/contests/{contestId}/ballot", p::ballot, auth::settingsWrite, p::website, writes::handle);
        Dispatcher.post("/api/v3/contests/{contestId}/appeal", p::appeal, auth::settingsWrite, p::website, writes::handle);
        Dispatcher.post("/api/v3/admin/contests", p::create, auth::settingsWrite, p::website, writes::handle);
        Dispatcher.get("/api/v3/admin/contests/{contestId}", p::manage, auth::profileRead, p::website);
        Dispatcher.post("/api/v3/admin/contests/{contestId}/review", p::review, auth::settingsWrite, p::website, writes::handle);
        Dispatcher.post("/api/v3/admin/contests/{contestId}/moderate", p::moderate, auth::settingsWrite, p::website, writes::handle);
        Dispatcher.post("/api/v3/admin/contests/{contestId}/settle", p::settle, auth::settingsWrite, p::website, writes::handle);
    }

    public void cookieOnly(final RequestContext context) {
        // 旧站的登录中间件也接受 apiKey。评选页面仅接受与当前登录身份一致的 Cookie。
        final JSONObject owner = Sessions.currentCookieUser(context.getRequest());
        if (owner == null || !(context.attr(User.USER) instanceof JSONObject loggedIn)
                || !owner.getString(Keys.OBJECT_ID).equals(loggedIn.optString(Keys.OBJECT_ID))) {
            ApiV3Processor.error(context, 401, "unauthorized", "请先在本站登录");
            context.abort();
            return;
        }
        if ("POST".equals(context.method()) && (!ApiV3ConsentSecurity.sameOrigin(Latkes.getServePath(),
                context.header("Origin"), context.header("Referer"), context.header("Sec-Fetch-Site"))
                || !ApiV3ConsentSecurity.validCsrf(Sessions.getCSRFTokenForUser(owner), context.header(Common.CSRF_TOKEN)))) {
            ApiV3Processor.error(context, 403, "forbidden", "请刷新页面后重试");
            context.abort();
            return;
        }
        context.attr(ACTOR, new Actor(owner.getString(Keys.OBJECT_ID), null));
        context.handle();
    }

    public void website(final RequestContext context) {
        final JSONObject identity = (JSONObject) context.attr(ApiV3Processor.IDENTITY);
        final JSONObject user = ApiV3Requests.viewer(context);
        if (user == null || !ApiV3UserCapabilities.website(identity)) {
            ApiV3Processor.error(context, 403, "forbidden", "评选仅对第一方网站开放");
            context.abort();
            return;
        }
        context.attr(ACTOR, new Actor(user.getString(Keys.OBJECT_ID), identity));
        context.handle();
    }

    private static Actor actor(final RequestContext context) {
        if (!(context.attr(ACTOR) instanceof Actor actor)) throw ApiV3Requests.forbidden();
        if (actor.identity() == null) context.setHeader("Vary", "Cookie");
        return actor;
    }

    public void votePage(final RequestContext context) {
        page(context, false);
    }

    public void adminPage(final RequestContext context) {
        page(context, true);
    }

    private void page(final RequestContext context, final boolean admin) {
        context.setHeader("Cache-Control", "no-store");
        context.setHeader("Referrer-Policy", "same-origin");
        context.setHeader("X-Frame-Options", "DENY");
        try {
            final Actor actor = actor(context);
            if (admin) contests.checkAdmin(actor);
            final var model = new SkinRenderer(context, "home/vote.ftl").getDataModel();
            dataModel.fillHeaderAndFooter(context, model);
            model.put("voteAdmin", admin);
        } catch (final ApiV3Exception error) {
            context.sendError(error.status);
        } catch (final Exception error) {
            LOGGER.error("读取评选页面失败", error);
            context.sendError(503);
        }
    }

    public void list(final RequestContext context) {
        ApiV3Requests.read(context, () -> {
            final String phase = context.param("phase");
            return contests.list(actor(context), ApiV3Requests.page(context),
                    phase == null || phase.isBlank() ? "ALL" : phase);
        });
    }

    public void detail(final RequestContext context) {
        ApiV3Requests.read(context, () -> contests.detail(actor(context), ApiV3Requests.id(context, "contestId")));
    }

    public void manage(final RequestContext context) {
        ApiV3Requests.read(context, () -> contests.manage(actor(context), ApiV3Requests.id(context, "contestId"),
                ApiV3Requests.choice(context, "section", "entries", SECTIONS), ApiV3Requests.page(context)));
    }

    // 同一网络可能有多位正常用户。只为人工复核提供提示，不修改资格、票数或投票结果。
    static final class RecentVoters {
        private final Set<String> accounts = new HashSet<>();

        static RecentVoters from(final String contestId, final String source) {
            if (source == null || source.isBlank()) return new RecentVoters();
            final String key = DigestUtils.sha256Hex(SALT + ':' + contestId + ':' + source);
            return ORIGINS.get(key, ignored -> new RecentVoters());
        }

        synchronized boolean shared(final String account) {
            return accounts.size() >= 3 && !accounts.contains(account);
        }

        synchronized void accepted(final String account) {
            if (accounts.size() < 3) accounts.add(account);
        }
    }

    // Latke 通过反射分派公开的单参数方法，操作名由路由绑定，不能从请求体中读取。
    public void entry(final RequestContext context) { write(context, "entry"); }
    public void draw(final RequestContext context) { write(context, "draw"); }
    public void ballot(final RequestContext context) { write(context, "ballot"); }
    public void appeal(final RequestContext context) { write(context, "appeal"); }
    public void create(final RequestContext context) { write(context, "create"); }
    public void review(final RequestContext context) { write(context, "review"); }
    public void moderate(final RequestContext context) { write(context, "moderate"); }
    public void settle(final RequestContext context) { write(context, "settle"); }

    private void write(final RequestContext context, final String action) {
        ApiV3Requests.respond(context, () -> {
            final Actor actor = actor(context);
            // 经典站和 V3 按同一账号共用写入额度，换入口不会重置。
            if (WRITES.get(actor.id(), ignored -> new AtomicInteger()).incrementAndGet() > 30) {
                context.setHeader("Retry-After", "60");
                throw new ApiV3Exception(429, "too_many_requests", "请求过于频繁，请稍后再试");
            }
            final String id = "create".equals(action) ? "" : ApiV3Requests.id(context, "contestId");
            final String key = ApiV3WriteInputs.idempotencyKey(context);
            final JSONObject body = ApiV3WriteInputs.objectBody(context, false, 64 * 1024);
            if (!"ballot".equals(action)) return contests.write(actor, id, action, key, body);

            final RecentVoters voters = RecentVoters.from(id, Requests.getRemoteAddr(context.getRequest()));
            final String account = DigestUtils.sha256Hex(SALT + ':' + id + ':' + actor.id());
            final Actor voter = voters.shared(account) ? new Actor(actor.id(), actor.identity(), true) : actor;
            final JSONObject receipt = contests.write(voter, id, action, key, body);
            // 仅成功回执计入短期集合，同一账号重试、改票不会累加。数据库事务期间不持有集合锁。
            voters.accepted(account);
            return receipt;
        });
    }
}
