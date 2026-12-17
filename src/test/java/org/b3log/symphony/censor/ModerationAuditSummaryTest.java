package org.b3log.symphony.censor;

import org.b3log.symphony.censor.ModerationPolicy.Scene;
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
}
