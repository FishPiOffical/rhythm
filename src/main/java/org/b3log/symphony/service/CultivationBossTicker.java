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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.CultivationWorldMonsterRepository;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONObject;

import java.util.PriorityQueue;
import java.util.Comparator;

/** 仅选取公共首领行上的已参战者。停止服务不丢战斗，重启或多节点都依数据库行锁接续。 */
@Service
public class CultivationBossTicker {
    private static final Logger LOGGER = LogManager.getLogger(CultivationBossTicker.class);
    private static volatile long awakeUntil;
    private long nextSearch;
    @Inject private CultivationPlayerRepository players;
    @Inject private CultivationWorldMonsterRepository monsters;
    @Inject private CultivationWorldService world;

    private record Fighter(String actor, String slot, int generation, long lastHitAt) { }

    static void wake(long now) {
        awakeUntil = now + CultivationWorld.MINUTE;
    }

    public void tick() throws RepositoryException {
        long now = System.currentTimeMillis();
        if (now < nextSearch && now > awakeUntil) return;
        nextSearch = now + CultivationWorld.MINUTE;
        var due = new PriorityQueue<>(Comparator.comparingLong(Fighter::lastHitAt).thenComparing(Fighter::actor));
        // 现有每图两个公共怪物槽；仅九个首领槽可能进入自动战。不扫描全部角色存档。
        for (var row : monsters.select("SELECT oId,generation,damageJson FROM `" + monsters.getName()
                + "` WHERE oId IN ('0:elite','1:elite','2:elite','3:elite','4:elite','5:elite','6:elite','7:elite','8:elite')"
                + " AND hp>0 AND damageJson<>'{}'")) {
            var members = new JSONObject(row.getString("damageJson"));
            for (String actor : members.keySet()) {
                var hit = members.getJSONObject(actor);
                if (!hit.optBoolean("auto")) continue;
                nextSearch = now;
                long last = hit.optLong("lastHitAt");
                if (now - last >= CultivationWorld.BOSS_TURN_MS)
                    due.add(new Fighter(actor, row.getString("oId"), row.getInt("generation"), last));
            }
        }
        // 重启后可在同轮巡查内交替补出已经到时的多击；总事务数有界。
        for (int n = 0; n < 64 && !due.isEmpty(); n++) {
            var fighter = due.remove();
            try {
                long next = advance(fighter);
                if (next > 0 && next <= now && next - CultivationWorld.BOSS_TURN_MS > fighter.lastHitAt())
                    due.add(new Fighter(fighter.actor(), fighter.slot(), fighter.generation(), next - CultivationWorld.BOSS_TURN_MS));
            } catch (Exception e) {
                LOGGER.error("修仙首领自动出招失败，下轮继续", e);
            }
        }
    }

    private long advance(Fighter fighter) throws Exception {
        long next = 0;
        var tx = ApiV3Transactions.strict(players.beginTransaction());
        try {
            var rows = players.select("SELECT stateJson FROM `" + players.getName() + "` WHERE oId=? FOR UPDATE", fighter.actor());
            JSONObject p = rows.isEmpty() ? null : new JSONObject(rows.getFirst().getString("stateJson"));
            var fight = p == null ? null : p.optJSONObject("worldFight");
            if (fight != null && fight.optBoolean("auto") && fighter.generation() == fight.getInt("generation")
                    && fighter.slot().equals(fight.getInt("region") + ":elite")) {
                long now = System.currentTimeMillis();
                if (p.getLong("worldNextAttack") <= now) {
                    world.settleBoss(fighter.actor(), p, now);
                    if (p.has("worldFight")) next = p.getLong("worldNextAttack");
                    players.update(fighter.actor(), new JSONObject().put("stateJson", p.toString()), "stateJson");
                }
            } else {
                // 主动撤出、切换地图或突破可能先于巡查发生，保留该玩家之前造成的有效伤害。
                world.disarm(fighter.actor(), fighter.slot(), fighter.generation());
            }
            tx.commit();
            return next;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }
}
