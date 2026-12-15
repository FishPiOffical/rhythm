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
import org.b3log.latke.repository.jdbc.JdbcRepository;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Permission;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONObject;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Semaphore;

/** Only first-party administrators may view the aggregate report. */
@Service
public class ApiV3AdminPointEconomyService {
    private static final Semaphore READERS = new Semaphore(1);
    @Inject
    private ApiV3AdminService admin;
    @Inject
    private PointtransferRepository transfers;
    @Inject
    private UserRepository users;

    public JSONObject report(final JSONObject identity, final int days) {
        if (days != 7 && days != 30 && days != 90) throw ApiV3Requests.invalid();
        try {
            // Do not retain authentication row locks while scanning the ledger.
            authorize(identity);
            if (!READERS.tryAcquire()) throw ApiV3AdminService.unavailable();
            try {
                final JSONObject report = snapshot(days);
                authorize(identity);
                return report;
            } finally {
                READERS.release();
            }
        } catch (final ApiV3Exception e) {
            throw e;
        } catch (final Exception e) {
            throw ApiV3AdminService.unavailable();
        }
    }

    private void authorize(final JSONObject identity) throws RepositoryException {
        final Transaction tx = admin.begin();
        try {
            admin.authorizeInCurrentTransaction(identity, "profile.read", Permission.PERMISSION_ID_C_MENU_ADMIN, true);
            tx.commit();
        } finally {
            ApiV3AdminService.rollbackIfActive(tx);
        }
    }

    private JSONObject snapshot(final int days) throws SQLException {
        final Transaction tx = admin.begin();
        try {
            final Connection connection = JdbcRepository.TX.get().getConnection();
            if (connection.getTransactionIsolation() != Connection.TRANSACTION_SERIALIZABLE) {
                connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                if (connection.getTransactionIsolation() != Connection.TRANSACTION_REPEATABLE_READ) {
                    throw ApiV3AdminService.unavailable();
                }
            }
            final JSONObject result = PointEconomyReport.read(connection, transfers.getName(), users.getName(),
                    days, System.currentTimeMillis());
            tx.commit();
            return result;
        } finally {
            ApiV3AdminService.rollbackIfActive(tx);
        }
    }
}
