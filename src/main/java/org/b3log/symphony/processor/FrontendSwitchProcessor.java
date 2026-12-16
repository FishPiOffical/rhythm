package org.b3log.symphony.processor;

import org.b3log.latke.Latkes;
import org.b3log.latke.http.Cookie;
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.processor.middleware.AnonymousViewCheckMidware;
import org.b3log.symphony.service.ApiV3DiscoveryQueryService;
import org.b3log.symphony.util.ApiV3ConsentSecurity;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3OAuthForms;
import org.b3log.symphony.util.ApiV3RefreshCookies;
import org.b3log.symphony.util.Escapes;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Singleton
public class FrontendSwitchProcessor {
    private static final String CLASSIC = "https://fishpi.cn";
    private static final String MODERN = "https://new.fishpi.cn";
    private static final String CLASSIC_SWITCH = "/__frontend/classic";
    private static final String MODERN_SWITCH = "/__frontend/modern";
    private static final String VALUE = "modern";
    private static final Pattern ARTICLE_PATH = Pattern.compile("/article/[1-9][0-9]{0,18}");
    private static final Pattern CONTROL_ESCAPE = Pattern.compile("%[01][0-9a-fA-F]|%7[fF]");
    private static final Set<String> ARTICLE_QUERY = Set.of("p", "m", "sort", "author", "comment");
    private static final Set<String> SHARED_PAGES = Set.of("/recent", "/recent/hot", "/recent/good", "/recent/reply",
            "/recent/long", "/hot", "/qna", "/perfect", "/column", "/breezemoons", "/cr", "/download", "/tags",
            "/domains", "/search", "/top", "/top/checkin", "/top/online", "/top/balance", "/top/consumption",
            "/top/profession", "/top/donate", "/top/perfect", "/top/invite", "/top/xiaoice", "/top/evolve", "/top/adr",
            "/top/mofish", "/top/smallmofish", "/top/lifeRestart", "/top/emoji");
    private static final Pattern SHARED_DETAIL = Pattern.compile(
            "/(?:column/[1-9][0-9]{0,18}|member/[a-zA-Z0-9-]{1,64}(?:/breezemoons(?:/[0-9]{1,32})?)?)");
    private static final Pattern DIRECTORY_PATH = Pattern.compile("/(tag|domain)/([^/]+)");
    private static final Pattern DIRECTORY_ID = Pattern.compile("[0-9]{1,32}");
    private static final Pattern CHAT_ANCHOR = Pattern.compile("chatroom([0-9]{1,32})");

    @Inject
    private ApiV3DiscoveryQueryService discovery;

    @FunctionalInterface
    interface DirectoryLookup {
        String find(String kind, String value) throws RepositoryException;
    }

    public static void register(final AnonymousViewCheckMidware anonymous) {
        final var processor = BeanManager.getInstance().getReference(FrontendSwitchProcessor.class);
        Dispatcher.post(MODERN_SWITCH, processor::modern, anonymous::handle);
        Dispatcher.get(CLASSIC_SWITCH, processor::classic, anonymous::handle);
        Dispatcher.post(CLASSIC_SWITCH, processor::confirmClassic, anonymous::handle);
    }

    static boolean redirectHome(final RequestContext context) {
        if (!enabled() || !"GET".equals(context.method())) return false;
        noStore(context);
        if (!navigation(context) || context.header("X-PJAX") != null || context.header("X-Requested-With") != null) return false;
        final boolean preferred = context.getRequest().getCookies().stream().anyMatch(cookie ->
                cookieName().equals(cookie.getName()) && VALUE.equals(cookie.getValue()));
        if (preferred) redirectToModern(context, 302, "/");
        return preferred;
    }

    public void modern(final RequestContext context) {
        if (!allowPost(context)) return;
        final String target;
        try {
            target = modernTarget(formTarget(context), this::findDirectoryId);
        } catch (final RepositoryException error) {
            throw new IllegalStateException("无法解析新版目录跳转目标", error);
        }
        setPreference(context, true);
        redirectToModern(context, 303, target);
    }

    String findDirectoryId(final String kind, final String uri) throws RepositoryException {
        return discovery.directoryIdByUri("tag".equals(kind), uri);
    }

    public void classic(final RequestContext context) {
        if (!allowSwitch(context)) return;
        final String target = readTarget(context.getRequest().getQueryString());
        if (canSwitchToClassic(context)) {
            switchToClassic(context, 302, target);
            return;
        }
        context.setHeader("Content-Security-Policy", "default-src 'none'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
        context.setHeader("Referrer-Policy", "same-origin");
        context.getResponse().setContentType("text/html; charset=UTF-8");
        context.sendString("<!doctype html><html lang=\"zh-CN\"><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>切回经典版</title><form method=\"post\" action=\"" + CLASSIC_SWITCH
                + "\"><input type=\"hidden\" name=\"next\" value=\"" + Escapes.escapeHTML(target)
                + "\"><button type=\"submit\">切回经典版</button></form></html>");
    }

    public void confirmClassic(final RequestContext context) {
        if (!allowPost(context)) return;
        switchToClassic(context, 303, formTarget(context));
    }

    private void switchToClassic(final RequestContext context, final int status, final String input) {
        final String target;
        try {
            target = classicTarget(input, this::findDirectoryUri);
        } catch (final RepositoryException error) {
            throw new IllegalStateException("无法解析经典版目录跳转目标", error);
        }
        setPreference(context, false);
        redirect(context, status, classicOrigin() + target);
    }

    String findDirectoryUri(final String kind, final String id) throws RepositoryException {
        try {
            final var item = "tag".equals(kind) ? discovery.tag(id) : discovery.domain(id);
            return item.optString("uri");
        } catch (final ApiV3Exception error) {
            if (error.status == 404) return null;
            throw error;
        }
    }

    private static String classicOrigin() {
        return Latkes.RuntimeMode.DEVELOPMENT == Latkes.getRuntimeMode() ? Latkes.getServePath() : CLASSIC;
    }

    private static boolean enabled() {
        return CLASSIC.equals(Latkes.getServePath()) || Latkes.RuntimeMode.DEVELOPMENT == Latkes.getRuntimeMode();
    }

    private static boolean allowSwitch(final RequestContext context) {
        noStore(context);
        if (enabled()) return true;
        context.sendStatus(404);
        return false;
    }

    private static boolean allowPost(final RequestContext context) {
        if (!allowSwitch(context)) return false;
        if (!ApiV3ConsentSecurity.sameOrigin(classicOrigin(), context.header("Origin"), context.header("Referer"),
                context.header("Sec-Fetch-Site"))) {
            context.sendStatus(403);
            return false;
        }
        final String contentType = context.getRequest().getContentType();
        if (contentType == null || !"application/x-www-form-urlencoded".equalsIgnoreCase(contentType.split(";", 2)[0].trim())) {
            context.sendStatus(415);
            return false;
        }
        return true;
    }

    private static boolean navigation(final RequestContext context) {
        final String mode = context.header("Sec-Fetch-Mode");
        final String destination = context.header("Sec-Fetch-Dest");
        return (mode == null || "navigate".equals(mode)) && (destination == null || "document".equals(destination))
                && context.header("Sec-Purpose") == null && context.header("Purpose") == null;
    }

    private static boolean canSwitchToClassic(final RequestContext context) {
        if (!navigation(context)) return false;
        final String origin = context.header("Origin");
        final String referer = context.header("Referer");
        final String fetchSite = context.header("Sec-Fetch-Site");
        if (origin != null || referer != null) return fromModern(origin, referer, fetchSite);
        return "same-site".equals(fetchSite) && "navigate".equals(context.header("Sec-Fetch-Mode"))
                && "document".equals(context.header("Sec-Fetch-Dest")) && "?1".equals(context.header("Sec-Fetch-User"));
    }

    private static String formTarget(final RequestContext context) {
        try {
            return safeTarget(ApiV3OAuthForms.parse(context.requestBytes(), Set.of("next")).get("next"));
        } catch (final ApiV3Exception ignored) {
            return "/";
        }
    }

    static String readTarget(final String query) {
        try {
            return safeTarget(ApiV3OAuthForms.parse(query, Set.of("next")).get("next"));
        } catch (final ApiV3Exception ignored) {
            return "/";
        }
    }

    static String safeTarget(final String value) {
        final URI target = relativeTarget(value);
        if (target == null) return "/";
        final String path = target.getRawPath();
        if (!"/".equals(path) && !ARTICLE_PATH.matcher(path).matches() && !SHARED_PAGES.contains(path)
                && !SHARED_DETAIL.matcher(path).matches() && !directoryPath(target)) return "/";
        final String location = target.toASCIIString();
        return "".equals(target.getRawFragment()) ? location.substring(0, location.length() - 1) : location;
    }

    private static URI relativeTarget(final String value) {
        if (value == null || value.length() > 4096 || !value.startsWith("/") || value.startsWith("//")
                || value.indexOf('\\') >= 0 || value.codePoints().anyMatch(Character::isISOControl)
                || CONTROL_ESCAPE.matcher(value).find()) return null;
        try {
            return URI.create(value);
        } catch (final IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean directoryPath(final URI target) {
        if (!DIRECTORY_PATH.matcher(target.getRawPath()).matches()) return false;
        final var directory = DIRECTORY_PATH.matcher(target.getPath());
        if (!directory.matches()) return false;
        final String segment = directory.group(2);
        return !".".equals(segment) && !"..".equals(segment) && segment.indexOf('\\') < 0 && segment.indexOf('%') < 0
                && segment.indexOf('\uFFFD') < 0 && segment.codePoints().noneMatch(Character::isISOControl);
    }

    static String classicTarget(final String input, final DirectoryLookup lookup) throws RepositoryException {
        final URI target = URI.create(safeTarget(input));
        String path = target.getRawPath();
        final var directory = DIRECTORY_PATH.matcher(target.getPath());
        if (directory.matches() && DIRECTORY_ID.matcher(directory.group(2)).matches()) {
            final String kind = directory.group(1);
            final String storedUri = lookup.find(kind, directory.group(2));
            if (storedUri == null || storedUri.isBlank()) return "/";
            final URI mapped = relativeTarget("/" + kind + "/" + storedUri.replace(" ", "%20"));
            if (mapped == null || mapped.getRawQuery() != null || mapped.getRawFragment() != null || !directoryPath(mapped)) return "/";
            path = mapped.toASCIIString();
        }

        final Set<String> allowed = ARTICLE_PATH.matcher(path).matches() ? ARTICLE_QUERY
                : "/search".equals(path) ? Set.of("p", "q", "key") : "/cr".equals(path) ? Set.of("oId") : Set.of("p");
        final Map<String, String> query = allowedQuery(target, allowed);
        if ("/search".equals(path)) {
            final String keyword = query.containsKey("q") ? query.remove("q") : query.get("key");
            query.remove("key");
            if (keyword != null && keyword.length() <= 100) query.put("key", keyword);
        }

        final String fragment = target.getRawFragment();
        if ("/cr".equals(path)) {
            final var anchor = CHAT_ANCHOR.matcher(fragment == null ? "" : fragment);
            if (anchor.matches()) query.put("oId", anchor.group(1));
            if (!DIRECTORY_ID.matcher(query.getOrDefault("oId", "")).matches()) query.remove("oId");
        }
        final String page = query.get("p");
        if (page != null && (!page.matches("[1-9][0-9]{0,9}") || Long.parseLong(page) > Integer.MAX_VALUE)) query.remove("p");
        final boolean keepFragment = fragment != null && ("/".equals(path) || ARTICLE_PATH.matcher(path).matches()
                || "/cr".equals(path) && CHAT_ANCHOR.matcher(fragment).matches());
        return destination(path, query, keepFragment ? fragment : null);
    }

    private static String destination(final String path, final Map<String, String> query, final String fragment) {
        final String search = String.join("&", query.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8)).toList());
        return path + (search.isEmpty() ? "" : "?" + search) + (fragment == null ? "" : "#" + fragment);
    }

    private static Map<String, String> allowedQuery(final URI target, final Set<String> allowed) {
        final Map<String, String> values = new LinkedHashMap<>();
        final String rawQuery = target.getRawQuery();
        if (rawQuery == null) return values;
        final Set<String> seen = new HashSet<>();
        for (final String field : rawQuery.split("&")) {
            final int separator = field.indexOf('=');
            if (separator < 1) continue;
            final String key = field.substring(0, separator);
            if (!allowed.contains(key)) continue;
            if (!seen.add(key)) {
                values.remove(key);
                continue;
            }
            try {
                final String value = ApiV3OAuthForms.parse(field, Set.of(key)).get(key);
                if (value.codePoints().noneMatch(Character::isISOControl)) values.put(key, value);
            } catch (final ApiV3Exception ignored) {
                values.remove(key);
            }
        }
        return values;
    }

    static String modernTarget(final String target, final DirectoryLookup lookup) throws RepositoryException {
        final URI uri = URI.create(safeTarget(target));
        final String path = uri.getRawPath();
        if (ARTICLE_PATH.matcher(path).matches()) return destination(path, allowedQuery(uri, ARTICLE_QUERY), uri.getRawFragment());
        if ("/search".equals(path)) {
            final String keyword = allowedQuery(uri, Set.of("key")).get("key");
            return keyword != null && keyword.length() <= 100 ? destination(path, Map.of("q", keyword), null) : path;
        }
        if ("/cr".equals(path)) {
            final String fragment = uri.getRawFragment();
            if (fragment != null && CHAT_ANCHOR.matcher(fragment).matches()) return path + "#" + fragment;
            final String messageId = allowedQuery(uri, Set.of("oId")).get("oId");
            return messageId != null && DIRECTORY_ID.matcher(messageId).matches() ? path + "#chatroom" + messageId : path;
        }
        final var directory = DIRECTORY_PATH.matcher(path);
        if (directory.matches()) {
            final String id = lookup.find(directory.group(1), URLDecoder.decode(directory.group(2), StandardCharsets.UTF_8));
            return id != null && DIRECTORY_ID.matcher(id).matches() ? "/" + directory.group(1) + "/" + id : "/";
        }
        return path;
    }

    static boolean fromModern(final String origin, final String referer, final String fetchSite) {
        if (fetchSite != null && !"same-site".equals(fetchSite)) return false;
        final String source = origin == null ? referer : origin;
        if (source == null || source.length() > 4096) return false;
        try {
            final URI uri = URI.create(source);
            return "https".equalsIgnoreCase(uri.getScheme()) && "new.fishpi.cn".equalsIgnoreCase(uri.getHost())
                    && uri.getRawUserInfo() == null && uri.getRawFragment() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && (origin == null || (uri.getRawPath().isEmpty() && uri.getRawQuery() == null));
        } catch (final IllegalArgumentException ignored) {
            return false;
        }
    }

    private static String cookieName() {
        return CLASSIC.equals(classicOrigin()) ? ApiV3RefreshCookies.FRONTEND_PREFERENCE
                : ApiV3RefreshCookies.LOCAL_FRONTEND_PREFERENCE;
    }

    private static void setPreference(final RequestContext context, final boolean modern) {
        final String name = cookieName();
        final Cookie cookie = new Cookie(name, modern ? VALUE : "");
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setSecure(ApiV3RefreshCookies.FRONTEND_PREFERENCE.equals(name));
        cookie.setSameSite("Lax");
        cookie.setMaxAge(modern ? TimeUnit.DAYS.toSeconds(365) : 0);
        context.getResponse().addCookie(cookie);
    }

    private static void redirectToModern(final RequestContext context, final int status, final String target) {
        redirect(context, status, MODERN + (target.indexOf('#') < 0 ? target + "#" : target));
    }

    private static void redirect(final RequestContext context, final int status, final String destination) {
        context.setHeader("Referrer-Policy", "no-referrer");
        context.setHeader("Location", destination);
        context.sendStatus(status);
    }

    private static void noStore(final RequestContext context) {
        context.setHeader("Cache-Control", "private, no-store");
    }
}
