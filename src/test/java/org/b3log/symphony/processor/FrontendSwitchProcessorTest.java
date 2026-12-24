package org.b3log.symphony.processor;

import freemarker.template.Configuration;
import io.netty.handler.codec.http.DefaultFullHttpRequest;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import org.b3log.latke.Latkes;
import org.b3log.latke.http.Cookie;
import org.b3log.latke.http.Request;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.http.Response;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.util.ApiV3RefreshCookies;
import org.jsoup.Jsoup;
import org.testng.annotations.Test;

import java.io.StringWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Properties;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class FrontendSwitchProcessorTest {
    private static final String CLASSIC = "https://fishpi.cn";
    private static final String MODERN = "https://new.fishpi.cn";
    private static final String PREFERENCE = ApiV3RefreshCookies.FRONTEND_PREFERENCE;

    @Test
    public void acceptsOnlySupportedTargets() throws Exception {
        for (final String target : List.of("/", "/?p=2#top", "/article/123?m=1&sort=oldest#456",
                "/article/123?title=%E9%B1%BC+%2B#comments")) {
            assertEquals(FrontendSwitchProcessor.readTarget(query(target)), target);
        }
        for (final String target : List.of("", "https://example.test/", "//example.test/", "/\\example.test/",
                "/article/0", "/article/01", "/article/123/../456", "/article/%31", "/article/123?x=%0d%0a",
                "/other", "/api/v3/me", "/article/123#\n")) {
            assertEquals(FrontendSwitchProcessor.safeTarget(target), "/");
        }
        assertEquals(FrontendSwitchProcessor.readTarget("next=%252Farticle%252F123"), "/");
        assertEquals(FrontendSwitchProcessor.readTarget("next=%2Farticle%2F123&next=%2Farticle%2F456"), "/");
        assertEquals(FrontendSwitchProcessor.readTarget(query("/article/123?m=1#")), "/article/123?m=1");
        assertEquals(FrontendSwitchProcessor.modernTarget("/article/123?privateField=omitted&p=2#456", (kind, value) -> null),
                "/article/123?p=2#456");
    }

    @Test
    public void mapsClassicDestinations() throws Exception {
        final FrontendSwitchProcessor.DirectoryLookup lookup = (kind, id) -> switch (kind + ":" + id) {
            case "tag:123" -> "%e6%91%b8%e9%b1%bc+%2b";
            case "domain:456" -> "生活 杂谈";
            case "tag:7" -> "bad%2Fpath";
            case "tag:8" -> "bad#anchor";
            default -> null;
        };
        for (final String path : List.of("/breezemoons", "/member/Ada-1", "/member/Ada-1/breezemoons",
                "/member/Ada-1/breezemoons/123", "/cr", "/column/123", "/recent/hot", "/qna", "/top/checkin",
                "/download", "/tags", "/domains", "/domain/%E7%94%9F%E6%B4%BB", "/tag/announcement")) {
            assertEquals(FrontendSwitchProcessor.classicTarget(path, lookup), path);
        }
        assertEquals(FrontendSwitchProcessor.classicTarget("/breezemoons?p=2&apiKey=unused#", lookup), "/breezemoons?p=2");
        assertEquals(FrontendSwitchProcessor.classicTarget("/search?p=2&q=%E6%91%B8%E9%B1%BC%3F+%2B&key=old", lookup),
                "/search?p=2&key=%E6%91%B8%E9%B1%BC%3F+%2B");
        assertEquals(FrontendSwitchProcessor.classicTarget("/search?q=why?now&key=old", lookup), "/search?key=why%3Fnow");
        assertEquals(FrontendSwitchProcessor.classicTarget("/search?q=first&q=second", lookup), "/search");
        assertEquals(FrontendSwitchProcessor.classicTarget("/tag/123?p=2", lookup), "/tag/%e6%91%b8%e9%b1%bc+%2b?p=2");
        assertEquals(FrontendSwitchProcessor.classicTarget("/domain/456", lookup), "/domain/%E7%94%9F%E6%B4%BB%20%E6%9D%82%E8%B0%88");
        assertEquals(FrontendSwitchProcessor.classicTarget("/cr#chatroom789", lookup), "/cr?oId=789#chatroom789");
        for (final String path : List.of("/tag/7", "/tag/8", "/tag/unknown%2Fpart", "/domain/999",
                "/tag/%2E%2e", "/tag/%252f", "/tag/abc%5cdef", "/api/v3/me", "//example.test/breezemoons", "/top/links")) {
            assertEquals(FrontendSwitchProcessor.classicTarget(path, lookup), "/");
        }
    }

    @Test
    public void mapsModernDestinations() throws Exception {
        final FrontendSwitchProcessor.DirectoryLookup lookup = (kind, uri) -> switch (kind + ":" + uri) {
            case "tag:摸鱼 +" -> "123";
            case "domain:生活 杂谈" -> "456";
            case "tag:123" -> "789";
            case "tag:invalid" -> "invalid-id";
            default -> null;
        };
        for (final String path : List.of("/", "/breezemoons", "/member/Ada-1", "/member/Ada-1/breezemoons",
                "/member/Ada-1/breezemoons/123", "/column", "/column/123", "/recent/hot", "/qna",
                "/top/checkin", "/download", "/tags", "/domains")) {
            assertEquals(FrontendSwitchProcessor.modernTarget(path + "?p=2&unexpected=unused", lookup), path);
        }
        assertEquals(FrontendSwitchProcessor.modernTarget("/search?key=%E6%91%B8%E9%B1%BC%3F+%2B&p=2", lookup),
                "/search?q=%E6%91%B8%E9%B1%BC%3F+%2B");
        assertEquals(FrontendSwitchProcessor.modernTarget("/search?key=one&key=two", lookup), "/search");
        assertEquals(FrontendSwitchProcessor.modernTarget("/tag/%e6%91%b8%e9%b1%bc+%2b", lookup), "/tag/123");
        assertEquals(FrontendSwitchProcessor.modernTarget("/domain/%E7%94%9F%E6%B4%BB%20%E6%9D%82%E8%B0%88", lookup), "/domain/456");
        assertEquals(FrontendSwitchProcessor.modernTarget("/tag/123", lookup), "/tag/789");
        assertEquals(FrontendSwitchProcessor.modernTarget("/cr?oId=456", lookup), "/cr#chatroom456");
        assertEquals(FrontendSwitchProcessor.modernTarget("/cr?oId=456#chatroom789", lookup), "/cr#chatroom789");
        assertEquals(FrontendSwitchProcessor.modernTarget("/cr?oId=wrong#other", lookup), "/cr");
        for (final String path : List.of("/tag/missing", "/tag/invalid", "/tag/a%2fb", "/domain/%2E%2E", "/admin", "//example.test")) {
            assertEquals(FrontendSwitchProcessor.modernTarget(path, lookup), "/");
        }
    }

    @Test
    public void recognizesOnlyTheNewWebsite() {
        assertTrue(FrontendSwitchProcessor.fromModern(null, MODERN + "/", "same-site"));
        assertTrue(FrontendSwitchProcessor.fromModern(MODERN, null, null));
        assertFalse(FrontendSwitchProcessor.fromModern(null, MODERN + "/", "cross-site"));
        assertFalse(FrontendSwitchProcessor.fromModern("null", MODERN + "/", "same-site"));
        assertFalse(FrontendSwitchProcessor.fromModern(null, "https://other.fishpi.cn/", "same-site"));
        assertFalse(FrontendSwitchProcessor.fromModern(null, "https://new.fishpi.cn.example.test/", null));
        assertFalse(FrontendSwitchProcessor.fromModern(null, "https://new.fishpi.cn:444/", null));
    }

    @Test
    public void rendersOneSwitchInEachHeader() throws Exception {
        final var configuration = new Configuration(Configuration.DEFAULT_INCOMPATIBLE_IMPROVEMENTS);
        final var root = Path.of("src/main/resources/skins");
        configuration.setDirectoryForTemplateLoading(root.toFile());
        configuration.setDefaultEncoding("UTF-8");
        final var model = new HashMap<String, Object>();
        for (final String label : List.of("symphonyLabel", "latestLabel", "hotLabel", "chatRoomLabel", "domainLabel",
                "breezemoonLabel", "qnaLabel", "perfectLabel", "totalRankLabel", "loginLabel", "registerLabel", "colorModeLabel")) {
            model.put(label, label);
        }
        model.put("servePath", CLASSIC);
        model.put("staticServePath", CLASSIC);
        model.put("isLoggedIn", false);
        model.put("esEnabled", false);
        model.put("algoliaEnabled", false);
        final var raw = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.GET, "/article/123");
        try {
            model.put("request", new Request(null, raw));
            for (final String skin : List.of("pc", "mobile")) {
                final String directory = "classic/" + skin + "/";
                configuration.getTemplate(directory + "index.ftl");
                configuration.getTemplate(directory + "macro-head.ftl");
                final var writer = new StringWriter();
                configuration.getTemplate(directory + "header.ftl").process(model, writer);
                final var document = Jsoup.parse(writer.toString());
                assertEquals(document.select("form.frontend-switch").size(), 1);
                final String location = "pc".equals(skin) ? ".nav > .nav-brand > h1 + form.frontend-switch"
                        : ".classic-mobile-nav > .classic-mobile-nav__links + form.frontend-switch";
                final var form = document.selectFirst(location);
                assertTrue(form != null, skin);
                assertEquals(form.attr("action"), "/__frontend/modern");
                assertEquals(form.selectFirst("button").text(), "切换新版");
            }
        } finally {
            raw.release();
        }
    }

    public static void main(final String[] args) throws Exception {
        final var suite = new FrontendSwitchProcessorTest();
        suite.acceptsOnlySupportedTargets();
        suite.mapsClassicDestinations();
        suite.mapsModernDestinations();
        suite.recognizesOnlyTheNewWebsite();
        suite.rendersOneSwitchInEachHeader();
        Latkes.setLatkeProps(new Properties());
        Latkes.setLocalProps(new Properties());
        Latkes.setLatkeProperty("contextPath", "");
        Latkes.setServerScheme("https");
        Latkes.setServerHost("fishpi.cn");
        Latkes.setServerPort("443");
        Latkes.setRuntimeMode(Latkes.RuntimeMode.PRODUCTION);
        Latkes.setEnabledSession(true);
        suite.browserPreferenceLifecycle();
        suite.classicNavigationWithoutReferer();
        suite.resolvesDirectoryOnlyWhenSwitching();
        suite.modernSwitchPreservesPreferenceSemantics();
        System.out.println("通过：前端切换目标、Chrome 导航元数据、Cookie 回写过滤、首页跳转和切回确认");
    }

    private void classicNavigationWithoutReferer() {
        final var processor = new FrontendSwitchProcessor();
        for (final String target : List.of("/", "/article/123?m=1", "/article/123?m=1#456", "/breezemoons", "/column/123")) {
            try (final var request = request(HttpMethod.GET, "/__frontend/classic?" + query(target), null, null, "same-site")) {
                request.raw.headers().set("Sec-Fetch-Mode", "navigate").set("Sec-Fetch-Dest", "document").set("Sec-Fetch-User", "?1");
                processor.classic(request.context);
                assertEquals(request.response.getHeader("Location"), CLASSIC + target);
                assertEquals(request.preference().getMaxAge(), 0L);
                assertEquals(request.response.getHeader("Cache-Control"), "private, no-store");
            }
        }

        assertClassicConfirmation(null, "cross-site", "navigate", "document", "?1", null);
        assertClassicConfirmation(null, "same-origin", "navigate", "document", "?1", null);
        assertClassicConfirmation(null, "same-site", "navigate", "document", null, null);
        assertClassicConfirmation(null, "same-site", null, "document", "?1", null);
        assertClassicConfirmation(null, "same-site", "navigate", null, "?1", null);
        assertClassicConfirmation(null, "same-site", "navigate", "iframe", "?1", null);
        assertClassicConfirmation(null, "same-site", "no-cors", "document", "?1", null);
        assertClassicConfirmation(null, "same-site", "navigate", "document", "?1", "prefetch");
        assertClassicConfirmation("https://other.fishpi.cn/", "same-site", "navigate", "document", "?1", null);
    }

    private void resolvesDirectoryOnlyWhenSwitching() {
        final var processor = new FrontendSwitchProcessor() {
            @Override
            String findDirectoryUri(final String kind, final String id) throws RepositoryException {
                assertEquals(kind, "tag");
                if ("999".equals(id)) throw new RepositoryException("lookup failed");
                return "123".equals(id) ? "announcement" : null;
            }
        };
        try (final var request = request(HttpMethod.GET, "/__frontend/classic?" + query("/tag/999"), null, null, null)) {
            processor.classic(request.context);
            assertNull(request.response.getHeader("Location"));
            assertTrue(request.response.getString().contains("value=\"/tag/999\""));
        }
        try (final var request = request(HttpMethod.POST, "/__frontend/classic", CLASSIC, null, "same-origin")) {
            request.body("/tag/123?p=2");
            processor.confirmClassic(request.context);
            assertEquals(request.response.getHeader("Location"), CLASSIC + "/tag/announcement?p=2");
            assertEquals(request.preference().getMaxAge(), 0L);
        }
        try (final var request = request(HttpMethod.GET, "/__frontend/classic?" + query("/tag/456"), null, MODERN + "/", "same-site")) {
            processor.classic(request.context);
            assertEquals(request.response.getHeader("Location"), CLASSIC + "/");
            assertEquals(request.preference().getMaxAge(), 0L);
        }
        try (final var request = request(HttpMethod.GET, "/__frontend/classic?" + query("/tag/999"), null, MODERN + "/", "same-site")) {
            org.testng.Assert.expectThrows(IllegalStateException.class, () -> processor.classic(request.context));
            assertNull(request.response.getHeader("Location"));
            assertFalse(request.response.getCookies().stream().anyMatch(cookie -> PREFERENCE.equals(cookie.getName())));
        }
    }

    private void modernSwitchPreservesPreferenceSemantics() {
        final var processor = new FrontendSwitchProcessor() {
            @Override
            String findDirectoryId(final String kind, final String uri) throws RepositoryException {
                assertEquals(kind, "tag");
                if ("failure".equals(uri)) throw new RepositoryException("lookup failed");
                return "announcement".equals(uri) ? "123" : null;
            }
        };
        for (final var target : List.of("/breezemoons", "/tag/announcement", "/tag/missing", "/search?key=one")) {
            try (final var request = request(HttpMethod.POST, "/__frontend/modern", CLASSIC, null, "same-origin")) {
                request.body(target);
                processor.modern(request.context);
                final String location = switch (target) {
                    case "/tag/announcement" -> "/tag/123";
                    case "/tag/missing" -> "/";
                    case "/search?key=one" -> "/search?q=one";
                    default -> target;
                };
                assertEquals(request.response.getHeader("Location"), MODERN + location + "#");
                assertEquals(request.response.getHeader("Cache-Control"), "private, no-store");
                assertEquals(request.preference().getValue(), "modern");
            }
        }
        try (final var request = request(HttpMethod.POST, "/__frontend/modern", CLASSIC, null, "same-origin")) {
            request.body("/tag/failure");
            org.testng.Assert.expectThrows(IllegalStateException.class, () -> processor.modern(request.context));
            assertNull(request.response.getHeader("Location"));
            assertFalse(request.response.getCookies().stream().anyMatch(cookie -> PREFERENCE.equals(cookie.getName())));
        }
    }

    private static void assertClassicConfirmation(final String referer, final String site, final String mode,
                                                  final String destination, final String activation, final String purpose) {
        try (final var request = request(HttpMethod.GET, "/__frontend/classic?next=%2F", null, referer, site)) {
            if (mode != null) request.raw.headers().set("Sec-Fetch-Mode", mode);
            if (destination != null) request.raw.headers().set("Sec-Fetch-Dest", destination);
            if (activation != null) request.raw.headers().set("Sec-Fetch-User", activation);
            if (purpose != null) request.raw.headers().set("Sec-Purpose", purpose);
            new FrontendSwitchProcessor().classic(request.context);
            assertNull(request.response.getHeader("Location"));
            assertTrue(request.response.getString().contains("method=\"post\""));
            assertFalse(request.response.getCookies().stream().anyMatch(cookie -> PREFERENCE.equals(cookie.getName())));
        }
    }

    private void browserPreferenceLifecycle() throws Exception {
        final var processor = new FrontendSwitchProcessor();
        try (final var request = request(HttpMethod.GET, "/", null, null, null)) {
            assertFalse(FrontendSwitchProcessor.redirectHome(request.context));
            assertEquals(request.response.getHeader("Cache-Control"), "private, no-store");
        }
        try (final var request = request(HttpMethod.POST, "/__frontend/modern", MODERN, null, "same-site")) {
            request.body("/");
            processor.modern(request.context);
            assertFalse(request.response.getCookies().stream().anyMatch(cookie -> PREFERENCE.equals(cookie.getName())));
            assertNull(request.response.getHeader("Location"));
        }
        try (final var request = request(HttpMethod.POST, "/__frontend/modern", CLASSIC, null, "same-origin")) {
            request.body("/article/123?p=2#456");
            processor.modern(request.context);
            assertEquals(request.response.getHeader("Location"), MODERN + "/article/123?p=2#456");
            final Cookie cookie = request.preference();
            assertEquals(cookie.getValue(), "modern");
            assertEquals(cookie.getMaxAge(), 365L * 24 * 60 * 60);
            assertEquals(cookie.getPath(), "/");
            assertEquals(cookie.getSameSite(), "Lax");
            assertTrue(cookie.isSecure() && cookie.isHttpOnly());
            assertNull(cookie.getDomain());
        }
        try (final var request = request(HttpMethod.GET, "/?apiKey=fixture", null, null, null)) {
            request.decodeCookie();
            assertTrue(request.preference().getMaxAge() > 0);
            ApiV3RefreshCookies.discardFrameworkEcho(request.context);
            assertFalse(request.response.getCookies().stream().anyMatch(cookie -> PREFERENCE.equals(cookie.getName())));
            assertTrue(FrontendSwitchProcessor.redirectHome(request.context));
            assertEquals(request.response.getHeader("Location"), MODERN + "/#");
        }
        try (final var request = request(HttpMethod.GET, "/", null, null, null)) {
            request.decodeCookie();
            request.raw.headers().set("X-PJAX", "true");
            assertFalse(FrontendSwitchProcessor.redirectHome(request.context));
        }
        try (final var request = request(HttpMethod.GET, "/__frontend/classic?" + query("/article/123?m=1#456"),
                null, MODERN + "/", "same-site")) {
            processor.classic(request.context);
            assertEquals(request.response.getHeader("Location"), CLASSIC + "/article/123?m=1#456");
            assertEquals(request.preference().getMaxAge(), 0L);
            assertTrue(request.preference().isSecure());
        }
        try (final var request = request(HttpMethod.GET, "/__frontend/classic?" + query("/article/123?x=%22#456"),
                null, null, null)) {
            processor.classic(request.context);
            assertTrue(request.response.getString().contains("method=\"post\""));
            assertNull(request.response.getHeader("Location"));
            assertFalse(request.response.getCookies().stream().anyMatch(cookie -> PREFERENCE.equals(cookie.getName())));
        }
        try (final var request = request(HttpMethod.POST, "/__frontend/classic", CLASSIC, null, "same-origin")) {
            request.body("//example.test/");
            processor.confirmClassic(request.context);
            assertEquals(request.response.getHeader("Location"), CLASSIC + "/");
            assertEquals(request.preference().getMaxAge(), 0L);
        }
    }

    private static String query(final String target) {
        return "next=" + URLEncoder.encode(target, StandardCharsets.UTF_8);
    }

    private static TestRequest request(final HttpMethod method, final String path, final String origin,
                                       final String referer, final String fetchSite) {
        final var raw = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, method, path);
        if (origin != null) raw.headers().set("Origin", origin);
        if (referer != null) raw.headers().set("Referer", referer);
        if (fetchSite != null) raw.headers().set("Sec-Fetch-Site", fetchSite);
        return new TestRequest(raw);
    }

    private static final class TestRequest implements AutoCloseable {
        private final DefaultFullHttpRequest raw;
        private final Request request;
        private final Response response;
        private final RequestContext context;

        private TestRequest(final DefaultFullHttpRequest raw) {
            this.raw = raw;
            request = new Request(null, raw);
            response = new Response(null, new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK));
            context = new RequestContext(request, response);
        }

        private void body(final String target) {
            raw.headers().set("Content-Type", "application/x-www-form-urlencoded");
            request.setBytes(query(target).getBytes(StandardCharsets.UTF_8));
        }

        private void decodeCookie() throws Exception {
            raw.headers().set("Cookie", PREFERENCE + "=modern");
            final var server = Class.forName("org.b3log.latke.http.ServerHandler");
            final var constructor = server.getDeclaredConstructor();
            constructor.setAccessible(true);
            final var decoder = server.getDeclaredMethod("handleCookie", Request.class, Response.class);
            decoder.setAccessible(true);
            decoder.invoke(constructor.newInstance(), request, response);
        }

        private Cookie preference() {
            return response.getCookies().stream().filter(cookie -> PREFERENCE.equals(cookie.getName())).findFirst().orElseThrow();
        }

        @Override
        public void close() {
            raw.release();
        }
    }
}
