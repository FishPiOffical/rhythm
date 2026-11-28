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

import static org.b3log.symphony.service.CultivationPetPracticeService.frozenHome;
import static org.b3log.symphony.service.CultivationPetPracticeService.missingHome;

/** 家园课业和历练来源独立计量。旧快照与迟领事件均不能动用后来取得的课业。 */
public final class CultivationPetPracticeTest {
    private static void equal(long expected, long actual) {
        if (expected != actual) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        equal(10, missingHome(0, 0));
        equal(1, missingHome(9, 0));
        equal(0, missingHome(10, 0));
        equal(0, missingHome(10, 1));
        equal(10, missingHome(10, 2));
        equal(1, missingHome(19, 2));
        equal(0, missingHome(20, 3));
        for (int home = 0; home <= 500; home++) {
            int practice = 0;
            while (missingHome(home, practice) == 0) practice++;
            equal(home / 10 * 2, practice);
        }
        var snapshot = new JSONObject().put("fieldExperience", 21).put("combatExperience", 99)
                .put("fieldHomeExperience", 19);
        equal(19, frozenHome(snapshot, "field", 4));
        equal(1, missingHome(frozenHome(snapshot, "field", 2), 2));
        snapshot.remove("fieldHomeExperience");
        equal(17, frozenHome(snapshot, "field", 4));
        equal(0, frozenHome(snapshot, "field", 30));
        equal(0, frozenHome(null, "combat", 0));
        equal(10_737_418_240L, missingHome(0, Integer.MAX_VALUE));
        System.out.println("PASS 宠物每门课的终生历练额度、零课业、分段边界及离线旧快照");
    }
}
