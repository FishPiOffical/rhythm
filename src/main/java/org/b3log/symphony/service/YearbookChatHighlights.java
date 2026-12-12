/*
 * Rhythm - A modern community (forum/BBS/SNS/blog) platform written in Java.
 * Modified version from Symphony, Thanks Symphony :)
 * Copyright (C) 2012-present, b3log.org
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.b3log.symphony.service;

import org.b3log.symphony.util.ApiV3Json;
import org.b3log.symphony.util.ChatMessageText;
import org.b3log.symphony.util.ChatMessageValidation;
import org.b3log.symphony.util.Emotions;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** 只在生成本人年报的只读快照内存活。按入库时间处理，次数相同取先出现的内容。 */
final class YearbookChatHighlights {
    private static final Pattern EXCLUDED = Pattern.compile(
            "(?i)[\\r\\n\\p{Zl}\\p{Zp}<>\\[\\]{}`@]|(?:https?|ftp|data|mailto):|://|www\\."
                    + "|[a-z0-9-]\\.[a-z]{2,}|\\d{1,3}(?:\\.\\d{1,3}){3}|^系统(?:消息|通知|提示)[：:]");
    private static final Pattern TOKEN = Pattern.compile(":([a-zA-Z0-9_+-]{1,60}):|\\X");
    private static final Pattern SPACE = Pattern.compile("(?U)\\s+");
    // 只保留可直接作为纯文本分享的短句，排除标记语法、控制符、长数字串和纯标点。
    private static final Pattern PHRASE = Pattern.compile("[\\p{L}\\p{M}\\p{N} ，。！？、；：…～~,.!?‘’“”「」（）()]+");
    private static final Pattern LONG_NUMBER = Pattern.compile("(?:\\p{N} *){6}");
    private static final Pattern EMOJI = Pattern.compile(
            "(?:[\\p{IsEmoji_Presentation}\\p{IsExtended_Pictographic}\\p{IsEmoji_Modifier}\\u200d\\x{e0020}-\\x{e007f}]+"
                    + "|[0-9#*]\\u20e3|:[a-zA-Z0-9_+-]{1,60}:)");
    // 限制每份报告的临时计数内存。超过上限的那一榜整体省略，不把局部排名当作全年结果。
    private static final int MAX_PHRASES = 200_000;
    private static final int MAX_EMOJIS = 16_384;
    private static final long HOUR = 3_600_000L;
    private final Map<String, Integer> phrases = new LinkedHashMap<>();
    private final Map<String, Integer> emojis = new LinkedHashMap<>();
    private long latest = -1;
    private long deepest = -1;

    void accept(final long time, final String userId, final byte[] stored) {
        if (stored == null) return;
        final JSONObject envelope;
        try {
            envelope = ApiV3Json.parse(stored);
        } catch (final IllegalArgumentException malformed) {
            // 和聊天详情一样，旧库中不可解析的消息不作为用户原话。
            return;
        }
        if (!userId.equals(envelope.optString("userOId")) || envelope.has("msgType") || envelope.has("type")
                || !(envelope.opt("content") instanceof String body)
                || body.length() > ChatMessageValidation.MAX_CONTENT_LENGTH) return;
        final String text = body.strip();
        if (text.isEmpty() || ChatMessageText.isLawCommand(text) || EXCLUDED.matcher(text).find()) return;

        // 以北京时间 22 点为夜晚的起点，跨午夜的凌晨时刻排在前一晚之后。
        final long night = (time + 10 * HOUR) % (24 * HOUR);
        if (night < 8 * HOUR && night > deepest) {
            deepest = night;
            latest = time;
        }
        final var words = new StringBuilder();
        final var tokens = TOKEN.matcher(text);
        while (tokens.find()) {
            final String token = tokens.group();
            final String alias = tokens.group(1);
            if (alias != null && Emotions.isEmoji(alias)) {
                addEmoji(Emotions.toUnicode(token));
            } else if (alias == null && isEmoji(token)) {
                addEmoji(token);
            } else {
                words.append(token);
                continue;
            }
            words.append(' ');
        }
        final String phrase = SPACE.matcher(words).replaceAll(" ").strip();
        if (phrases.size() <= MAX_PHRASES && phrase.codePointCount(0, phrase.length()) <= 40
                && PHRASE.matcher(phrase).matches()
                && phrase.codePoints().anyMatch(Character::isLetterOrDigit) && !phrase.contains("~~")
                && !LONG_NUMBER.matcher(phrase).find()) {
            phrases.merge(phrase, 1, Integer::sum);
        }
    }

    // 按字素识别，肤色、家庭、国旗和按键表情各算一次。
    private static boolean isEmoji(final String token) {
        final int code = token.codePointAt(0);
        return Character.isEmojiPresentation(code) || Character.isExtendedPictographic(code) || token.endsWith("\u20e3");
    }

    private void addEmoji(final String token) {
        if (token.length() <= 64 && emojis.size() <= MAX_EMOJIS) {
            // 站内别名与直接输入的爱心等可能只差一个变体选择符。
            final String value = token.replace("\ufe0f", "");
            if (EMOJI.matcher(value).matches()) emojis.merge(value, 1, Integer::sum);
        }
    }

    void appendTo(final JSONObject report) {
        if (latest >= 0) report.put("chatLateAt", latest);
        if (phrases.size() <= MAX_PHRASES) {
            final JSONArray top = new JSONArray();
            phrases.entrySet().stream().filter(item -> item.getValue() >= 2)
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .limit(3).forEach(item -> top.put(hit(item)));
            if (!top.isEmpty()) report.put("chatPhrases", top);
        }
        if (emojis.size() <= MAX_EMOJIS) {
            emojis.entrySet().stream().max(Map.Entry.comparingByValue())
                    .ifPresent(item -> report.put("chatEmoji", hit(item)));
        }
    }

    private static JSONObject hit(final Map.Entry<String, Integer> item) {
        return new JSONObject().put("text", item.getKey()).put("count", item.getValue());
    }
}
