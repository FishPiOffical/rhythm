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

import static org.b3log.symphony.service.CultivationWorld.Exploration;

/** 目录概率与实际抽取共用同一组权重。未识别的物种沿用基础奇遇分布。 */
enum CultivationPetSpecialty {
    momota("摸摸獭", "备料", 40, 40,
            "可开启优先收集灵植，每场有奖普通战用一份所得兽材换两份本图灵植。",
            "翻石寻矿，遇见灵石矿脉的概率提高五个百分点。",
            "第三次出手后敲开甲缝，下一击追加普攻的15%，每代一次。个人领奖时也可整理兽材。"),
    hexiaotun("荷小豚", "护主", 45, 30,
            "第一道反击由荷叶挡去15%的剩余伤害。",
            "沿药香寻找歇脚的山间药师，遇见药师的概率提高五个百分点。",
            "每第三次反击用荷叶挡去20%的剩余伤害，每代最多三次。"),
    yubingmiao("鱼饼喵", "先手", 50, 30,
            "首次有效出手时扑击，追加普攻的25%。",
            "辨认草根上的痕迹，找到灵草药脉的概率提高五个百分点。",
            "首次出手追加普攻的25%。首领气血降到25%或更低后，有一次追加15%的追击。同一击取较高值。"),
    paixiaoyu("派小鱼", "逐浪", 45, 35,
            "三次有效出手蓄满水势，第四击追加普攻的20%，随后重新蓄势。",
            "完成有奖奇遇可为下一场战斗存一层水势，最多存一层。",
            "同样每第四击逐浪；带着一层奇遇水势参战时，第三击即可逐浪。");

    final String speciesName;
    private final String title, normal, encounter, boss;
    private final int herbs, ore;

    CultivationPetSpecialty(String speciesName, String title, int herbs, int ore,
                            String normal, String encounter, String boss) {
        this.speciesName = speciesName;
        this.title = title;
        this.herbs = herbs;
        this.ore = ore;
        this.normal = normal;
        this.encounter = encounter;
        this.boss = boss;
    }

    static CultivationPetSpecialty of(JSONObject pet) {
        if (pet == null) return null;
        for (var specialty : values()) {
            if (specialty.name().equals(pet.optString("species"))) return specialty;
        }
        return null;
    }

    static JSONArray catalog() {
        var entries = new JSONArray();
        for (var specialty : values()) {
            entries.put(new JSONObject().put("species", specialty.name()).put("speciesName", specialty.speciesName)
                    .put("name", specialty.title).put("normal", specialty.normal)
                    .put("encounter", specialty.encounter).put("boss", specialty.boss)
                    .put("encounterOdds", new JSONObject().put("herbs", specialty.herbs)
                            .put("ore", specialty.ore).put("healer", 100 - specialty.herbs - specialty.ore)));
        }
        return entries;
    }

    static Exploration draw(JSONObject pet, int roll) {
        Exploration base = Exploration.forRoll(roll);
        var specialty = of(pet);
        if (specialty == null) return base;
        if (roll < specialty.herbs) return Exploration.HERBS;
        return roll < specialty.herbs + specialty.ore ? Exploration.ORE : Exploration.HEALER;
    }
}
