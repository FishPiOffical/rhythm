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
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.repository.Transaction;
import org.b3log.latke.util.Ids;
import org.b3log.symphony.model.CommunityFund;
import org.b3log.symphony.model.Permission;
import org.b3log.symphony.model.Role;
import org.b3log.symphony.repository.*;
import org.b3log.symphony.util.ApiV3PointTransferInputs;
import org.b3log.symphony.util.ApiV3Requests;
import org.json.JSONObject;
import org.testng.Assert;

import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

/** 仅使用临时 SQLite。身份、通知和仓库适配，真实转账、回执、基金及事务边界。 */
public class CommunityFundTest {
    static class Fixture extends ApiV3IdentityApplicationTest.Fixture {
        final ApiV3PointTransferService transfers = new ApiV3PointTransferService();
        final CommunityFundService fund = new CommunityFundService();
        final JSONObject identity = new JSONObject().put("user", new JSONObject().put("oId", "1"));
        boolean authorized = true;

        Fixture() throws Exception {
            sql(db, "ALTER TABLE u ADD COLUMN userPoint INT DEFAULT 5000");
            sql(db, "ALTER TABLE u ADD COLUMN userUsedPoint INT DEFAULT 0");
            sql(db, "ALTER TABLE u ADD COLUMN userName TEXT DEFAULT 'sender'");
            sql(db, "UPDATE u SET userName='receiver' WHERE oId='2'");
            sql(db, "CREATE TABLE ledger(oId TEXT PRIMARY KEY,fromId TEXT,toId TEXT,type INT,sum INT,"
                    + "sourceScene TEXT,sourceRequestId TEXT,dataId TEXT,time BIGINT,fromBalance INT,toBalance INT)");
            sql(db, "CREATE TABLE ix(oId TEXT PRIMARY KEY,userId TEXT,rawId TEXT)");
            sql(db, "CREATE TABLE funds(oId TEXT PRIMARY KEY,received INT,taskPaid INT,rewardPaid INT)");
            sql(db, "CREATE TABLE entries(oId TEXT PRIMARY KEY,kind TEXT,referenceId TEXT,transferId TEXT,actorId TEXT,userId TEXT,amount INT,createdAt INT)");
            sql(db, "CREATE TABLE notices(oId TEXT PRIMARY KEY)");
            sql(db, "CREATE TABLE growth(oId TEXT PRIMARY KEY,userId TEXT,grantedMask INT)");
            sql(db, "INSERT INTO growth VALUES('N:2','2',2)");
            final var admin = new ApiV3AdminService() {
                AuthorizedActor authorizeInCurrentTransaction(JSONObject identity, String scope, String permission, boolean requireAdmin) {
                    Assert.assertTrue(active() && requireAdmin && Set.of("profile.read","settings.write").contains(scope));
                    Assert.assertEquals(permission, Permission.PERMISSION_ID_C_MENU_ADMIN);
                    if (!authorized) throw ApiV3Requests.forbidden();
                    return new AuthorizedActor(identity.getJSONObject("user"), "1", "manager", Role.ROLE_ID_C_ADMIN,
                            Set.of(permission), true, false);
                }
            };
            final var users = new UserRepository() {
                public String getName() { return "u"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
                public JSONObject getForUpdate(String id) throws RepositoryException {
                    return selectSQL("SELECT * FROM u WHERE oId=? FOR UPDATE", id).getFirst();
                }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE u SET userPoint=? WHERE oId=?", row.getInt("userPoint"), id);
                }
                public void updateColumnsInCurrentTransaction(String id, JSONObject row) throws RepositoryException { update(id, row); }
                public void evictSettingsCaches(String id) { }
            };
            final var ledger = new PointtransferRepository() {
                public String getName() { return "ledger"; }
                public Transaction beginTransaction() { return begin(); }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
                public String add(JSONObject row) throws RepositoryException {
                    final String id = Ids.genTimeMillisId();
                    sql(writer, "INSERT INTO ledger VALUES(?,?,?,?,?,?,?,?,?,?,?)", id, row.get("fromId"), row.get("toId"),
                            row.get("type"), row.get("sum"), row.optString("sourceScene"), row.optString("sourceRequestId"),
                            row.optString("dataId"), row.getLong("time"), row.getInt("fromBalance"), row.getInt("toBalance"));
                    return id;
                }
            };
            final var index = new PointtransferRedcRepository() {
                public String getName() { return "ix"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            };
            final var requests = new ApiV3RequestRepository() {
                public String getName() { return "receipt"; }
                public Transaction beginTransaction() { return begin(); }
                public boolean hasTransactionBegun() { return active(); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
                public String add(JSONObject row) throws RepositoryException {
                    sql(writer, "INSERT INTO receipt VALUES(?,?,?,?,?,?)", row.getString("oId"), row.getString("userId"),
                            row.getString("operation"), row.getString("requestHash"), row.getString("responseJson"), row.getLong("createdAt"));
                    return row.getString("oId");
                }
                public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(writer, "UPDATE receipt SET responseJson=? WHERE oId=?", row.getString("responseJson"), id);
                }
            };
            final var notify = new NotificationMgmtService() {
                public void publishRefreshNotification(String id) { }
                public void addPointTransferNotificationInCurrentTransaction(String user, String transfer) throws RepositoryException {
                    sql(writer, "INSERT INTO notices VALUES(?)", transfer);
                }
            };
            final var points = new PointtransferMgmtService();
            inject(admin, "requests", requests);
            inject(points, "userRepository", users);
            inject(points, "pointtransferRepository", ledger);
            inject(transfers, "transfers", ledger);
            inject(transfers, "memberships", new MembershipRepository() {
                public List<JSONObject> select(String q, Object... args) { return List.of(); }
            });
            inject(transfers, "users", users);
            inject(transfers, "points", points);
            inject(transfers, "fund", fund);
            inject(transfers, "requests", requests);
            inject(transfers, "transferIndex", index);
            inject(transfers, "notificationService", notify);
            inject(transfers, "notifications", new NotificationRepository() {
                public String add(JSONObject row) throws RepositoryException {
                    final String id = Ids.genTimeMillisId();
                    sql(writer, "INSERT INTO notices VALUES(?)", id);
                    return id;
                }
            });
            inject(fund, "admin", admin);
            inject(fund, "index", index);
            inject(fund, "users", users);
            inject(fund, "notifications", notify);
            inject(fund, "points", points);
            inject(fund, "funds", new CommunityFundRepository() {
                public String getName() { return "funds"; }
                public boolean hasTransactionBegun() { return active(); }
                public void ensureTotal() throws RepositoryException { sql(writer, "INSERT OR IGNORE INTO funds VALUES('total',0,0,0)"); }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            });
            inject(fund, "entries", new CommunityFundEntryRepository() {
                public String getName() { return "entries"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            });
            sql(db, "CREATE TABLE posts(oId TEXT PRIMARY KEY,articleAuthorId TEXT,articleStatus INT,articleAnonymous INT,"
                    + "articleShowInList INT,articleType INT,articleTags TEXT,isGoodArticle TEXT)");
            sql(db, "INSERT INTO posts VALUES('81','1',0,0,1,5,'问答','no'),('82','2',0,0,1,0,'原创','yes')");
            sql(db, "CREATE TABLE answers(oId TEXT PRIMARY KEY,commentAuthorId TEXT,commentOnArticleId TEXT,"
                    + "commentContent TEXT,commentStatus INT,commentAnonymous INT,commentVisible INT)");
            sql(db, "INSERT INTO answers VALUES('91','2','81','这里的一次性处理应当放在事务提交之后，再读取订单核对余额。',0,0,0)");
            inject(fund, "articles", new ArticleRepository() {
                public String getName() { return "posts"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            });
            inject(fund, "comments", new CommentRepository() {
                public String getName() { return "answers"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            });
            inject(fund, "growth", new GrowthRewardRepository() {
                public String getName() { return "growth"; }
                public List<JSONObject> select(String q, Object... args) throws RepositoryException { return selectSQL(q, args); }
            });
        }

        int val(String query) throws RepositoryException { return rows(db, query).getFirst().getInt("n"); }
        JSONObject send(int amount, String key) throws Exception {
            return transfers.transfer("1", new JSONObject().put("userName", "receiver").put("amount", amount), key);
        }
    }

    public static void main(String[] args) throws Exception {
        final var p = new Properties();
        p.setProperty("runtimeDatabase", "NONE");
        p.setProperty("runtimeCache", "LOCAL_LRU");
        p.setProperty("contextPath", "");
        Latkes.setLatkeProps(p);
        Latkes.setLocalProps(p);
        for (int v : new int[]{2, 5, 99, 100, 199, 200, Integer.MAX_VALUE}) {
            Assert.assertEquals(ApiV3PointTransferInputs.fee(v, false), v / 100);
            Assert.assertEquals(ApiV3PointTransferInputs.fee(v, true), 0);
        }
        CommunityFund state = new CommunityFund(0, 0, 0);
        for (int i = 1; i <= 10000; i++) {
            state = state.collect(1);
            final JSONObject report = state.summary();
            Assert.assertTrue(report.getInt("pending") >= 0 && report.getInt("pending") <= 2);
            Assert.assertEquals(state.available(true) + state.available(false) + report.getLong("burned") + report.getLong("pending"), (long) i);
        }
        System.out.println("PASS 2/99/100 转账边界与累计分配守恒");
        final var packet = new JSONObject().put("feeRecipientId", "sys").put("transferId", "123").put("taxTransferId", "")
                .put("result", new JSONObject().put("id","77").put("createdAt",100).put("principalPoints",100)
                        .put("poolPoints",95).put("taxPoints",5));
        final var project = ApiV3ChatRedPacketService.class.getDeclaredMethod("creationResult", JSONObject.class);
        project.setAccessible(true);
        Assert.assertEquals(((JSONObject) project.invoke(null, packet)).getInt("taxPoints"), 5);
        packet.put("feeRecipientId","99").put("taxTransferId","124");
        Assert.assertEquals(((JSONObject) project.invoke(null, packet)).getInt("taxPoints"), 5);
        packet.put("feeRecipientId","sys");
        Assert.expectThrows(java.lang.reflect.InvocationTargetException.class, () -> project.invoke(null, packet));
        System.out.println("PASS 新旧红包含费回执兼容且拒绝二次划款的异常回执");
        try (var f = new Fixture()) {
            Assert.assertEquals(f.send(99, "tiny").getInt("feePoints"), 0);
            Assert.assertEquals(f.fund.report(f.identity).getInt("received"), 0);
            f.writeFault = "UPDATE `funds`";
            error(503, () -> f.send(1000, "paid"));
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM ledger"), 1);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM entries"), 0);
            f.writeFault = "";
            final JSONObject result = f.send(1000, "paid");
            Assert.assertEquals(result.getInt("feePoints"), 10);
            Assert.assertEquals(result.getInt("receivedPoints"), 990);
            Assert.assertTrue(result.similar(f.send(1000, "paid")));
            error(409, () -> f.send(2000, "paid"));
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM entries"), 1);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM notices"), 2);
            Assert.assertEquals(f.val("SELECT userPoint n FROM u WHERE oId='1'"), 3901);
            Assert.assertEquals(f.val("SELECT userPoint n FROM u WHERE oId='2'"), 6089);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM ix WHERE userId='sys'"), 0);
            Assert.assertEquals(f.fund.report(f.identity).getInt("taskAvailable"), 3);
            System.out.println("PASS 同键回放、扣款与手续费原子回滚、用户实际余额");
            final var award = new JSONObject().put("userId","2").put("referenceId","2").put("kind","newcomer").put("amount",3);
            error(409, () -> f.fund.pay(f.identity, "insufficient", award));
            award.put("amount",2);
            f.authorized = false;
            error(403, () -> f.fund.pay(f.identity, "pay", award));
            f.authorized = true;
            f.writeFault = "INSERT INTO `ix`";
            error(503, () -> f.fund.pay(f.identity, "pay", award));
            Assert.assertEquals(f.fund.report(f.identity).getInt("rewardPaid"), 0);
            Assert.assertEquals(f.val("SELECT userPoint n FROM u WHERE oId='2'"), 6089);
            f.writeFault = "";
            final var receipt = f.fund.pay(f.identity, "pay", award);
            Assert.assertTrue(receipt.similar(f.fund.pay(f.identity, "pay", award)));
            f.authorized = false;
            error(403, () -> f.fund.pay(f.identity, "pay", award));
            f.authorized = true;
            error(409, () -> f.fund.pay(f.identity, "other", award));
            Assert.assertEquals(f.val("SELECT userPoint n FROM u WHERE oId='2'"), 6091);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM entries"), 2);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM notices"), 3);
            Assert.assertEquals(f.fund.report(f.identity).getInt("rewardAvailable"), 0);
            Assert.assertEquals(f.fund.report(f.identity).getInt("taskAvailable"), 3);
            System.out.println("PASS 基金余款、凭证去重、权限复验、通知和故障撤销");
        }
        try (var f = new Fixture()) {
            f.send(1000, "charge");
            final var task = new JSONObject().put("userId","2").put("referenceId","91").put("kind","task").put("amount",3);
            sql(f.db, "UPDATE answers SET commentAnonymous=1");
            error(409, () -> f.fund.pay(f.identity, "anonymous", task));
            sql(f.db, "UPDATE answers SET commentAnonymous=0");
            final var receipt = f.fund.pay(f.identity, "answer", task);
            Assert.assertEquals(receipt.getInt("amount"), 3);
            final var quality = new JSONObject().put("userId","2").put("referenceId","81").put("kind","quality").put("amount",2);
            error(409, () -> f.fund.pay(f.identity, "wrong", quality));
            quality.put("referenceId", "82");
            f.fund.pay(f.identity, "quality", quality);
            Assert.assertEquals(f.fund.report(f.identity).getInt("taskAvailable"), 0);
            Assert.assertEquals(f.fund.report(f.identity).getInt("rewardAvailable"), 0);
            Assert.assertEquals(f.val("SELECT SUM(amount) n FROM entries WHERE kind IN ('task','quality')"), 5);
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM ix WHERE userId='2'"), 3);
            System.out.println("PASS 问答凭证、匿名拒绝、好帖归属、两类预算隔离和流水索引");
        }
        try (var f = new Fixture()) {
            error(403, () -> f.transfers.legacy("1", "2", "receiver", 1, "", "one", true));
            final JSONObject old = f.transfers.legacy("1", "2", "receiver", 5000, "", "legacy", false);
            sql(f.db, "UPDATE u SET userStatus=1 WHERE oId='2'");
            Assert.assertTrue(old.similar(f.transfers.legacy("1", "", "receiver", 5000, "", "legacy", false)));
            Assert.assertEquals(f.val("SELECT COUNT(*) n FROM entries"), 1);
            Assert.assertEquals(f.val("SELECT userPoint n FROM u WHERE oId='1'"), 0);
            System.out.println("PASS 经典入口拒绝冒用系统发放、转空后同键回执恢复");
        }
    }
}
