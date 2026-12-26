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
package org.b3log.symphony.service;

import org.b3log.latke.Keys;
import org.b3log.latke.Latkes;
import org.b3log.latke.model.User;
import org.b3log.latke.service.LangPropsService;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.Notification;
import org.b3log.symphony.model.Reward;
import org.b3log.symphony.repository.NotificationRepository;
import org.b3log.symphony.repository.RewardRepository;
import org.b3log.symphony.util.Markdowns;
import org.b3log.symphony.util.Symphonys;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.b3log.symphony.service.ApiV3SecurityTest.inject;

public class ApiV3NotificationQueryServiceTest {
    private final Map<Field, Object> previous = new HashMap<>();

    @BeforeClass
    public void isolate() throws Exception {
        final var settings = new Properties();
        settings.setProperty("runtimeDatabase", "NONE");
        settings.setProperty("serverScheme", "https");
        settings.setProperty("serverHost", "community.example");
        settings.setProperty("serverPort", "443");
        for (final String name : List.of("latkeProps", "localProps", "contextPath")) {
            final var field = Latkes.class.getDeclaredField(name);
            field.setAccessible(true);
            previous.put(field, field.get(null));
            field.set(null, "contextPath".equals(name) ? "" : settings);
        }

        // 只运行本地 HTML 清洗，不让 Markdown 类初始化时探测远程引擎。
        final var config = Symphonys.class.getDeclaredField("CFG");
        config.setAccessible(true);
        final var properties = (Properties) config.get(null);
        final Object engine = properties.put("lute.engine.url", "isolated-test:no-network");
        try {
            Class.forName(Markdowns.class.getName(), true, Markdowns.class.getClassLoader());
        } finally {
            if (engine == null) properties.remove("lute.engine.url");
            else properties.put("lute.engine.url", engine);
        }
    }

    @AfterClass(alwaysRun = true)
    public void restore() throws Exception {
        for (final var entry : previous.entrySet()) entry.getKey().set(null, entry.getValue());
    }

    private ApiV3NotificationQueryService serviceFor(final int type) throws Exception {
        final var notice = new JSONObject().put(Keys.OBJECT_ID, "42")
                .put(Notification.NOTIFICATION_DATA_TYPE, type)
                .put(Notification.NOTIFICATION_DATA_ID, "456").put(Notification.NOTIFICATION_HAS_READ, true);
        final var service = new ApiV3NotificationQueryService();
        inject(service, "notificationRepository", new NotificationRepository() {
            @Override
            public List<JSONObject> getV3Page(String owner, String category, String status, int p, int size) {
                return List.of(notice);
            }

            @Override
            public long countV3(String owner, String category, String status) {
                return 1;
            }

            @Override
            public JSONObject getOwned(String owner, String id) {
                return "111".equals(owner) && "42".equals(id) ? notice : null;
            }
        });
        return service;
    }

    @Test
    public void articleThanksKeepBothDestinationsOnlyWhileVisible() throws Exception {
        final var service = serviceFor(Notification.DATA_TYPE_C_POINT_ARTICLE_THANK);
        final var viewer = new JSONObject().put(Keys.OBJECT_ID, "111");
        final String title = "年终总结 <b>标题</b> & 近况";
        final var articles = new HashMap<String, JSONObject>();
        articles.put("123", new JSONObject().put(Article.ARTICLE_PERMALINK, "/article/123").put(Article.ARTICLE_TITLE, title));
        inject(service, "rewardRepository", new RewardRepository() {
            @Override
            public JSONObject get(String id) {
                Assert.assertEquals(id, "456");
                return new JSONObject().put(Reward.DATA_ID, "123").put(Reward.SENDER_ID, "222");
            }
        });
        inject(service, "contentQueryService", new ApiV3ContentQueryService() {
            @Override
            public JSONObject viewableArticle(String id, JSONObject reader) {
                Assert.assertSame(reader, viewer);
                Assert.assertEquals(id, "123");
                return articles.get(id);
            }

            @Override
            public JSONObject currentAuthor(String id) {
                Assert.assertEquals(id, "222");
                return new JSONObject().put(User.USER_NAME, "Tester");
            }
        });
        inject(service, "langPropsService", new LangPropsService() {
            @Override
            public String get(String key) {
                Assert.assertEquals(key, "notificationArticleThankLabel");
                return "{user} 感谢了你的帖子 {article}";
            }
        });

        final var item = service.list(viewer, "point", "all", 1, 10).getJSONArray("list").getJSONObject(0);
        Assert.assertTrue(service.get(viewer, "42").similar(item));
        final var body = Jsoup.parseBodyFragment(item.getString("descriptionHtml")).body();
        Assert.assertEquals(body.select("a[href]").eachAttr("href"), List.of("/member/Tester", "/article/123"));
        Assert.assertEquals(body.select("a").eachText(), List.of("Tester", title));
        Assert.assertTrue(body.select("b").isEmpty());
        Assert.assertEquals(item.getString("description"), body.text());

        articles.remove("123");
        final var denied = service.get(viewer, "42");
        Assert.assertFalse(denied.getBoolean("contentAvailable"));
        Assert.assertTrue(denied.getString("url").isEmpty());
        Assert.assertFalse(denied.getString("descriptionHtml").contains("<a"));
    }

    @Test
    public void transferMemoDoesNotInheritTheContentTemplateBase() throws Exception {
        final var service = serviceFor(Notification.DATA_TYPE_C_POINT_TRANSFER);
        inject(service, "notificationQueryService", new NotificationQueryService() {
            @Override
            public String getPointNotificationDescription(JSONObject notice, String userId) {
                return "<a href=\"https://community.example/member/Tester\">Tester</a> 转账备注 <a href=\"/other\">文字</a>";
            }
        });
        final var item = service.get(new JSONObject().put(Keys.OBJECT_ID, "111"), "42");
        final var body = Jsoup.parseBodyFragment(item.getString("descriptionHtml")).body();
        Assert.assertEquals(body.select("a[href]").eachAttr("href"), List.of("https://community.example/member/Tester"));
        Assert.assertEquals(item.getString("description"), "Tester 转账备注 文字");
    }
}
