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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Strings;
import org.b3log.symphony.model.Notification;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.ChatUnreadRepository;
import org.b3log.symphony.repository.NotificationMailRepository;
import org.b3log.symphony.repository.NotificationRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3PostExportFiles;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.util.Mails;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class NotificationMailService {
    private static final Logger LOGGER = LogManager.getLogger(NotificationMailService.class);
    private static final int REPLIES = 1, MENTIONS = 2, MESSAGES = 4;
    private static final long CODE_TTL = TimeUnit.MINUTES.toMillis(10);
    private static final long RESEND_DELAY = TimeUnit.MINUTES.toMillis(2);
    private static final long CHECK_DELAY = TimeUnit.MINUTES.toMillis(10);
    private static final long COMMIT_GRACE = TimeUnit.MINUTES.toMillis(2);
    private static final SecureRandom RANDOM = new SecureRandom();

    @Inject private NotificationMailRepository prefs;
    @Inject private UserRepository users;
    @Inject private NotificationRepository notices;
    @Inject private ChatUnreadRepository unread;
    private final AtomicBoolean processing = new AtomicBoolean();

    public JSONObject settings(final String owner) {
        try {
            final String address = address(owner, false);
            return settings(address, row(owner, false));
        } catch (final RepositoryException error) {
            throw unavailable();
        }
    }

    public JSONObject save(final String owner, final JSONObject input) {
        final int mask = option(input, "replies", REPLIES) | option(input, "mentions", MENTIONS) | option(input, "messages", MESSAGES);
        return inTransaction(() -> {
            final String address = address(owner, true);
            final JSONObject current = row(owner, true);
            final boolean verified = verified(address, current);
            if (mask != 0 && !verified) throw new ApiV3Exception(409, "email_verification_required", "请先验证当前邮箱");
            if (current != null && mask != current.getInt("choiceMask")) {
                final long now = System.currentTimeMillis();
                update("choiceMask=?,checkedThrough=?,pendingThrough=0,nextCheckAt=?", mask, now, mask == 0 ? 0 : now + CHECK_DELAY, owner);
                current.put("choiceMask", mask);
            }
            return settings(address, current);
        });
    }

    public JSONObject sendCode(final String owner) {
        final byte[] entropy = new byte[12];
        RANDOM.nextBytes(entropy);
        final String code = Base64.getUrlEncoder().withoutPadding().encodeToString(entropy);
        final String target = inTransaction(() -> {
            final String address = address(owner, true);
            if (address.isEmpty()) throw new ApiV3Exception(409, "email_unavailable", "请先在账号安全中绑定邮箱");
            final JSONObject current = row(owner, true);
            final long now = System.currentTimeMillis();
            if (verified(address, current)) throw new ApiV3Exception(409, "email_already_verified", "当前邮箱已验证");
            if (current != null && current.getLong("codeSentAt") + RESEND_DELAY > now)
                throw new ApiV3Exception(429, "mail_wait", "验证码已申请，请稍后再试");
            final String proof = hash(code), targetHash = hash(address);
            if (current == null) {
                if (ApiV3TransactionStatements.execute("INSERT INTO " + prefs.getName()
                        + " (oId,codeHash,codeAddressHash,codeSentAt) VALUES(?,?,?,?)", owner, proof, targetHash, now) != 1)
                    throw unavailable();
            } else {
                update("codeHash=?,codeAddressHash=?,codeSentAt=?", proof, targetHash, now, owner);
            }
            return address;
        });
        if (!Mails.sendNotificationVerification(target, code))
            throw new ApiV3Exception(503, "mail_delivery_unavailable", "暂未确认邮件已送出，请检查邮箱后稍后再试");
        return new JSONObject().put("sent", true);
    }

    public JSONObject verify(final String owner, final String code) {
        if (!code.matches("[A-Za-z0-9_-]{16}")) throw ApiV3Requests.invalid();
        return inTransaction(() -> {
            final String address = address(owner, true);
            final JSONObject current = row(owner, true);
            if (verified(address, current)) return settings(address, current);
            final long now = System.currentTimeMillis();
            if (address.isEmpty() || current == null || !hash(address).equals(current.getString("codeAddressHash"))
                    || current.getLong("codeSentAt") + CODE_TTL <= now || !MessageDigest.isEqual(
                    hash(code).getBytes(StandardCharsets.US_ASCII), current.getString("codeHash").getBytes(StandardCharsets.US_ASCII)))
                throw new ApiV3Exception(422, "invalid_mail_code", "验证码不正确或已经失效");
            update("verifiedHash=?,codeHash='',codeAddressHash='',choiceMask=0,checkedThrough=?,pendingThrough=0,nextCheckAt=0",
                    hash(address), now, owner);
            return settings(address, current.put("verifiedHash", hash(address)).put("choiceMask", 0));
        });
    }

    public void sendDue() {
        if (!processing.compareAndSet(false, true)) return;
        try {
            final long now = System.currentTimeMillis();
            final var due = prefs.select("SELECT oId FROM " + prefs.getName()
                    + " WHERE nextCheckAt>0 AND nextCheckAt<=? ORDER BY nextCheckAt,oId LIMIT 30", now);
            ApiV3Transactions.releaseThreadResources();
            for (final JSONObject item : due) {
                try {
                    final Delivery delivery = claim(item.getString("oId"), System.currentTimeMillis());
                    if (delivery == null) continue;
                    if (sendReminder(delivery.address())) acknowledge(delivery);
                    else LOGGER.warn("邮件提醒投递未获确认，等待重试");
                } catch (final RuntimeException failure) {
                    LOGGER.warn("处理邮件提醒失败，等待重试 ({})", failure.getClass().getSimpleName());
                }
            }
        } catch (final RepositoryException ignored) {
            LOGGER.warn("暂无法读取邮件提醒队列");
        } finally {
            processing.set(false);
        }
    }

    boolean sendReminder(final String address) {
        return Mails.sendNotificationReminder(address);
    }

    private record Delivery(String owner, String address, long through, long retryAt) { }

    private Delivery claim(final String owner, final long now) {
        return inTransaction(() -> {
            final String address = address(owner, true);
            final JSONObject current = row(owner, true);
            if (current == null || current.getLong("nextCheckAt") <= 0 || current.getLong("nextCheckAt") > now) return null;
            if (!verified(address, current)) {
                update("verifiedHash='',choiceMask=0,pendingThrough=0,nextCheckAt=0", owner);
                return null;
            }
            final int mask = current.getInt("choiceMask");
            if (mask == 0) {
                update("pendingThrough=0,nextCheckAt=0", owner);
                return null;
            }
            final long retryAt = now + CHECK_DELAY;
            final long pending = current.getLong("pendingThrough");
            final long end = pending > 0 ? pending : Math.max(current.getLong("checkedThrough"), now - COMMIT_GRACE);
            final String from = Long.toString(current.getLong("checkedThrough")), through = Long.toString(end);
            final boolean hasNew = (mask & REPLIES) != 0 && hasNotice(owner, from, through,
                            Notification.DATA_TYPE_C_COMMENTED, Notification.DATA_TYPE_C_COMMENT, Notification.DATA_TYPE_C_REPLY)
                    || (mask & MENTIONS) != 0 && hasNotice(owner, from, through,
                            Notification.DATA_TYPE_C_AT, Notification.DATA_TYPE_C_CHAT_ROOM_AT)
                    || (mask & MESSAGES) != 0 && !unread.select("SELECT oId FROM " + unread.getName()
                            + " WHERE toId=? AND fromId<>? AND messageId>? AND messageId<=? LIMIT 1", owner, owner, from, through).isEmpty();
            if (!hasNew) {
                update("checkedThrough=?,pendingThrough=0,nextCheckAt=?", end, retryAt, owner);
                return null;
            }
            update("pendingThrough=?,nextCheckAt=?", end, retryAt, owner);
            return new Delivery(owner, address, end, retryAt);
        });
    }

    private void acknowledge(final Delivery delivery) {
        inTransaction(() -> {
            ApiV3TransactionStatements.execute("UPDATE " + prefs.getName()
                            + " SET checkedThrough=?,pendingThrough=0 WHERE oId=? AND pendingThrough=? AND nextCheckAt=? AND verifiedHash=?",
                    delivery.through(), delivery.owner(), delivery.through(), delivery.retryAt(), hash(delivery.address()));
            return null;
        });
    }

    private boolean hasNotice(final String owner, final String from, final String through, final Integer... types)
            throws RepositoryException {
        final var args = new ArrayList<Object>(List.of(owner, false, from, through));
        args.addAll(List.of(types));
        final String placeholders = String.join(",", Collections.nCopies(types.length, "?"));
        return !notices.select("SELECT oId FROM " + notices.getName()
                + " WHERE userId=? AND hasRead=? AND oId>? AND oId<=? AND dataType IN (" + placeholders + ") LIMIT 1",
                args.toArray()).isEmpty();
    }

    private String address(final String owner, final boolean lock) throws RepositoryException {
        final var rows = users.select("SELECT userEmail FROM " + users.getName()
                + " WHERE oId=? AND userStatus=?" + (lock ? " FOR UPDATE" : ""), owner, UserExt.USER_STATUS_C_VALID);
        if (rows.size() != 1) return "";
        final String address = rows.getFirst().optString("userEmail");
        if (!Strings.isEmail(address) || address.length() > 255 || address.toLowerCase(Locale.ROOT).endsWith(UserExt.USER_BUILTIN_EMAIL_SUFFIX)) return "";
        return address;
    }

    private JSONObject row(final String owner, final boolean lock) throws RepositoryException {
        final var rows = prefs.select("SELECT * FROM " + prefs.getName() + " WHERE oId=?" + (lock ? " FOR UPDATE" : ""), owner);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private void update(final String assignments, final Object... values) throws RepositoryException {
        ApiV3TransactionStatements.execute("UPDATE " + prefs.getName() + " SET " + assignments + " WHERE oId=?", values);
    }

    private static boolean verified(final String address, final JSONObject current) {
        return !address.isEmpty() && current != null && hash(address).equals(current.getString("verifiedHash"));
    }

    private static JSONObject settings(final String address, final JSONObject current) {
        final boolean verified = verified(address, current);
        final int mask = verified ? current.getInt("choiceMask") : 0;
        return new JSONObject().put("emailAvailable", !address.isEmpty()).put("verified", verified)
                .put("replies", (mask & REPLIES) != 0).put("mentions", (mask & MENTIONS) != 0).put("messages", (mask & MESSAGES) != 0);
    }

    private static int option(final JSONObject input, final String key, final int flag) {
        if (!(input.opt(key) instanceof Boolean enabled)) throw ApiV3Requests.invalid();
        return enabled ? flag : 0;
    }

    private static String hash(final String value) {
        return ApiV3PostExportFiles.sha256(value.getBytes(StandardCharsets.UTF_8));
    }

    private <T> T inTransaction(final TransactionAction<T> action) {
        try {
            final var tx = ApiV3Transactions.strict(prefs.beginTransaction());
            try {
                final T value = action.run();
                tx.commit();
                return value;
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        } catch (final RepositoryException failure) {
            throw unavailable();
        }
    }

    @FunctionalInterface
    private interface TransactionAction<T> {
        T run() throws RepositoryException;
    }

    private static ApiV3Exception unavailable() {
        return new ApiV3Exception(503, "notification_mail_unavailable", "邮件提醒设置暂不可用");
    }
}
