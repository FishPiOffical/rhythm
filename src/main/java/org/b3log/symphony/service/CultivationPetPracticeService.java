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

import org.apache.commons.codec.digest.DigestUtils;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.repository.CultivationPetPracticeRepository;
import org.b3log.symphony.repository.PetArchiveRepository;
import org.b3log.symphony.repository.PetSkillRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.json.JSONObject;

import static org.b3log.symphony.service.CultivationWorld.Quota;

/** 调用方已锁定本人和角色。与领取次数、行程序号或首领奖励回执共用同一事务。 */
@Service
public class CultivationPetPracticeService {
    private static final int HOME_STEP = 10, PRACTICE_PER_STEP = 2;

    @Inject private UserPetRepository pets;
    @Inject private PetArchiveRepository archives;
    @Inject private PetSkillRepository skills;
    @Inject private CultivationPetPracticeRepository receipts;

    JSONObject award(String actor, String eventId, JSONObject companion, Quota kind, long earnedAt) throws RepositoryException {
        if (companion == null || companion.optString("id").isEmpty()) return null;
        if (!receipts.hasTransactionBegun()) throw new IllegalStateException("pet practice requires the reward transaction");
        String petId = companion.getString("id");
        String receiptId = DigestUtils.sha256Hex(actor + "\n" + eventId);
        String previous = receipts.lockResult(receiptId, actor, petId, earnedAt);
        if (!previous.isEmpty()) return "null".equals(previous) ? null : new JSONObject(previous);

        var active = pets.select("SELECT * FROM `" + pets.getName() + "` WHERE oId=? AND userId=? FOR UPDATE", petId, actor);
        boolean archived = active.isEmpty();
        JSONObject pet;
        if (archived) {
            var rows = archives.select("SELECT snapshotJson FROM `" + archives.getName() + "` WHERE oId=? AND userId=? FOR UPDATE", petId, actor);
            if (rows.isEmpty()) return receipts.finish(receiptId, null);
            pet = new JSONObject(rows.getFirst().getString("snapshotJson"));
        } else {
            pet = active.getFirst();
        }
        if (!petId.equals(pet.optString("oId")) || !actor.equals(pet.optString("userId"))
                || !companion.getString("species").equals(pet.optString("speciesId"))) return receipts.finish(receiptId, null);

        int experience = kind == Quota.elite ? 3 : 1;
        pet.put("experience", Math.addExact(pet.getInt("experience"), experience))
                .put("updatedAt", Math.max(earnedAt, pet.optLong("updatedAt")));
        if (archived) archives.update(petId, new JSONObject().put("snapshotJson", pet.toString()), "snapshotJson");
        else pets.update(petId, pet, "experience", "updatedAt");

        var receipt = new JSONObject().put("petId", petId).put("petName", companion.getString("name"))
                .put("experience", experience).put("skillExperience", 0).put("archived", archived);
        var specialty = CultivationPetSpecialty.of(companion);
        if (kind != Quota.normal && specialty != null) {
            boolean boss = kind == Quota.elite;
            awardSkill(actor, petId, boss ? specialty.combatSkill : specialty.fieldSkill, boss ? "combat" : "field",
                    companion.optJSONObject("growth"), earnedAt, receipt);
        }
        return receipts.finish(receiptId, receipt);
    }

    private void awardSkill(String actor, String petId, String skillId, String role, JSONObject growth,
                            long earnedAt, JSONObject receipt) throws RepositoryException {
        receipt.put("skillId", skillId);
        var rows = skills.select("SELECT oId,experience,practiceExperience,updatedAt FROM `" + skills.getName()
                + "` WHERE petId=? AND userId=? AND skillId=? FOR UPDATE", petId, actor, skillId);
        if (rows.isEmpty()) {
            receipt.put("neededHomeExperience", HOME_STEP);
            return;
        }
        var skill = rows.getFirst();
        int total = skill.getInt("experience"), practice = skill.getInt("practiceExperience");
        if (practice < 0 || total < practice) throw new IllegalStateException("invalid home skill experience");
        int home = total - practice;
        if (missingHome(Math.min(home, frozenHome(growth, role, practice)), practice) > 0) {
            // 迟领时家园可能已经上过新课。过往事件不会消费它，也不提示此刻还缺课。
            long needed = missingHome(home, practice);
            if (needed > 0) receipt.put("neededHomeExperience", needed);
            return;
        }
        skill.put("experience", Math.addExact(total, 1)).put("practiceExperience", Math.addExact(practice, 1))
                .put("updatedAt", Math.max(earnedAt, skill.getLong("updatedAt")));
        skills.update(skill.getString("oId"), skill, "experience", "practiceExperience", "updatedAt");
        receipt.put("skillExperience", 1);
    }

    static int remainingPractice(int home, int practice) {
        return Math.max(0, home / HOME_STEP * PRACTICE_PER_STEP - practice);
    }

    static long missingHome(int home, int practice) {
        return Math.max(0, ((long) practice / PRACTICE_PER_STEP + 1) * HOME_STEP - home);
    }

    static int frozenHome(JSONObject growth, String role, int practice) {
        if (growth == null) return 0;
        String field = role + "HomeExperience";
        if (growth.has(field)) return growth.getInt(field);
        // 旧快照缺少来源拆分；减去累计巩固量，避免把已发的练习变成新额度。
        return Math.max(0, growth.optInt(role + "Experience") - practice);
    }
}
