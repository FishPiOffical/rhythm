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

import org.json.JSONObject;
import org.testng.annotations.Test;

import java.util.Set;

import static org.testng.Assert.*;

public class ChatCultivationProfileTest {
    private static JSONObject role() {
        return new JSONObject().put("realm", 1).put("xp", 1_600_000L);
    }

    @Test
    public void existingRoleAndCompletedRealmOnly() {
        assertNull(ChatCultivationProfile.from(new JSONObject(), 0));
        assertNull(ChatCultivationProfile.from(role().put("xp", -1), 0));
        assertNull(ChatCultivationProfile.from(role().put("realm", 9), 0));
        JSONObject publicRole = ChatCultivationProfile.from(role().put("stones", 100).put("meditating", 1), 0);
        assertEquals(publicRole.keySet(), Set.of("realm", "ascended", "realmName", "stageName", "activity", "look"));
        assertEquals(publicRole.getString("stageName"), "筑基大圆满");
        assertEquals(publicRole.getString("activity"), "meditate");
        JSONObject ascended = ChatCultivationProfile.from(role().put("realm", 8).put("ascended", 1), 0);
        assertEquals(ascended.getString("stageName"), "已飞升");
    }

    @Test
    public void aPersistedHuntUsesTheChosenMapAndOnlyItsCurrentPet() {
        JSONObject row = role().put("hunting", 1).put("tripRegion", 0).put("oldRegion", 1).put("tripPath", "scent")
                .put("tripPet", "71").put("homePet", "71").put("homeSpecies", "hexiaotun").put("homeName", "阿荷");
        JSONObject status = ChatCultivationProfile.from(row, 0);
        assertEquals(status.getString("mapName"), "青竹谷");
        assertEquals(status.getJSONObject("companion").keySet(), Set.of("species", "name"));
        assertEquals(status.getJSONObject("companion").getString("name"), "阿荷");
        assertFalse(ChatCultivationProfile.from(row.put("tripSpecies", "momota"), 0).has("companion"));
        row.remove("tripSpecies");
        assertFalse(ChatCultivationProfile.from(row.put("homePet", "72"), 0).has("companion"));
        assertFalse(ChatCultivationProfile.from(row.put("homePet", "71").put("tripPath", "footprints"), 0).has("companion"));
        row.remove("tripRegion");
        row.remove("oldRegion");
        assertFalse(ChatCultivationProfile.from(row, 0).has("region"));
    }

    @Test
    public void battleMustBeLiveAndKeepsTheBossCompanion() {
        JSONObject row = role().put("hunting", 1).put("tripRegion", 0).put("tripPath", "scent").put("tripPet", "5")
                .put("fightRegion", 1).put("fightUntil", 150L).put("bossHp", 480)
                .put("fightGeneration", 5).put("liveGeneration", 5).put("bossPet", "6").put("homePet", "6")
                .put("homeSpecies", "momota").put("homeName", "阿獭");
        JSONObject status = ChatCultivationProfile.from(row, 100);
        assertEquals(status.getString("activity"), "boss");
        assertEquals(status.getString("mapName"), "云栖山");
        assertEquals(status.getJSONObject("companion").getString("species"), "momota");
        assertEquals(ChatCultivationProfile.from(row, 150).getString("activity"), "hunt");
        assertEquals(ChatCultivationProfile.from(row.put("liveGeneration", 6), 100).getString("activity"), "hunt");
        assertEquals(ChatCultivationProfile.from(row.put("liveGeneration", 5).put("bossHp", 0), 100).getString("activity"), "hunt");
    }

    @Test
    public void portraitStyleOnlyAccompaniesAnExistingPublicRole() {
        assertNull(ChatCultivationProfile.from(new JSONObject().put("portraitVariant", "female"), 0));
        var row = role().put("portraitVariant", "female").put("face", new JSONObject().put("hair", "braid"));
        var card = ChatCultivationProfile.from(row, 0);
        assertEquals(card.getString("portraitVariant"), "female");
        assertFalse(card.getJSONObject("look").has("face"));
        assertFalse(ChatCultivationProfile.from(row.put("portraitVariant", "unknown"), 0).has("portraitVariant"));
    }

    @Test
    public void wardrobeUsesPublicLayersAndActualWearOnly() {
        JSONObject face = new JSONObject().put("shape", "round").put("skin", "rose").put("hair", "wave").put("eyes", "peach")
                .put("irisColor", "#4500dA").put("hairColor", "broken").put("private", "ignored");
        JSONObject look = new JSONObject().put("robe", false).put("hat", false).put("basket", true).put("sword", true)
                .put("face", face);
        JSONObject row = role().put("savedLook", look.toString()).put("dye", "rose-dye").put("relic", "mist-bell");
        JSONObject status = ChatCultivationProfile.from(row, 0), visible = status.getJSONObject("look");
        assertTrue(visible.getBoolean("hat") && visible.getBoolean("robe") && visible.getBoolean("basket"));
        assertEquals(visible.getJSONObject("face").getString("irisColor"), "#4500da");
        assertEquals(visible.getJSONObject("face").keySet(), Set.of("shape", "skin", "hair", "eyes", "irisColor"));
        assertEquals(status.getString("relic"), "mist-bell");
        assertEquals(status.getString("dyeColor"), "#AA5156");
        row.put("savedLook", look.put("basket", false).put("face", face.put("hair", "bad")).toString());
        JSONObject training = ChatCultivationProfile.from(row.put("dye", "mist-dye"), 0);
        assertEquals(training.getString("dyeColor"), "#87A9A2");
        assertFalse(training.getJSONObject("look").has("face"));
        JSONObject restored = ChatCultivationProfile.from(row.put("savedLook", "broken").put("outfit", "bamboo-traveler")
                .put("relic", "unrecognized"), 0);
        assertEquals(restored.getJSONObject("look").getString("outfit"), "bamboo-traveler");
        assertFalse(restored.has("relic"));
        assertEquals(restored.getString("dyeColor"), "#87A9A2");
    }
}
