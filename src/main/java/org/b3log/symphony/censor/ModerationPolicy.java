package org.b3log.symphony.censor;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.b3log.symphony.censor.TextModerationSignal.Category;
import org.b3log.symphony.censor.TextModerationSignal.Suggestion;
import org.json.JSONObject;

public final class ModerationPolicy {
    public enum Action { PASS, REVIEW, REJECT, RETRY }

    public enum Scene {
        ARTICLE_TITLE("文章标题和标签", true), ARTICLE("文章正文", true), ARTICLE_REWARD("文章付费正文", true),
        COMMENT("评论", true), PARAGRAPH("段评", true), BREEZEMOON("清风明月", true),
        REPEATER("复读机", false), PET_NAME("宠物名", false), REGISTRATION("注册", false),
        USER_NAME("改名", false), PROFILE("资料", false), CHAT_TAIL("聊天小尾巴", false);

        private final String label;
        private final boolean reviewable;

        Scene(final String label, final boolean reviewable) {
            this.label = label;
            this.reviewable = reviewable;
        }

        public String label() { return label; }
        public boolean reviewable() { return reviewable; }

        public Set<Action> actions(final Suggestion suggestion, final Category category) {
            final Set<Action> actions = EnumSet.of(Action.PASS, Action.REJECT);
            if (reviewable) actions.add(Action.REVIEW);
            if ((this == REPEATER || this == PET_NAME) && (suggestion == Suggestion.UNKNOWN || category == Category.UNKNOWN)) {
                actions.add(Action.RETRY);
            }
            return actions;
        }
    }

    public record SignalKey(Suggestion suggestion, Category category) {
        public String key() { return suggestion.name() + "." + category.name(); }

        public static SignalKey parse(final String key) {
            final int separator = key.indexOf('.');
            if (separator <= 0) throw new IllegalArgumentException("无效审核信号");
            return new SignalKey(Suggestion.valueOf(key.substring(0, separator)), Category.valueOf(key.substring(separator + 1)));
        }
    }

    private static final Set<Category> PROHIBITED = EnumSet.of(Category.POLITICS, Category.TERRORISM, Category.PORNOGRAPHY, Category.CONTRABAND);
    public static final ModerationPolicy DEFAULT = new ModerationPolicy(Map.of());
    public static final int SIGNAL_COUNT = Suggestion.values().length * Category.values().length;

    private final Map<Scene, Map<SignalKey, Action>> overrides;

    private ModerationPolicy(final Map<Scene, Map<SignalKey, Action>> overrides) {
        this.overrides = Map.copyOf(overrides);
    }

    public Action decide(final Scene scene, final TextModerationSignal signal) {
        return decide(scene, new SignalKey(signal.suggestion(), signal.category()));
    }

    public Action decide(final Scene scene, final SignalKey key) {
        return overrides.getOrDefault(scene, Map.of()).getOrDefault(key, defaultAction(scene, key));
    }

    public Map<SignalKey, Action> matrix(final Scene scene) {
        final Map<SignalKey, Action> matrix = new LinkedHashMap<>();
        for (final var suggestion : Suggestion.values()) {
            for (final var category : Category.values()) {
                final var key = new SignalKey(suggestion, category);
                matrix.put(key, decide(scene, key));
            }
        }
        return Collections.unmodifiableMap(matrix);
    }

    private static Action defaultAction(final Scene scene, final SignalKey key) {
        final boolean prohibited = PROHIBITED.contains(key.category());
        final boolean verified = key.suggestion() != Suggestion.UNKNOWN && key.category() != Category.UNKNOWN;
        if (scene.reviewable()) {
            if (!verified || key.suggestion() == Suggestion.REVIEW) return Action.REVIEW;
            if (key.suggestion() == Suggestion.BLOCK) return prohibited ? Action.REJECT : Action.REVIEW;
            return prohibited ? Action.REVIEW : Action.PASS;
        }
        if (scene == Scene.REPEATER || scene == Scene.PET_NAME) {
            if (!verified) return Action.RETRY;
            return prohibited || key.suggestion() != Suggestion.PASS ? Action.REJECT : Action.PASS;
        }
        return prohibited ? Action.REJECT : Action.PASS;
    }

    public ModerationPolicy withScene(final Scene scene, final Map<SignalKey, Action> matrix) {
        final Map<Scene, Map<SignalKey, Action>> copy = new EnumMap<>(Scene.class);
        copy.putAll(overrides);
        final var changes = new HashMap<SignalKey, Action>();
        final boolean complete = matrix.size() == SIGNAL_COUNT;
        for (final var cell : matrix.entrySet()) {
            final SignalKey key = cell.getKey();
            final Action action = cell.getValue();
            if (!scene.actions(key.suggestion(), key.category()).contains(action)) throw new IllegalArgumentException("场景不支持该审核动作");
            if (complete || action != defaultAction(scene, key)) changes.put(key, action);
        }
        if (changes.isEmpty()) copy.remove(scene);
        else copy.put(scene, Map.copyOf(changes));
        return new ModerationPolicy(copy);
    }

    public JSONObject toJson() {
        final var result = new JSONObject();
        overrides.forEach((scene, matrix) -> {
            final var values = new JSONObject();
            matrix.forEach((key, action) -> values.put(key.key(), action.name()));
            result.put(scene.name(), values);
        });
        return result;
    }

    public static ModerationPolicy fromJson(final JSONObject source) {
        ModerationPolicy policy = DEFAULT;
        for (final String name : source.keySet()) {
            final var scene = Scene.valueOf(name);
            final var values = source.getJSONObject(name);
            final var matrix = new HashMap<SignalKey, Action>();
            for (final String key : values.keySet()) matrix.put(SignalKey.parse(key), Action.valueOf(values.getString(key)));
            policy = policy.withScene(scene, matrix);
        }
        return policy;
    }
}
