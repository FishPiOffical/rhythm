package org.b3log.symphony.censor;

import java.util.List;
import java.util.Objects;

public record TextModerationSignal(Suggestion suggestion, Category category, List<String> excerpts, Failure failure) {
    public enum Suggestion { PASS, BLOCK, REVIEW, UNKNOWN }
    public enum Failure { NONE, TIMEOUT, NETWORK, PROVIDER, INVALID_RESPONSE, EMPTY_INPUT, UNKNOWN }

    public enum Category { NORMAL, SPAM, ADVERTISING, POLITICS, TERRORISM, ABUSE, PORNOGRAPHY, FLOOD, CONTRABAND, MEANINGLESS, UNKNOWN }

    public TextModerationSignal {
        Objects.requireNonNull(suggestion);
        Objects.requireNonNull(category);
        Objects.requireNonNull(failure);
        excerpts = List.copyOf(excerpts);
    }

    public TextModerationSignal(final Suggestion suggestion, final Category category, final List<String> excerpts) {
        this(suggestion, category, excerpts, suggestion == Suggestion.UNKNOWN || category == Category.UNKNOWN
                ? Failure.UNKNOWN : Failure.NONE);
    }

    public static TextModerationSignal unavailable() {
        return unavailable(Failure.UNKNOWN);
    }

    public static TextModerationSignal unavailable(final Failure failure) {
        return new TextModerationSignal(Suggestion.UNKNOWN, Category.UNKNOWN, List.of(), failure);
    }

    public boolean isVerified() {
        return suggestion != Suggestion.UNKNOWN && category != Category.UNKNOWN;
    }
}
