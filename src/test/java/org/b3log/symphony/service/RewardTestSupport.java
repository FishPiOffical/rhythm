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

import org.b3log.latke.Latkes;
import org.b3log.latke.repository.Transaction;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/** 仅使用内存库。测试结束时恢复配置，不影响其他套件。 */
public abstract class RewardTestSupport {
    private final Map<String, Object> original = new HashMap<>();

    @BeforeClass
    public void initialize() throws Exception {
        final Properties noDb = new Properties();
        noDb.setProperty("runtimeDatabase", "NONE");
        for (final String name : List.of("latkeProps", "localProps")) {
            final var field = Latkes.class.getDeclaredField(name);
            field.setAccessible(true);
            original.put(name, field.get(null));
            field.set(null, noDb);
        }
    }

    @AfterClass(alwaysRun = true)
    public void restore() throws Exception {
        for (final var item : original.entrySet()) {
            final var field = Latkes.class.getDeclaredField(item.getKey());
            field.setAccessible(true);
            field.set(null, item.getValue());
        }
    }

    static class Memory implements AutoCloseable {
        final Connection db = DriverManager.getConnection("jdbc:sqlite::memory:");
        boolean active;
        boolean loseCommitAck;

        Memory() throws SQLException { }

        final Transaction begin() {
            Assert.assertFalse(active);
            active = true;
            try { db.setAutoCommit(false); } catch (SQLException e) { throw new RuntimeException(e); }
            return new Transaction() {
                @Override public boolean isActive() { return active; }
                @Override public void commit() {
                    try {
                        db.commit();
                        db.setAutoCommit(true);
                        active = false;
                        if (loseCommitAck) {
                            loseCommitAck = false;
                            throw new IllegalStateException("模拟提交回执丢失");
                        }
                    } catch (SQLException e) { throw new RuntimeException(e); }
                }
                @Override public void rollback() {
                    try { db.rollback(); db.setAutoCommit(true); active = false; }
                    catch (SQLException e) { throw new RuntimeException(e); }
                }
            };
        }

        @Override public void close() throws SQLException { db.close(); }
    }
}
