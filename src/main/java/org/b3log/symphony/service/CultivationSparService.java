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

import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

@Service
public class CultivationSparService {
    @Inject private CultivationPlayerRepository players;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private CultivationWorldService world;

    public JSONObject read(JSONObject identity, String itemId, String target, String seal) throws Exception {
        return read(identity, itemId, target, seal, null, null);
    }

    public JSONObject read(JSONObject identity, String itemId, String target, String seal, String scenario, String region) throws Exception {
        return read(identity, itemId, target, seal, scenario, region, null);
    }

    /** 各种比较共用一次人物快照，每场各自使用背包和气血的副本。 */
    public JSONObject read(JSONObject identity, String itemId, String target, String seal, String scenario,
                           String region, String comparison) throws Exception {
        return read(identity, itemId, target, seal, scenario, region, comparison, null);
    }

    public JSONObject read(JSONObject identity, String itemId, String target, String seal, String scenario,
                           String region, String comparison, String markId) throws Exception {
        return read(identity, itemId, target, seal, scenario, region, comparison, markId, null, null);
    }

    public JSONObject read(JSONObject identity, String itemId, String target, String seal, String scenario,
                           String region, String comparison, String markId, String discipline, String oath) throws Exception {
        if (seal != null && !("attack".equals(seal) || "guard".equals(seal))) throw ApiV3WriteInputs.invalid();
        final boolean equipment = scenario == null;
        final boolean pathTrial = "path".equals(comparison);
        if (comparison != null && (equipment || (!pathTrial && !"mine".equals(comparison)))) throw ApiV3WriteInputs.invalid();
        if (pathTrial) {
            if (!CultivationPath.valid("discipline", discipline) || (oath != null && !CultivationPath.valid("oath", oath))) {
                throw ApiV3WriteInputs.invalid();
            }
        } else if (discipline != null || oath != null) throw ApiV3WriteInputs.invalid();
        if (markId != null && (!equipment || itemId == null)) throw ApiV3WriteInputs.invalid();
        final boolean elite;
        if (equipment) {
            if ((region != null && (markId == null || !"0".equals(region))) || itemId == null || itemId.length() > 32 || !("normal".equals(target) || "elite".equals(target))) {
                throw ApiV3WriteInputs.invalid();
            }
            elite = "elite".equals(target);
        } else {
            elite = switch (scenario) {
                case "normal" -> false;
                case "full", "wounded" -> true;
                default -> throw ApiV3WriteInputs.invalid();
            };
            if (itemId != null || region != null && !region.matches("[0-8]") || target != null && !(elite ? "elite" : "normal").equals(target)) {
                throw ApiV3WriteInputs.invalid();
            }
        }
        final Transaction tx = players.beginTransaction();
        try {
            String actor = proofs.authorizePartnerInCurrentTransaction(identity, "profile.read").getString("oId");
            var rows = players.select("SELECT stateJson FROM `" + players.getName() + "` WHERE oId=?", actor);
            JSONObject player = rows.isEmpty() ? CultivationRules.initial(System.currentTimeMillis())
                    : new JSONObject(rows.getFirst().getString("stateJson"));
            final var mark = markId == null ? null : CultivationEquipment.Mark.forItem(markId,
                    CultivationEquipment.resolveItem(player, itemId));
            int map = mark != null ? 0 : region == null ? player.getInt("realm") : Integer.parseInt(region);
            if (map > player.getInt("realm")) throw CultivationWorld.denied("当前境界尚未解锁这张地图");
            String release = seal == null ? "attack" : seal;
            JSONObject loadout = CultivationEquipment.loadout(player);
            int fullHp = CultivationWorld.maxHp(map, elite);
            int startHp = "wounded".equals(scenario) ? fullHp / 4 : fullHp;
            JSONObject report = new JSONObject().put("region", map).put("target", elite ? "elite" : "normal")
                    .put("monsterName", (elite ? CultivationWorld.ELITE : CultivationWorld.NORMAL)[map]).put("monsterHp", startHp);
            if (equipment) {
                JSONObject pet = world.battleCompanion(actor, player);
                JSONObject candidate = CultivationEquipment.trialLoadout(player, itemId, -1);
                if (mark != null) {
                    // 两份试打只差这一道纹，连已持有、已刻纹的同一件装备也可以重试。
                    candidate.put(mark.slot + "Mark", mark.id);
                    loadout = new JSONObject(candidate.toString()).put(mark.slot + "Mark", "");
                    report.put("mark", mark.id);
                }
                report.put("itemId", itemId)
                        .put("current", CultivationCombat.spar(player, loadout, map, elite, pet != null, release, pet, startHp))
                        .put("candidate", CultivationCombat.spar(player, candidate, map, elite, pet != null, release, pet, startHp));
            } else if (pathTrial) {
                JSONObject pet = world.battleCompanion(actor, player);
                report.put("comparison", "path").put("scenario", scenario).put("monsterMaxHp", fullHp);
                comparePath(report, player, loadout, pet, map, elite, release, startHp, discipline, oath);
            } else if ("mine".equals(comparison)) {
                JSONObject pet = world.currentHomeCompanion(actor);
                report.put("comparison", comparison).put("scenario", scenario).put("monsterMaxHp", fullHp)
                        .put("companion", pet == null ? JSONObject.NULL : pet);
                if (pet != null) {
                    var basePet = new JSONObject(pet, new String[]{"id", "name", "species"});
                    var specialty = CultivationPetSpecialty.of(pet);
                    if (specialty != null) basePet.put("growth", specialty.growth(1, 0, 0));
                    report.put("base", CultivationCombat.spar(player, loadout, map, elite, true, release, basePet, startHp))
                            .put("trained", CultivationCombat.spar(player, loadout, map, elite, true, release, pet, startHp));
                }
            } else {
                var reports = new JSONArray();
                reports.put(CultivationCombat.spar(player, loadout, map, elite, false, release, null, startHp).put("species", "solo"));
                for (var specialty : CultivationPetSpecialty.values()) {
                    var pet = new JSONObject().put("name", specialty.speciesName).put("species", specialty.name());
                    reports.put(CultivationCombat.spar(player, loadout, map, elite, true, release, pet, startHp)
                            .put("species", specialty.name()));
                }
                report.put("scenario", scenario).put("monsterMaxHp", fullHp).put("reports", reports);
            }
            tx.commit();
            return report;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    static void comparePath(JSONObject report, JSONObject player, JSONObject loadout, JSONObject pet, int map,
                            boolean elite, String release, int startHp, String discipline, String oath) {
        JSONObject path = CultivationPath.view(player);
        if (!path.getString("discipline").isEmpty() && !discipline.equals(path.getString("discipline"))) {
            throw CultivationWorld.denied("已定主修，只能试本门功法");
        }
        if (oath != null && player.getInt("realm") < CultivationPath.OATH_REALM) {
            throw CultivationWorld.denied("化神后可体验仙魔道途");
        }
        if (path.getString("discipline").isEmpty() && oath == null) {
            String loan = discipline.equals("body") ? "bamboo-gauntlet" : "verdant-blade";
            loadout = CultivationEquipment.loanWeapon(player, loan);
            report.put("loanItem", loan);
        }
        // 两份试打沿用相同的装备、同一只宠、同份耗材副本，只有候选组替换功法。
        int level = Math.max(1, path.getInt("level"));
        JSONObject candidate = new JSONObject(loadout.toString()).put("path", new JSONObject().put("discipline", discipline)
                .put("oath", oath == null ? "" : oath).put("level", level));
        report.put("discipline", discipline).put("oath", oath == null ? "" : oath).put("level", level)
                .put("current", CultivationCombat.spar(player, loadout, map, elite, pet != null, release, pet, startHp))
                .put("candidate", CultivationCombat.spar(player, candidate, map, elite, pet != null, release, pet, startHp));
    }
}
