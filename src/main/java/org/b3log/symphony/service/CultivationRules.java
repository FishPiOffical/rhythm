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

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import org.b3log.symphony.util.ApiV3WriteInputs;
import org.json.JSONArray;
import org.json.JSONObject;

/** Account cultivation, called on a transaction-local state after acquiring the account lock. */
public final class CultivationRules {
    static final long HOUR = 3_600_000L;
    static final long DAY = 24 * HOUR;
    private static final long SPIRIT_DURATION = 8 * HOUR, DIVINE_SPIRIT_DURATION = 6 * HOUR;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String[] REALMS = {"炼气", "筑基", "结丹", "元婴", "化神", "炼虚", "合体", "大乘", "渡劫"};
    private static final String[] MAPS = {"青竹谷", "云栖山", "赤霞岭", "碧落泽", "流光原", "太虚境", "星罗海", "九霄台", "天门墟"};
    private static final String[] HERBS = {"青节竹髓", "卧云芝", "丹霞花", "碧潭莲", "逐日葵", "空明藤", "星砂藻", "霜雷芝", "天门金穗"};
    private static final String[] BEASTS = {"青狼牙", "云纹灵骨", "赤焰翎", "碧水鳞", "流光兽血", "蜃雾晶", "潮音珠", "引雷翎", "镇阙灵核"};
    private static final String[][] REAGENT_NAMES = {
            {"竹叶清露","青溪细砂","竹狼灵髓"}, {"云芝凝露","云纹石砂","云鹿灵髓"}, {"丹霞花露","赤岩朱砂","赤鸮灵髓"},
            {"碧莲晨露","碧潭沉砂","鳞鳄灵髓"}, {"逐日葵露","流金光砂","逐光豹髓"}, {"空明藤露","虚空晶砂","虚空蝠髓"},
            {"星藻潮露","潮汐星砂","星鳐灵髓"}, {"霜芝寒露","雷纹霜砂","霜鹤灵髓"}, {"金穗天露","天阙金砂","守阙石髓"}
    };
    private static final int DEW_HOURS = 2, GRIT_HOURS = 4;
    private static final int[] STONE_RATES = {100, 200, 400, 700, 1200, 2000, 3200, 4800, 7200};
    private static final int RUB_HERB = 48, RUB_BEAST = 24, RUB_CATALYSTS = 12;
    private static final int PLAIN_FEE = 12, COLOR_FEE = 30;
    static final int TREASURE_BEAST = 3;
    private static final int HOURLY_HERB = 4, HOURLY_BEAST = 2, HOURLY_COMMON = 1, FOOD_HOURS = 8;
    private static final int VEIN_CHANCE = 12, VEIN_HERB = 2, VEIN_COMMON = 1;
    private static final String[] ENTRIES = {"筑基丹", "结金丹", "凝婴丹", "化神丹", "炼虚丹", "合体丹", "大乘丹", "渡劫丹", "飞升丹"};
    private static final long[] THRESHOLDS = {100_000, 1_600_000, 13_200_000, 96_000_000, 480_000_000, 2_070_000_000L,
            7_750_000_000L, 27_750_000_000L, 112_500_000_000L};
    private static final long[] DAILY = {50_000, 200_000, 600_000, 2_000_000, 6_000_000, 18_000_000, 50_000_000, 150_000_000, 500_000_000};
    private static final int[] BASE = {100, 85, 80, 75, 70, 65, 55, 45, 35};
    private static final List<String> GRADES = List.of("下品", "中品", "上品", "极品", "神品");
    private static final int[][] ODDS = {{80,18,2,0}, {0,82,16,2}, {0,0,85,15}, {0,0,0,100}};
    private static final int RECYCLE_GROUPS = 24, RECYCLE_QUANTITY = 1_000_000;
    private static final int[] RECYCLE_FEE_PERCENT = {10, 15, 20, 25};
    private static final String[] PHASES = {"初期","中期","后期","圆满"};
    private static final String[] NUMERALS = {"一","二","三","四","五","六","七","八","九"};

    // Percentages with fractional values are stored as basis points for exact integer accounting.
    private enum Pill {
        qi("聚气丹", "本境门槛的百分比", 6, 2, 2, "立即增加修为，与聚灵丹和破障丹的额外修为共用本境 3% 额度。", 25,50,75,100,200),
        spirit("聚灵丹", "完整药效增加的本境修为百分比", 12, 4, 5, "随有效巡猎逐步增加修为，与聚气丹和破障丹的额外修为共用本境 3% 额度。暂停时保留剩余药效，突破本境时余效结束。", 60,120,180,240,300),
        barrier("破障丹", "升层后额外增加本境修为的百分比", 24, 12, 12, "直达下一小层起点，每境一次。额外修为受本境额度限制。", 0,10,25,50,100),
        entry("引境丹", "成功率加成（百分点）", 16, 8, 8, "大圆满后服用一枚开启突破，药力保留至本关通过。首次筑基固定成功，下品即可。", 0,2,4,6,10),
        guard("护劫丹", "成功率加成（百分点）", 8, 8, 5, "渡劫时选择，每次最多一枚。", 5,10,15,20,30),
        violet("紫霄护劫丹", "成功率加成（百分点）", 20, 18, 12, "强化护劫丹，每次渡劫只可选择一种护劫丹。", 15,20,25,30,40),
        recovery("归元丹", "剩余调息时间缩短百分比", 12, 6, 6, "按服药时的剩余时长计算，每次失败限一枚。", 25,50,65,75,85),
        heal("回春丹", "最大气血恢复百分比", 4, 2, 2, "每场战斗可手动或自动服用一次。", 20,30,40,50,75),
        treasure("寻珍丹", "额外抽取率百分比", 4, 0, 2, "四个有效巡猎小时内，普通魔兽材料结算有机会额外获得三份本图兽材。", 10,20,30,40,60),
        mend("养元丹", "最大气血恢复百分比", 4, 0, 2, 1, 0, 0, "脱战后恢复自身气血，力竭时需先调息。", 15,25,35,45,65),
        ward("金甲丹", "首领反击减伤百分比", 0, 4, 3, 0, 1, 1, "服后抵挡一次本境首领的反击。升境时余效结束。", 10,20,30,40,60),
        forage("采芝丹", "额外灵植份数", 0, 1, 2, 2, 1, 0, "下一次在本境领取奇遇奖励时多采灵植。升境时余效结束。", 2,4,6,8,12);
        final String label, unit, description;
        final Formula original;
        final int[] effects;
        Pill(String label, String unit, int herb, int beast, int feeUnits, String description, int... effects) {
            this(label, unit, herb, beast, feeUnits, 0, 0, 0, description, effects);
        }
        Pill(String label, String unit, int herb, int beast, int feeUnits, int dew, int grit, int marrow,
             String description, int... effects) {
            this.label = label;
            this.unit = unit;
            this.original = new Formula(herb, beast, feeUnits, dew, grit, marrow, "原方");
            this.description = description;
            this.effects = effects;
        }
    }

    private record Formula(int herb, int beast, int feeUnits, int dew, int grit, int marrow, String name) {
        JSONObject reagents() {
            var amounts = new JSONObject();
            if (dew > 0) amounts.put("dew", dew);
            if (grit > 0) amounts.put("grit", grit);
            if (marrow > 0) amounts.put("marrow", marrow);
            return amounts;
        }

        JSONObject json() {
            return new JSONObject().put("herb", herb).put("beast", beast).put("feeUnits", feeUnits).put("reagents", reagents());
        }
    }

    private static Formula regional(Pill pill) {
        return switch (pill) {
            case spirit -> new Formula(6, 2, 4, 2, 1, 0, "凝露方");
            case heal -> new Formula(2, 0, 2, 0, 0, 1, "兽髓方");
            case treasure -> new Formula(0, 2, 2, 0, 1, 0, "淘砂方");
            default -> null;
        };
    }

    private CultivationRules() { }

    public static String mapName(int realm) { return MAPS[realm]; }

    public static int stoneRate(int realm) { return STONE_RATES[realm]; }

    static JSONArray entryRequirements() {
        JSONArray rows = new JSONArray();
        for (int r = 0; r < REALMS.length; r++) {
            rows.put(new JSONObject().put("realm", r).put("xp", THRESHOLDS[r])
                    .put("herb", Pill.entry.original.herb).put("beast", Pill.entry.original.beast)
                    .put("stones", (long) Pill.entry.original.feeUnits * stoneRate(r)));
        }
        return rows;
    }

    public static JSONObject catalog() {
        final JSONArray realms = new JSONArray();
        for (int i = 0; i < REALMS.length; i++) {
            realms.put(new JSONObject().put("id", i).put("name", REALMS[i]).put("map", mapName(i))
                    .put("threshold", THRESHOLDS[i]).put("daily", DAILY[i]).put("stages", stages(i))
                    .put("base", BASE[i]).put("entryName", ENTRIES[i])
                    .put("herbName", HERBS[i]).put("beastName", BEASTS[i]).put("stoneRate", stoneRate(i))
                    .put("reagents", new JSONObject().put("dew", REAGENT_NAMES[i][0])
                            .put("grit", REAGENT_NAMES[i][1]).put("marrow", REAGENT_NAMES[i][2]))
                    .put("source", mapName(i) + "可得" + HERBS[i] + "和" + BEASTS[i] + "，区域精英有机会掉落高品药引。"));
        }
        final JSONArray pills = new JSONArray();
        for (Pill pill : Pill.values()) {
            final JSONArray effects = new JSONArray(), labels = new JSONArray();
            for (int grade = 0; grade < pill.effects.length; grade++) labels.put(effectLabel(pill, grade));
            for (int effect : pill.effects) effects.put(pill == Pill.qi || pill == Pill.spirit || pill == Pill.barrier ? effect / 100.0 : effect);
            final Formula variant = regional(pill);
            final JSONArray variants = new JSONArray();
            if (variant != null) variants.put(variant.json().put("id", "regional").put("name", variant.name));
            pills.put(pill.original.json().put("id", pill.name()).put("name", pill.label).put("variants", variants)
                    .put("unit", pill.unit).put("effects", effects).put("effectLabels", labels).put("description", pill.description));
        }
        return new JSONObject().put("realms", realms).put("grades", GRADES).put("pills", pills)
                .put("recycle", recyclingCatalog())
                .put("formation", CultivationFormation.catalog()).put("path", CultivationPath.catalog())
                .put("catalysts", List.of("普通药引", "精制药引", "珍稀药引", "极品药引"))
                .put("rubbing", new JSONObject().put("herb", RUB_HERB).put("beast", RUB_BEAST).put("catalysts", RUB_CATALYSTS)
                        .put("plainFeeUnits", PLAIN_FEE).put("colorFeeUnits", COLOR_FEE))
                .put("hunt", new JSONObject().put("herb", HOURLY_HERB).put("beast", HOURLY_BEAST).put("common", HOURLY_COMMON)
                        .put("veinChance", VEIN_CHANCE).put("veinHerb", VEIN_HERB).put("veinCommon", VEIN_COMMON)
                        .put("treasureBeast", TREASURE_BEAST).put("foodHours", FOOD_HOURS).put("dewHours", DEW_HOURS).put("gritHours", GRIT_HOURS))
                .put("odds", new JSONArray(ODDS)).put("synthesisRatio", 4).put("offlineHours", 24);
    }

    public static JSONObject initial(long now) {
        final JSONArray materials = new JSONArray();
        for (int r = 0; r < REALMS.length; r++) {
            materials.put(new JSONObject().put("realm", r).put("herb", r == 0 ? 12 : 0)
                    .put("beast", r == 0 ? 6 : 0).put("legacyMain", 0).put("reagents", emptyReagents()).put("reagentProgressMs", 0)
                    .put("catalysts", new JSONArray(new int[]{r == 0 ? 4 : 0,0,0,0})));
        }
        return new JSONObject().put("realm", 0).put("xp", 0).put("bonusUsed", 0).put("stones", 600)
                .put("food", 0).put("rubbings", emptyRubbings())
                .put("hp", 1000).put("maxHp", 1000).put("ascended", false).put("hunting", false)
                .put("realmReachedAt", new JSONArray().put(now))
                .put("lastAt", now).put("stacks", new JSONObject()).put("materials", materials)
                .put("entryGrade", -1).put("autoGrade", 0).put("autoThreshold", 0)
                .put("lootSeed", RANDOM.nextLong());
    }

    private static JSONObject emptyReagents() {
        return new JSONObject().put("dew", 0).put("grit", 0).put("marrow", 0);
    }

    private static JSONArray emptyRubbings() {
        final JSONArray rubbings = new JSONArray();
        for (int r = 0; r < REALMS.length; r++) {
            rubbings.put(new JSONObject().put("realm", r).put("plain", 0).put("color", 0));
        }
        return rubbings;
    }

    /** Called under the same account lock as settlement. Old main remains a one-for-one, tier-bound substitute. */
    static void migrateEconomy(JSONObject p) {
        for (Object row : p.getJSONArray("materials")) {
            final JSONObject m = (JSONObject) row;
            if (!m.has("reagents")) m.put("reagents", emptyReagents());
            if (!m.has("reagentProgressMs")) m.put("reagentProgressMs", 0);
            if (m.has("main")) {
                m.put("legacyMain", m.getLong("main")).put("herb", 0).put("beast", 0);
                m.remove("main");
            }
        }
        if (!p.has("food")) p.put("food", 0);
        if (!p.has("rubbings")) p.put("rubbings", emptyRubbings());
    }

    private static int stages(int r) { return r == 0 ? 9 : 12; }

    // Stage n starts at ceil((n-1)*threshold/stages). This agrees with the stage projection at every integer XP.
    private static int stage(int r, long xp) { return (int)Math.min(stages(r), 1 + xp * stages(r) / THRESHOLDS[r]); }

    private static long nextStage(int r, long xp) { return Math.ceilDiv(stage(r, xp) * THRESHOLDS[r], stages(r)); }

    static int realmCount() { return REALMS.length; }

    static long realmThreshold(int realm) { return THRESHOLDS[realm]; }

    static JSONObject publicRealm(int realm, long xp, boolean ascended) {
        if (realm < 0 || realm >= REALMS.length || xp < 0 || xp > THRESHOLDS[realm]
                || ascended && realm != REALMS.length - 1) return null;
        return new JSONObject().put("realm", realm).put("ascended", ascended)
                .put("realmName", ascended ? "飞升" : REALMS[realm])
                .put("stageName", ascended ? "已飞升" : stageName(realm, xp));
    }

    private static String stageName(int r, long xp) {
        final int n = stage(r, xp);
        if (xp == THRESHOLDS[r]) return REALMS[r] + "大圆满";
        return r == 0 ? REALMS[r] + NUMERALS[n - 1] + "层" : REALMS[r] + PHASES[(n - 1) / 3] + NUMERALS[(n - 1) % 3] + "重";
    }

    private static long bonusRoom(JSONObject p) {
        return THRESHOLDS[p.getInt("realm")] * 3 / 100 - p.getLong("bonusUsed");
    }

    private static long creditBonus(JSONObject p, long wanted) {
        final int r = p.getInt("realm");
        final long amount = Math.min(wanted, Math.min(bonusRoom(p), THRESHOLDS[r] - p.getLong("xp")));
        p.put("bonusUsed", p.getLong("bonusUsed") + amount).put("xp", p.getLong("xp") + amount);
        return amount;
    }

    private static JSONObject material(JSONObject p, int realm) { return p.getJSONArray("materials").getJSONObject(realm); }

    public static JSONObject spend(JSONObject p, int realm, int herb, int beast, long stones) {
        require(herb >= 0 && beast >= 0 && stones >= 0, "消耗无效");
        final JSONObject m = material(p, realm);
        final long usedHerb = Math.min(m.getLong("herb"), herb), usedBeast = Math.min(m.getLong("beast"), beast);
        final long legacy = (herb - usedHerb) + (beast - usedBeast);
        require(legacy <= m.getLong("legacyMain"), "同阶灵植或兽材不足");
        require(stones <= p.getLong("stones"), "灵石不足");
        m.put("herb", m.getLong("herb") - usedHerb).put("beast", m.getLong("beast") - usedBeast)
                .put("legacyMain", m.getLong("legacyMain") - legacy);
        p.put("stones", p.getLong("stones") - stones);
        return new JSONObject().put("realm", realm).put("herb", usedHerb).put("beast", usedBeast)
                .put("legacyMain", legacy).put("stones", stones);
    }

    public static JSONObject award(JSONObject p, int realm, int herb, int beast, int[] catalysts, long stones, int food) {
        require(herb >= 0 && beast >= 0 && food >= 0 && stones >= 0 && catalysts.length == 4, "奖励无效");
        final JSONObject m = material(p, realm);
        final JSONArray c = m.getJSONArray("catalysts");
        for (int n : catalysts) require(n >= 0, "药引奖励无效");
        m.put("herb", Math.addExact(m.getLong("herb"), herb)).put("beast", Math.addExact(m.getLong("beast"), beast));
        p.put("stones", Math.addExact(p.getLong("stones"), stones)).put("food", Math.addExact(p.getLong("food"), food));
        for (int n = 0; n < 4; n++) c.put(n, Math.addExact(c.getLong(n), catalysts[n]));
        return new JSONObject().put("realm", realm).put("herb", herb).put("beast", beast)
                .put("catalysts", new JSONArray(catalysts)).put("stones", stones).put("food", food);
    }

    static void awardReagents(JSONObject p, int realm, JSONObject amounts) {
        JSONObject stock = material(p, realm).getJSONObject("reagents");
        for (String key : amounts.keySet()) stock.put(key, Math.addExact(stock.getLong(key), amounts.getLong(key)));
    }

    /** Historical, as-yet unclaimed world loot keeps the original number and tier of fungible main materials. */
    public static JSONObject awardLegacy(JSONObject p, int realm, int main, int[] catalysts, long stones) {
        require(main >= 0, "奖励无效");
        final JSONObject m = material(p, realm);
        final long next = Math.addExact(m.getLong("legacyMain"), main);
        final JSONObject result = award(p, realm, 0, 0, catalysts, stones, 0);
        m.put("legacyMain", next);
        return result.put("legacyMain", main);
    }

    private static String key(int r, Pill pill, int grade) { return r + "/" + pill.name() + "/" + grade; }

    static void addSupply(JSONObject player, CultivationSupplies item) {
        switch (item) {
            case food -> player.put("food", Math.addExact(player.getLong("food"), item.amount));
            case heal, ward -> changeStack(player, player.getInt("realm"), Pill.valueOf(item.name()), 0, item.amount);
        }
    }

    private static long quantity(JSONObject p, int r, Pill pill, int grade) {
        return p.getJSONObject("stacks").optLong(key(r, pill, grade));
    }

    private static void changeStack(JSONObject p, int r, Pill pill, int grade, int delta) {
        final JSONObject stacks = p.getJSONObject("stacks");
        final String key = key(r, pill, grade);
        final long next = Math.addExact(stacks.optLong(key), delta);
        require(next >= 0, "背包中没有这颗丹药");
        if (next == 0) stacks.remove(key);
        else stacks.put(key, next);
    }

    public static int treasureChance(JSONObject p) {
        return p.getBoolean("hunting") && p.optLong("treasureMs") > 0 ? p.getInt("treasurePct") : 0;
    }

    private record Gains(long natural, long formation, long bonus, long elapsed) {
        long total() { return natural + formation + bonus; }
    }

    /** 每个分母时段释放的修为及上一段保留的分子余数。旧药按自然速度计，新药按服用境界计。 */
    private record SpiritRelease(long amount, long interval, long remainder) {
        static SpiritRelease ofRealm(int realm, int basisPoints, long duration, long remainder) {
            // 先折算整颗药的修为，再乘有效毫秒。渡劫阶极品的整颗修为已超过 int。
            return new SpiritRelease(THRESHOLDS[realm] * basisPoints / 10_000, duration, remainder);
        }

        static SpiritRelease active(JSONObject p) {
            int realm = p.getInt("realm");
            long remainder = p.optLong("bonusRemainder");
            if (p.has("spiritRealmBps")) return ofRealm(realm, p.getInt("spiritRealmBps"), p.optLong("spiritDurationMs", SPIRIT_DURATION), remainder);
            return new SpiritRelease(DAILY[realm] * p.optInt("spiritPct"), 100 * DAY, remainder);
        }

        long numerator(long time) { return amount * time + remainder; }
    }

    /** 一次只结算同一境阶和阵级；切换时先把旧区间结清。 */
    private record Practice(long daily, long naturalCarry, long bonusRoom, long spiritMs, SpiritRelease spirit,
                            CultivationFormation.Window array, long arrayCarry) {
        Gains at(long time) {
            long natural = (daily * time + naturalCarry) / DAY;
            long formation = array.numerator(arrayCarry, daily, time) / (100 * DAY);
            long bonus = spiritMs == 0 ? 0 : Math.min(bonusRoom, spirit.numerator(Math.min(time, spiritMs)) / spirit.interval);
            return new Gains(natural, formation, bonus, time);
        }
    }

    /** 修满的最后一毫秒依次结算自然、阵法、药力。频繁读取和整段离线得到相同的三项收益。 */
    private static Gains gains(JSONObject p, long duration, long spiritMs, SpiritRelease release,
                               CultivationFormation.Window array) {
        int r = p.getInt("realm");
        long room = THRESHOLDS[r] - p.getLong("xp");
        if (room <= 0 || duration == 0) return new Gains(0, 0, 0, 0);
        Practice practice = new Practice(DAILY[r], p.optLong("naturalRemainder"), bonusRoom(p), spiritMs,
                release, array, p.optLong("formationRemainder"));
        Gains total = practice.at(duration);
        if (total.total() < room) return total;
        long lo = 0, hi = duration;
        while (lo < hi) {
            long mid = lo + (hi - lo) / 2;
            if (practice.at(mid).total() >= room) hi = mid;
            else lo = mid + 1;
        }
        Gains prior = practice.at(Math.max(0, lo - 1)), last = practice.at(lo);
        long natural = Math.min(room - prior.formation - prior.bonus, last.natural);
        long formation = Math.min(room - natural - prior.bonus, last.formation);
        return new Gains(natural, formation, Math.min(room - natural - formation, last.bonus), lo);
    }

    /** Time-only settlement is deterministic, including loot, when projected repeatedly from the same saved state. */
    public static JSONObject settle(JSONObject p, long now) {
        final long last = p.getLong("lastAt");
        final long elapsed = Math.min(DAY, Math.max(0, now - last));
        p.put("lastAt", Math.max(last, now));
        final int r = p.getInt("realm");
        final JSONObject result = new JSONObject().put("action", "settle").put("realm", r).put("elapsedMs",0)
                .put("naturalXp",0).put("bonusXp",0).put("formationXp",0);
        final boolean hunting = p.getBoolean("hunting");
        if (elapsed == 0 || !hunting && !p.optBoolean("meditating")) return result;
        final long activeSpirit = hunting ? Math.min(elapsed, p.optLong("spiritMs")) : 0;
        final SpiritRelease release = SpiritRelease.active(p);
        final CultivationFormation.Window array = CultivationFormation.window(p, last);
        final Gains gain = gains(p, elapsed, activeSpirit, release, array);
        long natural = DAILY[r] * elapsed + p.optLong("naturalRemainder");
        long arrayYield = array.numerator(p.optLong("formationRemainder"), DAILY[r], gain.elapsed);
        array.consume(p, gain.elapsed);
        p.put("xp", p.getLong("xp") + gain.total()).put("bonusUsed", p.getLong("bonusUsed") + gain.bonus)
                .put("naturalRemainder", natural % DAY);
        if (array.percent() > 0) p.put("formationRemainder", arrayYield % (100 * DAY));
        result.put("elapsedMs", elapsed).put("naturalXp", gain.natural).put("bonusXp", gain.bonus).put("formationXp", gain.formation);
        if (!hunting) return result;
        p.put("bonusRemainder", release.numerator(activeSpirit) % release.interval);
        final long activeTreasure = Math.min(elapsed, p.optLong("treasureMs"));
        final long remainder = p.optLong("lootMs");
        final int drops = (int)((remainder + elapsed) / HOUR);
        int vein = 0, extraDraws = 0;
        long ordinal = p.optLong("lootIndex");
        for (int i = 0; i < drops; i++) {
            // Separate seed per encounter so a previous buff cannot shift later encounter outcomes.
            final SplittableRandom rng = new SplittableRandom(p.getLong("lootSeed") + ++ordinal);
            if (rng.nextInt(100) < VEIN_CHANCE) vein++;
            if ((i + 1L) * HOUR - remainder <= activeTreasure && rng.nextInt(100) < treasureChance(p)) {
                extraDraws++;
            }
        }
        // Count completed effective hours; the existing loot clock owns the fractional hour across pauses and promotions.
        final int foodHours = p.optInt("foodProgressHours") + drops;
        final int food = foodHours / FOOD_HOURS;
        p.put("foodProgressHours", foodHours % FOOD_HOURS);
        p.put("spiritMs", p.optLong("spiritMs") - activeSpirit).put("treasureMs", p.optLong("treasureMs") - activeTreasure)
                .put("lootMs", (remainder + elapsed) % HOUR).put("lootIndex", ordinal);
        JSONObject trip = p.optJSONObject("expedition");
        int region = trip == null ? p.optInt("worldRegion", r) : trip.getInt("region");
        JSONObject regionalStock = material(p, region);
        long previous = regionalStock.getLong("reagentProgressMs");
        long next = previous + elapsed;
        int dew = (int)(next / (DEW_HOURS * HOUR) - previous / (DEW_HOURS * HOUR));
        int grit = (int)(next / (GRIT_HOURS * HOUR));
        regionalStock.put("reagentProgressMs", next % (GRIT_HOURS * HOUR));
        JSONObject reagents = new JSONObject();
        if (dew > 0) reagents.put("dew", dew);
        if (grit > 0) reagents.put("grit", grit);
        awardReagents(p, region, reagents);
        return result.put("encounters", drops).put("herbVeins", vein).put("extraDraws", extraDraws)
                .put("rewards", award(p, r, drops * HOURLY_HERB + VEIN_HERB * vein,
                        drops * HOURLY_BEAST + TREASURE_BEAST * extraDraws,
                        new int[]{drops * HOURLY_COMMON + vein * VEIN_COMMON,0,0,0}, (long)drops * stoneRate(r), food)
                        .put("reagentRealm", region).put("reagents", reagents));
    }

    private static int chance(int realm, int failures, int pillBonus) {
        if (realm == 0 || failures >= 3) return 100;
        return Math.min(95, BASE[realm] + 10 * failures + pillBonus);
    }

    private static int entryPotency(JSONObject p) {
        int grade = p.getInt("entryGrade");
        // 旧存档只记了品级，当时的神品加成是 8 个百分点；新关按服用快照计算。
        return grade < 0 ? 0 : p.optInt("entryPotency", grade == 4 ? 8 : Pill.entry.effects[grade]);
    }

    private static int chance(JSONObject p, int guardBonus) {
        return chance(p.getInt("realm"), p.optInt("failures"), entryPotency(p) + guardBonus);
    }

    private static String failedTrialMessage(int nextChance) {
        return "渡劫未过，修为已保留。" + (nextChance == 100
                ? "调息结束后，第四次渡劫必成（100%），护劫丹会保留。"
                : "调息结束后，下次不用护劫丹的成功率为 " + nextChance + "%。");
    }

    private static int entryGain(int realm, int failures, int potency) {
        return chance(realm, failures, potency) - chance(realm, failures, 0);
    }

    private static JSONObject trial(JSONObject p) {
        int r = p.getInt("realm");
        final int unguardedChance = chance(p, 0);
        final JSONArray options = new JSONArray();
        for (Pill pill : List.of(Pill.guard, Pill.violet)) {
            for (int grade = 0; grade < pill.effects.length; grade++) {
                int bonus = pill.effects[grade];
                int guardedChance = chance(p, bonus);
                options.put(new JSONObject().put("guard", pill.name()).put("grade", grade).put("bonus", bonus)
                        .put("chance", guardedChance).put("consumes", guardedChance > unguardedChance)
                        .put("quantity", quantity(p, r, pill, grade)));
            }
        }
        return new JSONObject().put("target", r == 8 ? "飞升" : REALMS[r + 1]).put("base", BASE[r])
                .put("entryBonus", entryGain(r, p.optInt("failures"), entryPotency(p))).put("failBonus", 10 * p.optInt("failures")).put("failures", p.optInt("failures"))
                .put("guaranteed", unguardedChance == 100).put("chance", unguardedChance).put("opened", p.getInt("entryGrade") >= 0)
                .put("readyAt", p.optLong("readyAt")).put("options", options);
    }

    public static JSONObject view(JSONObject p, long now) {
        int r = p.getInt("realm");
        long xp = p.getLong("xp");
        final boolean ascended = p.getBoolean("ascended");
        final long daily = ascended ? 0 : DAILY[r];
        final JSONArray inventory = new JSONArray(), previews = new JSONArray();
        for (int tier = 0; tier <= r; tier++) {
            for (Pill pill : Pill.values()) {
                for (int grade = 0; grade < pill.effects.length; grade++) {
                    final long held = quantity(p, tier, pill, grade);
                    if (held > 0) inventory.put(new JSONObject().put("realm", tier).put("pill", pill.name())
                            .put("grade", grade).put("quantity", held));
                    if (tier == r) previews.put(preview(p, pill, grade, now));
                }
            }
        }
        return new JSONObject().put("realm", r).put("realmName", ascended ? "飞升" : REALMS[r])
                .put("realmHistory", realmHistory(p))
                .put("stage", stage(r, xp)).put("stageName", ascended ? "已飞升" : stageName(r, xp))
                .put("xp", xp).put("threshold", THRESHOLDS[r]).put("daily", daily).put("ascended", ascended)
                .put("bonusUsed", p.getLong("bonusUsed")).put("bonusLimit", THRESHOLDS[r] * 3 / 100)
                .put("stones", p.getLong("stones")).put("hp", p.getInt("hp")).put("maxHp", p.getInt("maxHp"))
                .put("formation", CultivationFormation.view(p, now, daily)).put("path", CultivationPath.view(p))
                .put("hunting", p.getBoolean("hunting")).put("expedition", CultivationExpedition.view(p))
                .put("inventory", inventory).put("materials", p.getJSONArray("materials"))
                .put("food", p.getLong("food")).put("rubbings", p.getJSONArray("rubbings"))
                .put("trial", trial(p)).put("previews", previews)
                .put("buffs", new JSONObject().put("spiritMs", p.optLong("spiritMs")).put("treasureMs", p.optLong("treasureMs"))
                        .put("spiritDurationMs", p.optLong("spiritMs") > 0 ? p.optLong("spiritDurationMs", SPIRIT_DURATION) : 0)
                        .put("wardPercent", p.optInt("wardPercent")).put("forageHerb", p.optInt("forageHerb"))
                        .put("spiritRealmPercent", p.optLong("spiritMs") == 0 ? 0 : p.optInt("spiritRealmBps") / 100.0)
                        .put("spiritPct", p.optLong("spiritMs") == 0 ? 0 : p.optInt("spiritPct")).put("treasurePct", p.optLong("treasureMs") == 0 ? 0 : p.getInt("treasurePct")))
                .put("autoheal", new JSONObject().put("grade", p.getInt("autoGrade")).put("threshold", p.getInt("autoThreshold")));
    }

    private static int lastReachedRealm(JSONObject player) {
        return player.getBoolean("ascended") ? REALMS.length : player.getInt("realm");
    }

    static void restoreRealmDates(JSONObject player) {
        if (!player.has("realmReachedAt")) player.put("realmReachedAt", new JSONArray());
        final JSONArray dates = player.getJSONArray("realmReachedAt");
        // 老节点可能只写了近期记录。只从成功突破的原回执恢复到达日期。
        for (Object entry : player.getJSONArray("recent")) {
            final JSONObject log = (JSONObject) entry;
            if (!"breakthrough".equals(log.optString("action"))) continue;
            final JSONObject result = log.getJSONObject("result");
            if (!Boolean.TRUE.equals(result.opt("success")) || !result.has("realm")) continue;
            final int from = result.getInt("realm");
            if (from >= 0 && from < lastReachedRealm(player) && dates.isNull(from + 1)) {
                dates.put(from + 1, log.getLong("at"));
            }
        }
    }

    private static JSONArray realmHistory(JSONObject player) {
        final JSONArray dates = player.getJSONArray("realmReachedAt");
        final JSONArray history = new JSONArray();
        for (int realm = 0; realm <= lastReachedRealm(player); realm++) {
            history.put(new JSONObject().put("realm", realm)
                    .put("reachedAt", dates.isNull(realm) ? JSONObject.NULL : dates.getLong(realm)));
        }
        return history;
    }

    private static String shareOfRealm(int realm, long xp) {
        final long basisPoints = xp * 10_000 / THRESHOLDS[realm];
        if (xp > 0 && basisPoints == 0) return "不足 0.01%";
        return BigDecimal.valueOf(basisPoints, 2).stripTrailingZeros().toPlainString() + "%";
    }

    private static String qiDetail(int realm, long given) {
        return "立即增加修为（占本境门槛 " + shareOfRealm(realm, given) + "）";
    }

    private static long spiritDuration(int grade) {
        return grade == 4 ? DIVINE_SPIRIT_DURATION : SPIRIT_DURATION;
    }

    private static String spiritPeriod(long duration) {
        return duration == DIVINE_SPIRIT_DURATION ? "六个有效巡猎小时" : "八个有效巡猎小时";
    }

    private static String spiritDetail(int realm, long projected, long duration) {
        return "随" + spiritPeriod(duration) + "逐步增加修为，预计占本境门槛 " + shareOfRealm(realm, projected);
    }

    private static String barrierDetail(int realm, String target, long extra) {
        return "升至" + target + "，额外修为占本境门槛 " + shareOfRealm(realm, extra);
    }

    private static String entryDetail(int realm, long actual) {
        if (realm == 0) return "消耗一枚筑基丹开启突破。首次筑基成功率固定为 100%，下品即可，各品质实际增加 0 个百分点。";
        return "消耗一枚" + ENTRIES[realm] + "开启突破，本次成功率实际增加 " + actual + " 个百分点。";
    }

    /** Older log entries and idempotency receipts store the original display text alongside the settled amounts. */
    static JSONObject presentReceipt(JSONObject receipt) {
        if ("explore".equals(receipt.optString("action"))) {
            JSONObject page = receipt.optJSONObject("grove");
            if (page != null && !page.has("region")) page.put("region", 0);
        }
        if ("breakthrough".equals(receipt.optString("action")) && receipt.has("entryBonus") && receipt.has("failBonus")) {
            // Older receipts contain the locked potency. Resolve its contribution using that attempt's failures.
            final int realm = receipt.getInt("realm");
            final int failures = receipt.getInt("failBonus") / 10;
            final int entry = receipt.getInt("entryBonus");
            receipt.put("entryBonus", entryGain(realm, failures, entry));
            if (!receipt.optBoolean("success", true)
                    && "渡劫未过，修为已保留，下次成功率增加 10 个百分点".equals(receipt.optString("message"))) {
                receipt.put("message", failedTrialMessage(chance(realm, failures + 1, entry)));
            }
        }
        if (!"use".equals(receipt.optString("action"))) return receipt;
        final int realm = receipt.getInt("realm");
        switch (receipt.getString("pill")) {
            case "qi" -> receipt.put("message", qiDetail(realm, receipt.getLong("actual")));
            case "spirit" -> {
                long projected = receipt.getLong("projectedBonusXp");
                String message = receipt.has("realmPercent") ? spiritDetail(realm, projected, receipt.optLong("durationMs", SPIRIT_DURATION))
                        : "修炼速度 +" + receipt.getInt("percent") + "%，八个有效巡猎小时预计额外修为占本境门槛 " + shareOfRealm(realm, projected);
                receipt.put("message", message);
            }
            case "entry" -> {
                if (realm == 0) receipt.put("actual", 0).put("message", entryDetail(realm, 0));
            }
            case "barrier" -> {
                // The previous receipt recorded the destination only in its message. Match the exact old
                // template against valid stage names for that realm, without inferring a stage from today's XP.
                final String message = receipt.getString("message");
                final long extra = receipt.getLong("bonusXpGranted");
                for (int i = 1; i < stages(realm); i++) {
                    final String target = stageName(realm, Math.ceilDiv(i * THRESHOLDS[realm], stages(realm)));
                    if (message.equals("升至" + target + "，另加 " + extra + " 修为")) {
                        receipt.put("message", barrierDetail(realm, target, extra));
                        break;
                    }
                }
            }
            default -> { }
        }
        return receipt;
    }

    private static JSONObject preview(JSONObject p, Pill pill, int grade, long now) {
        final int r = p.getInt("realm"), effect = pill.effects[grade];
        final long xp = p.getLong("xp"), cap = THRESHOLDS[r], remaining = cap - xp;
        long actual = effect;
        String unit, reason = "", detail;
        switch (pill) {
            case qi -> {
                unit = "修为";
                actual = Math.min(Math.min(cap * effect / 10000, bonusRoom(p)), remaining);
                if (actual == 0) reason = "本境修为已满或丹药额度已用完";
                detail = qiDetail(r, actual);
            }
            case spirit -> {
                unit = "修为";
                long duration = spiritDuration(grade);
                actual = gains(p, duration, duration, SpiritRelease.ofRealm(r, effect, duration, 0),
                        CultivationFormation.window(p, Math.max(now, p.getLong("lastAt")))).bonus;
                if (p.optLong("spiritMs") > 0) reason = "已有聚灵丹生效";
                else if (actual == 0) reason = "本境已无可获得的额外修为";
                detail = spiritDetail(r, actual, duration);
            }
            case barrier -> {
                unit = "修为";
                final long next = nextStage(r, xp);
                final long extra = Math.min(Math.min(cap * effect / 10000, bonusRoom(p)), cap - next);
                actual = next - xp + extra;
                if (p.optBoolean("barrierUsed")) reason = "本境已经服用过破障丹";
                else if (stage(r, xp) == stages(r)) reason = "已经进入本境最后一重";
                if (!reason.isEmpty()) actual = 0;
                detail = reason.isEmpty() ? barrierDetail(r, stageName(r, next), extra) : reason;
            }
            case entry -> {
                unit = "百分点";
                if (p.getBoolean("ascended")) reason = "已经飞升";
                else if (p.getInt("entryGrade") >= 0) reason = "本关已经开启";
                actual = reason.isEmpty() ? entryGain(r, p.optInt("failures"), effect) : 0;
                detail = reason.isEmpty() ? entryDetail(r, actual) : reason;
                if (reason.isEmpty() && xp < cap) reason = "修为尚未达到本境大圆满";
            }
            case guard, violet -> {
                unit = "百分点";
                actual = chance(p, effect) - chance(p, 0);
                reason = "在渡劫时选择，护劫丹每次限一枚";
                detail = "本次概率 " + chance(p, effect) + "%（实际提高 " + actual + " 个百分点）";
            }
            case recovery -> {
                unit = "毫秒";
                final long wait = Math.max(0, p.optLong("readyAt") - now);
                actual = wait * effect / 100;
                if (wait == 0 || actual == 0) reason = "当前无需调息";
                else if (p.optBoolean("recoveryUsed")) reason = "本次调息已经服过归元丹";
                detail = "将剩余调息缩短 " + actual / 1000 + " 秒";
            }
            case heal, mend -> {
                unit = "气血";
                actual = Math.min(p.getInt("maxHp") * (long)effect / 100, p.getInt("maxHp") - p.getInt("hp"));
                boolean inBattle = !p.optString("battleId").isEmpty() && p.optLong("battleUntil") > now;
                if (p.getInt("hp") == 0) reason = "当前正在休整";
                else if (pill == Pill.mend && inBattle) reason = "请在脱战后服用养元丹";
                else if (pill == Pill.heal && !inBattle) reason = "当前没有进行中的战斗";
                else if (pill == Pill.heal && healed(p)) reason = "本场已经服过回春丹";
                else if (actual == 0) reason = "气血已满";
                if (pill == Pill.mend && !reason.isEmpty()) actual = 0;
                detail = "可恢复 " + actual + " 气血";
            }
            case ward, forage -> {
                boolean ward = pill == Pill.ward;
                unit = ward ? "%" : "份";
                if (p.optInt(ward ? "wardPercent" : "forageHerb") > 0) reason = "已有" + pill.label + "生效";
                if (!reason.isEmpty()) actual = 0;
                detail = ward ? "下次本境首领反击减伤 " + effect + "%" : "下次本境有奖奇遇额外获得 " + effect + " 份灵植";
            }
            case treasure -> {
                unit = "%";
                if (p.optLong("treasureMs") > 0) reason = "已有寻珍丹生效";
                detail = "四个巡猎小时内，普通魔兽材料结算有 " + effect + "% 概率额外获得三份本图兽材";
            }
            default -> throw new IllegalStateException();
        }
        if (reason.isEmpty() && quantity(p, r, pill, grade) == 0) reason = "背包中没有这颗丹药";
        return new JSONObject().put("pill", pill.name()).put("grade", grade).put("actual", actual).put("unit", unit)
                .put("usable", reason.isEmpty()).put("reason", reason).put("detail", detail);
    }

    private static String effectLabel(Pill pill, int grade) {
        final int effect = pill.effects[grade];
        final String percent = BigDecimal.valueOf(effect, 2).stripTrailingZeros().toPlainString() + "%";
        return switch (pill) {
            case qi -> "增加本境门槛的 " + percent + " 修为";
            case spirit -> spiritPeriod(spiritDuration(grade)) + "合计增加本境门槛的 " + percent + " 修为";
            case barrier -> effect == 0 ? "直升一小层" : "直升一小层，额外修为占本境门槛 " + percent;
            case entry -> effect == 0 ? "开启大突破" : "开启大突破，成功率最多增加 " + effect + " 个百分点";
            case guard, violet -> "本次成功率 +" + effect + " 个百分点";
            case recovery -> "缩短 " + effect + "% 剩余调息";
            case ward -> "下次本境首领反击减伤 " + effect + "%";
            case forage -> "下次本境有奖奇遇多采 " + effect + " 份灵植";
            case heal, mend -> "恢复 " + effect + "% 最大气血";
            case treasure -> effect + "% 额外抽取率，持续 4 个巡猎小时";
        };
    }

    public static JSONObject command(JSONObject p, String action, JSONObject input, long now) {
        return command(p, action, input, now, RANDOM);
    }

    static JSONObject command(JSONObject p, String action, JSONObject input, long now, RandomGenerator rng) {
        final int r = p.getInt("realm");
        if (input.has("realm") && !"rubbing".equals(action) && !"artifact-convert".equals(action)) require(integer(input, "realm", 0, 8) == r, "适用境界已变化，请重新查看");
        final JSONObject receipt = switch (action) {
            case "path-discipline", "path-oath", "path-refine" -> CultivationPath.command(p, action, input);
            case "refine" -> refine(p, pill(input, "pill"), integer(input, "grade", 0, 3), input, rng);
            case "rubbing" -> rubbing(p, integer(input, "realm", 0, r), input.optString("ink"));
            case "artifact-convert" -> convert(p, integer(input, "realm", 0, r), pill(input, "pill"), integer(input, "grade", 2, 3), now);
            case "synthesize" -> synthesize(p, integer(input, "grade", 0, 2));
            case "recycle" -> recycle(p, input);
            case "use" -> use(p, pill(input, "pill"), integer(input, "grade", 0, GRADES.size() - 1), now);
            case "breakthrough" -> breakthrough(p, input, now, rng);
            case "autoheal" -> {
                final int threshold = integer(input, "threshold", 0, 99), grade = integer(input, "grade", 0, GRADES.size() - 1);
                p.put("autoThreshold", threshold).put("autoGrade", grade);
                yield new JSONObject().put("threshold", threshold).put("grade", grade)
                        .put("message", threshold == 0 ? "已关闭自动服用回春丹" : "已保存气血阈值和回春丹品质");
            }
            case "formation-upgrade" -> {
                if (input.has("ascended")) {
                    require(Boolean.valueOf(p.getBoolean("ascended")).equals(input.opt("ascended")),
                            "飞升状态已变化，请查看新的升阵收益并重新确认");
                }
                yield CultivationFormation.upgrade(p, integer(input, "level", 1, REALMS.length),
                        integer(input, "cost", 1, Integer.MAX_VALUE));
            }
            case "meditate" -> {
                require(input.opt("active") instanceof Boolean, "请选择是否打坐");
                yield CultivationFormation.meditate(p, input.getBoolean("active"));
            }
            case "hunt" -> {
                require(input.opt("active") instanceof Boolean, "请选择是否巡猎");
                final boolean active = input.getBoolean("active");
                CultivationFormation.setHunting(p, active);
                yield new JSONObject().put("active", active).put("message", active ? "已开始巡猎" : "已暂停巡猎");
            }
            default -> throw new IllegalArgumentException("未知修仙操作");
        };
        return receipt.put("action", action).put("realm", receipt.optInt("realm", r));
    }

    private static JSONObject refine(JSONObject p, Pill pill, int grade, JSONObject input, RandomGenerator rng) {
        final int r = p.getInt("realm");
        final JSONArray c = material(p, r).getJSONArray("catalysts");
        require(c.getLong(grade) > 0, "所选品质的同阶药引不足");
        Formula formula = pill.original;
        if (input.has("recipe")) {
            require("regional".equals(input.opt("recipe")), "丹方无效");
            formula = regional(pill);
            require(formula != null, "这颗丹药没有地方丹方");
        }
        JSONObject held = material(p, r).getJSONObject("reagents");
        JSONObject ingredients = formula.reagents();
        for (String key : ingredients.keySet()) require(held.getLong(key) >= ingredients.getInt(key), "同图专材不足");
        final JSONObject cost = spend(p, r, formula.herb, formula.beast, (long)formula.feeUnits * stoneRate(r))
                .put("catalystGrade", grade).put("catalystsUsed", 1).put("reagents", ingredients);
        for (String key : ingredients.keySet()) held.put(key, held.getLong(key) - ingredients.getInt(key));
        c.put(grade, c.getLong(grade) - 1);
        final int roll = rng.nextInt(100);
        int quality = 0, cumulative = ODDS[grade][0];
        while (roll >= cumulative) cumulative += ODDS[grade][++quality];
        changeStack(p, r, pill, quality, 1);
        final String name = pill == Pill.entry ? ENTRIES[r] : pill.label;
        return new JSONObject().put("pill", pill.name()).put("grade", quality).put("cost", cost).put("recipe", input.opt("recipe"))
                .put("quantity", 1).put("message", "炼成" + REALMS[r] + "阶·" + GRADES.get(quality) + name);
    }

    private static JSONObject convert(JSONObject p, int realm, Pill pill, int grade, long now) {
        require(CultivationArtifacts.owns(p, "bottle"), "尚未获得凝霞丹瓶");
        require(quantity(p, realm, pill, grade) > 0, "背包中没有这颗丹药");
        final int charges = grade == 2 ? 2 : 1;
        require(CultivationBottle.charges(p, now) >= charges, "瓶息不足");
        final JSONObject cost = spend(p, realm, 0, 0, (long) CultivationBottle.FEE_UNITS * stoneRate(realm));
        CultivationBottle.consume(p, now, charges);
        changeStack(p, realm, pill, grade, -1);
        changeStack(p, realm, pill, 4, 1);
        final String name = pill == Pill.entry ? ENTRIES[realm] : pill.label;
        return new JSONObject().put("pill", pill.name()).put("realm", realm).put("grade", 4).put("quantity", 1)
                .put("spentGrade", grade).put("chargesUsed", charges).put("cost", cost)
                .put("message", "点化出" + REALMS[realm] + "阶·神品" + name);
    }

    private static JSONObject rubbing(JSONObject p, int realm, String ink) {
        require("plain".equals(ink) || "color".equals(ink), "请选择素墨或彩墨");
        final JSONObject held = p.getJSONArray("rubbings").getJSONObject(realm);
        final long next = Math.addExact(held.getLong(ink), 1);
        final JSONArray catalysts = material(p, realm).getJSONArray("catalysts");
        require(catalysts.getLong(0) >= RUB_CATALYSTS, "拓印需要同阶普通药引十二份");
        final long fee = (long)("plain".equals(ink) ? PLAIN_FEE : COLOR_FEE) * stoneRate(realm);
        final JSONObject cost = spend(p, realm, RUB_HERB, RUB_BEAST, fee)
                .put("catalystGrade", 0).put("catalystsUsed", RUB_CATALYSTS);
        catalysts.put(0, catalysts.getLong(0) - RUB_CATALYSTS);
        held.put(ink, next);
        return new JSONObject().put("realm", realm).put("ink", ink).put("quantity", 1).put("cost", cost)
                .put("message", "已收藏" + mapName(realm) + ("plain".equals(ink) ? "素墨" : "彩墨") + "图录拓印");
    }

    private static JSONObject synthesize(JSONObject p, int grade) {
        final JSONArray c = material(p, p.getInt("realm")).getJSONArray("catalysts");
        require(c.getLong(grade) >= 4, "合成需要四份同阶同品质药引");
        c.put(grade, c.getLong(grade) - 4).put(grade + 1, c.getLong(grade + 1) + 1);
        return new JSONObject().put("grade", grade + 1).put("quantity", 1).put("spentGrade", grade)
                .put("spentQuantity", 4).put("message", "四份药引已合成为一份更高品质的药引");
    }

    static int recycleFee(int fee, int grade) {
        return grade >= 0 && grade < RECYCLE_FEE_PERCENT.length ? fee * RECYCLE_FEE_PERCENT[grade] / 100 : 0;
    }

    private static int recyclePrice(int realm, String item, Pill pill, int grade) {
        final int rate = stoneRate(realm);
        if (pill != null) {
            final Formula variant = regional(pill);
            final int fee = variant == null ? pill.original.feeUnits : Math.min(pill.original.feeUnits, variant.feeUnits);
            return recycleFee(rate * fee, grade);
        }
        return switch (item) {
            case "herb", "legacy" -> rate * 2 / 100;
            case "beast", "dew" -> rate * 4 / 100;
            case "catalyst" -> rate * (4 << grade) / 100;
            default -> throw ApiV3WriteInputs.invalid();
        };
    }

    private static JSONObject recyclingCatalog() {
        final JSONArray realms = new JSONArray();
        for (int realm = 0; realm < REALMS.length; realm++) {
            final var prices = new JSONObject();
            for (String item : List.of("herb", "legacy", "beast", "dew", "catalyst")) {
                final var grades = new JSONArray();
                for (int grade = 0; grade < (item.equals("catalyst") ? ODDS.length : 1); grade++) {
                    grades.put(recyclePrice(realm, item, null, grade));
                }
                prices.put(item, grades);
            }
            for (Pill pill : Pill.values()) {
                final var grades = new JSONArray();
                for (int grade = 0; grade < RECYCLE_FEE_PERCENT.length; grade++) {
                    grades.put(recyclePrice(realm, pill.name(), pill, grade));
                }
                prices.put(pill.name(), grades);
            }
            realms.put(new JSONObject().put("realm", realm).put("prices", prices));
        }
        return new JSONObject().put("maxGroups", RECYCLE_GROUPS).put("maxQuantity", RECYCLE_QUANTITY)
                .put("realms", realms).put("equipment", true);
    }

    private record RecycleItem(int realm, String item, int grade, Pill pill, int count) {
        String stockField() { return item.equals("legacy") ? "legacyMain" : item; }

        long quantityIn(JSONObject player) {
            if (pill != null) return quantity(player, realm, pill, grade);
            final var stock = material(player, realm);
            return switch (item) {
                case "catalyst" -> stock.getJSONArray("catalysts").getLong(grade);
                case "dew" -> stock.getJSONObject("reagents").getLong(item);
                default -> stock.getLong(stockField());
            };
        }

        void deduct(JSONObject player) {
            if (pill != null) {
                changeStack(player, realm, pill, grade, -count);
                return;
            }
            final long remaining = quantityIn(player) - count;
            final var stock = material(player, realm);
            switch (item) {
                case "catalyst" -> stock.getJSONArray("catalysts").put(grade, remaining);
                case "dew" -> stock.getJSONObject("reagents").put(item, remaining);
                default -> stock.put(stockField(), remaining);
            }
        }
    }

    private static JSONObject recycle(JSONObject player, JSONObject input) {
        final var selected = input.optJSONArray("items");
        if (!input.keySet().equals(Set.of("items", "stones")) || selected == null || selected.length() == 0
                || selected.length() > RECYCLE_GROUPS || !(input.opt("stones") instanceof Number confirmed)) {
            throw ApiV3WriteInputs.invalid();
        }
        final var stocks = new ArrayList<RecycleItem>();
        final var seen = new HashSet<String>();
        final var equipment = new ArrayList<JSONObject>();
        final var receipt = new JSONArray();
        long total = 0;
        for (Object value : selected) {
            if (!(value instanceof JSONObject row)) throw ApiV3WriteInputs.invalid();
            if (row.keySet().equals(Set.of("instanceId"))) {
                final String id = ApiV3WriteInputs.string(row, "instanceId", 32, false);
                if (!id.matches("[a-z][a-z0-9-]{0,31}") || !seen.add("gear/" + id)) throw ApiV3WriteInputs.invalid();
                final JSONObject line = CultivationEquipment.quoteRecycling(player, id);
                equipment.add(line);
                total += line.getLong("stones");
                receipt.put(line);
                continue;
            }
            if (!row.keySet().equals(Set.of("realm", "item", "grade", "quantity"))) {
                throw ApiV3WriteInputs.invalid();
            }
            final String item = ApiV3WriteInputs.string(row, "item", 16, false);
            final Pill pill = switch (item) {
                case "herb", "legacy", "beast", "dew", "catalyst" -> null;
                default -> pill(row, "item");
            };
            final int realm = ApiV3WriteInputs.integer(row, "realm", -1, 0, REALMS.length - 1);
            final int grade = ApiV3WriteInputs.integer(row, "grade", -1, 0, pill != null || item.equals("catalyst") ? 3 : 0);
            final int count = ApiV3WriteInputs.integer(row, "quantity", -1, 1, RECYCLE_QUANTITY);
            if (!seen.add(realm + "/" + item + "/" + grade)) throw ApiV3WriteInputs.invalid();
            require(realm < player.getInt("realm"), "只可回收已经跨过的境阶物品");
            final var stock = new RecycleItem(realm, item, grade, pill, count);
            require(stock.quantityIn(player) >= count, "回收库存已变化，请重新选择数量");
            final long stones = (long) count * recyclePrice(realm, item, pill, grade);
            total += stones;
            stocks.add(stock);
            receipt.put(new JSONObject(row.toString()).put("stones", stones));
        }
        require(new BigDecimal(confirmed.toString()).compareTo(BigDecimal.valueOf(total)) == 0, "回收报价已变化，请重新确认");
        final long balance = Math.addExact(player.getLong("stones"), total);
        for (RecycleItem stock : stocks) stock.deduct(player);
        for (JSONObject line : equipment) CultivationEquipment.removeRecycled(player, line.getString("instanceId"), line.getString("item"));
        player.put("stones", balance);
        return new JSONObject().put("items", receipt).put("stones", total)
                .put("message", "已回收 " + selected.length() + " 组物品，获得 " + total + " 灵石");
    }

    private static JSONObject use(JSONObject p, Pill pill, int grade, long now) {
        final int r = p.getInt("realm"), effect = pill.effects[grade];
        final JSONObject preview = preview(p, pill, grade, now);
        require(preview.getBoolean("usable"), preview.getString("reason"));
        final long actual = preview.getLong("actual");
        final long beforeXp = p.getLong("xp"), beforeBonus = p.getLong("bonusUsed");
        final JSONObject receipt = new JSONObject().put("pill", pill.name()).put("grade", grade);
        changeStack(p, r, pill, grade, -1);
        switch (pill) {
            case qi -> creditBonus(p, actual);
            case spirit -> {
                long duration = spiritDuration(grade);
                p.put("spiritMs", duration).put("spiritDurationMs", duration).put("spiritRealmBps", effect).put("bonusRemainder", 0);
                p.remove("spiritPct");
                receipt.put("durationMs", duration).put("realmPercent", effect / 100.0).put("projectedBonusXp", actual);
            }
            case barrier -> {
                p.put("xp", nextStage(r, p.getLong("xp"))).put("barrierUsed", true);
                creditBonus(p, THRESHOLDS[r] * effect / 10000);
            }
            case entry -> p.put("entryGrade", grade).put("entryPotency", effect);
            case recovery -> p.put("readyAt", p.getLong("readyAt") - actual).put("recoveryUsed", true);
            case heal -> applyHeal(p, actual);
            case mend -> p.put("hp", Math.toIntExact(p.getInt("hp") + actual));
            case ward -> p.put("wardPercent", effect);
            case forage -> p.put("forageHerb", effect);
            case treasure -> {
                p.put("treasureMs", 4 * HOUR).put("treasurePct", effect);
                receipt.put("durationMs", 4 * HOUR).put("percent", effect);
            }
            default -> throw new IllegalStateException();
        }
        return receipt.put("xpGranted", p.getLong("xp") - beforeXp).put("bonusXpGranted", p.getLong("bonusUsed") - beforeBonus)
                .put("actual", actual).put("unit", preview.getString("unit"))
                .put("message", preview.getString("detail"));
    }

    private static JSONObject breakthrough(JSONObject p, JSONObject input, long now, RandomGenerator rng) {
        final int r = p.getInt("realm");
        require(!p.getBoolean("ascended") && p.getLong("xp") == THRESHOLDS[r], "请先修至本境大圆满");
        require(p.getInt("entryGrade") >= 0, "请先服用" + ENTRIES[r] + "开启突破");
        require(p.optLong("readyAt") <= now, "调息尚未结束");
        final Pill guard = input.has("guard") ? pill(input, "guard") : null;
        require(guard == null || guard == Pill.guard || guard == Pill.violet, "请选择有效的护劫丹");
        require(guard != null || !input.has("grade"), "须指定护劫丹种类");
        final int grade = guard == null ? 0 : integer(input, "grade", 0, GRADES.size() - 1);
        final int guardBonus = guard == null ? 0 : guard.effects[grade];
        final int chance = chance(p, guardBonus);
        final boolean consumes = guard != null && chance > chance(p, 0);
        if (consumes) changeStack(p, r, guard, grade, -1);
        final boolean success = chance == 100 || rng.nextInt(100) < chance;
        final JSONObject receipt = new JSONObject().put("success", success).put("chance", chance).put("base", BASE[r])
                .put("entryBonus", entryGain(r, p.optInt("failures"), entryPotency(p))).put("failBonus", p.optInt("failures") * 10)
                .put("guardBonus", consumes ? guardBonus : 0).put("consumedGuard", consumes);
        if (guard != null) receipt.put("guard", guard.name()).put("grade", grade);
        if (!success) {
            final long readyAt = now + (r < 6 ? 6 : 12) * HOUR;
            p.put("failures", p.optInt("failures") + 1).put("readyAt", readyAt).put("recoveryUsed", false);
            return receipt.put("readyAt", readyAt).put("message", failedTrialMessage(chance(p, 0)));
        }
        p.put("failures", 0).put("entryGrade", -1).put("readyAt", 0).put("recoveryUsed", false);
        p.remove("entryPotency");
        p.getJSONArray("realmReachedAt").put(r + 1, now);
        p.remove("wardPercent");
        p.remove("forageHerb");
        // 按本境门槛折算的余效只归服用境界；旧加速丹和寻珍丹沿用原来的有效时间。
        if (p.has("spiritRealmBps")) {
            p.remove("spiritRealmBps");
            p.remove("spiritDurationMs");
            p.put("spiritMs", 0).put("bonusRemainder", 0);
        }
        if (r == REALMS.length - 1) {
            p.put("ascended", true);
            return receipt.put("message", "天门已开，飞升成功");
        }
        p.put("realm", r + 1).put("xp", 0).put("bonusUsed", 0).put("naturalRemainder", 0).put("bonusRemainder", 0)
                .put("formationRemainder", 0).put("barrierUsed", false);
        endBattle(p);
        final int maxHp = 1000 * (r + 2);
        p.put("hp", maxHp).put("maxHp", maxHp);
        return receipt.put("message", "突破成功，已进入" + REALMS[r + 1]);
    }

    public static void beginBattle(JSONObject p, String battleId, long validUntil) {
        require(battleId != null && !battleId.isEmpty() && battleId.lastIndexOf(':') > 0, "战斗编号无效");
        p.put("battleId", battleId).put("battleUntil", validUntil);
    }

    public static void endBattle(JSONObject p) {
        p.remove("battleId");
        p.remove("battleUntil");
        p.remove("worldFight");
    }

    private static boolean healed(JSONObject p) {
        final String id = p.optString("battleId");
        final JSONObject last = p.optJSONObject("healedBattles");
        return last != null && !id.isEmpty() && id.equals(last.optString(id.substring(0, id.lastIndexOf(':'))));
    }

    private static void applyHeal(JSONObject p, long amount) {
        JSONObject last = p.optJSONObject("healedBattles");
        if (last == null) p.put("healedBattles", last = new JSONObject());
        final String id = p.getString("battleId");
        last.put(id.substring(0, id.lastIndexOf(':')), id);
        p.put("hp", Math.toIntExact(p.getInt("hp") + amount));
    }

    public static JSONObject takeDamage(JSONObject p, int amount) {
        return takeDamage(p, amount, true);
    }

    static JSONObject takeDamage(JSONObject p, int amount, boolean allowAutoHeal) {
        require(amount >= 0 && !p.optString("battleId").isEmpty(), "没有进行中的战斗");
        final int damage = Math.min(amount, p.getInt("hp"));
        final int hp = p.getInt("hp") - damage;
        p.put("hp", hp);
        int healed = 0;
        final int grade = p.getInt("autoGrade"), r = p.getInt("realm"), max = p.getInt("maxHp");
        if (allowAutoHeal && hp > 0 && hp < max && hp * 100L <= max * (long)p.getInt("autoThreshold")
                && !healed(p) && quantity(p, r, Pill.heal, grade) > 0) {
            healed = Math.min(max - hp, max * Pill.heal.effects[grade] / 100);
            changeStack(p, r, Pill.heal, grade, -1);
            applyHeal(p, healed);
        }
        return new JSONObject().put("damage", damage).put("healed", healed).put("grade", grade).put("hp", p.getInt("hp"));
    }

    private static Pill pill(JSONObject input, String key) {
        try {
            return Pill.valueOf(input.optString(key));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("丹药种类无效");
        }
    }

    private static int integer(JSONObject input, String key, int min, int max) {
        final Object raw = input.opt(key);
        require(raw instanceof Number, "缺少有效的 " + key);
        final int value;
        try {
            value = new java.math.BigDecimal(raw.toString()).intValueExact();
        } catch (ArithmeticException | NumberFormatException invalid) {
            throw new IllegalArgumentException(key + " 必须是整数");
        }
        require(value >= min && value <= max, key + " 超出范围");
        return value;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
