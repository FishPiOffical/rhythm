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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.random.RandomGenerator;

/** 炼器预览和出炉共用同一张概率、区间和词缀表。 */
final class CultivationForge {
    private static final int[] CHANCES = {55, 30, 13, 2};
    private static final int[] LOW_OFFSET = {-2, 0, 2, 4}, HIGH_OFFSET = {0, 2, 4, 5};
    private static final String[] NAMES = {"下品", "中品", "上品", "极品"};

    private enum Affix {
        STRIKE("strike", "连击", "每第三次有效出招额外造成原始出招伤害的 1%。"),
        GUARD("guard", "护主", "每第三次受到反击时额外抵挡原始反击的 1%。"),
        COUNTER("counter", "借力", "每承受三次实际反击，下一次出拳额外造成原始出招伤害的 2%。"),
        SPELL("spell", "催印", "触发术击或引爆咒印时，额外造成原始出招伤害的 2%。"),
        BULWARK("bulwark", "叠甲", "触发护体、金身或打出蓄劲拳的回合，额外抵挡原始反击的 2%。"),
        SPELLWARD("spellward", "回澜", "触发术击或引爆咒印的回合，若遭反击，额外抵挡原始反击的 2%。");

        final String id, name, description;
        Affix(String id, String name, String description) {
            this.id = id;
            this.name = name;
            this.description = description;
        }
    }

    private CultivationForge() { }

    private static final Affix[] GENERAL = {Affix.STRIKE, Affix.GUARD};
    private static final Affix[] BODY = {Affix.COUNTER, Affix.GUARD};
    private static final Affix[] QI = {Affix.SPELL, Affix.STRIKE};
    private static final Affix[] BODY_ARMOR = {Affix.COUNTER, Affix.BULWARK};
    private static final Affix[] QI_ROBE = {Affix.SPELL, Affix.SPELLWARD};

    private static Affix[] affixes(CultivationEquipment.Item item) {
        return switch (item) {
            case GAUNTLET -> BODY;
            case BLADE -> QI;
            case ARMOR -> BODY_ARMOR;
            case SPRING -> QI_ROBE;
            default -> GENERAL;
        };
    }

    static String gradeName(int grade) { return NAMES[grade]; }

    private static int baseline(CultivationEquipment.Item item) {
        return switch (item.slot) {
            case "weapon" -> 10;
            case "robe", "bracer" -> 6;
            case "relic" -> 2;
            case "crown" -> 8;
            case "boots" -> 3;
            default -> throw new IllegalArgumentException("该部位不能打造");
        };
    }

    private static int low(int base, int grade) { return Math.max(1, base + LOW_OFFSET[grade]); }
    private static int high(int base, int grade) { return base + HIGH_OFFSET[grade]; }

    private static String powerEffect(CultivationEquipment.Item item) {
        if (item.slot.equals("weapon"))
            return "同境普通出招增伤 {power}%。装备比地图每低一境减 2 个百分点，最低 2%。";
        String guard = "同境每次受到反击时减伤 {power}%。";
        String decay = "装备比地图每低一境减 1 个百分点，最低 1%。";
        if (item.slot.equals("robe") || item.slot.equals("relic")) return guard + decay;
        for (var accessory : CultivationEquipment.Accessory.values()) {
            if (item.id.equals(accessory.attackId))
                return "同境" + accessory.timing + "有效出招时触发 {power}% 追加伤害。" + decay;
            if (item.id.equals(accessory.guardId))
                return "同境" + accessory.timing + "受到反击时触发 {power}% 减伤。" + decay;
        }
        throw new IllegalArgumentException("未知的炼器部位");
    }

    static void describe(JSONObject row, CultivationEquipment.Item item) {
        int base = baseline(item);
        var odds = new JSONArray();
        for (int i = 0; i < CHANCES.length; i++) {
            odds.put(new JSONObject().put("grade", i).put("chance", CHANCES[i])
                    .put("min", low(base, i)).put("max", high(base, i)));
        }
        var choices = new JSONArray();
        for (Affix f : affixes(item)) {
            choices.put(new JSONObject().put("id", f.id).put("name", f.name).put("description", f.description).put("chance", 50));
        }
        row.put("rolls", odds).put("affixes", choices).put("powerEffect", powerEffect(item));
    }

    static int grade(int draw) {
        for (int grade = 0; grade < CHANCES.length; grade++) {
            if (draw < CHANCES[grade]) return grade;
            draw -= CHANCES[grade];
        }
        throw new IllegalArgumentException("无效的成色点数");
    }

    static JSONObject roll(CultivationEquipment.Item item, RandomGenerator rng) {
        int grade = grade(rng.nextInt(100)), base = baseline(item);
        int power = rng.nextInt(low(base, grade), high(base, grade) + 1);
        var choices = affixes(item);
        String affix = grade >= 2 ? choices[rng.nextInt(choices.length)].id : "";
        return new JSONObject().put("id", item.id).put("grade", grade).put("power", power).put("affix", affix);
    }
}
