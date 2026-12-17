package org.b3log.symphony.censor.impl;

import com.qiniu.http.Client;
import com.qiniu.http.Response;
import com.qiniu.util.Auth;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.symphony.censor.TextCensor;
import org.b3log.symphony.censor.TextModerationSignal;
import org.b3log.symphony.censor.TextModerationSignal.Category;
import org.b3log.symphony.censor.TextModerationSignal.Suggestion;
import org.b3log.symphony.util.Symphonys;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class QiniuTextCensorAdapter implements TextCensor {

    private static final Logger LOGGER = LogManager.getLogger(QiniuTextCensorAdapter.class);
    private static final String ENDPOINT = "https://ai.qiniuapi.com/v3/text/censor";
    private static final String CONTENT_TYPE = "application/json";

    private final Map<String, TextModerationSignal> cache = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, TextModerationSignal> eldest) {
            return size() > 2000;
        }
    });

    @Override
    public TextModerationSignal censor(final String text) {
        if (text.isEmpty()) return TextModerationSignal.unavailable();
        final String cacheKey = DigestUtils.sha256Hex(text);
        final TextModerationSignal cached = cache.get(cacheKey);
        if (cached != null) return cached;

        try {
            final Auth auth = Auth.create(Symphonys.UPLOAD_QINIU_AK, Symphonys.UPLOAD_QINIU_SK);
            final byte[] body = new JSONObject().put("data", new JSONObject().put("text", text))
                    .put("params", new JSONObject().put("scenes", new JSONArray().put("antispam")))
                    .toString().getBytes(StandardCharsets.UTF_8);
            final Response response = new Client().post(ENDPOINT, body,
                    auth.authorizationV2(ENDPOINT, "POST", body, CONTENT_TYPE), CONTENT_TYPE);
            final TextModerationSignal signal = parseResponse(response.bodyString());
            cache.put(cacheKey, signal);
            return signal;
        } catch (final JSONException failure) {
            LOGGER.warn("七牛文本审核返回无法解析的结果");
            return TextModerationSignal.unavailable();
        } catch (final Exception failure) {
            LOGGER.warn("七牛文本审核请求失败：{}", failure.getClass().getSimpleName());
            return TextModerationSignal.unavailable();
        }
    }

    static TextModerationSignal parseResponse(final String body) {
        final JSONObject result = new JSONObject(body).getJSONObject("result");
        final JSONArray details = result.getJSONObject("scenes").getJSONObject("antispam").getJSONArray("details");
        final Category category = switch (details.getJSONObject(0).optString("label")) {
            case "normal" -> Category.NORMAL;
            case "spam" -> Category.SPAM;
            case "ad" -> Category.ADVERTISING;
            case "politics" -> Category.POLITICS;
            case "terrorism" -> Category.TERRORISM;
            case "abuse" -> Category.ABUSE;
            case "porn" -> Category.PORNOGRAPHY;
            case "flood" -> Category.FLOOD;
            case "contraband" -> Category.CONTRABAND;
            case "meaningless" -> Category.MEANINGLESS;
            default -> Category.UNKNOWN;
        };
        final Suggestion suggestion = switch (result.optString("suggestion")) {
            case "pass" -> Suggestion.PASS;
            case "block" -> Suggestion.BLOCK;
            case "review" -> Suggestion.REVIEW;
            default -> Suggestion.UNKNOWN;
        };
        final var excerpts = new ArrayList<String>();
        for (int detailIndex = 0; detailIndex < details.length(); detailIndex++) {
            final JSONArray contexts = details.getJSONObject(detailIndex).optJSONArray("contexts");
            if (contexts == null) continue;
            for (int contextIndex = 0; contextIndex < contexts.length(); contextIndex++) {
                excerpts.add(contexts.getJSONObject(contextIndex).optString("context"));
            }
        }
        return new TextModerationSignal(suggestion, category, excerpts);
    }
}
