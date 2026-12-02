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

/** 走实战、免费试打、离线巡猎与首领战报的公共路径，验证同一场的永久选择快照及装备归因。 */
public final class CultivationPathCombatTest {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static JSONObject path(String discipline, String oath) {
        return new JSONObject().put("discipline", discipline).put("oath", oath).put("level", 3);
    }

    private static JSONObject fighter(int map) {
        var p = CultivationRules.initial(1).put("realm", map);
        CultivationRules.beginBattle(p, "0:elite:42", Long.MAX_VALUE);
        return p;
    }

    private static JSONObject participant(String discipline, String oath, String relic) {
        return new JSONObject().put("loadout", CultivationCombat.bare().put("active", relic).put("path", path(discipline, oath)));
    }

    private static JSONObject swing(JSONObject p, JSONObject hit, int hp) {
        return CultivationCombat.turn(p, hit, p.getInt("realm"), true, false, false, hp, null);
    }

    private static void branches() {
        var p = fighter(0);
        var body = participant("body", "", "");
        for (int i = 0; i < 3; i++) swing(p, body, 480);
        var report = CultivationPathCombat.report(body);
        check(report.getInt("blocked") == 14 && report.getInt("lastBlockCounter") == 3, "未立道体修每第三次护体");

        p = fighter(0);
        body = participant("body", "immortal", "mountain-bell");
        for (int i = 0; i < 4; i++) swing(p, body, 480);
        report = CultivationPathCombat.report(body);
        check(report.getInt("triggers") == 3 && report.getInt("blocked") == 42, "仙体一、二、四次反击触发钟与金身");
        p.put("path", path("qi", "demon"));
        var resumed = new JSONObject(body.toString());
        swing(p, resumed, 120);
        check(CultivationPathCombat.report(resumed).similar(report), "重连、玩家换装不会重新送首击格挡");

        p = fighter(0);
        var demon = participant("body", "demon", "scarlet-fist");
        swing(p, demon, 480);
        swing(p, demon, 480);
        var strike = swing(p, demon, 480);
        report = CultivationPathCombat.report(demon);
        check(strike.getInt("damage") == 29 && report.getInt("lastDamageHit") == 3, "魔体真实受击两次后可打蓄劲拳");
        check(report.getInt("damage") == 5 && report.getInt("triggers") == 1, "魔体加成按当击向下取整");
        p = fighter(0);
        var spell = participant("qi", "immortal", "water-mirror");
        for (int i = 0; i < 6; i++) swing(p, spell, 480);
        report = CultivationPathCombat.report(spell);
        check(report.getInt("triggers") == 2 && report.getInt("damage") == 6 && report.getInt("blocked") == 18,
                "两次仙术双效果分账，照水镜只增强第一面盾");
        check(report.getInt("lastDamageHit") == 6 && report.getInt("lastBlockCounter") == 6, "实际作用回合可追溯");

        p = fighter(0);
        spell = participant("qi", "immortal", "water-mirror");
        swing(p, spell, 480); swing(p, spell, 480);
        strike = swing(p, spell, 6);
        report = CultivationPathCombat.report(spell);
        check(strike.getInt("damage") == 6 && report.getInt("blocked") == 0 && report.getInt("damage") == 0
                && report.getInt("triggers") == 1 && !report.has("lastBlockCounter"), "尾刀真实触发、溢出与未反击的盾不记点数");

        p = fighter(0);
        var a = participant("qi", "demon", "ember-banner");
        var b = participant("qi", "demon", "");
        swing(p, a, 240); swing(p, b, 240);
        check(CultivationPathCombat.report(a).getInt("damage") == 3 && CultivationPathCombat.report(b).getInt("triggers") == 0,
                "半血边界可起手引爆，队友不能借用符印");
        resumed = new JSONObject(a.toString());
        swing(p, resumed, 90);
        check(CultivationPathCombat.report(resumed).getInt("damage") == 3, "重入不会再次赠印");
        swing(p, resumed, 80);
        check(CultivationPathCombat.report(resumed).getInt("damage") == 6, "残血每两次引爆");
        var late = participant("qi", "demon", "ember-banner");
        swing(p, late, 241); swing(p, late, 220);
        check(CultivationPathCombat.report(late).getInt("lastDamageHit") == 2, "本击前真实怪物血量决定二印或三印");
        CultivationWorldService.rememberBoss(p, 0, 7, 100, "exhausted", false, late);
        var awards = new JSONObject().put("battleReport", CultivationCombat.battleReport(late));
        CultivationWorldService.rememberBoss(p, 0, 7, 200, "victory", true, awards);
        var history = p.getJSONArray("bossReports");
        check(history.length() == 1 && history.getJSONObject(0).getBoolean("rewarded")
                && history.getJSONObject(0).getJSONObject("pathReport").similar(CultivationPathCombat.report(late)),
                "独行路线即使没有灵宠也保留首领战报，晚到的同代领奖只更新一条");
        check(CultivationPathCombat.report(new JSONObject().put("loadout", CultivationCombat.bare())) == null,
                "旧战斗没有快照时不按后来选择补开功法");
    }

    private static void robeAffixes() {
        var armor = new JSONObject();
        var robe = new JSONObject();
        CultivationForge.describe(armor, CultivationEquipment.Item.ARMOR);
        CultivationForge.describe(robe, CultivationEquipment.Item.SPRING);
        for (var spec : new JSONObject[]{armor, robe}) {
            var pool = spec.getJSONArray("affixes");
            check(pool.length() == 2 && pool.getJSONObject(0).getInt("chance") == 50 && pool.getJSONObject(1).getInt("chance") == 50,
                    "战甲、法衣的两个局部词缀等概率且在打造前可见");
        }
        check("counter".equals(armor.getJSONArray("affixes").getJSONObject(0).getString("id"))
                && "bulwark".equals(armor.getJSONArray("affixes").getJSONObject(1).getString("id")), "体甲可选反击或格挡打法");
        check("spell".equals(robe.getJSONArray("affixes").getJSONObject(0).getString("id"))
                && "spellward".equals(robe.getJSONArray("affixes").getJSONObject(1).getString("id")), "法衣可选术击或灵盾打法");
        for (String discipline : new String[]{"body", "qi"}) {
            for (String oath : new String[]{"", "immortal", "demon"}) {
                var p = fighter(4);
                var hit = participant(discipline, oath, "");
                String affix = "body".equals(discipline) ? "bulwark" : "spellward";
                hit.getJSONObject("loadout").put("robeRealm", 4).put("robePower", 6).put("robeAffix", affix);
                // 使用满血首领的上半场；无本命仙体第二击挡，其余第三击，魔体须第三次受击后再打一拳。
                int first = "body".equals(discipline) && "immortal".equals(oath) ? 2
                        : "body".equals(discipline) && "demon".equals(oath) ? 4 : 3;
                for (int i = 1; i <= first; i++) {
                    var strike = swing(p, hit, 2400);
                    int blocked = strike.getJSONObject("counterattack").getInt("affixBlocked");
                    check(blocked == (i == first ? 2 : 0), "甲衣词缀只在本路线发动的那次反击生效");
                }
                check(hit.getInt("affixBlocked") == 2 && CultivationPathCombat.report(hit).getInt("triggers") == 1,
                        "词缀的实挡与功法触发各自记录");
            }
        }
        var p = fighter(4);
        var finish = participant("qi", "demon", "ember-banner");
        finish.getJSONObject("loadout").put("robeAffix", "spellward").put("robeRealm", 4);
        swing(p, finish, 6);
        check(finish.optInt("affixBlocked") == 0, "尾刀不产生反击，回澜不虚计减伤");
    }

    private static void randomEquipment() {
        var p = fighter(0);
        for (int percent : new int[]{12,14}) {
            var gear = CultivationCombat.bare().put("weaponRealm", 0).put("weaponPower", percent);
            var hit = new JSONObject().put("loadout", gear);
            var turn = swing(p, hit, 480);
            check(turn.getInt("damage") == (percent == 12 ? 26 : 27), "青竹飞剑同品独立成品 " + percent);
        }
        for (int map = 0; map < 9; map++) {
            p = fighter(map);
            var baseline = CultivationCombat.bare().put("weaponRealm", map).put("robeRealm", map).put("relicRealm", map);
            var reinforced = new JSONObject(baseline.toString()).put("weaponPower", 15).put("robePower", 11).put("relicPower", 7);
            for (String slot : new String[]{"weapon", "robe", "relic", "crown", "bracer", "boots"}) reinforced.put(slot+"Affix", "strike");
            var plain = new JSONObject().put("hits", 2).put("loadout", baseline);
            var strong = new JSONObject().put("hits", 2).put("loadout", reinforced);
            var left = swing(new JSONObject(p.toString()), plain, 4800);
            var right = swing(p, strong, 4800);
            int delta = right.getInt("damage") - left.getInt("damage");
            check(delta == 24 * (map+1) * 5 / 100 && delta == right.getInt("powerDamage") && right.getInt("affixDamage") == 0,
                    "主属性已占满六槽5%预算，连击词缀实际贡献为0");
            check(right.getInt("powerBlocked") == 4 && right.getInt("affixBlocked") == 0, "高主属性防具最多再挡90的5%");
        }
    }

    private static void equipmentAttribution() {
        var p = fighter(1).put("hp", 2000).put("maxHp", 2000);
        var gear = CultivationCombat.bare().put("weaponRealm", 1).put("weaponPower", 12);
        var middle = CultivationCombat.spar(p, gear, 1, true, false, null);
        check(middle.getInt("hits") == 12 && middle.getInt("powerDamage") == 12 && middle.getInt("affixDamage") == 0,
                "中品剑12%主属性比图纸高，没有词缀的战报为0");
        gear.put("weaponAffix", "strike");
        var upper = CultivationCombat.spar(p, gear, 1, true, false, null);
        check(upper.getInt("powerDamage") == 12 && upper.getInt("affixDamage") == 4
                && upper.getInt("totalDamage") - middle.getInt("totalDamage") == 4, "上品剑每第三击触发连击，分项与有效总量相符");
        var hit = new JSONObject().put("loadout", gear);
        swing(p, hit, 960);
        swing(p, hit, 900);
        var finisher = swing(p, hit, 53);
        check(finisher.getInt("powerDamage") == 1 && finisher.getInt("affixDamage") == 0
                && !finisher.has("counterattack"), "尾刀只够兑现主属性1点，没有多余伤害可归给连击，也没有反击");
        var live = CultivationCombat.battleReport(hit);
        var history = CultivationWorldService.bossReport(hit, true);
        check(live.getInt("powerDamage") == 3 && history.getInt("powerDamage") == 3
                && history.getInt("powerBlocked") == 0, "同代首领实时与结束战报保留相同的分项和零值");

        gear.remove("weaponAffix");
        gear.put("weaponPower", 8).put("robeRealm", 1).put("robePower", 4);
        var weakHit = new JSONObject().put("loadout", gear);
        var weak = swing(p, weakHit, 960);
        check(weak.getInt("damage") == 51 && weak.getInt("powerDamage") == -1 && weak.getInt("powerBlocked") == -3
                && weak.getInt("affixDamage") == 0 && weak.getInt("affixBlocked") == 0, "低于图纸的主属性分别记少打和多挨");
        var lethal = swing(p.put("hp", 1), weakHit, 960);
        check(lethal.getJSONObject("counterattack").getInt("damage") == 1 && lethal.getInt("powerBlocked") == 0,
                "只有1气血，主属性偏低也没有造成额外有效承伤");
        gear.put("weaponAffix", "strike").put("robeAffix", "guard");
        var mixed = swing(p.put("hp", 2000), weakHit, 960);
        check(mixed.getInt("powerDamage") == -1 && mixed.getInt("affixDamage") == 1
                && mixed.getInt("powerBlocked") == -3 && mixed.getInt("affixBlocked") == 2,
                "第三击的真实词缀可以弥补主属性劣势，两项各自保留");
        gear.remove("weaponAffix");
        gear.remove("robeAffix");

        var legacy = new JSONObject().put("loadout", gear.put("weaponPower", 12)).put("hits", 2).put("damage", 106)
                .put("affixDamage", 2);
        var oldReport = CultivationCombat.battleReport(legacy);
        check(!oldReport.has("powerDamage") && oldReport.getInt("affixDamage") == 2, "已存历史不补拆分");
        var current = swing(p.put("hp", 2000), legacy, 960);
        var resumed = CultivationWorldService.bossReport(new JSONObject(legacy.toString()), true);
        check(current.getInt("powerDamage") == 1 && current.getInt("affixDamage") == 0
                && !resumed.has("powerDamage") && !resumed.has("powerBlocked") && resumed.getInt("affixDamage") == 3,
                "跨版本续战的新一击可分项，整场仍保留原有混合口径");
    }

    private static void maps() throws Exception {
        for (int map = 0; map < 9; map++) {
            for (String discipline : new String[]{"body","qi"}) {
                for (String oath : new String[]{"immortal","demon"}) {
                    var p = fighter(map).put("path", path(discipline, oath));
                    var gear = CultivationEquipment.loadout(p);
                    for (int scenario = 0; scenario < 3; scenario++) {
                        boolean elite = scenario != 0;
                        int start = CultivationWorld.maxHp(map, elite) / (scenario == 2 ? 4 : 1);
                        String before = p.toString();
                        var report = CultivationCombat.spar(p, gear, map, elite, false, "attack", null, start);
                        var route = report.getJSONObject("pathReport");
                        check(discipline.equals(route.getString("discipline")) && oath.equals(route.getString("oath")),
                                "各图普通、满血与残血首领试打均携带所选路线");
                        check(report.getInt("totalDamage") + report.getInt("monsterRemainingHp") == start
                                && route.getInt("damage") <= report.getInt("totalDamage"), "有效伤害与魔兽剩余气血守恒");
                        check(before.equals(p.toString()), "路线试打不消耗本人状态");
                    }
                }
            }
            var p = CultivationExpeditionTest.player(map, true).put("path", path("qi", "immortal"));
            var ledger = new CultivationExpeditionTest.Ledger(p);
            long end = CultivationExpeditionTest.START + CultivationExpeditionTest.DAY;
            CultivationExpeditionTest.advance(p, ledger, end);
            int battles = 0;
            for (Object item : CultivationExpedition.view(p).getJSONArray("recent")) {
                JSONObject row = (JSONObject)item;
                if (!"battle".equals(row.getString("kind"))) continue;
                battles++;
                check(row.has("pathReport") && row.has("petReport") && row.has("powerDamage") && row.has("powerBlocked"),
                        "离线普通战分别保留功法、灵宠和装备主属性");
            }
            check(battles > 0, "每图确实进行过后台普通战");
            int receipts = ledger.receipts.length();
            CultivationExpeditionTest.advance(p, ledger, end);
            check(ledger.receipts.length() == receipts, "相同时刻重连不重复结算或奖励");
        }
    }

    public static void main(String[] args) throws Exception {
        branches();
        randomEquipment();
        equipmentAttribution();
        robeAffixes();
        maps();
        System.out.println("PASS 四路实战、四本命、尾刀与回合归因、个人开场快照、六槽随机上限、九图108场试打与离线重连");
    }
}
