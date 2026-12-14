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
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.model.Permission;
import org.b3log.symphony.model.Role;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.ApiV3RequestRepository;
import org.b3log.symphony.repository.ContestRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3MutationStore;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ContestVoting;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;

import static org.b3log.symphony.service.ContestViews.PAGE_SIZE;

/** 经典站和 V3 的唯一评选入口。权限、业务写入、管理日志和幂等回执使用同一根事务。 */
@Service
public class ContestService {
    @Inject private ContestRepository repository;
    @Inject private ApiV3RequestRepository requests;
    @Inject private ApiV3SecurityProofService proofs;
    @Inject private RoleQueryService roles;

    /** 仅经典站已核实的 Cookie 身份不携带 V3 授权对象。 */
    public record Actor(String id, JSONObject identity, boolean sharedOrigin) {
        public Actor(final String id, final JSONObject identity) {
            this(id, identity, false);
        }
    }

    protected long now() {
        return System.currentTimeMillis();
    }

    private void authorize(final Actor actor, final boolean admin, final boolean write) throws RepositoryException {
        if (actor == null || actor.id() == null || !actor.id().matches("[1-9][0-9]{0,18}")) throw ApiV3Requests.forbidden();
        if (actor.identity() != null) {
            // 同年报等本人活动，客户端配置只取共享锁，不让不同活动的投票争用全站独占锁。
            final JSONObject proof = proofs.authorizePartnerInCurrentTransaction(actor.identity(),
                    write ? "settings.write" : "profile.read");
            if (proof == null || !actor.id().equals(proof.optString("oId"))) throw ApiV3Requests.forbidden();
        }
        final JSONObject user = repository.actor(actor.id());
        if (user == null || user.optInt("userStatus", -1) != UserExt.USER_STATUS_C_VALID) throw ApiV3Requests.forbidden();
        if (admin && (!Role.ROLE_ID_C_ADMIN.equals(user.optString("userRole"))
                || !roles.getPermissions(user.getString("userRole")).contains(Permission.PERMISSION_ID_C_MENU_ADMIN))) {
            throw ApiV3Requests.forbidden();
        }
    }

    private JSONObject read(final Actor actor, final boolean admin,
                            final ApiV3IdempotencyMgmtService.Mutation query) throws Exception {
        if (requests.hasTransactionBegun()) throw new IllegalStateException("评选读取必须独立开启事务");
        final Transaction tx = requests.beginTransaction();
        try {
            authorize(actor, admin, false);
            final JSONObject result = query.apply();
            tx.commit();
            return result;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public void checkAdmin(final Actor actor) throws Exception {
        read(actor, true, JSONObject::new);
    }

    public JSONObject list(final Actor actor, final int page, final String phase) throws Exception {
        if (page < 1 || page > Integer.MAX_VALUE / PAGE_SIZE
                || !Set.of("ALL", "SUBMIT", "REVIEW", "VOTING", "VERIFY", "PUBLISHED").contains(phase)) {
            throw ApiV3Requests.invalid();
        }
        return read(actor, false, () -> {
            final long time = now();
            final JSONArray list = new JSONArray();
            for (final JSONObject row : repository.list(phase, time, (page - 1) * PAGE_SIZE, PAGE_SIZE)) {
                list.put(ContestViews.summary(row, time));
            }
            return ApiV3Requests.pagination(list, page, PAGE_SIZE, repository.count(phase, time));
        });
    }

    private JSONObject contest(final String id, final boolean lock) throws RepositoryException {
        final JSONObject row = repository.contest(ContestInputs.id(id), lock);
        if (row == null) throw ApiV3Requests.notFound();
        return row;
    }

    public JSONObject detail(final Actor actor, final String id) throws Exception {
        return read(actor, false, () -> new ContestViews(repository).detail(contest(id, false), actor.id(), now()));
    }

    public JSONObject manage(final Actor actor, final String id, final String section, final int page) throws Exception {
        if (!Set.of("entries", "ballots", "audit").contains(section)
                || page < 1 || page > Integer.MAX_VALUE / PAGE_SIZE) throw ApiV3Requests.invalid();
        return read(actor, true, () -> new ContestViews(repository).management(contest(id, false), section, page, now()));
    }

    public JSONObject write(final Actor actor, final String id, final String action, final String key,
                            final JSONObject body) throws Exception {
        final boolean admin = switch (action) {
            case "create", "review", "moderate", "settle" -> true;
            case "entry", "draw", "ballot", "appeal" -> false;
            default -> throw ApiV3Requests.invalid();
        };
        if ("create".equals(action)) {
            if (!"".equals(id)) throw ApiV3Requests.invalid();
        } else {
            ContestInputs.id(id);
        }
        final JSONObject request = new JSONObject().put("contestId", id).put("body", body);
        return ApiV3IdempotencyMgmtService.runAtomic(guarded(actor, admin), actor.id(),
                (admin ? "admin.contest." : "contest.") + action, key, request, () -> {
                    if ("create".equals(action)) return create(actor.id(), body);
                    final JSONObject contest = contest(id, true);
                    // 等待活动锁期间可能跨过开票或截止时间，必须在获得锁之后判定。
                    final long time = now();
                    final String phase = ContestViews.phase(contest, time);
                    final ContestBallots ballots = new ContestBallots(repository, contest, time);
                    final JSONObject receipt = new JSONObject().put("id", id);
                    switch (action) {
                        case "entry" -> {
                            require("SUBMIT".equals(phase), "当前不在投稿时间");
                            submit(contest, actor.id(), body, time);
                        }
                        case "review" -> {
                            require("SUBMIT".equals(phase) || "REVIEW".equals(phase), "开票后不能改动作品");
                            review(contest, actor.id(), body, time);
                        }
                        case "draw" -> {
                            require("VOTING".equals(phase), "当前不在投票时间");
                            ballots.draw(actor.id(), body);
                        }
                        case "ballot" -> {
                            require("VOTING".equals(phase), "当前不在投票时间");
                            ballots.vote(actor.id(), body, actor.sharedOrigin());
                        }
                        case "moderate", "appeal" -> {
                            require("VOTING".equals(phase) || "VERIFY".equals(phase), "当前不在选票复核时间");
                            if ("appeal".equals(action)) ballots.appeal(actor.id(), body);
                            else ballots.moderate(actor.id(), body);
                        }
                        case "settle" -> {
                            require("VERIFY".equals(phase), "请在投票截止后、揭榜前结算");
                            ContestInputs.fields(body);
                            receipt.put("extended", ballots.settle(actor.id()));
                        }
                        default -> throw ApiV3Requests.invalid();
                    }
                    return receipt;
                });
    }

    private JSONObject create(final String actor, final JSONObject body) throws Exception {
        final long time = now();
        final String id = Ids.genTimeMillisId();
        final JSONObject config = ContestInputs.configuration(body, time);
        repository.create(id, actor, config, time);
        for (final Object option : config.getJSONArray("options")) {
            repository.addEntry(id, "", new JSONObject().put("title", option), time);
        }
        repository.record(id, actor, "CREATE", id, "", time);
        return new JSONObject().put("id", id);
    }

    private void submit(final JSONObject contest, final String actor, final JSONObject body, final long time)
            throws Exception {
        final String id = contest.getString("oId");
        final JSONObject work = ContestInputs.submission(body, contest.getString("format"));
        final JSONObject previous = repository.myEntry(id, actor, true);
        checkVersion(previous, body);
        if (previous == null) repository.addEntry(id, actor, work, time);
        else repository.editEntry(id, previous.getString("oId"), work, time);
    }

    private void review(final JSONObject contest, final String actor, final JSONObject body, final long time)
            throws Exception {
        ContestInputs.fields(body, "entryId", "approve", "reason", "version");
        final String id = contest.getString("oId");
        final String target = ContestInputs.id(ContestInputs.text(body, "entryId", 19, true));
        final boolean approve = ContestInputs.decision(body, "approve");
        final String reason = ContestInputs.text(body, "reason", 300, !approve);
        final JSONObject row = repository.entry(id, target);
        if (row == null) throw ApiV3Requests.notFound();
        if (row.getString("authorId").isEmpty() || actor.equals(row.getString("authorId"))) throw ApiV3Requests.forbidden();
        checkVersion(row, body);
        if (approve && !"APPROVED".equals(row.getString("status"))) {
            require(repository.candidates(id).size() < ContestVoting.MAX_ENTRIES, "本场入选作品已满");
        }
        final String status = approve ? "APPROVED" : "REJECTED";
        repository.review(id, target, status, reason, time);
        repository.record(id, actor, status, target, reason, time);
    }

    static void checkVersion(final JSONObject row, final JSONObject body) {
        if ((row == null ? 0 : row.getInt("version")) != ContestInputs.version(body)) {
            throw new ApiV3Exception(409, "contest_version_changed", "内容已更新，请刷新后核对");
        }
    }

    static void require(final boolean allowed, final String message) {
        if (!allowed) throw new ApiV3Exception(409, "contest_conflict", message);
    }

    // 幂等重放同样验证当前用户、网站凭据和管理权限。回执不含投稿或选项内容。
    private ApiV3MutationStore guarded(final Actor actor, final boolean admin) {
        return new ApiV3MutationStore() {
            @Override public Transaction beginTransaction() { return requests.beginTransaction(); }
            @Override public boolean hasTransactionBegun() { return requests.hasTransactionBegun(); }

            @Override
            public JSONObject getForUpdate(final String id) throws RepositoryException {
                final JSONObject existing = requests.getForUpdate(id);
                authorize(actor, admin, true);
                return existing;
            }

            @Override
            public String add(final JSONObject row) throws RepositoryException {
                return requests.add(row);
            }

            @Override
            public void update(final String id, final JSONObject row, final String... fields) throws RepositoryException {
                requests.update(id, row, fields);
            }
        };
    }
}
