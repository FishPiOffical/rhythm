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

import org.b3log.symphony.repository.ContestRepository;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ContestVoting;
import org.b3log.symphony.util.ContestVoting.Ballot;
import org.b3log.symphony.util.ContestVoting.Entry;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.ContestService.checkVersion;
import static org.b3log.symphony.service.ContestService.require;

/** 仅在已经锁定活动的当前事务中使用。每个账号始终更新同一条选票，历史选择不参与计票。 */
final class ContestBallots {
    private static final long APPEAL_WINDOW = Duration.ofDays(1).toMillis();
    private final ContestRepository repository;
    private final String id;
    private final long now;
    private final JSONObject contest;
    private final int groupSize;
    private final int maxChoices;

    ContestBallots(final ContestRepository repository, final JSONObject contest, final long now) {
        this.repository = repository;
        this.id = contest.getString("oId");
        this.now = now;
        this.contest = contest;
        this.groupSize = contest.getInt("groupSize");
        this.maxChoices = contest.getInt("maxChoices");
    }

    private JSONObject own(final String user) throws Exception {
        final JSONObject row = repository.ballot(id, user, true);
        if (row == null) throw ApiV3Requests.forbidden();
        return row;
    }

    private List<Entry> candidates() throws Exception {
        return repository.candidates(id).stream().map(row -> new Entry(row.getString("oId"),
                row.getString("authorId"))).toList();
    }

    private List<Ballot> settlementBallots(final List<Entry> entries) throws Exception {
        final var authors = new HashMap<String, String>();
        for (final Entry candidate : entries) authors.put(candidate.id(), candidate.authorId());
        final List<Ballot> votes = new ArrayList<>();
        for (final JSONObject row : repository.settlementBallots(id)) {
            final String status = row.getString("status");
            if ("VOID".equals(status) && row.getInt("appealResolved") == 0) {
                require(row.getString("appeal").isBlank(), "还有申诉待处理");
                require(now - row.getLong("voidedAt") >= APPEAL_WINDOW, "请为作废选票保留 24 小时申诉时间");
            }
            final List<String> group = ContestViews.entryIds(row);
            if (group.size() != groupSize || group.stream().anyMatch(entry ->
                    !authors.containsKey(entry) || row.getString("voterId").equals(authors.get(entry)))) {
                throw new IllegalStateException("选票与冻结后的参评名单不一致");
            }
            final List<Integer> selected = ContestVoting.choices(new JSONArray(row.getString("choices")), groupSize, maxChoices);
            votes.add(new Ballot(group, selected, status, row.getLong("drawnAt")));
        }
        return votes;
    }

    void draw(final String actor, final JSONObject body) throws Exception {
        ContestInputs.fields(body);
        final JSONObject row = own(actor);
        require(!"VOID".equals(row.getString("status")), "作废选票不可重新领取");
        if (!"READY".equals(row.getString("status"))) return;
        final List<Entry> entries = candidates();
        final var assignments = repository.assignments(id).stream().map(draw ->
                new ContestVoting.Draw(ContestViews.entryIds(draw), draw.getString("status"), draw.getLong("drawnAt"))).toList();
        final List<String> group = ContestVoting.draw(entries, assignments, actor, groupSize, now);
        require(!group.isEmpty(), "排除本人作品后参评作品不足，无法组成选票");
        repository.assign(row.getString("oId"), new JSONArray(group).toString(), now);
    }

    void vote(final String actor, final JSONObject body, final boolean sharedOrigin) throws Exception {
        ContestInputs.fields(body, "version", "choices");
        final JSONObject row = own(actor);
        require(Set.of("DRAWN", "VOTED", "ABSTAIN").contains(row.getString("status")), "请先领取有效选票");
        checkVersion(row, body);
        final List<Integer> selected;
        try {
            selected = ContestVoting.choices(body.optJSONArray("choices"), groupSize, maxChoices);
        } catch (final IllegalArgumentException e) {
            throw ApiV3Requests.invalid();
        }
        // 只保留复核提示，不记录原始网络地址。命中提示不改变选票效力。
        final Set<String> flags = new LinkedHashSet<>();
        for (final Object flag : new JSONArray(row.getString("flags"))) flags.add((String) flag);
        if (sharedOrigin) flags.add("同一网络多人提交");
        if (row.getInt("version") >= 6) flags.add("多次修改选票");
        if (!selected.isEmpty() && now - row.getLong("drawnAt") < 2000) flags.add("领取后快速提交");
        repository.vote(row.getString("oId"), new JSONArray(selected).toString(),
                selected.isEmpty() ? "ABSTAIN" : "VOTED", new JSONArray(flags).toString(), now);
    }

    void appeal(final String actor, final JSONObject body) throws Exception {
        ContestInputs.fields(body, "reason");
        final String reason = ContestInputs.text(body, "reason", 300, true);
        final JSONObject row = own(actor);
        require("VOID".equals(row.getString("status")) && row.getString("appeal").isEmpty(), "该选票不能再次申诉");
        repository.appeal(row.getString("oId"), reason);
        repository.record(id, actor, "APPEAL", row.getString("oId"), reason, now);
    }

    void moderate(final String actor, final JSONObject body) throws Exception {
        ContestInputs.fields(body, "ballotId", "version", "voided", "reason");
        final String target = ContestInputs.text(body, "ballotId", 40, true);
        if (!target.matches("[1-9][0-9]{0,18}:[1-9][0-9]{0,18}")) throw ApiV3Requests.invalid();
        final String reason = ContestInputs.text(body, "reason", 300, true);
        final boolean voided = ContestInputs.decision(body, "voided");
        final JSONObject row = repository.reviewBallot(id, target);
        if (row == null) throw ApiV3Requests.notFound();
        if (actor.equals(row.getString("voterId"))) throw ApiV3Requests.forbidden();
        checkVersion(row, body);
        final boolean wasVoid = "VOID".equals(row.getString("status"));
        final boolean appealed = !row.getString("appeal").isEmpty();
        if (wasVoid) {
            require(!voided || (appealed && row.getInt("appealResolved") == 0), "该票已经作废");
        } else {
            require(voided && "VOTED".equals(row.getString("status")) && !appealed, "只能作废已投的有效票");
        }
        repository.moderate(target, voided ? "VOID" : "VOTED", reason, appealed, voided ? now : 0);
        repository.record(id, actor, !voided ? "RESTORE" : wasVoid ? "UPHOLD" : "VOID", target, reason, now);
    }

    boolean settle(final String actor) throws Exception {
        final List<Entry> entries = candidates();
        final var result = ContestVoting.tally(entries, settlementBallots(entries),
                contest.getInt("minReviews"), contest.getInt("winners"));
        final int days = contest.getInt("extensionDays");
        if (!result.ranked() && entries.size() >= groupSize && contest.getInt("extended") == 0 && days > 0) {
            // 复核可能晚于原截止时间，实际恢复投票时起算，既有选票仍按原顺序保留。
            repository.extend(id, now + Duration.ofDays(days).toMillis());
            repository.record(id, actor, "EXTEND", id, "有效参评人数未达预设要求", now);
            return true;
        }
        repository.publish(id, ContestViews.snapshot(result).toString(), now);
        repository.record(id, actor, "PUBLISH", id, result.ranked() ? "" : "样本不足，仅展示结果", now);
        return false;
    }
}
