package org.b3log.symphony.censor;

import org.b3log.symphony.censor.ModerationPolicy.Scene;
import org.b3log.symphony.censor.ModerationAuditSummary.Field;
import org.json.JSONArray;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;

public class ModerationAuditSummaryTest {
    @Test
    public void retainsPlainTextForRepeaterAndClipsByCodePoint() {
        assertEquals(ModerationAuditSummary.create(Scene.REPEATER, "<b>复读示例</b>"), "复读示例");
        assertEquals(ModerationAuditSummary.create(Scene.COMMENT, "😀".repeat(121)), "😀".repeat(120) + "…");
    }

    @Test
    public void omitsSensitiveSourcesAndMasksRecognizableContacts() {
        for (final var scene : new Scene[] {Scene.ARTICLE_REWARD, Scene.PROFILE, Scene.REGISTRATION, Scene.USER_NAME}) {
            assertEquals(ModerationAuditSummary.create(scene, "不应留存的文本"), "");
        }
        assertEquals(ModerationAuditSummary.create(Scene.COMMENT, "链接 https://example.test/path 以及 admin@example.test"),
                "链接 [已隐藏] 以及 [已隐藏]");
        assertEquals(ModerationAuditSummary.create(Scene.REPEATER, "口令：虚构示例"), "");
    }

    @Test
    public void keepsEachFieldWithinItsOwnLimitAndRedactsBeforeStorage() {
        final var snapshot = ModerationAuditSummary.fields(new Field("标题", "文".repeat(121)), new Field("标签", "社区"),
                new Field("简介", "邮箱 test@example.test"), new Field("昵称", "口令：虚构示例"));
        final var fields = new JSONArray(snapshot.fields());
        assertEquals(fields.getJSONObject(0).getString("value"), "文".repeat(120) + "…");
        assertEquals(fields.getJSONObject(1).getString("value"), "社区");
        assertEquals(fields.getJSONObject(2).getString("value"), "邮箱 [已隐藏]");
        assertEquals(fields.getJSONObject(3).getString("value"), "已隐藏");
        assertEquals(ModerationAuditSummary.profileUrl("https://example.test/private").summary(), "个人主页：[已隐藏]");
    }
}
