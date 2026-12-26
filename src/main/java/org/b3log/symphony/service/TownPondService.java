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
import org.b3log.symphony.repository.PetCollectionRepository;
import org.b3log.symphony.repository.PetInventoryRepository;
import org.b3log.symphony.repository.TownPondRepository;
import org.json.JSONArray;
import org.json.JSONObject;

import static org.b3log.symphony.service.FarmRules.shape;
import static org.b3log.symphony.service.PondStory.*;
import static org.b3log.symphony.util.ApiV3WriteInputs.*;

/** 池塘独立于第一章。读手记不建档，收灯、合照、共建和回执在一次第一方事务内完成。 */
@Service
public class TownPondService {
    @Inject private TownTransactions transactions;
    @Inject private TownPondRepository ponds;
    @Inject private PetCollectionRepository collections;
    @Inject private PetInventoryRepository inventory;
    @Inject private TownNeighbors neighbors;
    @Inject private PondMailService mail;
    @Inject private TownFerryService ferry;
    @Inject private FarmService farm;

    private record Pond(String actor, int gate, JSONObject book) { }

    private Pond load(String actor, boolean lock) throws RepositoryException {
        var rows = ponds.select("SELECT visitGate,stateJson FROM " + ponds.getName() + " WHERE oId=?"
                + (lock ? " FOR UPDATE" : ""), actor);
        if (rows.isEmpty()) return new Pond(actor, 0, blank());
        var row = rows.getFirst();
        int gate = row.getInt("visitGate");
        var book = new JSONObject(row.getString("stateJson"));
        if (book.getInt("revision") <= 0 || gate < 0 || gate > book.getInt("revision"))
            throw new IllegalStateException("池塘存档版本异常");
        return new Pond(actor, gate, book);
    }

    /** 装订时只读本人某类纪念页。沿用小镇写事务，不读取来访、信件收件人或共建数据。 */
    JSONArray albumPages(String actor, boolean letters) throws RepositoryException {
        if (!ponds.hasTransactionBegun()) throw new IllegalStateException("装订需要小镇事务");
        return load(actor, true).book.getJSONArray(letters ? "memories" : "lamps");
    }

    /** 小展仅在挑选小路回忆时锁定本人的池塘，不把好友身份或伙伴资料带入小镇。 */
    JSONArray windowPages(String actor, int revision) throws RepositoryException {
        if (!ponds.hasTransactionBegun()) throw new IllegalStateException("布展需要小镇事务");
        var book = load(actor, true).book;
        if (book.getInt("revision") != revision) throw changed("池塘已有变化，请刷新后重新挑选");
        return PondTrail.pages(book);
    }

    /** 三年小展仅在选件时核对本人的池塘版本，取最近一份完成时间，不复制伙伴或共建信息。 */
    long exhibitAt(String actor, int revision, boolean lights, long now) throws RepositoryException {
        if (!ponds.hasTransactionBegun()) throw new IllegalStateException("选件需要小镇事务");
        var book = load(actor, true).book;
        if (book.getInt("revision") != revision) throw TownService.conflict("池塘已有变化，请刷新后重新挑选");
        var pages = lights ? PondLights.state(book).getJSONArray("pages") : PondTrail.pages(book);
        if (pages.isEmpty()) throw TownService.conflict("还没有这份池塘回忆");
        var page = pages.getJSONObject(pages.length() - 1);
        if (!(page.get("at") instanceof Long || page.get("at") instanceof Integer)
                || page.getLong("at") <= 0 || page.getLong("at") > now)
            throw new IllegalStateException("池塘回忆时间异常");
        if (lights) {
            var color = page.getString("color");
            if (!COLORS.contains(color) && !"mix".equals(color) || !(page.get("contributed") instanceof Boolean))
                throw new IllegalStateException("灯册记录异常");
            LightPattern.of(page.getString("pattern"));
        } else if (page.getJSONArray("steps").length() != 3) throw new IllegalStateException("小路手记异常");
        return page.getLong("at");
    }

    private void save(Pond pond) throws RepositoryException {
        if (!ponds.hasTransactionBegun()) throw new IllegalStateException("保存手记需要小镇事务");
        int previous = pond.book.getInt("revision");
        pond.book.put("revision", Math.incrementExact(previous));
        var row = new JSONObject().put("oId", pond.actor).put("visitGate", pond.gate).put("stateJson", pond.book.toString());
        if (previous == 0) ponds.add(row);
        else ponds.update(pond.actor, row, "visitGate", "stateJson");
    }

    private boolean pattern(String actor) throws RepositoryException {
        return !ponds.select("SELECT oId FROM " + collections.getName()
                + " WHERE userId=? AND collectionId='reed-boat' LIMIT 1", actor).isEmpty()
                || !ponds.select("SELECT oId FROM " + inventory.getName()
                + " WHERE userId=? AND itemId='reed' AND quantity>0 LIMIT 1", actor).isEmpty();
    }

    public JSONObject state(JSONObject identity) throws Exception {
        return transactions.read(identity, (actor, now) -> {
            var pond = load(actor, false);
            var book = pond.book;
            var draft = book.optJSONObject("draft");
            JSONObject display = null;
            if (draft != null) {
                display = new JSONObject(draft, new String[]{"color", "car", "carName", "readyAt"})
                        .put("returned", draft.optBoolean("returned"));
                var offer = mail.outgoing(actor, pond.gate, draft, now);
                display.put("offer", offer == null ? JSONObject.NULL : offer);
            }
            var car = neighbors.parking(actor);
            var displayFarm = farm.pondDisplay(actor);
            boolean available = car != null && car.getLong("parkedUntil") == 0;
            return new JSONObject(book, new String[]{"revision", "spots", "lamps", "memories", "placed",
                    "bank", "stall", "contributions"})
                    .put("serverNow", now).put("nextDay", GardenWalletService.start(GardenWalletService.date(now).plusDays(1)))
                    .put("visits", pond.gate > 0).put("pattern", pattern(actor)).put("dryMs", DRY_MS)
                    .put("car", available ? new JSONObject(car, new String[]{"id", "name", "paint"}) : JSONObject.NULL)
                    .put("supper", displayFarm.get("supper")).put("craft", displayFarm.getString("craft"))
                    .put("trail", PondTrail.state(book, neighbors.trailPet(actor, now)))
                    .put("lights", PondLights.state(book))
                    .put("draft", display == null ? JSONObject.NULL : display).put("ferry", ferry.state(book, now));
        });
    }

    public JSONObject friends(JSONObject identity, int page, String target) throws Exception {
        return transactions.read(identity, (actor, now) -> mail.friends(actor, load(actor, false).gate, page, target, now));
    }

    public JSONObject command(JSONObject identity, String action, String key, JSONObject input) throws Exception {
        return transactions.write(identity, "town.pond", action, key, input, (actor, now) -> {
            String result;
            if ("accept".equals(action) || "decline".equals(action)) {
                result = answer(actor, input, "accept".equals(action), now);
            } else {
                var pond = load(actor, true);
                expect(pond.book, input);
                if ("visits".equals(action)) {
                    shape(input, "revision", "allow");
                    boolean allow = bool(input, "allow", false);
                    if (allow == (pond.gate > 0)) throw changed("来访设置已变化，请重新读取");
                    if (!allow) mail.withdraw(actor, pond.book.optJSONObject("draft"));
                    pond = new Pond(actor, allow ? Math.incrementExact(pond.book.getInt("revision")) : 0, pond.book);
                    result = allow ? "已向互关好友开放池塘" : "池塘已关闭来访";
                } else {
                    result = play(pond, action, input, now);
                }
                save(pond);
            }
            return new JSONObject().put("message", result);
        });
    }

    private String play(Pond pond, String action, JSONObject input, long now) throws RepositoryException {
        var book = pond.book;
        String actor = pond.actor;
        return switch (action) {
            case "scenery" -> ferry.choose(book, input, now);
            case "light-start" -> PondLights.start(book, input);
            case "light-finish" -> PondLights.finish(book, input, now, ferry);
            case "light-cancel" -> PondLights.cancel(book, input);
            case "trail-start" -> PondTrail.start(book, input,
                    "".equals(input.opt("petId")) ? null : neighbors.trailPet(actor, now));
            case "trail-step" -> PondTrail.step(book, input, now,
                    PondTrail.withPet(book) ? neighbors.trailPet(actor, now) : null);
            case "trail-walk" -> PondTrail.walk(book, input);
            case "trail-leave" -> PondTrail.leave(book, input);
            case "gather" -> collect(book, input, "pattern".equals(input.opt("spot")) && pattern(actor));
            case "fold" -> fold(book, input, "".equals(input.opt("car")) ? null : neighbors.parking(actor), now);
            case "home" -> {
                shape(input, "revision");
                mail.withdraw(actor, ready(book, now));
                light(book, now);
                ferry.contribute(now, book);
                yield "灯船回家了，纪念页已收入手记";
            }
            case "place" -> decorate(book, input);
            case "wave", "invite" -> {
                shape(input, "revision", "peerId", "wish");
                yield mail.send(actor, pond.gate, book, peer(actor, input), input, action.equals("invite"), now);
            }
            case "withdraw" -> {
                shape(input, "revision");
                var draft = ready(book, now);
                if (!draft.has("to")) throw changed("这封灯笺已经收回");
                mail.withdraw(actor, draft);
                yield "灯笺已收回";
            }
            default -> throw invalid();
        };
    }

    private static String peer(String actor, JSONObject input) {
        String id = string(input, "peerId", 19, false);
        if (!id.matches("[1-9][0-9]{0,18}") || actor.equals(id)) throw invalid();
        return id;
    }

    private String answer(String actor, JSONObject input, boolean accept, long now) throws RepositoryException {
        shape(input, "revision", "peerId", "ticket");
        int ticket = integer(input, "ticket", 0, 1, Integer.MAX_VALUE);
        String sender = peer(actor, input);
        // 两个账号同时回信也按同一顺序锁定存档，邮件与共建行排在存档之后。
        var first = load(actor.compareTo(sender) < 0 ? actor : sender, true);
        var second = load(first.actor.equals(actor) ? sender : actor, true);
        var host = first.actor.equals(actor) ? first : second;
        var guest = first.actor.equals(sender) ? first : second;
        expect(host.book, input);
        mail.answer(actor, host.gate, host.book, sender, guest.book, ticket, accept, now);
        if (accept) ferry.contribute(now, host.book, guest.book);
        save(first);
        save(second);
        return accept ? "祝福灯挂好了，双方都收到了纪念页" : "已婉拒，灯船还在好友手中";
    }
}
