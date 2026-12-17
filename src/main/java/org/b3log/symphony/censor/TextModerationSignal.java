package org.b3log.symphony.censor;

import java.util.List;
import java.util.Objects;

public record TextModerationSignal(Suggestion suggestion, Category category, List<String> excerpts) {
    public enum Suggestion { PASS, BLOCK, REVIEW, UNKNOWN }

    public enum Category { NORMAL, SPAM, ADVERTISING, POLITICS, TERRORISM, ABUSE, PORNOGRAPHY, FLOOD, CONTRABAND, MEANINGLESS, UNKNOWN }

    public TextModerationSignal {
        Objects.requireNonNull(suggestion);
        Objects.requireNonNull(category);
        excerpts = List.copyOf(excerpts);
    }

    public static TextModerationSignal unavailable() {
        return new TextModerationSignal(Suggestion.UNKNOWN, Category.UNKNOWN, List.of());
    }

    public boolean isVerified() {
        return suggestion != Suggestion.UNKNOWN && category != Category.UNKNOWN;
    }
}
