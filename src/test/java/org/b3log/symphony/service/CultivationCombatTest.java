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

import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONObject;

/** 使用实战出招逻辑核对持续收益、同代进度和无消耗的试打。 */
public final class CultivationCombatTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static JSONObject fighter(int realm) {
        var p = CultivationRules.initial(0).put("realm", realm).put("maxHp", (realm + 1) * 1000)
                .put("hp", (realm + 1) * 1000).put("food", 2);
        CultivationRules.beginBattle(p, "0:elite:42", 999);
        return p;
    }

    private static JSONObject participant(String active, int tier) {
        return new JSONObject().put("loadout", CultivationCombat.bare().put("active", active)
                .put("weaponRealm", tier).put("robeRealm", tier).put("relicRealm", tier >= 2 ? tier : -1))
                .put("countered", false);
    }

    private record Totals(int damage, int received) { }

    private static Totals sustain(int realm, String active, boolean offensive, boolean pet, boolean elite) {
        var p = fighter(realm);
        var hit = participant(active, realm);
        int damage = 0, received = 0;
        for (int i = 0; i < 30; i++) {
            p.put("hp", p.getInt("maxHp"));
            String release = hit.optInt("charge") == 4 ? (offensive ? "attack" : "guard") : null;
            var strike = CultivationCombat.turn(p, hit, realm, elite, pet, false, 9999, release);
            damage += strike.getInt("damage");
            received += strike.getJSONObject("counterattack").getInt("damage");
        }
        return new Totals(damage, received);
    }

    private static void budget(String item, int baseline, int gain) {
        check(gain * 100 >= baseline * 3 && gain * 100 <= baseline * 6,
                item + "持续收益不在 3%～6% 之间：" + gain + "/" + baseline);
    }

    private static void markedCombat() {
        var fighter = fighter(0);
        var hit = participant("", 0);
        var loadout = hit.getJSONObject("loadout").put("weaponMark", "edge").put("robeMark", "guard");
        var report = CultivationCombat.spar(fighter, loadout, 0, true, false, null);
        check(report.getInt("markDamage") > 0 && report.getInt("markBlocked") > 0, "试剑台须有实际器纹收益");
        check(report.getInt("markTriggers") == report.getInt("edgeTriggers") + report.getInt("guardTriggers"), "按有效触发计数");
        var first = CultivationCombat.turn(fighter, hit, 0, true, false, false, 480, null);
        var restored = new JSONObject(hit.toString());
        CultivationCombat.turn(fighter, restored, 0, true, false, false, first.getInt("remaining"), null);
        check(restored.getInt("counters") == 2, "同一代重进继续反击计数");
        var clipped = CultivationCombat.turn(fighter, restored, 0, true, false, false, 27, null);
        check(clipped.getInt("damage") == 27 && clipped.getInt("markDamage") == 1 && !clipped.has("counterattack"), "尾刀器纹只记有效的一点");
        fighter.put("hp", 1);
        restored.put("counters", 3);
        var lethal = CultivationCombat.turn(fighter, restored, 0, true, false, false, 480, null);
        check(lethal.getInt("markBlocked") == 0 && lethal.getJSONObject("counterattack").getInt("damage") == 1, "过量反击不虚报器纹减伤");
        var bell = participant("mist-bell", 2);
        var bellUser = fighter(2);
        for (int i = 1; i <= 4; i++) {
            var turn = CultivationCombat.turn(bellUser, bell, 2, false, false, false, 480, null);
            check(turn.getInt("techniqueDamage") == (i == 4 ? 12 : 0), "听澜铃只在第四击回响");
        }
    }

    public static void main(String[] args) {
        markedCombat();
        for (int realm = 0; realm < 9; realm++) {
            for (boolean pet : new boolean[]{false, true}) for (boolean elite : new boolean[]{false, true}) {
                var basic = sustain(realm, "", true, pet, elite);
                var sword = sustain(realm, "tide-sword", true, pet, elite);
                budget("潮生剑", basic.damage, sword.damage - basic.damage);
                check(sword.received == basic.received, "未选中的其他战技不得同时生效");
                if (realm >= 1) {
                    var robe = sustain(realm, "rain-robe", false, pet, elite);
                    budget("听雨法衣", basic.received, basic.received - robe.received);
                }
                if (realm >= 2) {
                    var seal = sustain(realm, "tide-seal", true, pet, elite);
                    var guard = sustain(realm, "tide-seal", false, pet, elite);
                    budget("归潮印攻", basic.damage, seal.damage - basic.damage);
                    budget("归潮印守", basic.received, basic.received - guard.received);
                    check(guard.damage == basic.damage && seal.received == basic.received, "攻守互斥");
                }
            }
        }
        var p = fighter(0);
        var hit = participant("tide-sword", 0);
        for (int i = 1; i <= 3; i++) {
            var strike = CultivationCombat.turn(p, hit, 0, false, false, false, 100, null);
            check(strike.getInt("damage") == (i == 3 ? 29 : 26), "潮生剑示例");
        }
        var seal = participant("tide-seal", 2);
        p = fighter(2);
        for (int i = 0; i < 4; i++) CultivationCombat.turn(p, seal, 2, false, true, true, 1000, null);
        check(seal.getInt("charge") == 4 && p.getInt("food") == 1, "蓄满四击且兽粮只扣一次");
        // 出入地图和掉线后由世界行锁读取同一代的贡献 JSON。
        var restored = new JSONObject(seal.toString());
        var finishing = CultivationCombat.turn(p, restored, 2, false, true, true, 1, "attack");
        check(finishing.getInt("damage") == 1 && finishing.getInt("extraDamage") == 0
                && !finishing.has("counterattack") && restored.getInt("charge") == 0, "尾刀裁剪与蓄力消费");
        int strikes = restored.getInt("hits");
        try {
            CultivationCombat.turn(p, restored, 2, false, true, true, 1000, "attack");
            throw new AssertionError("未充能不可重复释放");
        } catch (ApiV3Exception e) { check(e.status == 409 && strikes == restored.getInt("hits"), "拒绝命令不改变计数"); }
        p.put("autoThreshold", 95);
        p.getJSONObject("stacks").put("2/heal/0", 1);
        String before = p.toString();
        var loadout = seal.getJSONObject("loadout");
        var a = CultivationCombat.spar(p, loadout, 2, true, true, "guard");
        var b = CultivationCombat.spar(p, loadout, 2, true, true, "guard");
        check(p.toString().equals(before) && a.similar(b), "试打不消耗真实物品、血量、回春和战技次数");
        check(a.getInt("hits") > 4 && a.getInt("counters") > 0
                && a.getInt("totalDamage") + a.getInt("monsterRemainingHp") == 1440, "试打报告完整可重现");
        System.out.println("PASS: 装备三十回合攻防预算、蓄力、有效伤害和试剑快照");
    }
}
