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

import org.b3log.symphony.util.ApiV3PetActivities;
import org.json.JSONArray;
import org.json.JSONObject;

import static org.b3log.symphony.service.CultivationWorld.Exploration;

/** 目录概率与实际抽取共用同一组权重。未识别的物种沿用基础奇遇分布。 */
enum CultivationPetSpecialty {
    momota("摸摸獭", "备料", 40, 40, "crafting", "exploration",
            "可开启优先收集灵植，每场有奖普通战用一份所得兽材换两份本图灵植。",
            "翻石寻矿，遇见灵石矿脉的概率提高五个百分点。",
            "第三次出手后敲开甲缝，下一击追加普攻的15%，每代一次。个人领奖时也可整理兽材。"),
    hexiaotun("荷小豚", "护主", 45, 30, "kindness", "expression",
            "第一道反击由荷叶挡去15%的剩余伤害。",
            "沿药香寻找歇脚的山间药师，遇见药师的概率提高五个百分点。",
            "每第三次反击用荷叶挡去20%的剩余伤害，每代最多三次。"),
    yubingmiao("鱼饼喵", "先手", 50, 30, "vitality", "knowledge",
            "首次有效出手时扑击，追加普攻的25%。",
            "辨认草根上的痕迹，找到灵草药脉的概率提高五个百分点。",
            "首次出手追加普攻的25%。首领气血降到25%或更低后，有一次追加15%的追击。同一击取较高值。"),
    paixiaoyu("派小鱼", "逐浪", 45, 35, "expression", "exploration",
            "三次有效出手蓄满水势，第四击追加普攻的20%，随后重新蓄势。",
            "完成有奖奇遇可为下一场战斗存一层水势，最多存一层。",
            "同样每第四击逐浪；带着一层奇遇水势参战时，第三击即可逐浪。");

    final String speciesName, combatSkill, fieldSkill;
    private final String title, normal, encounter, boss;
    private final int herbs, ore;

    CultivationPetSpecialty(String speciesName, String title, int herbs, int ore, String combatSkill, String fieldSkill,
                            String normal, String encounter, String boss) {
        this.speciesName = speciesName;
        this.title = title;
        this.herbs = herbs;
        this.ore = ore;
        this.combatSkill = combatSkill;
        this.fieldSkill = fieldSkill;
        this.normal = normal;
        this.encounter = encounter;
        this.boss = boss;
    }

    static CultivationPetSpecialty of(JSONObject pet) {
        return pet == null ? null : forSpecies(pet.optString("species"));
    }

    static CultivationPetSpecialty forSpecies(String speciesId) {
        for (var specialty : values()) {
            if (specialty.name().equals(speciesId)) return specialty;
        }
        return null;
    }

    String practiceSource(String skillId) {
        if (combatSkill.equals(skillId)) return "boss";
        if (fieldSkill.equals(skillId)) return "encounter";
        return null;
    }

    static JSONArray catalog() {
        var entries = new JSONArray();
        for (var specialty : values()) {
            entries.put(new JSONObject().put("species", specialty.name()).put("speciesName", specialty.speciesName)
                    .put("name", specialty.title).put("normal", specialty.normal)
                    .put("encounter", specialty.encounter).put("boss", specialty.boss)
                    .put("combatSkill", specialty.combatSkill).put("fieldSkill", specialty.fieldSkill)
                    .put("encounterOdds", specialty.odds(0).json()));
        }
        return entries;
    }

    private record Odds(int herbs, int ore) {
        JSONObject json() {
            return new JSONObject().put("herbs", herbs).put("ore", ore).put("healer", 100 - herbs - ore);
        }

        Exploration draw(int roll) {
            if (roll < herbs) return Exploration.HERBS;
            return roll < herbs + ore ? Exploration.ORE : Exploration.HEALER;
        }
    }

    private Odds odds(int fieldBonus) {
        return switch (this) {
            case momota -> new Odds(herbs - fieldBonus, ore + fieldBonus);
            case hexiaotun -> new Odds(herbs, ore - fieldBonus);
            case yubingmiao -> new Odds(herbs + fieldBonus, ore - fieldBonus);
            case paixiaoyu -> new Odds(herbs, ore);
        };
    }

    static Exploration draw(JSONObject pet, int roll) {
        var specialty = of(pet);
        if (specialty == null) return Exploration.forRoll(roll);
        var growth = pet.optJSONObject("growth");
        return specialty.odds(growth == null ? 0 : growth.getInt("fieldBonus")).draw(roll);
    }

    boolean trainedDraw(int roll, Exploration actual) {
        return odds(0).draw(roll) != actual;
    }

    private static int tier(int value, int first, int second) {
        if (value >= second) return 2;
        return value >= first ? 1 : 0;
    }

    /** 两门技能取与当前领养 ID 匹配的已到账经验，结算与出发预览共用同一档位。 */
    JSONObject growth(int level, int combatExperience, int fieldExperience) {
        int combatBonus = tier(level, 10, 30) + tier(combatExperience, 10, 50);
        int fieldBonus = tier(fieldExperience, 10, 50) * (this == paixiaoyu ? 2 : 1);
        return new JSONObject().put("level", level)
                .put("combatSkill", combatSkill).put("combatExperience", combatExperience)
                .put("fieldSkill", fieldSkill).put("fieldExperience", fieldExperience)
                .put("combatBonus", combatBonus).put("fieldBonus", fieldBonus)
                .put("encounterOdds", odds(fieldBonus).json())
                .put("nextTraining", nextTraining(level, combatExperience, fieldExperience));
    }

    private String nextTraining(int level, int combatExperience, int fieldExperience) {
        if (combatExperience < 50) return courseHint(combatSkill, combatExperience, "战斗特长再加 1 个百分点");
        if (fieldExperience < 50) {
            String effect = switch (this) {
                case momota -> "矿脉概率再加 1 个百分点";
                case hexiaotun -> "药师概率再加 1 个百分点";
                case yubingmiao -> "药脉概率再加 1 个百分点";
                case paixiaoyu -> "用储存水势打出的第一道浪再加 2 个百分点";
            };
            return courseHint(fieldSkill, fieldExperience, effect);
        }
        if (level < 30) return "家园等级达到 " + (level < 10 ? 10 : 30) + " 级，战斗特长再加 1 个百分点。";
        return "本次历练可用的养成加成已满。";
    }

    private static String courseHint(String skill, int experience, String effect) {
        String name = ApiV3PetActivities.SKILLS.stream().filter(entry -> entry.id().equals(skill)).findFirst().orElseThrow().name();
        return "再得 " + ((experience < 10 ? 10 : 50) - experience) + " 点" + name + "经验，" + effect + "。";
    }
}
