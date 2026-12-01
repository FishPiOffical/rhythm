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
import org.b3log.symphony.model.Permission;
import org.b3log.symphony.model.Role;
import org.b3log.symphony.repository.ApiV3IdentityReviewerRepository;
import org.b3log.symphony.repository.CultivationDrawResultRepository;
import org.b3log.symphony.repository.PointtransferRepository;
import org.b3log.symphony.repository.UserRepository;
import org.json.JSONObject;
import org.testng.Assert;

import java.util.List;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 在隔离库执行真实报表 SQL，使用标准管理员授权夹具。 */
public class CultivationDrawReportTest {
    public static void main(String[] args) throws Exception {
        ApiV3ManagedBubbleTest.initialize();
        try (var f = new ApiV3SecurityTest.F()) {
            var service = new CultivationDrawReportService();
            var manager = new ApiV3AdminService() {
                Transaction begin() { return f.begin(); }
            };
            var users = new UserRepository() {
                public String getName() { return "u"; }
                public List<JSONObject> select(String query, Object... params) throws RepositoryException {
                    return f.selectSQL(query, params);
                }
            };
            for (String field : List.of("userName", "userNickname", "userEmail", "userAvatarType", "userAvatarURL"))
                sql(f.db, "ALTER TABLE u ADD COLUMN " + field + " TEXT DEFAULT ''");
            sql(f.db, "UPDATE u SET userRole=?,userName='owner' WHERE oId='1'", Role.ROLE_ID_C_ADMIN);
            inject(manager, "users", users);
            inject(manager, "proofs", f.proof);
            inject(manager, "roleQueryService", new RoleQueryService() {
                public Set<String> getPermissions(String role) {
                    return Set.of(Permission.PERMISSION_ID_C_MENU_ADMIN); // 普通角色即使具备菜单也不能读。
                }
            });
            inject(manager, "reviewers", new ApiV3IdentityReviewerRepository() {
                public List<JSONObject> select(String query, Object... params) { return List.of(); }
            });
            inject(service, "admin", manager);
            inject(service, "users", users);
            inject(service, "results", new CultivationDrawResultRepository() {
                public String getName() { return "draw_result"; }
            });
            inject(service, "transfers", new PointtransferRepository() {
                public String getName() { return "draw_debit"; }
                public List<JSONObject> select(String query, Object... params) throws RepositoryException {
                    return f.selectSQL(query, params);
                }
            });
            sql(f.db, "CREATE TABLE draw_debit(oId TEXT PRIMARY KEY,fromId TEXT,toId TEXT,sum INT,time BIGINT,type INT,dataId TEXT,sourceScene TEXT)");
            sql(f.db, "CREATE TABLE draw_result(oId TEXT PRIMARY KEY,artifact TEXT,won INT)");
            sql(f.db, "INSERT INTO draw_debit VALUES "
                    + "('a','1','sys',256,1,60,'修仙神器抽取·凝霞丹瓶','cultivation.artifact-draw'),"
                    + "('b','1','sys',128,2,60,'修仙神器抽取·山海留影镜','cultivation.artifact-draw'),"
                    + "('c','deleted','sys',144,3,60,'修仙神器抽取·听澜铃','cultivation.artifact-draw'),"
                    + "('d','1','sys',512,4,60,'坊市兑换','cultivation.gear-buy')");
            sql(f.db, "INSERT INTO draw_result VALUES ('a','bottle',1), ('c','mist-bell',0)");

            var member = new JSONObject().put("tokenId", "102").put("user", new JSONObject().put("oId", "2"));
            error(403, () -> service.report(member, null, null, "", "", "", "detail", 1, 20));
            var admin = identity();
            var ledger = service.report(admin, null, null, "", "", "", "detail", 1, 20);
            var totals = ledger.getJSONObject("summary");
            Assert.assertEquals(totals.getLong("spentPoints"), 528L);
            Assert.assertEquals(totals.getInt("drawCount"), 3);
            Assert.assertEquals(totals.getInt("playerCount"), 2);
            Assert.assertEquals(totals.getInt("winCount"), 1);
            var entries = ledger.getJSONArray("items");
            Assert.assertEquals(entries.getJSONObject(0).getString("result"), "missed");
            Assert.assertTrue(entries.getJSONObject(0).isNull("userName"));
            Assert.assertEquals(entries.getJSONObject(1).getString("result"), "unknown");
            Assert.assertEquals(entries.getJSONObject(2).getString("result"), "won");
            var page = service.report(admin, null, null, "owner", "", "", "player", 1, 1);
            var player = page.getJSONArray("items").getJSONObject(0);
            Assert.assertEquals(player.getLong("spentPoints"), 384L);
            Assert.assertEquals(player.getInt("unknownCount"), 1);
            Assert.assertEquals(player.getInt("drawCount"), 2);
            var unknown = service.report(admin, null, null, "1", "mirror", "unknown", "detail", 1, 20);
            Assert.assertEquals(unknown.getJSONObject("summary").getLong("spentPoints"), 128L);
            Assert.assertEquals(unknown.getJSONArray("items").getJSONObject(0).getString("transferId"), "b");
            var pastEnd = service.report(admin, null, null, "", "", "", "detail", 4, 1);
            Assert.assertTrue(pastEnd.getJSONArray("items").isEmpty());
            Assert.assertTrue(pastEnd.getJSONObject("summary").similar(totals));
        }
        System.out.println("修仙抽奖积分报表回归通过");
    }
}
