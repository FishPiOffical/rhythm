package org.b3log.symphony.censor;

import org.b3log.symphony.censor.impl.QiniuTextCensorAdapter;

import java.util.Objects;

public final class TextModeration {

    public enum Scene {
        ARTICLE, ARTICLE_REWARD, COMMENT, BREEZEMOON, REGISTRATION, USER_NAME, PROFILE, CHAT_TAIL, REPEATER, PET_NAME
    }

    private static final TextModeration INSTANCE = new TextModeration(new QiniuTextCensorAdapter());
    private final TextCensor provider;

    public TextModeration(final TextCensor provider) {
        this.provider = Objects.requireNonNull(provider);
    }

    public static CensorResult review(final Scene scene, final String text) {
        return INSTANCE.inspect(scene, text);
    }

    public CensorResult inspect(final Scene scene, final String text) {
        return evaluate(scene, provider.censor(text));
    }

    public static CensorResult evaluate(final Scene scene, final TextModerationSignal signal) {
        final boolean blockedByCategory = switch (signal.category()) {
            case POLITICS, TERRORISM, PORNOGRAPHY, CONTRABAND -> true;
            default -> false;
        };
        final boolean blocked = switch (scene) {
            case REPEATER, PET_NAME -> signal.isVerified()
                    && (blockedByCategory || signal.suggestion() != TextModerationSignal.Suggestion.PASS);
            case ARTICLE, ARTICLE_REWARD, COMMENT, BREEZEMOON, REGISTRATION, USER_NAME, PROFILE, CHAT_TAIL -> blockedByCategory;
        };
        return new CensorResult(signal, blocked);
    }
}
