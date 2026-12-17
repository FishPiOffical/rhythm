package org.b3log.symphony.censor;

import java.util.regex.Pattern;
import org.b3log.symphony.censor.ModerationPolicy.Scene;
import org.jsoup.Jsoup;

final class ModerationAuditSummary {
    private static final int LIMIT = 120;
    private static final Pattern CONTACT = Pattern.compile("(?iu)(?:https?://|www\\.|mailto:)[^\\s<>]+|(?<![\\p{L}0-9._%+-])[\\p{L}0-9._%+-]+@[^\\s<>]+|(?<!\\d)(?:\\d[ .()-]?){7,}\\d(?!\\d)");
    private static final Pattern SECRET = Pattern.compile("(?iu)密码|口令|验证码|密钥|令牌|\\b(?:pass(?:word|wd)?|api[_ -]?key|access[_ -]?key|secret|token|authorization|bearer|cookie|session)\\b|[A-Za-z0-9_+/=-]{24,}");

    private ModerationAuditSummary() { }

    static String create(final Scene scene, final String text) {
        if (text.isBlank()) return "";
        return switch (scene) {
            case ARTICLE_REWARD, PROFILE, REGISTRATION, USER_NAME -> "";
            case ARTICLE_TITLE, ARTICLE, COMMENT, PARAGRAPH, BREEZEMOON, REPEATER, PET_NAME, CHAT_TAIL -> summarize(text);
        };
    }

    private static String summarize(final String text) {
        final String plain = Jsoup.parseBodyFragment(text).text().replaceAll("\\p{Cc}", " ").replaceAll("\\p{Cf}", "").strip();
        if (SECRET.matcher(plain).find()) return "";
        final String clean = CONTACT.matcher(plain).replaceAll("[已隐藏]");
        if (clean.codePointCount(0, clean.length()) <= LIMIT) return clean;
        return clean.substring(0, clean.offsetByCodePoints(0, LIMIT)).stripTrailing() + "…";
    }
}
