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

import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.symphony.repository.CultivationPlayerRepository;
import org.b3log.symphony.repository.UserRepository;
import org.json.JSONObject;
import org.testng.Assert;

import java.util.List;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 覆盖跨页并列、榜外本人、飞升和非法进度；生成列表达式由 MySQL 迁移验证。 */
public class CultivationRankingTest {
    public static void main(String[] args) throws Exception {
        ApiV3ManagedBubbleTest.initialize();
        try (var f = new ApiV3SecurityTest.F() {
            @Override List<JSONObject> selectSQL(String query, Object... params) throws RepositoryException {
                return super.selectSQL(query.replace(" FOR SHARE", ""), params);
            }
        }) {
            var service = new CultivationRankingService();
            inject(service, "proofs", f.proof);
            inject(service, "users", new UserRepository() {
                public String getName() { return "u"; }
            });
            inject(service, "players", new CultivationPlayerRepository() {
                public String getName() { return "cult_rank_test"; }
                public Transaction beginTransaction() { return f.begin(); }
                public List<JSONObject> select(String query, Object... params) throws RepositoryException {
                    return f.selectSQL(query, params);
                }
            });
            sql(f.db, "ALTER TABLE u ADD COLUMN userName TEXT");
            sql(f.db, "ALTER TABLE u ADD COLUMN userNickname TEXT");
            sql(f.db, "INSERT INTO u (oId,userStatus) VALUES ('3',0),('4',0),('5',0),('6',1),('7',0)");
            sql(f.db, "UPDATE u SET userName='member-'||oId");
            sql(f.db, "CREATE TABLE cult_rank_test(oId TEXT PRIMARY KEY,rankRealm INTEGER,rankXp INTEGER)");
            sql(f.db, "INSERT INTO cult_rank_test VALUES ('1',0,8000),('2',9,112500000000),('3',9,111000000000),"
                    + "('4',0,8000),('5',1,0),('6',9,112500000000),('7',0,100001)");
            var board = service.read(identity(), 1, 1);
            var me = board.getJSONObject("me");
            Assert.assertEquals(board.getJSONObject("pagination").getInt("total"), 5);
            Assert.assertEquals(me.getLong("rank"), 4L);
            Assert.assertTrue(me.getBoolean("tied"));
            var top = board.getJSONArray("list").getJSONObject(0);
            Assert.assertEquals(top.getString("userId"), "2");
            Assert.assertEquals(top.getLong("rank"), 1L);
            Assert.assertTrue(top.getBoolean("ascended") && top.getBoolean("tied"));
            var second = service.read(identity(), 2, 1).getJSONArray("list").getJSONObject(0);
            Assert.assertEquals(second.getString("userId"), "3");
            Assert.assertEquals(second.getLong("rank"), 1L);
            var third = service.read(identity(), 3, 1).getJSONArray("list").getJSONObject(0);
            Assert.assertEquals(third.getLong("rank"), 3L);
            Assert.assertFalse(third.getBoolean("tied"));
            Assert.assertEquals(third.getString("realmName"), "筑基");
            var past = service.read(identity(), 10, 1);
            Assert.assertEquals(past.getJSONArray("list").length(), 0);
            Assert.assertTrue(past.getJSONObject("me").similar(me));
            sql(f.db, "DELETE FROM cult_rank_test WHERE oId='1'");
            Assert.assertTrue(service.read(identity(), 1, 1).isNull("me"));
            sql(f.db, "DELETE FROM cult_rank_test");
            var empty = service.read(identity(), 1, 20);
            Assert.assertEquals(empty.getJSONObject("pagination").getInt("total"), 0);
            Assert.assertEquals(empty.getJSONArray("list").length(), 0);
            Assert.assertTrue(empty.isNull("me"));
        }
        System.out.println("修仙境界榜回归通过");
    }
}
