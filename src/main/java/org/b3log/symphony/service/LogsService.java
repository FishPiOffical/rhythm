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

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.http.RequestContext;
import org.b3log.latke.ioc.BeanManager;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.service.annotation.Service;
import org.b3log.latke.util.Requests;
import org.b3log.symphony.processor.LogsProcessor;
import org.b3log.symphony.processor.channel.LogsChannel;
import org.b3log.symphony.repository.ChatRoomRepository;
import org.b3log.symphony.repository.LogsRepository;
import org.b3log.symphony.util.Escapes;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * @author fangcong
 * @version 0.0.1
 * @since Created by work on 2022-02-12 22:58
 **/
@Service
public class LogsService {

    private static final Logger LOGGER = LogManager.getLogger(LogsService.class);

    @Inject
    private LogsRepository logsRepository;

    public static void log(String type, String key1, String key2, String key3, String data, boolean isPublic) {
        try {
            // 写表
            final BeanManager beanManager = BeanManager.getInstance();
            final LogsRepository logsRepository = beanManager.getReference(LogsRepository.class);
            final Transaction transaction = logsRepository.beginTransaction();
            logsRepository.add(type, key1, key2, key3, data, isPublic);
            transaction.commit();

            // 向WS发送消息
            if (isPublic) {
                JSONObject messageJSON = new JSONObject();
                messageJSON.put("type", type);
                messageJSON.put("key1", key1);
                messageJSON.put("key2", key2);
                messageJSON.put("key3", key3);
                messageJSON.put("data", data);
                LogsChannel.sendMsg(messageJSON.toString());
            }
        } catch (Exception e) {
            LOGGER.log(Level.ERROR, "Unable to log", e);
        }
    }

    public static void censorLog(RequestContext context, String userName, String text) {
        try {
            log("censor-log", getTime(), getAddress(context), userName, text, false);
        } catch (Exception ignored) {
        }
    }

    public static void simpleLog(RequestContext context, String module, String message) {
        log("simple", getTime(), getAddress(context), module, message, true);
    }

    /**
     * Adds an application point log in the caller's current transaction.
     *
     * @return log payload for websocket publication after commit
     */
    public JSONObject addAppPointLogInCurrentTransaction(final RequestContext context, final boolean income,
                                                         final String appName, final String scene,
                                                         final String userName, final int point,
                                                         final String memo) throws RepositoryException {
        final String key1 = getTime();
        final String key2 = getAddress(context);
        final String key3 = income ? "应用发放积分" : "应用扣除积分";
        final String data = "应用: " + Escapes.escapeHTML(appName)
                + "，场景: " + sceneLabel(scene)
                + "，用户: " + Escapes.escapeHTML(userName)
                + "，积分: " + point
                + "，备注: " + Escapes.escapeHTML(memo);
        logsRepository.add("simple", key1, key2, key3, data, true);

        return new JSONObject()
                .put("type", "simple")
                .put("key1", key1)
                .put("key2", key2)
                .put("key3", key3)
                .put("data", data);
    }

    /**
     * Publishes a committed public log to websocket clients.
     */
    public static void publishPublicLog(final JSONObject log) {
        try {
            LogsChannel.sendMsg(log.toString());
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Unable to publish public log", e);
        }
    }

    private String sceneLabel(final String scene) {
        return switch (scene) {
            case "payment" -> "支付";
            case "point_issue" -> "发放";
            case "game_payment" -> "游戏扣款";
            case "game_reward" -> "游戏奖励";
            case "game_refund" -> "游戏退款";
            case "refund" -> "退款";
            case "transfer" -> "转账";
            default -> "应用操作";
        };
    }

    /** 历史调用兼容；撤回链改用同事务快照审计，不能在删除后调用此读取方法。 */
    @Deprecated
    public static void chatroomLog(RequestContext context, String oId, String userName) {
        final BeanManager beanManager = BeanManager.getInstance();
        final ChatRoomRepository chatRoomRepository = beanManager.getReference(ChatRoomRepository.class);
        try {
            JSONObject messageInfo = chatRoomRepository.get(oId);
            // key3 存 oId，方便按 type+key3 精确查询，避免全表 LIKE 扫描
            log("cr-revoke", getTime(), getAddress(context), oId, messageInfo.toString(), false);
        } catch (Exception ignored) {
        }
    }

    /** 撤回正文审计加入调用方事务，使用已锁定的删除前快照，不重新读取消息或独立提交。 */
    public void addChatroomRevokeInCurrentTransaction(final JSONObject message, final String actorId,
                                                     final String actorName, final String address) throws RepositoryException {
        if (!logsRepository.hasTransactionBegun()) {
            throw new IllegalStateException("chat withdrawal audit transaction required");
        }
        // 保留举报后台使用的聊天行结构；操作者来自锁定账号，不采信客户端或消息作者快照。
        final String messageId = message.getString(Keys.OBJECT_ID);
        final JSONObject snapshot = new JSONObject()
                .put(Keys.OBJECT_ID, messageId)
                .put("content", message.getString("content"))
                .put("actorId", actorId)
                .put("actorName", actorName);
        // 原文仅存非公开审计表，不使用会吞错、另开事务或广播公开日志的 log 方法。
        logsRepository.add("cr-revoke", getTime(), address == null ? "" : address,
                messageId, snapshot.toString(), false);
    }

    public static void commentLog(RequestContext context, String userName, JSONObject text) {
        try {
            log("comment-remove", getTime(), getAddress(context), userName, text.toString(), false);
        } catch (Exception ignored) {
        }
    }

    /** Called after withdrawal commits; do not re-read the removed message or log its private body. */
    public static void chatLog(RequestContext context, String oId, String userName) {
        try {
            log("chat-revoke", getTime(), getAddress(context), userName,
                    new JSONObject().put("messageId", oId).toString(), false);
        } catch (Exception ignored) {
        }
    }

    public static String getTime() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
    }

    public static String getAddress(RequestContext context) {
        String address = Requests.getRemoteAddr(context.getRequest());
        try {
            String[] splitAddress = address.split("\\.");
            address = "";
            for (int i = 0; i < splitAddress.length - 1; i++) {
                address += splitAddress[i] + ".";
            }
            address += "*";
        } catch (Exception ignored) {
        }
        return address;
    }
}
