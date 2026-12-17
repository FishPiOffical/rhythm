package org.b3log.symphony.censor;

import org.b3log.symphony.censor.impl.QiniuTextCensorAdapter;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.symphony.service.ModerationPolicyService;
import org.b3log.symphony.service.ModerationPolicyService.Version;
import org.b3log.symphony.service.ModerationAuditService;
import org.b3log.symphony.censor.ModerationAuditSummary.Field;
import org.b3log.symphony.censor.ModerationAuditSummary.Snapshot;

import java.util.Objects;

public final class TextModeration {

    public enum Scene {
        REGISTRATION, USER_NAME, PROFILE, CHAT_TAIL, REPEATER, PET_NAME
    }

    private static final TextModeration INSTANCE = new TextModeration(new QiniuTextCensorAdapter());
    private final TextCensor provider;

    public TextModeration(final TextCensor provider) {
        this.provider = Objects.requireNonNull(provider);
    }

    public static CensorResult review(final Scene scene, final String text) {
        if (scene != Scene.REGISTRATION) throw new IllegalArgumentException("已登录审核需要提交人");
        return review(scene, "", text);
    }

    public static CensorResult review(final Scene scene, final String submitterId, final String text) {
        return review(scene, submitterId, text, new Snapshot(ModerationAuditSummary.create(source(scene), text), ""));
    }

    public static CensorResult reviewProfile(final String submitterId, final String nickname, final String intro,
                                             final String tags) {
        return review(Scene.PROFILE, submitterId, nickname + "\n" + intro + "\n" + tags,
                ModerationAuditSummary.fields(new Field("昵称", nickname), new Field("简介", intro), new Field("个人标签", tags)));
    }

    public static CensorResult reviewProfileUrl(final String submitterId, final String url) {
        return review(Scene.PROFILE, submitterId, url, ModerationAuditSummary.profileUrl(url));
    }

    private static ModerationPolicy.Scene source(final Scene scene) {
        return ModerationPolicy.Scene.valueOf(scene.name());
    }

    private static CensorResult review(final Scene scene, final String submitterId, final String text, final Snapshot snapshot) {
        final var version = currentVersion();
        final var signal = signal(text);
        final var source = source(scene);
        final var action = version.policy().decide(source, signal);
        audit(source, signal, action, version.revision(), submitterId, snapshot);
        return result(action, signal);
    }

    static String audit(final ModerationPolicy.Scene scene, final TextModerationSignal signal,
                        final ModerationPolicy.Action action, final long revision, final String submitterId,
                        final Snapshot snapshot) {
        return BeanManager.getInstance().getReference(ModerationAuditService.class)
                .record(scene, signal, action, revision, submitterId, snapshot.summary(), snapshot.fields());
    }

    static Version currentVersion() {
        try {
            return BeanManager.getInstance().getReference(ModerationPolicyService.class).current();
        } catch (final RepositoryException failure) {
            throw new IllegalStateException("无法读取当前审核规则", failure);
        }
    }

    public static TextModerationSignal signal(final String text) {
        return INSTANCE.provider.censor(text);
    }

    public static TextModerationSignal freshSignal(final String text) {
        return INSTANCE.provider.censorFresh(text);
    }

    public CensorResult inspect(final Scene scene, final String text) {
        return evaluate(scene, provider.censor(text));
    }

    public static CensorResult evaluate(final Scene scene, final TextModerationSignal signal) {
        return result(ModerationPolicy.DEFAULT.decide(ModerationPolicy.Scene.valueOf(scene.name()), signal), signal);
    }

    private static CensorResult result(final ModerationPolicy.Action action, final TextModerationSignal signal) {
        return new CensorResult(signal, action == ModerationPolicy.Action.REJECT, action == ModerationPolicy.Action.RETRY);
    }
}
