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

import org.json.JSONException;
import org.json.JSONObject;

/** 聊天室只呈现已结算的公开状态，读取不会推进任何游戏。 */
final class ChatCultivationProfile {
    private ChatCultivationProfile() {}

    static JSONObject from(JSONObject row, long now) {
        int realm = row.optInt("realm", -1);
        JSONObject profile = CultivationRules.publicRealm(realm, row.optLong("xp", -1), row.optInt("ascended") == 1);
        if (profile == null) return null;

        JSONObject look = CultivationEquipment.publicChatLook(savedLook(row.optString("savedLook")), row.optString("outfit"));
        profile.put("look", look).put("portraitVariant", CultivationEquipment.publicPortraitVariant(row));
        String outfit = CultivationEquipment.outfitForLook(look, "");
        String dye = CultivationEquipment.publicAppearance(outfit, row.optString("dye")).getString("dye");
        profile.put("dyeColor", CultivationJourneyService.dyeSwatch(dye));
        String relic = CultivationEquipment.publicRelic(row.optString("relic"));
        if (!relic.isEmpty()) profile.put("relic", relic);

        int region = -1;
        String activity, companion = "", savedSpecies = "";
        int fight = row.optInt("fightRegion", -1);
        if (fight >= 0 && fight <= realm && row.optLong("fightUntil") > now && row.optInt("bossHp") > 0
                && row.optInt("fightGeneration", -1) == row.optInt("liveGeneration", -2)) {
            activity = "boss";
            region = fight;
            companion = row.optString("bossPet");
            savedSpecies = row.optString("bossSpecies");
        } else if (row.optInt("hunting") == 1) {
            activity = "hunt";
            region = row.optInt("tripRegion", row.optInt("oldRegion", -1));
            if ("scent".equals(row.optString("tripPath"))) {
                companion = row.optString("tripPet");
                savedSpecies = row.optString("tripSpecies");
            }
        } else {
            activity = row.optInt("meditating") == 1 ? "meditate" : "idle";
        }
        if (region >= 0 && region <= realm) profile.put("region", region).put("mapName", CultivationRules.mapName(region));
        String species = row.optString("homeSpecies"), name = row.optString("homeName");
        if (!companion.isEmpty() && companion.equals(row.optString("homePet")) && !name.isBlank()
                && (savedSpecies.isEmpty() || species.equals(savedSpecies)) && CultivationPetSpecialty.forSpecies(species) != null) {
            profile.put("companion", new JSONObject().put("species", species).put("name", name));
        }
        return profile.put("activity", activity);
    }

    private static JSONObject savedLook(String json) {
        if (!json.startsWith("{")) return null;
        try {
            return new JSONObject(json);
        } catch (JSONException invalidLook) {
            return null;
        }
    }
}
