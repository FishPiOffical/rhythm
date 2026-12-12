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

import org.json.JSONObject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** 仅按发送者索引和入库毫秒 ID 汇总。无索引的旧库不能回退到逐人扫描聊天室。 */
final class YearbookChatStats {
    private static final long START = LocalDate.of(2026, 1, 1).atStartOfDay().toInstant(ZoneOffset.ofHours(8)).toEpochMilli();

    private YearbookChatStats() {
    }

    static void append(final Connection connection, final String tablePrefix, final String userId,
                       final long asOf, final JSONObject report) throws SQLException {
        if (!tablePrefix.matches("[A-Za-z0-9_]+")) {
            throw new SQLException("无法识别表前缀");
        }
        final String table = tablePrefix + "_chat_room";
        try (PreparedStatement probe = connection.prepareStatement("""
                SELECT /*+ MAX_EXECUTION_TIME(500) */ 1 FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = ? AND index_name = 'idx_yearbook_sender_id'
                    AND seq_in_index = 1 AND column_name = 'yearbookSender' AND is_visible = 'YES'
                """)) {
            probe.setString(1, table);
            try (ResultSet rows = probe.executeQuery()) {
                if (!rows.next()) {
                    return;
                }
            }
        }
        // 北京时间元旦为分桶原点，不依赖 JDBC 或数据库服务器的默认时区。
        final String sql = """
                SELECT /*+ MAX_EXECUTION_TIME(1000) */ (CAST(oId AS UNSIGNED) - ?) DIV 3600000 AS bucket,
                       COUNT(*) AS total
                FROM `%s` FORCE INDEX (idx_yearbook_sender_id)
                WHERE yearbookSender = ? AND oId >= ? AND oId < ? AND oId REGEXP '^[0-9]{13}$'
                GROUP BY bucket ORDER BY bucket
                """.formatted(table);
        final long[] hours = new long[24];
        long total = 0;
        int days = 0;
        int lastDay = -1;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, START);
            statement.setString(2, userId);
            statement.setString(3, Long.toString(START));
            statement.setString(4, Long.toString(asOf));
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    final int bucket = rows.getInt(1);
                    final long count = rows.getLong(2);
                    if (bucket / 24 != lastDay) {
                        lastDay = bucket / 24;
                        days++;
                    }
                    hours[bucket % 24] += count;
                    total += count;
                }
            }
        }
        report.put("chatDays", days).put("messages", total);
        if (total > 0) {
            int peak = 0;
            for (int i = 1; i < hours.length; i++) {
                if (hours[i] > hours[peak]) {
                    peak = i;
                }
            }
            report.put("chatHour", peak);
        }
    }
}
