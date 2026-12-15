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
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 投稿、匿名选票、审核与榜单使用独立的字段白名单。 */
final class ContestViews {
    static final int PAGE_SIZE = 20;
    private final ContestRepository repository;

    ContestViews(final ContestRepository repository) {
        this.repository = repository;
    }

    static String phase(final JSONObject contest, final long now) {
        if (contest.getLong("publishedAt") > 0) return "PUBLISHED";
        if (now < contest.getLong("submitUntil")) return "SUBMIT";
        if (now < contest.getLong("voteFrom")) return "REVIEW";
        if (now < contest.getLong("voteUntil")) return "VOTING";
        return "VERIFY";
    }

    static JSONObject summary(final JSONObject contest, final long now) {
        final JSONObject dto = new JSONObject().put("id", contest.getString("oId"))
                .put("phase", phase(contest, now)).put("extended", contest.getInt("extended") == 1);
        for (final String key : List.of("title", "description", "format", "groupSize", "maxChoices", "minReviews",
                "accountDays", "activeDays", "submitUntil", "voteFrom", "voteUntil", "extensionDays", "award",
                "winners", "createdAt")) {
            dto.put(key, contest.get(key));
        }
        return dto;
    }

    private static JSONObject work(final JSONObject row) {
        return new JSONObject().put("title", row.getString("title"))
                .put("content", row.getString("content")).put("imageUrl", row.getString("imageUrl"));
    }

    private static JSONObject entry(final JSONObject row) {
        return work(row).put("id", row.getString("oId")).put("version", row.getInt("version"))
                .put("status", row.getString("status")).put("reason", row.getString("reason"));
    }

    private static JSONObject state(final JSONObject ballot) {
        return new JSONObject().put("status", ballot.getString("status")).put("version", ballot.getInt("version"))
                .put("reason", ballot.getString("reason")).put("appeal", ballot.getString("appeal"))
                .put("appealResolved", ballot.getInt("appealResolved") == 1);
    }

    JSONObject detail(final JSONObject contest, final String actor, final long now) throws Exception {
        final String id = contest.getString("oId");
        final JSONObject submission = repository.myEntry(id, actor, false);
        final JSONObject ballot = repository.ballot(id, actor, false);
        final JSONObject info = summary(contest, now);
        final String phase = info.getString("phase");
        final JSONObject detail = new JSONObject().put("contest", info)
                .put("eligible", ballot != null).put("myEntry", submission == null ? JSONObject.NULL : entry(submission))
                .put("ballot", JSONObject.NULL).put("results", JSONObject.NULL);
        // 展示与领票独立。开票后只能通过本人选票查看该组作品，直到揭榜。
        if (!"OPTION".equals(info.getString("format")) && ("SUBMIT".equals(phase) || "REVIEW".equals(phase))) {
            final JSONArray showcase = new JSONArray();
            for (final JSONObject row : repository.showcase(id)) {
                showcase.put(work(row));
            }
            detail.put("showcase", showcase);
        }
        if (ballot != null && !"READY".equals(ballot.getString("status"))) {
            final JSONObject vote = state(ballot);
            if ("VOTING".equals(phase) && !"VOID".equals(ballot.getString("status"))) {
                final List<String> ids = entryIds(ballot);
                final Map<String, JSONObject> entries = entries(id, ids, false);
                final JSONArray items = new JSONArray();
                // 顺序来自这张票的冻结快照，绝不使用数据库返回顺序或向客户端公开作品 ID。
                for (final String key : ids) items.put(work(entries.get(key)));
                vote.put("items", items).put("choices", new JSONArray(ballot.getString("choices")));
            }
            detail.put("ballot", vote);
        }
        if ("PUBLISHED".equals(phase)) detail.put("results", results(contest));
        return detail;
    }

    static List<String> entryIds(final JSONObject ballot) {
        final JSONArray ids = new JSONArray(ballot.getString("entryIds"));
        final List<String> group = new ArrayList<>(ids.length());
        for (int i = 0; i < ids.length(); i++) group.add(ids.getString(i));
        return group;
    }

    private Map<String, JSONObject> entries(final String id, final List<String> ids, final boolean published) throws Exception {
        final Map<String, JSONObject> entries = new HashMap<>();
        for (final JSONObject row : repository.works(id, ids, published)) entries.put(row.getString("oId"), row);
        if (entries.size() != ids.size()) throw new IllegalStateException("冻结作品与选票记录不符");
        return entries;
    }

    // 结果只保存聚合数值和内部作品编号；作品开票时已经冻结，避免把所有长文复制进结果列。
    static JSONObject snapshot(final ContestVoting.Result result) {
        final JSONArray scores = new JSONArray();
        for (final var item : result.items()) {
            scores.put(new JSONObject().put("id", item.id()).put("reviews", item.reviews())
                    .put("supports", item.supports()).put("rank", item.rank()).put("winner", item.winner()));
        }
        return new JSONObject().put("ranked", result.ranked()).put("validBallots", result.validBallots()).put("items", scores);
    }

    private JSONObject results(final JSONObject contest) throws Exception {
        final JSONObject result = new JSONObject(contest.getString("resultJson"));
        final JSONArray scores = result.getJSONArray("items");
        final List<String> ids = new ArrayList<>();
        for (int i = 0; i < scores.length(); i++) ids.add(scores.getJSONObject(i).getString("id"));
        final Map<String, JSONObject> works = entries(contest.getString("oId"), ids, true);
        final JSONArray items = new JSONArray();
        for (int i = 0; i < scores.length(); i++) {
            final JSONObject score = scores.getJSONObject(i);
            final JSONObject row = works.get(ids.get(i));
            items.put(work(row).put("authorName", row.getString("authorName"))
                    .put("supports", score.getInt("supports")).put("reviews", score.getInt("reviews"))
                    .put("rank", score.getInt("rank")).put("winner", score.getBoolean("winner")));
        }
        return new JSONObject().put("items", items).put("ranked", result.getBoolean("ranked"))
                .put("validBallots", result.getInt("validBallots"));
    }

    JSONObject management(final JSONObject contest, final String section, final int page, final long now)
            throws Exception {
        final String id = contest.getString("oId");
        final JSONArray rows = new JSONArray();
        for (final JSONObject row : repository.section(id, section, (page - 1) * PAGE_SIZE, PAGE_SIZE)) {
            rows.put(switch (section) {
                case "entries" -> entry(row).put("authorName", row.getString("authorName"));
                case "ballots" -> state(row).put("id", row.getString("oId")).put("voterName", row.getString("voterName"))
                        .put("flags", new JSONArray(row.getString("flags")));
                case "audit" -> new JSONObject().put("at", row.getLong("at")).put("action", row.getString("action"))
                        .put("operatorName", row.getString("operatorName")).put("targetId", row.getString("targetId"))
                        .put("reason", row.getString("reason"));
                default -> throw ApiV3Requests.invalid();
            });
        }
        final int approved = repository.approved(id);
        final int size = contest.getInt("groupSize");
        final int required = Math.ceilDiv(approved * contest.getInt("minReviews"), size);
        return ApiV3Requests.pagination(rows, page, PAGE_SIZE, repository.sectionCount(id, section))
                .put("contest", summary(contest, now)).put("eligibleCount", contest.getInt("eligibleCount"))
                .put("approvedCount", approved).put("requiredBallots", required);
    }
}
