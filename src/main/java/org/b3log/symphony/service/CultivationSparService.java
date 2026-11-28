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

    /** 两种比较各自只读一次本人快照，所有回合都在副本上结算。 */
    public JSONObject read(JSONObject identity, String itemId, String target, String seal, String scenario, String region) throws Exception {
        if (seal != null && !("attack".equals(seal) || "guard".equals(seal))) throw ApiV3WriteInputs.invalid();
        final boolean equipment = scenario == null;
        final boolean elite;
        if (equipment) {
            if (region != null || itemId == null || itemId.length() > 32 || !("normal".equals(target) || "elite".equals(target))) {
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
            int map = region == null ? player.getInt("realm") : Integer.parseInt(region);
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
                report.put("itemId", itemId)
                        .put("current", CultivationCombat.spar(player, loadout, map, elite, pet != null, release, pet, startHp))
                        .put("candidate", CultivationCombat.spar(player, candidate, map, elite, pet != null, release, pet, startHp));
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
}
