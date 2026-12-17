package org.b3log.symphony.service;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.censor.ModerationPolicy;
import org.b3log.symphony.censor.ModerationPolicy.Action;
import org.b3log.symphony.censor.ModerationPolicy.Scene;
import org.b3log.symphony.censor.ModerationPolicy.SignalKey;
import org.b3log.symphony.repository.ModerationPolicyRepository;
import org.b3log.symphony.repository.ModerationPresetRepository;
import org.b3log.symphony.repository.ModerationPresetSettingsRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;

@Service
public class ModerationPolicyService {
    @Inject private ModerationPolicyRepository repository;
    @Inject private ContentModerationReviewService reviews;
    @Inject private ModerationPresetRepository presets;
    @Inject private ModerationPresetSettingsRepository settings;

    private static final Set<String> BUILT_INS = Set.of("review", "strict", "category");

    public record Version(long revision, ModerationPolicy policy) { }
    public record Preset(String key, long revision, String name, Map<SignalKey, Action> matrix) {
        public boolean builtIn() { return BUILT_INS.contains(key); }
        public boolean compatible(final Scene scene) { return incompatibilityReasons(scene).isEmpty(); }
        public List<String> incompatibilityReasons(final Scene scene) { return explainIncompatibility(scene, matrix); }
    }
    public record Binding(String key, long revision, String name) { }

    public Version current() throws RepositoryException {
        return version(repository.latest(false));
    }

    public List<JSONObject> history() throws RepositoryException { return repository.history(20); }

    public List<Preset> presets() throws RepositoryException {
        return presets.allLatest().stream().map(ModerationPolicyService::preset).toList();
    }

    public Binding binding(final long revision, final Scene scene) throws RepositoryException {
        final var value = settings.bindings(revision).getJSONObject(scene.name());
        final String key = value.getString("presetKey");
        final long version = value.getLong("revision");
        if ("legacy".equals(key)) return new Binding(key, version, "自定义");
        final var row = presets.find(key, version);
        if (row == null) throw new IllegalStateException("已绑定的审核预设不存在");
        return new Binding(key, version, row.getString("presetName"));
    }

    public Map<Scene, Binding> bindings(final long revision) throws RepositoryException {
        final var values = settings.bindings(revision);
        final Map<Scene, Binding> result = new EnumMap<>(Scene.class);
        final Map<List<Object>, Binding> loaded = new HashMap<>();
        for (final var scene : Scene.values()) {
            final var value = values.getJSONObject(scene.name());
            final String key = value.getString("presetKey");
            final long version = value.getLong("revision");
            if ("legacy".equals(key)) {
                result.put(scene, new Binding(key, version, "自定义"));
                continue;
            }
            final var pair = List.<Object>of(key, version);
            var binding = loaded.get(pair);
            if (binding == null) {
                final var row = presets.find(key, version);
                if (row == null) throw new IllegalStateException("已绑定的审核预设不存在");
                binding = new Binding(key, version, row.getString("presetName"));
                loaded.put(pair, binding);
            }
            result.put(scene, binding);
        }
        return result;
    }

    public String savePreset(final String actor, final String key, final long expected, final String name,
                             final Map<SignalKey, Action> matrix) throws RepositoryException {
        if (BUILT_INS.contains(key) || name.isBlank() || name.length() > 64 || name.codePoints().anyMatch(Character::isISOControl)
                || Arrays.stream(Scene.values()).noneMatch(scene -> explainIncompatibility(scene, matrix).isEmpty())) {
            throw ApiV3Requests.invalid();
        }
        final var tx = ApiV3Transactions.strict(repository.beginTransaction());
        try {
            repository.lockBaseline();
            reviews.requireAdmin(actor, true);
            final String id = Ids.genTimeMillisId();
            final String presetKey;
            if (key.isEmpty()) {
                if (expected != 0) throw ApiV3Requests.invalid();
                presetKey = id;
            } else {
                final var row = presets.latest(key);
                if (row == null) throw ApiV3Requests.notFound();
                if (row.getLong("revision") != expected) throw changed();
                presetKey = key;
            }
            final var rules = new JSONObject();
            matrix.forEach((signal, action) -> rules.put(signal.key(), action.name()));
            presets.append(id, presetKey, Math.incrementExact(expected), name, rules.toString(), actor);
            tx.commit();
            return presetKey;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public void applyPreset(final String actor, final long expected, final String key, final long presetRevision,
                            final Set<Scene> scenes) throws RepositoryException {
        if (scenes.isEmpty()) throw ApiV3Requests.invalid();
        change(actor, expected, -1, current -> {
            final var row = presets.latest(key);
            if (row == null) throw ApiV3Requests.notFound();
            final Preset preset = preset(row);
            if (preset.revision() != presetRevision) throw changed();
            var policy = current.policy();
            final var bindings = settings.bindings(current.revision());
            for (final var scene : scenes) {
                if (!preset.compatible(scene)) throw ApiV3Requests.invalid();
                policy = policy.withScene(scene, preset.matrix());
                bindings.put(scene.name(), new JSONObject().put("presetKey", key).put("revision", presetRevision));
            }
            return new Change(policy, bindings);
        });
    }

    public void restore(final String actor, final long expected, final long target) throws RepositoryException {
        change(actor, expected, target, current -> {
            final var row = repository.revision(target);
            if (row == null) throw ApiV3Requests.notFound();
            return new Change(version(row).policy(), settings.bindings(target));
        });
    }

    private void change(final String actor, final long expected, final long restoredFrom, final PolicyChange change)
            throws RepositoryException {
        final var tx = ApiV3Transactions.strict(repository.beginTransaction());
        try {
            repository.lockBaseline();
            reviews.requireAdmin(actor, true);
            final var current = version(repository.latest(true));
            if (expected != current.revision()) throw changed();
            final var next = change.apply(current);
            final long revision = Math.incrementExact(expected);
            repository.append(revision, next.policy().toJson().toString(), actor, restoredFrom);
            settings.append(revision, next.bindings());
            tx.commit();
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    private static Version version(final JSONObject row) {
        return new Version(row.getLong("revision"), ModerationPolicy.fromJson(new JSONObject(row.getString("rules"))));
    }

    private static List<String> explainIncompatibility(final Scene scene, final Map<SignalKey, Action> matrix) {
        if (matrix.size() != ModerationPolicy.SIGNAL_COUNT) return List.of("预设的分类规则不完整");
        final var unsupported = EnumSet.noneOf(Action.class);
        matrix.forEach((key, action) -> {
            if (!scene.actions(key.suggestion(), key.category()).contains(action)) unsupported.add(action);
        });
        return unsupported.stream().map(action -> switch (action) {
            case REVIEW -> "此来源不进入人工复核队列，不能使用「放行并复核」";
            case RETRY -> "此来源不支持「拒绝并提示重试」";
            case PASS -> "此来源不支持预设中的「通过」规则";
            case REJECT -> "此来源不支持预设中的「拒绝」规则";
        }).toList();
    }

    private static Preset preset(final JSONObject row) {
        final var values = new JSONObject(row.getString("rules"));
        final Map<SignalKey, Action> matrix = new HashMap<>();
        for (final String key : values.keySet()) matrix.put(SignalKey.parse(key), Action.valueOf(values.getString(key)));
        return new Preset(row.getString("presetKey"), row.getLong("revision"), row.getString("presetName"), Map.copyOf(matrix));
    }

    private static ApiV3Exception changed() {
        return new ApiV3Exception(409, "moderation_policy_changed", "审核规则或预设已变更，请刷新后重试");
    }

    private record Change(ModerationPolicy policy, JSONObject bindings) { }

    @FunctionalInterface
    private interface PolicyChange { Change apply(Version current) throws RepositoryException; }
}
