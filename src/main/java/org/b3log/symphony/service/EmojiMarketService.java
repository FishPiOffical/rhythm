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
import org.b3log.symphony.model.Role;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.EmojiMarketRepository;
import org.b3log.symphony.repository.EmojiShareRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3EmojiTransferInputs;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.Set;

/** 审核的是提交时的站内图片快照。分享码不出现在公开目录。 */
@Service
public class EmojiMarketService {
    private static final Set<String> STATUS = Set.of("pending", "approved", "rejected", "withdrawn");
    @Inject private EmojiMarketRepository listings;
    @Inject private EmojiShareRepository shares;
    @Inject private UserRepository users;

    private String joined() {
        return " FROM " + listings.getName() + " m JOIN " + shares.getName()
                + " s ON s.emojiShareCode=m.shareCode AND s.emojiShareOwnerUserId=m.ownerId"
                + " JOIN " + users.getName() + " u ON u.oId=m.ownerId";
    }

    public JSONObject list(final int page, final int size, final String status, final String ownerId) throws RepositoryException {
        if (!STATUS.contains(status) && !status.isEmpty()) throw ApiV3Requests.invalid();
        final var args = new ArrayList<Object>();
        final var where = new StringBuilder(" WHERE 1=1");
        if (!status.isEmpty()) {
            where.append(" AND m.status=?");
            args.add(status);
        }
        if (ownerId != null) {
            where.append(" AND m.ownerId=?");
            args.add(ownerId);
        } else if ("approved".equals(status)) {
            where.append(" AND u.userStatus=?");
            args.add(UserExt.USER_STATUS_C_VALID);
        }
        final String from = joined() + where;
        final long total = listings.select("SELECT COUNT(*) AS total" + from, args.toArray()).getFirst().getLong("total");
        args.add(size);
        args.add((long) (page - 1) * size);
        final var rows = listings.select("SELECT m.oId,m.groupId,m.status,m.createdAt,s.emojiShareGroupName,s.emojiShareEmojiCount"
                + from + " ORDER BY m.oId DESC LIMIT ? OFFSET ?", args.toArray());
        final var result = new JSONArray();
        for (final JSONObject row : rows) result.put(summary(row, ownerId != null || !"approved".equals(status)));
        return ApiV3Requests.pagination(result, page, size, total);
    }

    public JSONObject detail(final String id, final boolean administrative) throws RepositoryException {
        final var rows = administrative
                ? listings.select("SELECT m.*,s.emojiShareGroupName,s.emojiShareEmojiCount,s.emojiShareSnapshot" + joined()
                        + " WHERE m.oId=?", id)
                : listings.select("SELECT m.*,s.emojiShareGroupName,s.emojiShareEmojiCount,s.emojiShareSnapshot" + joined()
                        + " WHERE m.oId=? AND m.status='approved' AND u.userStatus=?", id, UserExt.USER_STATUS_C_VALID);
        if (rows.size() != 1) throw ApiV3Requests.notFound();
        final var row = rows.getFirst();
        return summary(row, administrative).put("items", entries(row.opt("emojiShareSnapshot")));
    }

    private static JSONObject summary(final JSONObject row, final boolean privateFields) {
        final JSONObject entry = new JSONObject().put("id", row.getString("oId"))
                .put("name", row.getString("emojiShareGroupName")).put("count", row.getInt("emojiShareEmojiCount"))
                .put("submittedAt", row.getLong("createdAt"));
        if (privateFields) entry.put("groupId", row.getString("groupId")).put("status", row.getString("status"));
        return entry;
    }

    public String activeSubmission(final String actor, final String groupId) throws RepositoryException {
        final var current = listings.select("SELECT oId FROM " + listings.getName()
                + " WHERE ownerId=? AND groupId=? AND status IN ('pending','approved') LIMIT 1 FOR UPDATE", actor, groupId);
        return current.isEmpty() ? "" : current.getFirst().getString("oId");
    }

    public String submit(final String actor, final String groupId, final String code) throws RepositoryException {
        final var rows = shares.select("SELECT emojiShareSnapshot FROM " + shares.getName()
                + " WHERE emojiShareCode=? AND emojiShareOwnerUserId=? AND emojiShareGroupId=?", code, actor, groupId);
        if (rows.size() != 1) throw ApiV3Requests.notFound();
        entries(rows.getFirst().opt("emojiShareSnapshot"));
        final String id = Ids.genTimeMillisId();
        if (ApiV3TransactionStatements.execute("INSERT INTO " + listings.getName()
                + " (oId,ownerId,groupId,shareCode,status,createdAt,reviewerId,reviewedAt) VALUES(?,?,?,?,'pending',?,'',0)",
                id, actor, groupId, code, System.currentTimeMillis()) != 1) throw unavailable();
        return id;
    }

    /** 在导入事务中锁定当前上架状态，下架后不能开始新的导入。 */
    public String approvedCode(final String id) throws RepositoryException {
        final var rows = listings.select("SELECT m.shareCode FROM " + listings.getName() + " m JOIN "
                + users.getName() + " u ON u.oId=m.ownerId WHERE m.oId=? AND m.status='approved' AND u.userStatus=? FOR UPDATE",
                id, UserExt.USER_STATUS_C_VALID);
        if (rows.size() != 1) throw ApiV3Requests.notFound();
        return rows.getFirst().getString("shareCode");
    }

    public JSONObject withdraw(final String actor, final String target) throws RepositoryException {
        final var tx = ApiV3Transactions.strict(listings.beginTransaction());
        try {
            final var rows = listings.select("SELECT status FROM " + listings.getName()
                    + " WHERE oId=? AND ownerId=? FOR UPDATE", target, actor);
            if (rows.size() != 1) throw ApiV3Requests.notFound();
            final String status = rows.getFirst().getString("status");
            if ("rejected".equals(status)) throw new ApiV3Exception(409, "market_state_changed", "表情包已停止上架");
            if (!"withdrawn".equals(status) && ApiV3TransactionStatements.execute(
                    "UPDATE " + listings.getName() + " SET status='withdrawn' WHERE oId=? AND ownerId=?", target, actor) != 1)
                throw unavailable();
            tx.commit();
            return new JSONObject().put("id", target).put("status", "withdrawn");
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public void requireAdministrator(final String actor, final boolean lock) throws RepositoryException {
        final var usersFound = users.select("SELECT oId FROM " + users.getName()
                + " WHERE oId=? AND userStatus=? AND userRole=?" + (lock ? " FOR UPDATE" : ""),
                actor, UserExt.USER_STATUS_C_VALID, Role.ROLE_ID_C_ADMIN);
        if (usersFound.size() != 1) throw ApiV3Requests.forbidden();
    }

    public void review(final String actor, final String target, final String previous, final String choice) throws RepositoryException {
        if (!Set.of("approved", "rejected").contains(choice) || !Set.of("pending", "approved").contains(previous)
                || previous.equals(choice)) throw ApiV3Requests.invalid();
        final var tx = ApiV3Transactions.strict(listings.beginTransaction());
        try {
            requireAdministrator(actor, true);
            final int changed = ApiV3TransactionStatements.execute("UPDATE " + listings.getName()
                    + " SET status=?,reviewerId=?,reviewedAt=? WHERE oId=? AND status=?",
                    choice, actor, System.currentTimeMillis(), target, previous);
            if (changed != 1) throw new ApiV3Exception(409, "market_state_changed", "表情包状态已变化，请刷新后继续");
            tx.commit();
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    private static JSONArray entries(final Object snapshot) {
        final JSONArray source = ApiV3EmojiTransferInputs.array(snapshot);
        if (source.length() == 0) throw ApiV3Requests.invalid();
        final JSONArray items = new JSONArray();
        for (int i = 0; i < source.length(); i++) {
            final var entry = ApiV3EmojiTransferInputs.entry(source.get(i));
            final URI image = URI.create(entry.getString("url"));
            if (!"https".equals(image.getScheme()) || !"file.fishpi.cn".equalsIgnoreCase(image.getHost())
                    || image.getPort() != -1 || image.getUserInfo() != null || image.getRawQuery() != null || image.getRawFragment() != null
                    || !image.getRawPath().matches("(?i)/[^%\\\\]+\\.(png|jpe?g|webp|gif|avif)"))
                throw new ApiV3Exception(422, "market_image_not_public", "上架仅支持韵图公开图片，请先上传后重新提交");
            items.put(new JSONObject().put("url", entry.getString("url")).put("name", entry.getString("name")));
        }
        return items;
    }

    private static ApiV3Exception unavailable() {
        return new ApiV3Exception(503, "emoji_market_unavailable", "表情包目录暂不可用");
    }
}
