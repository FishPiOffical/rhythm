package org.b3log.symphony.censor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.b3log.symphony.censor.ModerationPolicy.Scene;
import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;

final class ModerationAuditSummary {
    private static final int LIMIT = 120;
    private static final Pattern CONTACT = Pattern.compile("(?iu)(?:https?://|www\\.|mailto:)[^\\s<>]+|(?<![\\p{L}0-9._%+-])[\\p{L}0-9._%+-]+@[^\\s<>]+|(?<!\\d)(?:\\d[ .()-]?){7,}\\d(?!\\d)");
    private static final Pattern SECRET = Pattern.compile("(?iu)密码|口令|验证码|密钥|令牌|\\b(?:pass(?:word|wd)?|api[_ -]?key|access[_ -]?key|secret|token|authorization|bearer|cookie|session)\\b|[A-Za-z0-9_+/=-]{24,}");

    private ModerationAuditSummary() { }

    record Snapshot(String summary, String fields) { }
    record Field(String label, String text) { }

    static Snapshot fields(final Field... fields) {
        final var details = new JSONArray();
        final List<String> preview = new ArrayList<>(fields.length);
        for (final var field : fields) {
            final String safe = summarize(field.text());
            final String display = safe.isEmpty()
                    ? (field.text().isBlank() ? "空" : "已隐藏") : safe;
            details.put(new JSONObject().put("label", field.label()).put("value", display));
            preview.add(field.label() + "：" + display);
        }
        return new Snapshot(clip(String.join(" · ", preview)), details.toString());
    }

    static Snapshot profileUrl(final String url) {
        return fields(new Field("个人主页", url.isBlank() ? "" : "[已隐藏]"));
    }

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
        return clip(CONTACT.matcher(plain).replaceAll("[已隐藏]"));
    }

    private static String clip(final String clean) {
        if (clean.codePointCount(0, clean.length()) <= LIMIT) return clean;
        return clean.substring(0, clean.offsetByCodePoints(0, LIMIT)).stripTrailing() + "…";
    }
}
