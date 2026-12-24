package org.b3log.symphony.censor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.b3log.symphony.censor.ModerationAuditSummary.Field;
import org.b3log.symphony.censor.ModerationAuditSummary.Snapshot;
import org.b3log.symphony.service.ModerationPolicyService.Version;
import org.json.JSONObject;

public final class PublicationModeration {
    private static final String EVIDENCE = "_publicationModeration";

    public enum Part { TITLE_TAGS, BODY, REWARD, COMMENT, BREEZEMOON }
    public enum Decision { PASS, REJECT, REVIEW, UNAVAILABLE }
    public record Evidence(Part part, TextModerationSignal.Suggestion suggestion,
                           TextModerationSignal.Category category, Decision decision, String auditId) { }

    private final List<Evidence> evidence = new ArrayList<>();
    private final Function<String, TextModerationSignal> provider;
    private final ModerationPolicy policy;
    private final long revision;
    private final String submitterId;

    public PublicationModeration(final String submitterId) { this(TextModeration.currentVersion(), submitterId); }

    private PublicationModeration(final Version version, final String submitterId) {
        this(TextModeration::signal, version.policy(), version.revision(), submitterId);
    }

    public PublicationModeration(final Function<String, TextModerationSignal> provider) {
        this(provider, ModerationPolicy.DEFAULT);
    }

    public PublicationModeration(final Function<String, TextModerationSignal> provider, final ModerationPolicy policy) {
        this(provider, policy, -1, "");
    }

    private PublicationModeration(final Function<String, TextModerationSignal> provider, final ModerationPolicy policy,
                                  final long revision, final String submitterId) {
        this.provider = Objects.requireNonNull(provider);
        this.policy = Objects.requireNonNull(policy);
        this.revision = revision;
        this.submitterId = submitterId;
    }

    public static Decision decide(final TextModerationSignal signal) {
        return decision(ModerationPolicy.DEFAULT.decide(ModerationPolicy.Scene.ARTICLE, signal), signal);
    }

    private static Decision decision(final ModerationPolicy.Action action, final TextModerationSignal signal) {
        return switch (action) {
            case PASS -> Decision.PASS;
            case REJECT -> Decision.REJECT;
            case REVIEW -> signal.isVerified() ? Decision.REVIEW : Decision.UNAVAILABLE;
            case RETRY -> throw new IllegalStateException("发布审核不支持重试动作");
        };
    }

    public CensorResult check(final Part part, final String text) {
        return check(part, false, text);
    }

    public CensorResult check(final Part part, final boolean paragraph, final String text) {
        return check(part, paragraph, text, null);
    }

    public CensorResult checkTitleAndTags(final String title, final String tags) {
        return check(Part.TITLE_TAGS, false, title + " 标签：" + tags, revision < 0 ? null :
                ModerationAuditSummary.fields(new Field("标题", title), new Field("标签", tags)));
    }

    private CensorResult check(final Part part, final boolean paragraph, final String text, final Snapshot snapshot) {
        final TextModerationSignal signal = provider.apply(text);
        final var scene = switch (part) {
            case TITLE_TAGS -> ModerationPolicy.Scene.ARTICLE_TITLE;
            case BODY -> ModerationPolicy.Scene.ARTICLE;
            case REWARD -> ModerationPolicy.Scene.ARTICLE_REWARD;
            case COMMENT -> paragraph ? ModerationPolicy.Scene.PARAGRAPH : ModerationPolicy.Scene.COMMENT;
            case BREEZEMOON -> ModerationPolicy.Scene.BREEZEMOON;
        };
        final var action = policy.decide(scene, signal);
        final Decision decision = decision(action, signal);
        final String auditId = revision < 0 ? "" : TextModeration.audit(scene, signal, action, revision, submitterId,
                snapshot == null ? new Snapshot(ModerationAuditSummary.create(scene, text), "") : snapshot);
        evidence.add(new Evidence(part, signal.suggestion(), signal.category(), decision, auditId));
        return new CensorResult(signal, decision == Decision.REJECT, false);
    }

    public List<Evidence> evidence() { return List.copyOf(evidence); }

    public void attach(final JSONObject request) { request.put(EVIDENCE, this); }

    public static PublicationModeration from(final JSONObject request) {
        return request.opt(EVIDENCE) instanceof PublicationModeration moderation ? moderation : null;
    }

    public static void clear(final JSONObject request) { request.remove(EVIDENCE); }

    public static void carry(final JSONObject source, final JSONObject target) {
        final PublicationModeration moderation = from(source);
        if (moderation != null) moderation.attach(target);
    }
}
