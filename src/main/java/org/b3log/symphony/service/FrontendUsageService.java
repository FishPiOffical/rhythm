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
import org.b3log.symphony.repository.FrontendUsageRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3TransactionStatements;
import org.b3log.symphony.util.ApiV3Transactions;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 每个账号每日一行；允许同一个账号的两个站点标记同时成立。 */
@Service
public class FrontendUsageService {
    private static final Logger LOGGER = LogManager.getLogger(FrontendUsageService.class);
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    public enum Frontend { MODERN, CLASSIC }

    @Inject private FrontendUsageRepository usage;

    /** 身份由各站当前认证给出。在独立事务严格提交成功后返回入账日期。 */
    public LocalDate record(final String userId, final Frontend frontend) {
        if (userId == null || userId.isBlank() || userId.length() > 19) {
            throw new IllegalArgumentException("需要有效的账号 ID");
        }
        Objects.requireNonNull(frontend);
        if (usage.hasTransactionBegun()) throw new IllegalStateException("前端使用记录需要独立事务");
        final LocalDate day = LocalDate.now(ZONE);
        final boolean modern = frontend == Frontend.MODERN;
        try {
            final var tx = ApiV3Transactions.strict(usage.beginTransaction());
            try {
                // 同一日同一账号争用同一主键，只置本端标志，保留其他连接已经写入的标志。
                ApiV3TransactionStatements.execute("INSERT INTO `" + usage.getName()
                        + "` (oId,usageDay,modern,classic) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE "
                        + (modern ? "modern=1" : "classic=1"), day + ":" + userId, day.toString(), modern ? 1 : 0, modern ? 0 : 1);
                tx.commit();
                return day;
            } finally {
                if (tx.isActive()) tx.rollback();
            }
        } catch (Exception e) {
            LOGGER.warn("写入前端使用统计失败", e);
            throw new ApiV3Exception(503, "unavailable", "前端使用统计暂不可用");
        }
    }

    /** 在已完成工作台授权的读取事务中调用。没有首笔采集时返回未知。 */
    JSONObject recentInCurrentTransaction() throws RepositoryException {
        final String table = "`" + usage.getName() + "`";
        final var start = usage.select("SELECT usageDay FROM " + table + " ORDER BY usageDay LIMIT 1");
        if (start.isEmpty()) return null;
        final LocalDate since = LocalDate.parse(start.getFirst().getString("usageDay"));
        final LocalDate today = LocalDate.now(ZONE);
        final List<JSONObject> rows = usage.select("SELECT usageDay,SUM(modern) AS modern,SUM(classic) AS classic,"
                + "SUM(modern*classic) AS bothCount,COUNT(*) AS accountCount FROM " + table
                + " WHERE usageDay BETWEEN ? AND ? GROUP BY usageDay", today.minusDays(6).toString(), today.toString());
        return report(today, since, rows);
    }

    static JSONObject report(final LocalDate today, final LocalDate since, final List<JSONObject> rows) {
        final Map<String, JSONObject> counts = new HashMap<>();
        for (final var row : rows) counts.put(row.getString("usageDay"), row);
        final JSONArray days = new JSONArray();
        for (LocalDate day = today; days.length() < 7 && !day.isBefore(since); day = day.minusDays(1)) {
            final JSONObject row = counts.get(day.toString());
            days.put(new JSONObject().put("date", day.toString())
                    .put("modern", row == null ? 0L : row.getLong("modern"))
                    .put("classic", row == null ? 0L : row.getLong("classic"))
                    .put("both", row == null ? 0L : row.getLong("bothCount"))
                    .put("total", row == null ? 0L : row.getLong("accountCount")));
        }
        return new JSONObject().put("timezone", ZONE.getId()).put("since", since.toString()).put("days", days);
    }
}
