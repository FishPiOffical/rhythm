package org.b3log.symphony.processor;

import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.b3log.latke.Keys;
import org.b3log.latke.Latkes;
import org.b3log.latke.http.Dispatcher;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.ioc.Singleton;
import org.b3log.latke.model.User;
import org.b3log.symphony.censor.ModerationPolicy;
import org.b3log.symphony.censor.ModerationPolicy.Action;
import org.b3log.symphony.censor.ModerationPolicy.SignalKey;
import org.b3log.symphony.censor.TextModeration;
import org.b3log.symphony.censor.TextModerationSignal;
import org.b3log.symphony.censor.TextModerationSignal.Category;
import org.b3log.symphony.censor.TextModerationSignal.Suggestion;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.Breezemoon;
import org.b3log.symphony.model.Comment;
import org.b3log.symphony.processor.middleware.LoginCheckMidware;
import org.b3log.symphony.repository.BreezemoonRepository;
import org.b3log.symphony.repository.ModerationAuditRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.service.ContentModerationQueue.Scene;
import org.b3log.symphony.service.ContentModerationReviewService;
import org.b3log.symphony.service.DataModelService;
import org.b3log.symphony.service.ModerationPolicyService;
import org.b3log.symphony.service.ModerationPolicyService.Binding;
import org.b3log.symphony.service.ModerationPolicyService.Preset;
import org.b3log.symphony.util.ApiV3ConsentSecurity;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.Sessions;
import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;

@Singleton
public class ContentModerationProcessor {
    private static final String PATH = "/admin/content-moderation";
    private static final int PAGE_SIZE = 20;
    private static final int SUMMARY_LENGTH = 120;
    private static final Parser SUMMARY_PARSER = Parser.builder().build();
    private static final HtmlRenderer SUMMARY_RENDERER = HtmlRenderer.builder().build();
    @Inject private ContentModerationReviewService reviews;
    @Inject private DataModelService dataModel;
    @Inject private ModerationPolicyService policies;
    @Inject private ModerationAuditRepository audit;
    @Inject private BreezemoonRepository breezemoons;
    @Inject private UserRepository users;

    public static void register() {
        final var beans = BeanManager.getInstance();
        final var processor = beans.getReference(ContentModerationProcessor.class);
        final var login = beans.getReference(LoginCheckMidware.class);
        Dispatcher.get(PATH, processor::page, login::handle);
        Dispatcher.get(PATH + "/audit", processor::auditLog, login::handle);
        Dispatcher.get(PATH + "/rules", processor::rules, login::handle);
        Dispatcher.post(PATH + "/preview", processor::preview, login::handle);
        Dispatcher.post(PATH + "/rules/save", processor::savePreset, login::handle);
        Dispatcher.post(PATH + "/rules/apply", processor::applyPreset, login::handle);
        Dispatcher.post(PATH + "/rules/restore", processor::restoreRules, login::handle);
        Dispatcher.post(PATH + "/{id}/review", processor::review, login::handle);
    }

    public void page(final RequestContext context) {
        handle(context, false, (owner, csrf) -> render(context, csrf));
    }

    public void auditLog(final RequestContext context) {
        handle(context, false, (owner, csrf) -> renderAudit(context));
    }

    private void renderAudit(final RequestContext context) throws Exception {
        final String scene = ApiV3Requests.text(context.param("scene"), 20, false);
        if (!scene.isEmpty()) enumValue(ModerationPolicy.Scene.class, scene);
        final String suggestion = ApiV3Requests.choice(context, "suggestion", "", Set.of("", "PASS", "BLOCK", "REVIEW", "FAILED", "SKIPPED"));
        final String decision = ApiV3Requests.choice(context, "decision", "", Set.of("", "PASS", "REJECT", "REVIEW", "RETRY"));
        final String from = ApiV3Requests.text(context.param("from"), 10, false);
        final String to = ApiV3Requests.text(context.param("to"), 10, false);
        final long start = auditDate(from, false);
        final long end = auditDate(to, true);
        if (start >= 0 && end >= 0 && end <= start) throw ApiV3Requests.invalid();
        final String cursor = ApiV3Requests.text(context.param("before"), 52, false);
        final var boundary = cursor.isEmpty() ? new String[] {"0", ""} : cursor.split(":", -1);
        if (boundary.length != 2 || !cursor.isEmpty() && !validAuditId(boundary[1])) throw ApiV3Requests.invalid();
        final long beforeTime = revision(boundary[0]);
        final String id = ApiV3Requests.text(context.param("entry"), 32, false);
        final var rows = audit.list(scene, suggestion, "FAILED".equals(suggestion), decision, start, end,
                beforeTime, boundary[1], PAGE_SIZE + 1);
        final var page = rows.stream().limit(PAGE_SIZE).toList();
        JSONObject detail = null;
        if (!id.isEmpty()) {
            if (!validAuditId(id)) throw ApiV3Requests.invalid();
            detail = audit.find(id);
            if (detail == null) throw ApiV3Requests.notFound();
        }
        final var submitters = auditSubmitters(page, detail);
        final var model = new SkinRenderer(context, "admin/content-moderation.ftl").getDataModel();
        dataModel.fillHeaderAndFooter(context, model);
        model.put("auditPage", true);
        model.put("auditScenes", Arrays.stream(ModerationPolicy.Scene.values())
                .map(source -> Map.of("id", source.name(), "label", source.label())).toList());
        model.put("auditFilters", Map.of("scene", scene, "suggestion", suggestion, "decision", decision, "from", from, "to", to));
        model.put("auditCursor", cursor);
        model.put("auditEntries", page.stream().map(row -> auditRow(row, submitters)).toList());
        if (rows.size() > PAGE_SIZE) {
            final var last = rows.get(PAGE_SIZE - 1);
            model.put("auditNext", last.getLong("createdAt") + ":" + last.getString("oId"));
        }
        if (detail != null) {
            final var row = detail;
            final var source = ModerationPolicy.Scene.valueOf(row.getString("scene"));
            final var binding = policies.binding(row.getLong("policyRevision"), source);
            final var auditDetail = auditRow(row, submitters);
            final String fields = row.optString("summaryFields");
            auditDetail.put("fields", fields.isEmpty() ? List.of() : new JSONArray(fields).toList());
            model.put("auditDetail", auditDetail);
            model.put("auditPreset", binding.name());
            model.put("auditPresetRevision", binding.revision());
            model.put("auditContentPath", auditContentPath(source, row));
        }
    }

    private Map<String, String> auditSubmitters(final List<JSONObject> page, final JSONObject detail) throws Exception {
        final var ids = new LinkedHashSet<String>();
        for (final var row : page) ids.add(row.optString("submitterId"));
        if (detail != null) ids.add(detail.optString("submitterId"));
        ids.remove("");
        if (ids.isEmpty()) return Map.of();
        final String slots = String.join(",", Collections.nCopies(ids.size(), "?"));
        final var names = new HashMap<String, String>();
        for (final var user : users.select("SELECT oId,userName FROM " + users.getName() + " WHERE oId IN (" + slots + ")", ids.toArray())) {
            names.put(user.getString(Keys.OBJECT_ID), user.optString(User.USER_NAME));
        }
        return names;
    }

    private static Map<String, Object> auditRow(final JSONObject row, final Map<String, String> submitters) {
        final var model = row.toMap();
        final String id = row.optString("submitterId");
        final String name = submitters.getOrDefault(id, "");
        model.put("submitter", row.isNull("submitterId") ? "未记录" : id.isEmpty() ? "未注册" :
                name.isEmpty() ? id : name + "（" + id + "）");
        return model;
    }

    private String auditContentPath(final ModerationPolicy.Scene scene, final JSONObject row) throws Exception {
        final String id = row.getString("targetId");
        if (!validContentId(id)) return "";
        return switch (scene) {
            case ARTICLE_TITLE, ARTICLE, ARTICLE_REWARD -> "/article/" + id;
            case COMMENT, PARAGRAPH -> {
                final String article = row.getString("articleId");
                final String paragraph = row.getString("paragraphId");
                yield !validContentId(article) ? "" : "/article/" + article
                        + (paragraph.matches("[0-9a-f]{64}") ? "?paragraph=" + paragraph : "") + "#" + id;
            }
            case BREEZEMOON -> {
                final var entries = breezemoons.select("SELECT breezemoonAuthorId FROM " + breezemoons.getName() + " WHERE oId=?", id);
                if (entries.isEmpty()) yield "";
                final var authors = users.select("SELECT userName FROM " + users.getName() + " WHERE oId=?",
                        entries.getFirst().getString(Breezemoon.BREEZEMOON_AUTHOR_ID));
                final String name = authors.isEmpty() ? "" : authors.getFirst().getString(User.USER_NAME);
                yield name.matches("[A-Za-z0-9_-]+") ? "/member/" + name + "/breezemoons/" + id : "";
            }
            default -> "";
        };
    }

    private static boolean validAuditId(final String value) { return value.matches("[0-9a-f]{32}"); }

    private static boolean validContentId(final String value) { return value.matches("[1-9][0-9]{0,18}"); }

    private static long auditDate(final String value, final boolean nextDay) {
        if (value.isEmpty()) return -1;
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw ApiV3Requests.invalid();
        try {
            final var date = LocalDate.parse(value);
            if (date.isBefore(LocalDate.of(1970, 1, 2))) throw ApiV3Requests.invalid();
            return date.plusDays(nextDay ? 1 : 0).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (final DateTimeParseException failure) {
            throw ApiV3Requests.invalid();
        }
    }

    public void rules(final RequestContext context) {
        handle(context, false, (owner, csrf) -> {
            final var current = policies.current();
            final var presets = policies.presets();
            final String key = presetKey(context, false);
            final var preset = key.isEmpty() ? null : presets.stream().filter(item -> item.key().equals(key)).findFirst()
                    .orElseThrow(ApiV3Requests::notFound);
            final var scene = context.param("ruleScene") != null ? policyScene(context) : preset == null ? null
                    : Arrays.stream(ModerationPolicy.Scene.values()).filter(preset::compatible).findFirst().orElseThrow();
            if (preset != null && !preset.compatible(scene)) throw ApiV3Requests.invalid();
            final var draft = scene == null ? null : preset == null ? current.policy() : current.policy().withScene(scene, preset.matrix());
            renderRules(context, csrf, current, presets, preset, scene, draft, null, "", key, null);
        });
    }

    public void preview(final RequestContext context) {
        handle(context, true, (owner, csrf) -> {
            final var scene = policyScene(context);
            final var current = policies.current();
            if (revision(context, "revision") != current.revision()) {
                throw new ApiV3Exception(409, "moderation_policy_changed", "审核规则已变更，请刷新后重试");
            }
            final var draft = current.policy().withScene(scene, draftMatrix(context, scene));
            final String mode = ApiV3Requests.choice(context, "mode", "fixed", Set.of("fixed", "provider"));
            final String sample;
            final TextModerationSignal signal;
            if ("provider".equals(mode)) {
                sample = context.param("sample");
                if (sample == null || sample.isBlank() || sample.length() > 4096 || sample.codePoints().anyMatch(codePoint ->
                        Character.isISOControl(codePoint) && codePoint != '\n' && codePoint != '\r' && codePoint != '\t')) {
                    throw ApiV3Requests.invalid();
                }
                signal = TextModeration.freshSignal(sample);
            } else {
                sample = "";
                signal = new TextModerationSignal(enumValue(Suggestion.class, context.param("sampleSuggestion")),
                        enumValue(Category.class, context.param("sampleCategory")), List.of());
            }
            if ("application/json".equals(context.header("Accept"))) {
                context.renderJSON(new JSONObject(result(scene, current, draft, signal)));
                return;
            }
            final var presets = policies.presets();
            final String key = presetKey(context, false);
            final var preset = key.isEmpty() ? null : presets.stream().filter(item -> item.key().equals(key)).findFirst()
                    .orElseThrow(ApiV3Requests::notFound);
            if (preset != null && !preset.builtIn() && revision(context, "presetRevision") != preset.revision()) {
                throw new ApiV3Exception(409, "moderation_policy_changed", "审核预设已变更，请刷新后重试");
            }
            renderRules(context, csrf, current, presets, preset, scene, draft, signal, sample, key,
                    ApiV3Requests.text(context.param("presetName"), 64, false));
        });
    }

    public void savePreset(final RequestContext context) {
        handle(context, true, (owner, csrf) -> {
            final var scene = policyScene(context);
            policies.savePreset(owner.getString(Keys.OBJECT_ID), presetKey(context, "editorPreset", false),
                    revision(context, "presetRevision"), ApiV3Requests.text(context.param("presetName"), 64, true), draftMatrix(context, scene));
            context.sendRedirect(Latkes.getServePath() + PATH + "/rules?notice=saved#preset-manager");
        });
    }

    public void applyPreset(final RequestContext context) {
        handle(context, true, (owner, csrf) -> {
            if (!"yes".equals(context.param("confirmApply"))) throw ApiV3Requests.invalid();
            if (context.param("presetChoice") != null) {
                final var scene = enumValue(ModerationPolicy.Scene.class, context.param("ruleScene"));
                final var choice = ApiV3Requests.text(context.param("presetChoice"), 52, true).split(":", -1);
                if (choice.length != 2 || !validPresetKey(choice[0])) throw ApiV3Requests.invalid();
                policies.applyPreset(owner.getString(Keys.OBJECT_ID), revision(context, "revision"), choice[0],
                        revision(choice[1]), Set.of(scene));
                context.sendRedirect(Latkes.getServePath() + PATH + "/rules?notice=applied");
                return;
            }
            final var scenes = EnumSet.noneOf(ModerationPolicy.Scene.class);
            for (final var scene : ModerationPolicy.Scene.values()) {
                if ("yes".equals(context.param("scene." + scene.name()))) scenes.add(scene);
            }
            policies.applyPreset(owner.getString(Keys.OBJECT_ID), revision(context, "revision"), presetKey(context, true),
                    revision(context, "presetRevision"), scenes);
            redirectToRules(context);
        });
    }

    public void restoreRules(final RequestContext context) {
        handle(context, true, (owner, csrf) -> {
            if (!"yes".equals(context.param("confirmRestore"))) throw ApiV3Requests.invalid();
            policies.restore(owner.getString(Keys.OBJECT_ID), revision(context, "revision"), revision(context, "targetRevision"));
            context.sendRedirect(Latkes.getServePath() + PATH + "/rules?notice=restored");
        });
    }

    private static void redirectToRules(final RequestContext context) {
        context.sendRedirect(Latkes.getServePath() + PATH + "/rules");
    }

    private static String presetKey(final RequestContext context, final boolean required) {
        return presetKey(context, "preset", required);
    }

    private static String presetKey(final RequestContext context, final String field, final boolean required) {
        final String key = ApiV3Requests.text(context.param(field), 32, required);
        if (!key.isEmpty() && !validPresetKey(key)) throw ApiV3Requests.invalid();
        return key;
    }

    private static boolean validPresetKey(final String key) {
        return key.matches("review|strict|category|[1-9][0-9]{0,18}");
    }

    private static ModerationPolicy.Scene policyScene(final RequestContext context) {
        final String value = context.param("ruleScene");
        return value == null ? ModerationPolicy.Scene.ARTICLE : enumValue(ModerationPolicy.Scene.class, value);
    }

    private static long revision(final RequestContext context, final String field) {
        return revision(ApiV3Requests.text(context.param(field), 19, true));
    }

    private static long revision(final String value) {
        if (!value.matches("0|[1-9][0-9]{0,18}")) throw ApiV3Requests.invalid();
        try {
            return Long.parseLong(value);
        } catch (final NumberFormatException failure) {
            throw ApiV3Requests.invalid();
        }
    }

    private static <E extends Enum<E>> E enumValue(final Class<E> type, final String value) {
        try {
            return Enum.valueOf(type, ApiV3Requests.text(value, 32, true));
        } catch (final IllegalArgumentException failure) {
            throw ApiV3Requests.invalid();
        }
    }

    private static Map<SignalKey, Action> draftMatrix(final RequestContext context, final ModerationPolicy.Scene scene) {
        final Map<SignalKey, Action> matrix = new HashMap<>();
        for (final var suggestion : Suggestion.values()) {
            for (final var category : Category.values()) {
                final var key = new SignalKey(suggestion, category);
                final var action = enumValue(Action.class, context.param("rule." + key.key()));
                if (!scene.actions(suggestion, category).contains(action)) throw ApiV3Requests.invalid();
                matrix.put(key, action);
            }
        }
        return matrix;
    }

    private void renderRules(final RequestContext context, final String csrf, final ModerationPolicyService.Version current,
                             final List<Preset> presets, final Preset preset, final ModerationPolicy.Scene scene,
                             final ModerationPolicy draft, final TextModerationSignal signal, final String sample, final String key,
                             final String editorName) throws Exception {
        final var model = new SkinRenderer(context, "admin/content-moderation.ftl").getDataModel();
        dataModel.fillHeaderAndFooter(context, model);
        model.put("reviewCsrf", csrf);
        model.put("policyHistory", policies.history().stream().map(JSONObject::toMap).toList());
        model.put("policyRevision", current.revision());
        final String notice = context.param("notice");
        if ("saved".equals(notice)) model.put("presetSaved", true);
        if ("applied".equals(notice)) model.put("ruleNotice", "预设已更换");
        if ("restored".equals(notice)) model.put("ruleNotice", "规则已恢复");
        model.put("policyPresets", presets.stream().map(ContentModerationProcessor::presetModel).toList());
        final var bindings = policies.bindings(current.revision());
        model.put("policySources", Arrays.stream(ModerationPolicy.Scene.values())
                .map(item -> policySourceModel(item, bindings.get(item), presets)).toList());
        final var page = new HashMap<String, Object>();
        if (scene != null) {
            page.putAll(ruleModel(scene, current, draft, signal, sample));
            page.put("sourcePreset", key);
            page.put("editorKey", preset == null || preset.builtIn() ? "" : preset.key());
            page.put("editorRevision", preset == null || preset.builtIn() ? 0 : preset.revision());
            page.put("editorName", editorName != null ? editorName : preset == null || preset.builtIn() ? "" : preset.name());
            if (preset != null) page.put("storedPreset", presetModel(preset));
        }
        model.put("rulePage", page);
    }

    private static Map<String, Object> presetModel(final Preset item) {
        return Map.of("key", item.key(), "name", item.name(), "revision", item.revision(), "builtIn", item.builtIn());
    }

    static Map<String, Object> policySourceModel(final ModerationPolicy.Scene scene, final Binding binding, final List<Preset> presets) {
        final List<Map<String, Object>> choices = new ArrayList<>();
        boolean hasCurrent = false;
        boolean canChange = false;
        for (final var preset : presets) {
            final boolean current = preset.key().equals(binding.key()) && preset.revision() == binding.revision();
            final var reasons = preset.incompatibilityReasons(scene);
            choices.add(Map.of("key", preset.key(), "name", preset.name(), "revision", preset.revision(),
                    "current", current, "reasons", reasons));
            hasCurrent |= current;
            canChange |= !current && reasons.isEmpty();
        }
        if (!hasCurrent) {
            choices.addFirst(Map.of("key", binding.key(), "name", binding.name(), "revision", binding.revision(),
                    "current", true, "reasons", List.of()));
        }
        return Map.of("id", scene.name(), "label", scene.label(), "name", binding.name(), "revision", binding.revision(),
                "choices", choices, "canChange", canChange);
    }

    static Map<String, Object> ruleModel(final ModerationPolicy.Scene scene, final ModerationPolicyService.Version current,
                                        final ModerationPolicy draft, final TextModerationSignal signal, final String sample) {
        final var model = new HashMap<String, Object>();
        model.put("scene", scene.name());
        model.put("sceneLabel", scene.label());
        model.put("revision", current.revision());
        model.put("groups", Arrays.stream(Suggestion.values()).map(suggestion -> {
            final var cells = Arrays.stream(Category.values()).map(category -> {
                final var key = new SignalKey(suggestion, category);
                return Map.of("key", key.key(), "category", category.name(), "value", draft.decide(scene, key).name(),
                        "actions", scene.actions(suggestion, category).stream().map(Enum::name).toList());
            }).toList();
            final Map<String, List<String>> summary = new java.util.LinkedHashMap<>();
            for (final var cell : cells) {
                summary.computeIfAbsent((String) cell.get("value"), ignored -> new ArrayList<>()).add((String) cell.get("category"));
            }
            return Map.of("suggestion", suggestion.name(), "cells", cells, "summary", summary);
        }).toList());
        model.put("sample", sample);
        if (signal != null) {
            model.put("result", result(scene, current, draft, signal));
        }
        return model;
    }

    private static Map<String, Object> result(final ModerationPolicy.Scene scene, final ModerationPolicyService.Version current,
                                              final ModerationPolicy draft, final TextModerationSignal signal) {
        return Map.of("suggestion", signal.suggestion().name(), "category", signal.category().name(),
                "current", current.policy().decide(scene, signal).name(), "draft", draft.decide(scene, signal).name(),
                "verified", signal.isVerified());
    }

    public void review(final RequestContext context) {
        handle(context, true, (owner, csrf) -> {
            final String action = ApiV3Requests.choice(context, "decision", "", Set.of("approved", "removed"));
            if (action.isEmpty()) throw ApiV3Requests.invalid();
            final String status = reviews.review(owner.getString(Keys.OBJECT_ID), ApiV3Requests.id(context, "id"), "removed".equals(action));
            context.sendRedirect(Latkes.getServePath() + PATH + "?status=" + status);
        });
    }

    private void render(final RequestContext context, final String csrf) throws Exception {
        final String scene = ApiV3Requests.choice(context, "scene", "", Set.of("", "ARTICLE", "COMMENT", "PARAGRAPH", "BREEZEMOON"));
        final String status = ApiV3Requests.choice(context, "status", "pending", Set.of("pending", "approved", "removed", "stale"));
        final String reason = ApiV3Requests.choice(context, "reason", "", Set.of("", "REVIEW", "UNAVAILABLE"));
        final int page = ApiV3Requests.page(context);
        final var reviewPage = reviews.list(status, scene, reason, (long) (page - 1) * PAGE_SIZE, PAGE_SIZE);
        final var model = new SkinRenderer(context, "admin/content-moderation.ftl").getDataModel();
        dataModel.fillHeaderAndFooter(context, model);
        model.put("entries", reviewPage.entries().stream().map(ContentModerationProcessor::listEntry).toList());
        model.put("reviewCsrf", csrf);
        model.put("status", status);
        model.put("scene", scene);
        model.put("reason", reason);
        model.put("page", page);
        model.put("hasNext", reviewPage.hasNext());
        final String id = ApiV3Requests.text(context.param("entry"), 19, false);
        if (!id.isEmpty()) {
            if (!id.matches("[1-9][0-9]{0,18}")) throw ApiV3Requests.invalid();
            fillDetail(model, reviews.detail(id));
        }
    }

    static Map<String, Object> listEntry(final ContentModerationReviewService.Detail detail) {
        final var entry = detail.entry();
        final Map<String, Object> model = new HashMap<>(entryMetadata(entry));
        final var content = detail.content();
        model.put("hasContent", content != null);
        if (content != null) {
            final Scene scene = Scene.valueOf(entry.getString("scene"));
            if (scene == Scene.ARTICLE) {
                model.put("title", clip(Jsoup.parseBodyFragment(content.optString(Article.ARTICLE_TITLE)).text()));
            }
            final String html = SUMMARY_RENDERER.render(SUMMARY_PARSER.parse(body(scene, content)));
            model.put("summary", clip(Jsoup.parseBodyFragment(html).text()));
        }
        return model;
    }

    private static String clip(final String value) {
        if (value.codePointCount(0, value.length()) <= SUMMARY_LENGTH) return value;
        return value.substring(0, value.offsetByCodePoints(0, SUMMARY_LENGTH)).stripTrailing() + "…";
    }

    private static String body(final Scene scene, final JSONObject row) {
        return row.optString(switch (scene) {
            case ARTICLE -> Article.ARTICLE_CONTENT;
            case COMMENT, PARAGRAPH -> Comment.COMMENT_CONTENT;
            case BREEZEMOON -> Breezemoon.BREEZEMOON_CONTENT;
        });
    }

    static void fillDetail(final Map<String, Object> page, final ContentModerationReviewService.Detail detail) {
        final Map<String, Object> model = new HashMap<>(entryMetadata(detail.entry()));
        model.put("evidence", evidence(detail.entry()));
        if (detail.content() != null) {
            final var row = detail.content();
            final var type = Scene.valueOf(detail.entry().getString("scene"));
            model.put("body", body(type, row));
            if (type == Scene.ARTICLE) {
                model.put("title", row.optString(Article.ARTICLE_TITLE));
                model.put("tags", row.optString(Article.ARTICLE_TAGS));
                model.put("reward", row.optString(Article.ARTICLE_REWARD_CONTENT));
            }
        }
        page.put("moderationDetail", model);
    }

    private static Map<String, Object> entryMetadata(final JSONObject row) {
        return Map.of("id", row.getString("oId"), "scene", row.getString("scene"), "target", row.getString("targetId"),
                "status", row.getString("status"), "reason", row.getString("reason"));
    }

    private static List<Map<String, String>> evidence(final JSONObject row) {
        final List<Map<String, String>> evidence = new ArrayList<>();
        final var values = new JSONArray(row.getString("evidence"));
        for (int index = 0; index < values.length(); index++) {
            final var value = values.getJSONObject(index);
            evidence.add(Map.of("part", value.getString("part"), "suggestion", value.getString("suggestion"),
                    "category", value.getString("category"), "decision", value.getString("decision")));
        }
        return evidence;
    }

    private void handle(final RequestContext context, final boolean form, final AdminAction action) {
        context.setHeader("Cache-Control", "no-store");
        context.setHeader("X-Frame-Options", "DENY");
        try {
            final var owner = Sessions.currentCookieUser(context.getRequest());
            if (owner == null || context.param("apiKey") != null) throw ApiV3Requests.forbidden();
            reviews.requireAdmin(owner.getString(Keys.OBJECT_ID), false);
            final String csrf = Sessions.getCSRFTokenForUser(owner);
            if (form && (!ApiV3ConsentSecurity.sameOrigin(Latkes.getServePath(), context.header("Origin"),
                    context.header("Referer"), context.header("Sec-Fetch-Site"))
                    || !ApiV3ConsentSecurity.validCsrf(csrf, context.param("reviewCsrf")))) throw ApiV3Requests.forbidden();
            action.run(owner, csrf);
        } catch (final ApiV3Exception failure) {
            context.sendError(failure.status);
        } catch (final Exception failure) {
            LogManager.getLogger(ContentModerationProcessor.class).error("审核中心操作失败", failure);
            context.sendError(503);
        }
    }

    @FunctionalInterface
    private interface AdminAction { void run(JSONObject owner, String csrf) throws Exception; }
}
