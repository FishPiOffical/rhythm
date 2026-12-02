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
import org.b3log.symphony.repository.CultivationPortraitRepository;
import org.json.JSONObject;
import org.testng.Assert;

import java.util.List;

import static org.b3log.symphony.service.ApiV3SecurityTest.*;

public class CultivationPortraitTest {
    private static JSONObject style(String variant) {
        return new JSONObject().put("variant", variant);
    }

    public static void main(String[] args) throws Exception {
        ApiV3ManagedBubbleTest.initialize();
        try (var f = new ApiV3IdentityApplicationTest.Fixture() {
            @Override List<JSONObject> selectSQL(String q, Object... args) throws RepositoryException {
                return super.selectSQL(q.replace(" FOR SHARE", ""), args);
            }
        }) {
            sql(f.db, "CREATE TABLE portrait(oId TEXT PRIMARY KEY, variant TEXT NOT NULL)");
            var service = new CultivationService();
            inject(service, "requests", ApiV3QqSettingsTest.field(f.service, ApiV3IdentityApplicationService.class, "requests"));
            inject(service, "proofs", f.proof);
            inject(service, "portraits", new CultivationPortraitRepository() {
                @Override public JSONObject get(String id) throws RepositoryException {
                    var selected = f.selectSQL("SELECT variant FROM portrait WHERE oId=?", id);
                    return selected.isEmpty() ? null : selected.getFirst();
                }
                @Override public String add(JSONObject row) throws RepositoryException {
                    sql(f.writer, "INSERT INTO portrait VALUES (?,?)", row.getString("oId"), row.getString("variant"));
                    return row.getString("oId");
                }
                @Override public void update(String id, JSONObject row, String... fields) throws RepositoryException {
                    sql(f.writer, "UPDATE portrait SET variant=? WHERE oId=?", row.getString("variant"), id);
                }
            });
            var own = identity();
            var other = ApiV3IdentityApplicationTest.reviewer();
            Assert.assertTrue(service.portraitStyle(own).similar(style("male")));
            Assert.assertEquals(f.count("portrait"), 0);
            Assert.assertTrue(service.setPortraitStyle(own, "first", style("female")).similar(style("female")));
            Assert.assertTrue(service.portraitStyle(other).similar(style("male")));
            service.setPortraitStyle(own, "second", style("male"));
            Assert.assertTrue(service.setPortraitStyle(own, "first", style("female")).similar(style("female")));
            Assert.assertTrue(service.portraitStyle(own).similar(style("male")));
            error(409, () -> service.setPortraitStyle(own, "first", style("male")));
            error(422, () -> service.setPortraitStyle(own, "invalid", style("other")));
            error(422, () -> service.setPortraitStyle(own, "extra", style("female").put("userId", "2")));
            sql(f.db, "UPDATE tokens SET state=2 WHERE oId='100'");
            error(403, () -> service.portraitStyle(own));
            error(403, () -> service.setPortraitStyle(own, "first", style("female")));
            Assert.assertEquals(f.count("portrait"), 1);
            Assert.assertEquals(f.count("receipt"), 2);
        }
        System.out.println("PASS 修仙款式默认值、账号隔离、旧回执重放、非法输入及撤销会话");
    }
}
