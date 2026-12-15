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
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.CultivationWorldGuildRepository;
import org.b3log.symphony.repository.GardenShowcaseRepository;
import org.b3log.symphony.repository.ParkingGarageRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;

import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 由游园入口统一鉴权、锁账号和提交幂等回执。本服务只在同一事务内操作钱包与展示进度。 */
@Service
public class GardenShowcaseService {
    @Inject private CultivationPlayerRepository players;
    @Inject private CultivationWorldGuildRepository guilds;
    @Inject private ParkingGarageRepository garages;
    @Inject private GardenShowcaseRepository showcase;
    @Inject private GameWalletService wallet;

    private record Project(String id, String name, int price) {}
    private record Item(String id, String name, String slot, int price) {}
    private static final List<Project> PROJECTS = List.of(
            new Project("gate", "云阶山门", 10_000),
            new Project("hall", "问道大殿", 30_000),
            new Project("plaque", "鎏金门匾", 50_000),
            new Project("realm", "云海秘境", 100_000),
            new Project("aura", "星河护阵", 200_000));
    private static final int GOAL = PROJECTS.stream().mapToInt(Project::price).sum();
    private static final List<Item> ITEMS = List.of(
            new Item("neon", "流光车牌", "plate", 3_888),
            new Item("custom", "专属车牌", "plate", 6_666),
            new Item("harbor", "暮色港湾", "backdrop", 8_888),
            new Item("comet", "彗星尾焰", "trail", 12_888),
            new Item("racing", "赤霞 R", "car", 28_888),
            new Item("legend", "星潮 X", "car", 58_888));

    public JSONObject state(final String actor, final String section, final long now) throws RepositoryException {
        return switch (section) {
            case "sect" -> sect(actor);
            case "garage" -> garage(actor);
            default -> throw invalid();
        };
    }

    public JSONObject apply(final String actor, final String action, final JSONObject input, final long now)
            throws RepositoryException {
        if (!showcase.hasTransactionBegun()) throw new IllegalStateException("展示操作需要游园事务");
        final String id = switch (action) {
            case "sect-donate" -> donate(actor, input, now);
            case "garage-buy", "garage-equip" -> customize(actor, input, now, action.equals("garage-buy"));
            default -> throw invalid();
        };
        return new JSONObject().put("id", id);
    }

    private JSONObject get(final String key, final boolean lock) throws RepositoryException {
        final var rows = showcase.select("SELECT stateJson FROM `" + showcase.getName() + "` WHERE oId=?"
                + (lock ? " FOR UPDATE" : ""), key);
        return rows.isEmpty() ? null : new JSONObject(rows.getFirst().getString("stateJson"));
    }

    private void save(final String key, final JSONObject previous, final JSONObject data) throws RepositoryException {
        final var row = new JSONObject().put("oId", key).put("stateJson", data.toString());
        if (previous == null) showcase.add(row);
        else showcase.update(key, row, "stateJson");
    }

    // 顺序与修仙的加入、解散及丹方共建一致，锁角色之后才能确定本次捐献的宗门。
    private JSONObject guild(final String actor, final boolean lock) throws RepositoryException {
        final String suffix = lock ? " FOR UPDATE" : "";
        final var player = players.select("SELECT guildNo FROM `" + players.getName() + "` WHERE oId=?" + suffix, actor);
        final String id = player.isEmpty() ? "" : player.getFirst().optString("guildNo");
        if (id.isEmpty()) return null;
        final var rows = guilds.select("SELECT name,theme,members FROM `" + guilds.getName() + "` WHERE oId=?" + suffix, id);
        if (rows.isEmpty()) throw conflict("guild_membership_changed", "所在宗门已变化，请刷新");
        final var row = rows.getFirst();
        return new JSONObject().put("id", id).put("name", row.getString("name"))
                .put("theme", row.getInt("theme")).put("members", row.getInt("members"));
    }

    private static int amount(final JSONObject row) {
        final int value = row == null ? 0 : row.getInt("amount");
        if (value < 0 || value > GOAL) throw new IllegalStateException("宗门建设进度异常");
        return value;
    }

    private JSONObject sect(final String actor) throws RepositoryException {
        final var guild = guild(actor, false);
        final String id = guild == null ? "" : guild.getString("id");
        final int total = guild == null ? 0 : amount(get("sect:" + id, false));
        final int mine = guild == null ? 0 : amount(get("contribution:" + id + ":" + actor, false));
        final var projects = new JSONArray();
        for (var p : PROJECTS) {
            projects.put(new JSONObject().put("id", p.id()).put("name", p.name()).put("price", p.price()));
        }
        final String title = mine >= 10_000 ? "护山元老" : mine >= 1_000 ? "筑殿巧匠" : mine > 0 ? "开山同道" : "";
        return new JSONObject().put("guild", guild == null ? JSONObject.NULL : guild).put("total", total)
                .put("mine", mine).put("title", title).put("projects", projects);
    }

    private String donate(final String actor, final JSONObject input, final long now) throws RepositoryException {
        if (!input.keySet().equals(Set.of("guildId", "project", "amount"))) throw invalid();
        final String id = string(input, "guildId", 19, false);
        final String project = string(input, "project", 12, false);
        final int payment = integer(input, "amount", 0, 1, GOAL);
        if (!id.matches("[1-9][0-9]{0,18}") || PROJECTS.stream().noneMatch(p -> p.id().equals(project))) throw invalid();
        final var guild = guild(actor, true);
        if (guild == null || !guild.getString("id").equals(id)) throw conflict("guild_membership_changed", "所在宗门已变化，请刷新");
        final String shared = "sect:" + id;
        final String personal = "contribution:" + id + ":" + actor;
        final var progress = get(shared, true);
        final int total = amount(progress);
        int target = 0;
        for (var p : PROJECTS) {
            target += p.price();
            if (target <= total) continue;
            if (!p.id().equals(project) || payment > target - total) break;
            final var prior = get(personal, true);
            final int mine = amount(prior);
            if (mine > total) throw new IllegalStateException("个人贡献超过宗门建设进度");
            pay(actor, payment, "sect-donate", id + ":" + project, now);
            save(shared, progress, new JSONObject().put("amount", total + payment));
            save(personal, prior, new JSONObject().put("amount", mine + payment));
            return id;
        }
        // 不截断付款额，也不把本期捐献自动划转到下一期。
        throw conflict("project_changed", "工程已完工或剩余额度不足，请刷新后重新选择金额");
    }

    private boolean joined(final String actor, final boolean lock) throws RepositoryException {
        final var rows = garages.select("SELECT cars FROM `" + garages.getName() + "` WHERE oId=?"
                + (lock ? " FOR UPDATE" : ""), actor);
        return !rows.isEmpty() && !new JSONArray(rows.getFirst().getString("cars")).isEmpty();
    }

    private static JSONObject defaults(final JSONObject row) {
        return row != null ? row : new JSONObject().put("owned", new JSONArray())
                .put("equipped", new JSONObject()).put("plate", "");
    }

    private JSONObject garage(final String actor) throws RepositoryException {
        final boolean joined = joined(actor, false);
        final var data = defaults(get("garage:" + actor, false));
        final var catalog = new JSONArray();
        for (var item : ITEMS) {
            catalog.put(new JSONObject().put("id", item.id()).put("name", item.name())
                    .put("slot", item.slot()).put("price", item.price()));
        }
        return new JSONObject().put("joined", joined).put("catalog", catalog).put("owned", data.getJSONArray("owned"))
                .put("equipped", data.getJSONObject("equipped")).put("plate", data.getString("plate"));
    }

    private String customize(final String actor, final JSONObject input, final long now, final boolean buy)
            throws RepositoryException {
        final String id = string(input, "item", 12, false);
        final var item = ITEMS.stream().filter(i -> i.id().equals(id)).findFirst().orElseThrow(
                org.b3log.symphony.util.ApiV3WriteInputs::invalid);
        final boolean enable = !buy && bool(input, "enabled", false);
        final boolean custom = enable && id.equals("custom");
        final var fields = buy ? Set.of("item", "price") : custom ? Set.of("item", "enabled", "plate") : Set.of("item", "enabled");
        if (!input.keySet().equals(fields)) throw invalid();
        final String plate = custom ? string(input, "plate", 6, false) : "";
        if (custom && !plate.matches("[A-Z0-9]{3,6}")) throw invalid();
        if (!joined(actor, true)) throw conflict("garage_required", "请先在抢车位领取初始车");
        final String key = "garage:" + actor;
        final var previous = get(key, true);
        final var data = defaults(previous);
        final JSONArray owned = data.getJSONArray("owned");
        final JSONObject equipped = data.getJSONObject("equipped");
        if (buy) {
            if (integer(input, "price", 0, 1, 1_000_000) != item.price()) throw conflict("price_changed", "售价已变化，请刷新");
            if (owned.toList().contains(id)) throw conflict("already_owned", "已经解锁，无需重复购买");
            pay(actor, item.price(), "garage-buy", id, now);
            owned.put(id);
        } else {
            if (!owned.toList().contains(id)) throw conflict("item_not_owned", "请先解锁这件外观");
            if (enable) {
                if (custom) data.put("plate", plate);
                equipped.put(item.slot(), id);
            } else {
                if (!id.equals(equipped.optString(item.slot()))) throw conflict("equipment_changed", "装扮已变化，请刷新");
                equipped.remove(item.slot());
            }
        }
        save(key, previous, data);
        return id;
    }

    private void pay(final String actor, final int price, final String operation, final String reference, final long now)
            throws RepositoryException {
        wallet.open(actor);
        wallet.change(actor, -price, operation, reference, now);
    }

    private static ApiV3Exception conflict(final String code, final String message) {
        return new ApiV3Exception(409, code, message);
    }
}
