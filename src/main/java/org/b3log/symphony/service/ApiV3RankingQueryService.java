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
import org.b3log.latke.ioc.Singleton;
import org.b3log.symphony.model.UserExt;
import org.b3log.symphony.repository.PetArchiveRepository;
import org.b3log.symphony.repository.PetJobProgressRepository;
import org.b3log.symphony.repository.PetSkillRepository;
import org.b3log.symphony.repository.UserPetRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.repository.ArticleRepository;
import org.b3log.symphony.model.Article;
import org.b3log.symphony.model.Tag;
import org.b3log.symphony.util.ApiV3PetActivities;
import org.b3log.symphony.util.ApiV3PetWork;
import org.b3log.symphony.util.ApiV3RankingDto;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.Symphonys;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 公开排行榜快照，仅使用预设的类型与子类型组合作为缓存键。
 */
@Singleton
public class ApiV3RankingQueryService {
    private static final int DONATE_RANKING_LIMIT = 10;
    private static final long SNAPSHOT_TTL = TimeUnit.SECONDS.toNanos(10);

    @Inject
    private RankingQueryService rankings;
    @Inject
    private ActivityQueryService activities;
    @Inject
    private PointtransferQueryService points;
    @Inject
    private LinkQueryService links;
    @Inject
    private UserQueryService users;
    @Inject
    private ApiV3ContentDtoService dto;
    @Inject
    private UserPetRepository pets;
    @Inject
    private UserRepository petOwners;
    @Inject
    private ArticleRepository articles;
    @Inject
    private PetArchiveRepository petArchives;
    @Inject
    private PetSkillRepository petSkills;
    @Inject
    private PetJobProgressRepository petJobs;
    private final Map<String, Snapshot> snapshots = new ConcurrentHashMap<>();
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private ArticleViewCandidates articleViewCandidates;
    private static final java.util.concurrent.atomic.AtomicLong SETTINGS_REVISION = new java.util.concurrent.atomic.AtomicLong();

    public static void invalidateSettings() {
        SETTINGS_REVISION.incrementAndGet();
    }

    private record Snapshot(long at, long revision, String data) {
    }

    private record ArticleViewCandidates(long at, long revision, List<String> authorIds) { }

    public JSONObject ranking(final String type, final String subType, final int p, final int size) throws Exception {
        final String normalizedSubType = ApiV3RankingDto.subType(type, subType);
        final JSONObject board = snapshot(type, normalizedSubType);
        final JSONArray rows = board.getJSONArray("list"), page = new JSONArray();
        final long start = (long) (p - 1) * size;
        for (long i = start; i < rows.length() && i < start + size; i++) page.put(rows.get((int) i));
        final JSONObject result = ApiV3Requests.pagination(page, p, size, rows.length()).put("type", type).put("subType", normalizedSubType);
        if (board.has("summary")) result.put("summary", board.getJSONObject("summary"));
        return result;
    }

    public JSONObject petProfile(final String id) throws Exception {
        final var rows = pets.select(petRowsSql() + " AND p.oId=?", UserExt.USER_STATUS_C_VALID, id);
        if (rows.size() == 1) {
            final JSONObject row = rows.getFirst();
            final JSONObject profile = ApiV3RankingDto.pet(row).put("user", ApiV3RankingDto.user(dto.author(row, false)));
            return withPetProgress(profile, id, row.getString("oId"));
        }
        final var archived = petArchives.select(archivedPetsSql() + " AND a.oId=?", UserExt.USER_STATUS_C_VALID, id);
        if (archived.size() != 1) throw ApiV3Requests.notFound();
        final JSONObject row = archived.getFirst();
        final JSONObject profile = archivedPet(row, null);
        if (profile == null) throw ApiV3Requests.notFound();
        profile.put("user", ApiV3RankingDto.user(dto.author(row, false)));
        return withPetProgress(profile, id, row.getString("oId"));
    }

    public JSONObject chatPetProfile(final JSONObject message) throws RepositoryException {
        final JSONObject snapshot = message.optJSONObject("petStatus");
        if (snapshot == null) throw ApiV3Requests.notFound();
        final JSONObject author = message.getJSONObject("author");
        final String ownerId = author.getString("id");
        final JSONObject profile = new JSONObject(snapshot.toString()).put("user", ApiV3RankingDto.user(author));
        final String petId = snapshot.optString("petId");
        // 旧快照没有宠物 ID，用领养时间与品种核对，避免把新宠物的成长挂到旧消息上。
        final var rows = petId.isEmpty()
                ? pets.select(petRowsSql() + " AND p.userId=? AND p.adoptedAt<=? AND p.speciesId=?",
                        UserExt.USER_STATUS_C_VALID, ownerId, message.getLong("createdAt"), snapshot.optString("speciesId"))
                : pets.select(petRowsSql() + " AND p.userId=? AND p.oId=?", UserExt.USER_STATUS_C_VALID, ownerId, petId);
        final JSONObject pet;
        if (rows.size() == 1) {
            pet = ApiV3RankingDto.pet(rows.getFirst());
        } else {
            final var archived = petId.isEmpty()
                    ? petArchives.select(archivedPetsSql() + " AND a.userId=? AND a.retiredAt>? ORDER BY a.retiredAt,a.oId LIMIT 1",
                            UserExt.USER_STATUS_C_VALID, ownerId, message.getLong("createdAt"))
                    : petArchives.select(archivedPetsSql() + " AND a.userId=? AND a.oId=?", UserExt.USER_STATUS_C_VALID, ownerId, petId);
            if (archived.size() != 1) return profile;
            pet = archivedPet(archived.getFirst(), petId.isEmpty() ? message : null);
            if (pet == null) return profile;
        }
        pet.put("state", snapshot.getString("state")).put("user", ApiV3RankingDto.user(author));
        return withPetProgress(pet, pet.getString("id"), ownerId);
    }

    private String archivedPetsSql() {
        return "SELECT a.oId AS petId,a.snapshotJson,u.oId,u.userName,u.userNickname,u.userAvatarURL,u.userStatus"
                + " FROM `" + petArchives.getName() + "` a JOIN `" + petOwners.getName() + "` u ON u.oId=a.userId"
                + " WHERE u.userStatus=?";
    }

    private static JSONObject archivedPet(final JSONObject row, final JSONObject legacyMessage) {
        final JSONObject saved = new JSONObject(row.getString("snapshotJson"));
        if (legacyMessage != null) {
            // 无宠物 ID 的旧消息只匹配发言时已领养、尚未归档的同品种宠物。
            final JSONObject snapshot = legacyMessage.getJSONObject("petStatus");
            if (!saved.getString("speciesId").equals(snapshot.optString("speciesId"))
                    || saved.getLong("adoptedAt") > legacyMessage.getLong("createdAt")) return null;
        }
        return ApiV3RankingDto.pet(new JSONObject().put("petId", row.getString("petId"))
                .put("petName", saved.getString("name")).put("speciesId", saved.getString("speciesId"))
                .put("experience", saved.getInt("experience"))).put("archived", true);
    }

    private JSONObject withPetProgress(final JSONObject profile, final String petId, final String ownerId) throws RepositoryException {
        final var skills = petSkills.select("SELECT skillId,experience FROM `" + petSkills.getName()
                + "` WHERE petId=? AND userId=?", petId, ownerId);
        final var jobs = petJobs.select("SELECT jobId,experience FROM `" + petJobs.getName()
                + "` WHERE petId=? AND userId=?", petId, ownerId);
        final JSONArray learning = new JSONArray();
        for (final var skill : ApiV3PetActivities.SKILLS)
            learning.put(progress(skills, "skillId", skill.id(), skill.name()));
        final JSONArray career = new JSONArray();
        for (final var job : ApiV3PetWork.JOBS)
            career.put(progress(jobs, "jobId", job.id(), job.name()));
        return profile.put("learning", learning).put("career", career);
    }

    private static JSONObject progress(final List<JSONObject> rows, final String key, final String id, final String name) {
        final int experience = rows.stream().filter(row -> id.equals(row.optString(key)))
                .mapToInt(row -> row.getInt("experience")).findFirst().orElse(0);
        return new JSONObject().put("id", id).put("name", name).put("level", ApiV3PetActivities.level(experience));
    }

    private String petRowsSql() {
        return "SELECT p.oId AS petId,p.name AS petName,p.speciesId,p.experience,"
                + "u.oId,u.userName,u.userNickname,u.userAvatarURL,u.userStatus"
                + " FROM `" + pets.getName() + "` p JOIN `" + petOwners.getName() + "` u ON u.oId=p.userId"
                + " WHERE u.userStatus=? AND p.experience>=0";
    }

    private List<JSONObject> articleViews(final int limit, final List<String> candidates) throws RepositoryException {
        if (candidates != null && candidates.isEmpty()) return List.of();
        final var parameters = new ArrayList<Object>(List.of(
                UserExt.USER_STATUS_C_VALID, Article.ARTICLE_STATUS_C_VALID, Article.ARTICLE_STATUS_C_LOCKED,
                Article.ARTICLE_TYPE_C_DISCUSSION, Article.ARTICLE_ANONYMOUS_C_PUBLIC,
                Article.ARTICLE_ANONYMOUS_VIEW_C_USE_GLOBAL, Article.ARTICLE_ANONYMOUS_VIEW_C_ALLOW,
                Article.ARTICLE_SHOW_IN_LIST_C_YES, Tag.TAG_TITLE_C_SANDBOX, "B3log%"));
        final String restriction = candidates == null ? "" : " AND a.articleAuthorId IN ("
                + String.join(",", Collections.nCopies(candidates.size(), "?")) + ")";
        if (candidates != null) parameters.addAll(candidates);
        parameters.add(limit);
        // 只汇总公开列表可见的署名文章。当前作者状态和文章可见性在同一条查询中读取。
        return articles.select("SELECT u.oId,u.userName,u.userNickname,u.userAvatarURL,u.userStatus,"
                        + "SUM(a.articleViewCount) AS views,COUNT(*) AS articleCount"
                        + " FROM `" + articles.getName() + "` a JOIN `" + petOwners.getName() + "` u ON u.oId=a.articleAuthorId"
                        + " WHERE u.userStatus=? AND a.articleStatus IN (?,?) AND a.articleType BETWEEN 0 AND 6"
                        + " AND a.articleType<>? AND a.articleAnonymous=? AND a.articleAnonymousView IN (?,?)"
                        + " AND a.articleShowInList=? AND a.articleTags<>? AND a.articleTags NOT LIKE ?"
                        + " AND a.articleViewCount>=0" + restriction
                        + " GROUP BY u.oId,u.userName,u.userNickname,u.userAvatarURL,u.userStatus"
                        + " HAVING SUM(a.articleViewCount)>0 ORDER BY views DESC,u.oId ASC LIMIT ?",
                parameters.toArray());
    }

    private List<JSONObject> currentArticleViews(final int limit, final long now, final long revision) throws RepositoryException {
        final ArticleViewCandidates cached = articleViewCandidates;
        if (cached != null && cached.revision() == revision && now - cached.at() < SNAPSHOT_TTL) {
            return articleViews(limit, cached.authorIds());
        }
        final var rows = articleViews(limit, null);
        articleViewCandidates = new ArticleViewCandidates(System.nanoTime(), revision,
                rows.stream().map(row -> row.getString("oId")).toList());
        return rows;
    }

    private JSONObject snapshot(final String type, final String subType) throws Exception {
        final String key = type + ":" + subType;
        synchronized (locks.computeIfAbsent(key, ignored -> new Object())) {
            return load(type, subType, key);
        }
    }

    private JSONObject load(final String type, final String subType, final String key) throws Exception {
        final long now = System.nanoTime();
        final long revision = SETTINGS_REVISION.get();
        final Snapshot cached = snapshots.get(key);
        if (null != cached && cached.revision == revision && now - cached.at < SNAPSHOT_TTL)
            return new JSONObject(cached.data);
        final int count = Symphonys.TOP_CNT;
        JSONObject summary = null;
        final List<JSONObject> source;
        switch (type) {
            // 等级由经验单调推导，按经验降序同时满足等级优先与同级排序；完全同分按宠物 ID 固定顺序。
            case "pets" -> source = pets.select(petRowsSql() + " ORDER BY p.experience DESC,p.oId ASC LIMIT ?",
                    UserExt.USER_STATUS_C_VALID, count);
            case "articleViews" -> source = currentArticleViews(count, now, revision);
            case "links" -> source = links.getTopLink(count);
            case "balance" -> source = points.getTopBalanceUsers(count);
            case "consumption" -> source = points.getTopConsumptionUsers(count);
            case "checkin" -> source = activities.getTopCheckinUsers(count);
            case "online" -> source = activities.getTopOnlineTimeUsers(count);
            case "adr" -> source = activities.getTopADR(count);
            case "mofish" -> source = activities.getTopMofish(count);
            case "smallmofish" -> source = activities.getTopSmallMofish(count);
            case "lifeRestart" -> source = activities.getTopLifeRestart(count);
            case "evolve" -> source = activities.getEvolve(subType, count);
            case "emoji" -> source = activities.getTopEmoji(count);
            case "xiaoice" -> source = rankings.xiaoice(subType);
            case "invite" -> source = rankings.invite();
            case "perfect" -> source = ApiV3RankingDto.rows(rankings.perfect().opt("data"));
            case "donate" -> {
                // 旧版捐助页最多展示前十名，V3 保持相同的人数上限。
                final JSONObject result = rankings.donate(DONATE_RANKING_LIMIT);
                source = ApiV3RankingDto.rows(result.opt("data"));
                summary = ApiV3RankingDto.summary(result.optJSONObject("totalData"));
            }
            default -> throw ApiV3Requests.invalid();
        }
        final JSONArray list = new JSONArray();
        for (final JSONObject row : source) {
            JSONObject user = row.optJSONObject("profile");
            if ("xiaoice".equals(type)) user = users.getUserByName(row.optString("uname"));
            else if (null == user) user = row;
            if (!"links".equals(type) && (null == user || UserExt.USER_STATUS_C_VALID != user.optInt(UserExt.USER_STATUS)))
                continue;
            list.put(ApiV3RankingDto.entry(type, subType, list.length() + 1, row, "links".equals(type) ? null : dto.author(user, false)));
        }
        final JSONObject result = new JSONObject().put("list", list);
        if (null != summary) result.put("summary", summary);
        if (!"articleViews".equals(type)) snapshots.put(key, new Snapshot(now, revision, result.toString()));
        return result;
    }
}
