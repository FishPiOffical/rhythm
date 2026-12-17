package org.b3log.symphony.censor.impl;

import com.qiniu.common.QiniuException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import org.b3log.symphony.censor.TextModeration;
import org.b3log.symphony.censor.TextModeration.Scene;
import org.b3log.symphony.censor.TextModerationSignal;
import org.b3log.symphony.censor.TextModerationSignal.Category;
import org.b3log.symphony.censor.TextModerationSignal.Failure;
import org.b3log.symphony.censor.TextModerationSignal.Suggestion;
import org.json.JSONException;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.EnumSet;
import java.util.List;

public class QiniuTextModerationTest {
    @Test
    public void everySceneKeepsItsLegacyPolicy() {
        final var blockedCategories = EnumSet.of(Category.POLITICS, Category.TERRORISM, Category.PORNOGRAPHY, Category.CONTRABAND);
        for (final Scene scene : Scene.values()) {
            final boolean strict = scene == Scene.PET_NAME || scene == Scene.REPEATER;
            for (final Suggestion suggestion : Suggestion.values()) {
                for (final Category category : Category.values()) {
                    final boolean verified = suggestion != Suggestion.UNKNOWN && category != Category.UNKNOWN;
                    final boolean categoryBlocked = blockedCategories.contains(category);
                    final var result = TextModeration.evaluate(scene, new TextModerationSignal(suggestion, category, List.of()));
                    Assert.assertEquals(result.isVerified(), verified);
                    Assert.assertEquals(result.isBlocked(), strict ? verified && (suggestion != Suggestion.PASS || categoryBlocked) : categoryBlocked,
                            scene + " " + suggestion + " " + category);
                }
            }
        }
    }

    @Test
    public void preservesFirstClassificationAndCollectsExcerptsInOrder() {
        final var signal = QiniuTextCensorAdapter.parseResponse("""
                {"result":{"suggestion":"block","scenes":{"antispam":{"details":[
                  {"label":"abuse","contexts":[{"context":"sample-one"}]},
                  {"label":"porn","contexts":[{"context":"sample-two"}]}
                ]}}}}
                """);
        Assert.assertEquals(signal.suggestion(), Suggestion.BLOCK);
        Assert.assertEquals(signal.category(), Category.ABUSE);
        final var moderation = new TextModeration(text -> {
            Assert.assertEquals(text, "sample input");
            return signal;
        });
        final var profile = moderation.inspect(Scene.PROFILE, "sample input");
        Assert.assertFalse(profile.isBlocked());
        Assert.assertEquals(profile.showBannedWords(), "违规：sample-one、sample-two");
        Assert.assertFalse(profile.toString().contains("sample-one"));
        Assert.assertTrue(moderation.inspect(Scene.REPEATER, "sample input").isBlocked());
    }

    @Test
    public void missingOrMalformedResultsAreNotVerifiedPasses() {
        for (final String body : List.of("invalid JSON", "{}",
                "{\"result\":{\"suggestion\":\"pass\",\"scenes\":{\"antispam\":{\"details\":[]}}}}")) {
            Assert.expectThrows(JSONException.class, () -> QiniuTextCensorAdapter.parseResponse(body));
        }
        final var signal = QiniuTextCensorAdapter.parseResponse("""
                {"result":{"suggestion":"review","scenes":{"antispam":{"details":[{"label":"unmapped"}]}}}}
                """);
        Assert.assertEquals(signal.suggestion(), Suggestion.REVIEW);
        Assert.assertEquals(signal.category(), Category.UNKNOWN);
        Assert.assertFalse(signal.isVerified());
        Assert.assertEquals(signal.failure(), Failure.INVALID_RESPONSE);
        Assert.assertEquals(new QiniuTextCensorAdapter().censor("").failure(), Failure.EMPTY_INPUT);
    }

    @Test
    public void classifiesOnlyKnownTransportFailures() {
        Assert.assertEquals(QiniuTextCensorAdapter.classifyFailure(new QiniuException(new SocketTimeoutException())), Failure.TIMEOUT);
        Assert.assertEquals(QiniuTextCensorAdapter.classifyFailure(new QiniuException(new UnknownHostException())), Failure.NETWORK);
        Assert.assertEquals(QiniuTextCensorAdapter.classifyFailure(new IllegalArgumentException()), Failure.UNKNOWN);
    }
}
