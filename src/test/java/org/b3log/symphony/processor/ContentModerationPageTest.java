package org.b3log.symphony.processor;

import freemarker.template.Configuration;
import freemarker.template.Template;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.b3log.symphony.censor.ModerationPolicy;
import org.b3log.symphony.censor.ModerationPolicy.Action;
import org.b3log.symphony.censor.ModerationPolicy.Scene;
import org.b3log.symphony.censor.ModerationPolicy.SignalKey;
import org.b3log.symphony.censor.TextModerationSignal;
import org.b3log.symphony.censor.TextModerationSignal.Category;
import org.b3log.symphony.censor.TextModerationSignal.Suggestion;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.Breezemoon;
import org.b3log.symphony.model.Comment;
import org.b3log.symphony.service.ContentModerationReviewService.Detail;
import org.b3log.symphony.service.ModerationPolicyService.Binding;
import org.b3log.symphony.service.ModerationPolicyService.Preset;
import org.b3log.symphony.service.ModerationPolicyService.Version;
import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ContentModerationPageTest {
    @DataProvider
    public Object[][] skins() {
        return new Object[][] {{"pc"}, {"mobile"}};
    }

    @Test(dataProvider = "skins")
    public void commentDetailRendersWithFullAdminLayout(final String skin) throws Exception {
        final var template = template(skin);
        final var model = pageModel();
        final var entry = entry("COMMENT", "COMMENT");
        final var content = new JSONObject().put(Comment.COMMENT_CONTENT, "评论正文 <示例>");
        ContentModerationProcessor.fillDetail(model, new Detail(entry, content));
        assertEquals(model.get("selected"), "recent");

        final var html = render(template, model);
        assertTrue(html.contains("/css/content-moderation-admin.css?"));
        assertTrue(html.contains("entry=34#moderation-detail\" aria-current=\"true\""));
        assertTrue(html.contains("评论正文 &lt;示例&gt;"));
        assertTrue(html.contains("机审：存疑 · 辱骂"));
        assertTrue(html.contains("站内：放行并复核"));
        assertTrue(html.contains("/34/review"));

        ContentModerationProcessor.fillDetail(model, new Detail(entry, null));
        final var stale = render(template, model);
        assertTrue(stale.contains("原版本已变化或不存在"));
        assertFalse(stale.contains("评论正文"));
        assertFalse(stale.contains("/34/review"));
    }

    @Test(dataProvider = "skins")
    public void articleDetailEscapesContent(final String skin) throws Exception {
        final var template = template(skin);
        final var model = pageModel();
        final var html = render(template, model);
        assertFalse(html.contains("id=\"moderation-detail\""));
        assertTrue(html.contains("/admin/content-moderation/rules"));

        final var content = new JSONObject().put(Article.ARTICLE_TITLE, "<标题>").put(Article.ARTICLE_TAGS, "<标签>")
                .put(Article.ARTICLE_CONTENT, "<正文>").put(Article.ARTICLE_REWARD_CONTENT, "<付费正文>");
        ContentModerationProcessor.fillDetail(model, new Detail(entry("ARTICLE", "BODY"), content));
        final var article = render(template, model);
        for (final String field : List.of("标题", "标签", "正文", "付费正文")) {
            assertTrue(article.contains("&lt;" + field + "&gt;"), field);
        }
    }

    @Test(dataProvider = "skins")
    public void rendersAuditSeparatelyFromReviewQueue(final String skin) throws Exception {
        final var model = pageModel();
        final var timeout = Map.of("oId", "5".repeat(32), "scene", "COMMENT", "suggestion", "UNKNOWN", "category", "UNKNOWN",
                "failure", "TIMEOUT", "decision", "REVIEW", "createdAt", 1700000000000L, "reviewId", "34", "policyRevision", 2,
                "summary", "送审 <示例>");
        final var pass = Map.of("oId", "54", "scene", "ARTICLE_TITLE", "suggestion", "PASS", "category", "NORMAL",
                "failure", "NONE", "decision", "PASS", "createdAt", 1700000000000L);
        model.put("auditPage", true);
        model.put("auditScenes", java.util.Arrays.stream(Scene.values()).map(scene -> Map.of("id", scene.name(), "label", scene.label())).toList());
        model.put("auditFilters", Map.of("scene", "", "suggestion", "", "decision", "", "from", "", "to", ""));
        model.put("auditCursor", "");
        model.put("auditNext", "1700000000000:54");
        model.put("auditEntries", List.of(timeout, pass));
        model.put("auditDetail", timeout);
        model.put("auditPreset", "试验 <预设>");
        model.put("auditPresetRevision", 1);
        model.put("auditContentPath", "/article/123#45");
        final var document = Jsoup.parse(render(template(skin), model));
        assertTrue(document.text().contains("机审失败 · 网络超时"));
        assertTrue(document.text().contains("放行并复核"));
        assertTrue(document.text().contains("通过 · 正常"));
        assertTrue(document.text().contains("试验 <预设> · v1"));
        assertTrue(document.selectFirst("#audit-detail").text().contains("查看复核"));
        assertEquals(document.selectFirst(".moderation-center__queue .moderation-center__summary").text(), "送审 <示例>");
        assertEquals(document.selectFirst("#audit-detail .moderation-center__audit-summary p").text(), "送审 <示例>");
        assertTrue(document.selectFirst("#audit-detail a[href$='/article/123#45']") != null);
        assertTrue(document.select("nav[aria-label=日志分页] a[href*=1700000000000]").size() == 1);
        assertFalse(document.select("form[action$='/review']").size() > 0);
        final var article = new java.util.HashMap<String, Object>(pass);
        article.put("submitter", "tester（42）");
        article.put("summary", "标题：测试 · 标签：社区");
        article.put("reviewId", "");
        article.put("policyRevision", 0);
        article.put("fields", List.of(Map.of("label", "标题", "value", "<b>测试</b>"), Map.of("label", "标签", "value", "社区")));
        model.put("auditEntries", List.of(article));
        model.put("auditDetail", article);
        final var articlePage = Jsoup.parse(render(template(skin), model));
        assertTrue(articlePage.selectFirst(".moderation-center__queue").text().contains("提交人：tester（42）"));
        assertEquals(articlePage.select("#audit-detail .moderation-center__audit-summary dd").eachText(), List.of("<b>测试</b>", "社区"));
        model.put("auditDetail", Map.of("oId", "4".repeat(32), "scene", "REPEATER", "suggestion", "PASS", "category", "NORMAL",
                "failure", "NONE", "decision", "PASS", "createdAt", 1700000000000L, "reviewId", "", "policyRevision", 0));
        assertTrue(Jsoup.parse(render(template(skin), model)).selectFirst("#audit-detail").text().contains("未留存摘要"));
    }

    @Test(dataProvider = "skins")
    public void overviewShowsAllActiveBindingsWithoutRenderingTheEditor(final String skin) throws Exception {
        final var model = pageModel();
        model.put("rulePage", Map.of());
        model.put("policyRevision", 3);
        model.put("policyPresets", List.of(Map.of("key", "strict", "name", "发布前严格审核", "revision", 1, "builtIn", true)));
        final var presets = List.of(
                new Preset("review", 1, "放行后复核", ModerationPolicy.DEFAULT.matrix(Scene.COMMENT)),
                new Preset("strict", 1, "发布前严格审核", ModerationPolicy.DEFAULT.matrix(Scene.REPEATER)),
                new Preset("category", 1, "按分类拦截", ModerationPolicy.DEFAULT.matrix(Scene.PROFILE)),
                new Preset("123", 2, "自定义 <复核>", ModerationPolicy.DEFAULT.matrix(Scene.COMMENT)),
                new Preset("456", 2, "自定义分类", ModerationPolicy.DEFAULT.matrix(Scene.PROFILE)));
        model.put("policySources", java.util.Arrays.stream(Scene.values()).map(scene ->
                ContentModerationProcessor.policySourceModel(scene, switch (scene) {
                    case COMMENT -> new Binding("456", 1, "自定义分类旧版");
                    case REPEATER -> new Binding("strict", 1, "发布前严格审核");
                    default -> new Binding("category", 1, "按分类拦截");
                }, presets)).toList());
        model.put("policyHistory", List.of());
        final var html = render(template(skin), model);
        for (final var scene : Scene.values()) {
            assertTrue(html.contains("href=\"#change-" + scene.name() + "\""));
            assertTrue(html.contains("name=\"ruleScene\" value=\"" + scene.name() + "\""));
        }
        final var document = Jsoup.parse(html);
        final var profile = document.selectFirst("#change-PROFILE");
        assertEquals(profile.select("input[name=presetChoice]").size(), 5);
        assertTrue(profile.selectFirst("input[value='category:1']").parent().text().contains("使用中"));
        assertTrue(profile.selectFirst("input[value='review:1']").hasAttr("disabled"));
        assertTrue(profile.selectFirst("input[value='strict:1']").parent().text().contains("不支持「拒绝并提示重试」"));
        final var custom = profile.selectFirst("input[value='123:2']");
        assertTrue(custom.hasAttr("disabled"));
        assertTrue(document.getElementById(custom.attr("aria-describedby")).text().contains("不进入人工复核队列"));
        assertTrue(profile.text().contains("自定义 <复核>"));
        assertTrue(profile.selectFirst("input[value='456:2']").hasAttr("required"));
        final var comment = document.selectFirst("#change-COMMENT");
        assertTrue(comment.selectFirst("input[value='456:1']").parent().text().contains("使用中"));
        assertTrue(comment.selectFirst("input[value='456:2']").hasAttr("required"));
        assertFalse(comment.selectFirst("input[value='123:2']").hasAttr("disabled"));
        final var noAlternative = ContentModerationProcessor.policySourceModel(Scene.PROFILE,
                new Binding("category", 1, "按分类拦截"), presets.subList(0, 3));
        model.put("policySources", List.of(noAlternative));
        final var empty = Jsoup.parse(render(template(skin), model)).selectFirst("#change-PROFILE");
        assertEquals(empty.select("input[name=presetChoice][disabled]").size(), 3);
        assertTrue(empty.select("button[name=confirmApply]").isEmpty());
        assertTrue(empty.text().contains("管理预设"));
        assertFalse(html.contains("name=\"scene."));
        assertFalse(html.contains("data-moderation-preview"));
        assertFalse(html.contains("name=\"rule."));
    }

    @Test(dataProvider = "skins")
    public void rulesShowCurrentAndDraftWithoutEnablingRepeaterQueue(final String skin) throws Exception {
        final var model = pageModel();
        final var signal = new TextModerationSignal(Suggestion.BLOCK, Category.ABUSE, List.of());
        final var draft = ModerationPolicy.DEFAULT.withScene(Scene.REPEATER,
                Map.of(new SignalKey(Suggestion.BLOCK, Category.ABUSE), Action.PASS));
        final var page = ContentModerationProcessor.ruleModel(Scene.REPEATER, new Version(1, ModerationPolicy.DEFAULT),
                draft, signal, "测试 <文本>");
        page.putAll(Map.of("sourcePreset", "strict", "editorKey", "", "editorRevision", 0, "editorName", "",
                "storedPreset", Map.of("key", "strict", "name", "发布前严格审核", "revision", 1)));
        model.put("rulePage", page);
        model.put("policyRevision", 1);
        model.put("policyPresets", List.of(Map.of("key", "strict", "name", "发布前严格审核", "revision", 1, "builtIn", true)));
        model.put("policySources", List.of(ContentModerationProcessor.policySourceModel(Scene.REPEATER,
                new Binding("strict", 1, "发布前严格审核"), List.of())));
        model.put("policyHistory", List.of(Map.of("revision", 1, "actorId", "42", "createdAt", 1700000000000L, "restoredFrom", 0),
                Map.of("revision", 0)));
        final var html = render(template(skin), model);
        assertTrue(html.contains("复读机"));
        assertTrue(html.contains("data-result-current>拒绝"));
        assertTrue(html.contains("data-result-draft>通过"));
        assertTrue(html.contains("发布前严格审核"));
        assertTrue(html.contains("id=\"preset-editor\""));
        assertTrue(html.contains("保存为新预设"));
        assertTrue(html.contains("value=\"fixed\" formnovalidate"));
        assertFalse(html.contains("应用已保存版本"));
        assertTrue(html.contains("moderation-presets.min.js"));
        assertTrue(html.contains("测试 &lt;文本&gt;"));
        assertTrue(html.contains("恢复自版本 0"));
        assertFalse(html.contains("<option value=\"REVIEW\">放行并复核"));
        assertFalse(html.contains("/34/review"));
    }

    @Test(dataProvider = "skins")
    public void listShowsSummariesAndProcessingStatesWithoutOpeningDetails(final String skin) throws Exception {
        final var model = pageModel();
        final var article = new JSONObject().put(Article.ARTICLE_TITLE, "文章标题")
                .put(Article.ARTICLE_CONTENT, "文章 **摘要** &lt;示例&gt;")
                .put(Article.ARTICLE_REWARD_CONTENT, "不放进列表的付费内容");
        final var comment = new JSONObject().put(Comment.COMMENT_CONTENT, "评论正文");
        final var moon = new JSONObject().put(Breezemoon.BREEZEMOON_CONTENT, "清风明月正文");
        model.put("entries", List.of(
                ContentModerationProcessor.listEntry(new Detail(entry("ARTICLE", "BODY"), article)),
                ContentModerationProcessor.listEntry(new Detail(entry("COMMENT", "COMMENT").put("status", "approved"), comment)),
                ContentModerationProcessor.listEntry(new Detail(entry("PARAGRAPH", "COMMENT").put("status", "stale"), null)),
                ContentModerationProcessor.listEntry(new Detail(entry("BREEZEMOON", "BREEZEMOON").put("status", "removed"), null)),
                ContentModerationProcessor.listEntry(new Detail(entry("BREEZEMOON", "BREEZEMOON"), moon))));
        final var html = render(template(skin), model);
        assertTrue(html.contains("文章标题"));
        assertTrue(html.contains("文章 摘要 &lt;示例&gt;"));
        assertTrue(html.contains("评论正文"));
        assertTrue(html.contains("清风明月正文"));
        assertTrue(html.contains("原版本不可预览"));
        assertTrue(html.contains("评论 · 存疑"));
        assertTrue(html.contains("badge--pending\">待复核"));
        assertTrue(html.contains("badge--approved\">已通过"));
        assertTrue(html.contains("badge--removed\">已下架"));
        assertTrue(html.contains("badge--stale\">已失效"));
        assertFalse(html.contains("不放进列表的付费内容"));
        assertFalse(html.contains("id=\"moderation-detail\""));
        assertFalse(html.contains("/34/review"));
    }

    @Test
    public void listTruncatesLongTextWithoutSplittingEmoji() {
        final var comment = new JSONObject().put(Comment.COMMENT_CONTENT, "😀".repeat(200));
        final var item = ContentModerationProcessor.listEntry(new Detail(entry("COMMENT", "COMMENT"), comment));
        assertEquals(item.get("summary"), "😀".repeat(120) + "…");
    }

    private static JSONObject entry(final String scene, final String part) {
        final var evidence = new JSONObject().put("part", part).put("suggestion", "REVIEW")
                .put("category", "ABUSE").put("decision", "REVIEW");
        return new JSONObject().put("oId", "34").put("targetId", "12").put("scene", scene).put("reason", "REVIEW")
                .put("status", "pending").put("evidence", new JSONArray().put(evidence).toString());
    }

    private static Template template(final String skin) throws Exception {
        final var configuration = new Configuration(Configuration.VERSION_2_3_30);
        configuration.setDefaultEncoding("UTF-8");
        configuration.setDirectoryForTemplateLoading(Path.of("src/main/resources/skins").toFile());
        configuration.setLogTemplateExceptions(false);
        return configuration.getTemplate("classic/" + skin + "/admin/content-moderation.ftl");
    }

    private static Map<String, Object> pageModel() throws Exception {
        final var labels = new Properties();
        try (final var stream = Files.newInputStream(Path.of("src/main/resources/lang_zh_CN.properties"))) {
            labels.load(stream);
        }
        final Map<String, Object> model = new HashMap<>();
        for (final var label : labels.stringPropertyNames()) {
            model.put(label, labels.getProperty(label));
        }
        final var permissions = new HashMap<String, Map<String, Boolean>>();
        for (final String permission : List.of("menuAdmin", "menuAdminUsers", "menuAdminArticles", "menuAdminComments",
                "menuAdminBreezemoons", "menuAdminDomains", "menuAdminTags", "menuAdminRWs", "menuAdminIcs", "menuAdminAD",
                "menuAdminRoles", "menuAdminReports", "menuAdminMisc", "menuAdminMilestone", "commonAddArticle", "ipManage")) {
            permissions.put(permission, Map.of("permissionGrant", true));
        }
        model.putAll(Map.of("servePath", "", "staticServePath", "", "miniPostfix", ".min", "staticResourceVersion", "test",
                "iconURL", "", "siteVisitStatCode", "", "selected", "recent"));
        model.put("request", Map.of("requestURI", "/admin/content-moderation"));
        model.putAll(Map.of("isLoggedIn", true, "hasSystemTitle", false, "esEnabled", false, "algoliaEnabled", false,
                "mouseEffects", false, "luteAvailable", false, "permissions", permissions, "userRole", "adminRole",
                "unreadNotificationCount", 0));
        model.put("currentUser", Map.of("oId", "1", "userName", "tester", "userRole", "adminRole", "userCity", "",
                "userAvatarURL48", "", "userKeyboardShortcutsStatus", "0"));
        model.putAll(Map.of("wsScheme", "ws", "serverHost", "localhost", "serverPort", 8080, "contextPath", "", "imgMaxSize", 1, "fileMaxSize", 1));
        model.putAll(Map.of("status", "pending", "scene", "", "reason", "", "page", 1, "hasNext", false, "reviewCsrf", "test",
                "entries", List.of(ContentModerationProcessor.listEntry(new Detail(entry("COMMENT", "COMMENT"), null)))));
        return model;
    }

    private static String render(final Template template, final Map<String, Object> model) throws Exception {
        final var html = new StringWriter();
        template.process(model, html);
        return html.toString();
    }
}
