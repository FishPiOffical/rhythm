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
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.repository.FarmRepository;
import org.b3log.symphony.repository.FollowRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

import static org.b3log.symphony.service.FarmRules.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 农场独立于灵圃和宠物存档。查看不会开户、扣费或收获，只有主动操作才会写入。 */
@Service
public class FarmService {
    @Inject private TownTransactions transactions;
    @Inject private GameWalletService wallet;
    @Inject private FarmRepository farms;
    @Inject private FollowRepository follows;
    @Inject private UserRepository users;

    private static final int PAGE_SIZE = 12;

    record Farm(String owner, JSONObject data, boolean visitable) {
        int revision() { return data.getInt("revision"); }
        boolean opened() { return revision() > 0; }
        void expect(JSONObject input) {
            if (integer(input, "revision", -1, 0, Integer.MAX_VALUE) != revision())
                throw changed("农场已有变化，请刷新后再操作");
        }
    }

    Farm load(String actor, long now, boolean lock) throws RepositoryException {
        final var rows = farms.select("SELECT visitable,stateJson FROM `" + farms.getName()
                + "` WHERE oId=?" + (lock ? " FOR UPDATE" : ""), actor);
        if (rows.isEmpty()) return new Farm(actor, initial(now), false);
        final var row = rows.getFirst();
        var data = new JSONObject(row.getString("stateJson"));
        if (data.getInt("revision") <= 0) throw new IllegalStateException("农场存档版本异常");
        FarmCatalog.prepare(data);
        advance(data, now);
        FarmPuzzles.resume(data);
        return new Farm(actor, data, row.getInt("visitable") == 1);
    }

    void save(Farm farm, long now) throws RepositoryException {
        if (!farms.hasTransactionBegun()) throw new IllegalStateException("农场写入需要账号事务");
        boolean existed = farm.opened();
        var data = farm.data.put("revision", Math.incrementExact(farm.revision())).put("updatedAt", now);
        var row = new JSONObject().put("oId", farm.owner).put("visitable", farm.visitable ? 1 : 0)
                .put("stateJson", data.toString());
        if (existed) farms.update(farm.owner, row, "stateJson", "visitable");
        else farms.add(row);
    }

    public JSONObject state(JSONObject identity) throws Exception {
        return transactions.read(identity, (actor, now) -> {
            final Farm farm = load(actor, now, false);
            Long balance = wallet.balance(actor);
            if (farm.opened() && balance == null) throw new IllegalStateException("缺少农场钱包");
            return view(farm, balance, now);
        });
    }

    private JSONObject view(Farm farm, Long balance, long now) throws RepositoryException {
        final JSONObject data = farm.data;
        final var today = GardenWalletService.date(now);
        final int level = level(data);
        final var crops = new JSONArray();
        for (Crop crop : CROPS) crops.put(crop.view(today, data));
        final var tiers = new JSONArray();
        for (Tier t : TIERS) tiers.put(t.view());
        return new JSONObject().put("revision", farm.revision()).put("balance", balance == null ? JSONObject.NULL : balance)
                .put("serverNow", now).put("nextDay", GardenWalletService.start(today.plusDays(1)))
                .put("season", season(today)).put("weather", weather(today)).put("tomorrow", weather(today.plusDays(1)))
                .put("level", level).put("xp", data.getInt("xp")).put("startXp", threshold(level))
                .put("nextXp", level < MAX_LEVEL ? threshold(level + 1) : JSONObject.NULL)
                .put("crops", crops).put("tiers", tiers).put("beds", data.getJSONArray("beds"))
                .put("visitable", farm.visitable).put("helpCount", data.getInt("helpCount"))
                .put("fertilizer", data.getInt("fertilizer")).put("sales", data.getInt("sales"))
                .put("salesLimit", DAILY_SALES).put("waterPercent", waterPercent(data)).put("boostPercent", BOOST_PERCENT)
                .put("henReady", tier(data).plots() >= 16 && !today.toString().equals(data.getString("henDay")))
                .put("nursery", FarmBreeding.view(data, today))
                .put("mix", FarmPlanting.view(data)).put("trial", FarmTrial.view(data, true))
                .put("puzzles", FarmPuzzles.view(data)).put("tablePrep", HarvestTables.progress(data))
                .put("oldShop", FarmShop.view(data))
                .put("seedFair", FarmSeedFair.view(data, (owner, issue) -> published(farm.owner, owner, issue, false)))
                .put("relief", farm.opened() && relief(data, balance));
    }

    JSONObject pondDisplay(String actor) throws RepositoryException {
        var rows = farms.select("SELECT stateJson FROM `" + farms.getName() + "` WHERE oId=?", actor);
        var data = rows.isEmpty() ? new JSONObject() : new JSONObject(rows.getFirst().getString("stateJson"));
        return new JSONObject().put("supper", rows.isEmpty() ? JSONObject.NULL : FerrySupper.display(data))
                .put("craft", FarmWorkshop.display(data, "ferry"));
    }

    private static boolean relief(JSONObject data, long balance) {
        if (balance > 0) return false;
        for (Crop c : FarmCatalog.ALL) if (data.getJSONObject("seeds").getInt(c.id()) > 0) return false;
        var beds = data.getJSONArray("beds");
        for (int i = 0; i < beds.length(); i++) if (!beds.isNull(i)) return false;
        return used(data) == 0;
    }

    public JSONObject command(JSONObject identity, String action, String key, JSONObject input) throws Exception {
        return transactions.write(identity, "farm", action, key, input, (actor, now) -> {
            if (action.equals("help")) return helpFriend(actor, input, now);
            final Farm farm = load(actor, now, true);
            farm.expect(input);
            if (farm.opened() == action.equals("open")) throw changed("农场状态已变化，请刷新");
            final var data = farm.data;
            final String message = switch (action) {
                case "open" -> {
                    shape(input, "revision");
                    wallet.open(actor);
                    yield "开垦了 6 块地，种子和肥料已放好";
                }
                case "sow", "water", "fertilize", "harvest" -> tend(data, action, input, now);
                case "soil-upgrade" -> FarmSoil.improve(data, input);
                case "plot-sign" -> FarmSoil.sign(data, input);
                case "breed" -> FarmBreeding.sowLine(data, input, now);
                case "craft", "place-craft", "windmill" -> FarmWorkshop.apply(data, action, input);
                case "mix" -> FarmPlanting.mix(data, input, now);
                case "puzzle-solve", "puzzle-next" -> FarmPuzzles.practiceCommand(data, input, action.equals("puzzle-next"));
                case "puzzle-create" -> FarmPuzzles.create(data, input);
                case "puzzle-share", "puzzle-hide" -> FarmPuzzles.share(data, input, action.equals("puzzle-share"));
                case "puzzle-answer" -> answerChallenge(farm, input);
                case "seed-join", "seed-rotate", "seed-finish", "seed-leave" ->
                        FarmSeedFair.apply(action, input, data, now, (owner, issue) -> published(actor, owner, issue, true));
                case "shop-start", "shop-first", "shop-finish", "shop-leave" -> FarmShop.apply(action, input, data, now);
                case "trial-mark" -> FarmTrial.mark(data, input);
                case "plan-save", "plan-remove" -> FarmPlanting.plan(data, input, action.equals("plan-save"));
                case "supper-sow" -> FerrySupper.sow(data, input, now);
                case "supper-open", "supper-show", "supper-stop" -> FerrySupper.arrange(data, action, input);
                case "buy", "sell" -> trade(farm, action, input, now);
                case "expand" -> expand(farm, input, now);
                case "compost", "hens" -> compost(data, input, now, action.equals("hens"));
                case "visits" -> {
                    shape(input, "revision", "allow");
                    yield bool(input, "allow", false) ? "已允许互关好友照料田地" : "已关闭好友照料";
                }
                case "relief" -> {
                    shape(input, "revision");
                    if (!relief(data, wallet.balance(actor))) throw changed("还有可用的种子、作物或游园币");
                    changeStock(data.getJSONObject("seeds"), "scallion", 6);
                    yield "领到 6 份小葱种子";
                }
                default -> throw invalid();
            };
            save(action.equals("visits") ? new Farm(actor, data, input.getBoolean("allow")) : farm, now);
            return new JSONObject().put("message", message);
        });
    }

    private String trade(Farm farm, String action, JSONObject input, long now) throws RepositoryException {
        shape(input, "revision", "crop", "count", "price");
        final var crop = crop(string(input, "crop", 16, false));
        final int count = integer(input, "count", 0, 1, MAX_STOCK);
        final boolean buy = action.equals("buy");
        final int price = buy ? crop.buy() : crop.sell();
        final var data = farm.data;
        FarmCatalog.requireUnlocked(data, crop);
        if (price != integer(input, "price", 0, 1, 9999)) throw changed("单价已变化，请重新确认");
        int total = count * price;
        if (buy) changeStock(data.getJSONObject("seeds"), crop.id(), count);
        else {
            // 系统收购单独限额，不改变宠物兼职额度，也不进入原来的首赚奖励。
            useSales(data, total);
            changeStock(data.getJSONObject("stock"), crop.id(), -count);
        }
        wallet.change(farm.owner, buy ? -total : total, "farm-" + action, Ids.genTimeMillisId(), now);
        return buy ? "花费 " + total + " 游园币，买到 " + count + " 份" + crop.name() + "种子"
                : "卖出 " + count + " 份" + crop.name() + "，游园币 +" + total;
    }

    private String expand(Farm farm, JSONObject input, long now) throws RepositoryException {
        shape(input, "revision", "plots", "price");
        final var data = farm.data;
        int index = TIERS.indexOf(tier(data)) + 1;
        if (index >= TIERS.size()) throw changed("已经扩建到最大面积");
        final Tier next = TIERS.get(index);
        if (level(data) < next.level()) throw changed("农场等级不足");
        if (next.price() != integer(input, "price", 0, 1, 99999) || next.plots() != integer(input, "plots", 0, 1, 24))
            throw changed("扩建方案已变化，请重新确认");
        wallet.change(farm.owner, -next.price(), "farm-expand", Ids.genTimeMillisId(), now);
        final var beds = data.getJSONArray("beds");
        while (beds.length() < next.plots()) beds.put(JSONObject.NULL);
        advance(data, now);
        return "扩建到 " + next.plots() + " 块田，" + next.benefit();
    }

    private String compost(JSONObject data, JSONObject input, long now, boolean hens) {
        shape(input, "revision", "crop");
        final var crop = crop(string(input, "crop", 16, false));
        FarmCatalog.requireUnlocked(data, crop);
        if (hens) {
            String date = GardenWalletService.date(now).toString();
            if (tier(data).plots() < 16 || date.equals(data.getString("henDay"))) throw changed("今天鸡舍还不能再喂食");
            if (!List.of("wheat", "rice").contains(crop.id())) throw invalid();
            data.put("henDay", date);
        }
        changeStock(data.getJSONObject("stock"), crop.id(), hens ? -1 : -FEED_COST);
        changeStock(data, "fertilizer", hens ? 8 : FEED_YIELD);
        return hens ? "喂过小鸡，收到了 8 袋肥料" : "堆肥完成，收到了 " + FEED_YIELD + " 袋肥料";
    }

    private String mutualFarms(boolean lockFollows) {
        String lock = lockFollows ? " FOR UPDATE" : "";
        return " FROM `" + farms.getName() + "` a JOIN `" + users.getName()
                + "` u ON u.oId COLLATE utf8mb4_0900_ai_ci=a.oId WHERE u.userStatus=0"
                + " AND a.oId<>? AND EXISTS (SELECT 1 FROM `" + follows.getName()
                + "` f WHERE f.followerId=? AND f.followingType=0 AND f.followingId COLLATE utf8mb4_0900_ai_ci=a.oId" + lock + ")"
                + " AND EXISTS (SELECT 1 FROM `" + follows.getName()
                + "` g WHERE g.followingId=? AND g.followingType=0 AND g.followerId COLLATE utf8mb4_0900_ai_ci=a.oId" + lock + ")";
    }

    private String neighbors() {
        return mutualFarms(false) + " AND a.visitable=1";
    }

    public JSONObject friends(JSONObject identity, int page) throws Exception {
        if (page < 1 || page > 100000) throw invalid();
        return transactions.read(identity, (actor, now) -> {
            var rows = farms.select("SELECT a.oId,a.stateJson,u.userName,u.userNickname" + neighbors()
                    + " ORDER BY a.oId LIMIT ? OFFSET ?", actor, actor, actor, PAGE_SIZE + 1, (page - 1) * PAGE_SIZE);
            var items = new JSONArray();
            for (var row : rows) {
                if (items.length() == PAGE_SIZE) break;
                var data = new JSONObject(row.getString("stateJson"));
                advance(data, now);
                String name = row.optString("userNickname");
                items.put(new JSONObject().put("id", row.getString("oId")).put("name", name.isBlank() ? row.getString("userName") : name)
                        .put("revision", data.getInt("revision")).put("count", helpable(data, now)).put("level", level(data)));
            }
            return new JSONObject().put("items", items).put("page", page).put("more", rows.size() > PAGE_SIZE);
        });
    }

    // 题目只按挂出状态和双向关注筛选，不借用浇水许可。只读取答题人自己的答卷。
    public JSONObject challenges(JSONObject identity, int page) throws Exception {
        if (page < 1 || page > 100000) throw invalid();
        return transactions.read(identity, (actor, now) -> {
            var mine = load(actor, now, false);
            var rows = farms.select("SELECT a.oId,a.stateJson,u.userName,u.userNickname" + mutualFarms(false)
                    + " AND JSON_EXTRACT(a.stateJson,'$.puzzles.post.issue') IS NOT NULL"
                    + " ORDER BY a.oId LIMIT ? OFFSET ?", actor, actor, actor, PAGE_SIZE + 1, (page - 1) * PAGE_SIZE);
            var items = new JSONArray();
            for (var row : rows) {
                if (items.length() == PAGE_SIZE) break;
                String name = row.optString("userNickname");
                var other = new JSONObject(row.getString("stateJson"));
                items.put(FarmPuzzles.friendView(mine.data, other).put("ownerId", row.getString("oId"))
                        .put("name", name.isBlank() ? row.getString("userName") : name));
            }
            return new JSONObject().put("items", items).put("page", page).put("more", rows.size() > PAGE_SIZE);
        });
    }

    private String answerChallenge(Farm mine, JSONObject input) throws RepositoryException {
        shape(input, "revision", "ownerId", "issue", "counts");
        String owner = string(input, "ownerId", 19, false);
        var other = mutualFarm(mine.owner, owner, true);
        if (other == null) throw ApiV3Requests.forbidden();
        return FarmPuzzles.submit(mine.data, other, input);
    }

    private FarmPuzzleRules.Layout published(String actor, String owner, String issue, boolean lock) throws RepositoryException {
        var other = mutualFarm(actor, owner, lock);
        return other == null ? null : FarmPuzzles.sharedStart(other, issue);
    }

    private JSONObject mutualFarm(String actor, String owner, boolean lock) throws RepositoryException {
        if (!owner.matches("[1-9][0-9]{0,18}") || owner.equals(actor)) throw invalid();
        // 外层锁不会传进 EXISTS，两条关注关系也要分别做当前读，和收回、取消互关排定先后。
        var rows = farms.select("SELECT a.stateJson" + mutualFarms(lock) + " AND a.oId=?" + (lock ? " FOR UPDATE" : ""),
                actor, actor, actor, owner);
        return rows.size() == 1 ? new JSONObject(rows.getFirst().getString("stateJson")) : null;
    }

    private JSONObject helpFriend(String actor, JSONObject input, long now) throws RepositoryException {
        shape(input, "revision", "ownerId");
        String owner = string(input, "ownerId", 19, false);
        if (!owner.matches("[1-9][0-9]{0,18}") || owner.equals(actor)) throw invalid();
        if (farms.select("SELECT a.oId" + neighbors() + " AND a.oId=? FOR UPDATE", actor, actor, actor, owner).size() != 1)
            throw ApiV3Requests.forbidden();
        final Farm farm = load(owner, now, true);
        if (!farm.visitable) throw ApiV3Requests.forbidden();
        farm.expect(input);
        String message = help(farm.data, now);
        save(farm, now);
        return new JSONObject().put("message", message);
    }
}
