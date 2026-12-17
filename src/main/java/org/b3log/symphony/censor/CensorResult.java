package org.b3log.symphony.censor;

import java.util.List;

public record CensorResult(TextModerationSignal signal, boolean blocked, boolean retry) {
    public CensorResult(final TextModerationSignal signal, final boolean blocked) {
        this(signal, blocked, !signal.isVerified());
    }

    public boolean isBlocked() {
        return blocked;
    }

    public boolean isVerified() {
        return signal.isVerified();
    }

    public String showBannedWords() {
        final List<String> excerpts = signal.excerpts();
        return excerpts.isEmpty() ? "无违规" : "违规：" + String.join("、", excerpts);
    }

    @Override
    public String toString() {
        return "CensorResult[suggestion=" + signal.suggestion() + ", category=" + signal.category() + ", blocked=" + blocked + "]";
    }
}
