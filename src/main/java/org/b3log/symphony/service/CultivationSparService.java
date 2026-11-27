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
import org.json.JSONObject;

@Service
public class CultivationSparService {
    @Inject private CultivationPlayerRepository players;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private CultivationWorldService world;

    /** 只读取一次本人快照。试打不走入洞结算、地图签到、命令回执等写路径。 */
    public JSONObject read(JSONObject identity, String itemId, String target, String seal) throws Exception {
        if (itemId == null || itemId.length() > 32 || !("normal".equals(target) || "elite".equals(target))
                || !(seal == null || "attack".equals(seal) || "guard".equals(seal))) {
            throw ApiV3WriteInputs.invalid();
        }
        final Transaction tx = players.beginTransaction();
        try {
            String actor = proofs.authorizePartnerInCurrentTransaction(identity, "profile.read").getString("oId");
            var rows = players.select("SELECT stateJson FROM `" + players.getName() + "` WHERE oId=?", actor);
            JSONObject player = rows.isEmpty() ? CultivationRules.initial(System.currentTimeMillis())
                    : new JSONObject(rows.getFirst().getString("stateJson"));
            int realm = player.getInt("realm");
            boolean elite = "elite".equals(target), pet = world.hasPet(actor);
            String release = seal == null ? "attack" : seal;
            JSONObject actual = CultivationEquipment.loadout(player);
            JSONObject candidate = CultivationEquipment.trialLoadout(player, itemId, -1);
            JSONObject report = new JSONObject().put("itemId", itemId).put("region", realm).put("target", target)
                    .put("monsterName", (elite ? CultivationWorld.ELITE : CultivationWorld.NORMAL)[realm])
                    .put("monsterHp", CultivationWorld.maxHp(realm, elite))
                    .put("current", CultivationCombat.spar(player, actual, realm, elite, pet, release))
                    .put("candidate", CultivationCombat.spar(player, candidate, realm, elite, pet, release));
            tx.commit();
            return report;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }
}
