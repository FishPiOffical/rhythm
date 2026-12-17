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

import org.apache.commons.lang.StringUtils;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.b3log.latke.Keys;
import org.b3log.latke.ioc.Inject;
import org.b3log.latke.repository.annotation.Transactional;
import org.b3log.latke.repository.RepositoryException;
import org.b3log.latke.service.LangPropsService;
import org.b3log.latke.service.ServiceException;
import org.b3log.latke.service.annotation.Service;
import org.b3log.symphony.model.Breezemoon;
import org.b3log.symphony.model.Common;
import org.b3log.symphony.repository.BreezemoonRepository;
import org.b3log.symphony.repository.UserRepository;
import org.b3log.symphony.util.ReservedWords;
import org.b3log.symphony.util.ApiV3Requests;
import org.b3log.symphony.util.ApiV3BreezemoonEdit;
import org.b3log.symphony.util.ApiV3Transactions;
import org.b3log.symphony.censor.PublicationModeration;
import org.json.JSONObject;

/**
 * Breezemoon management service.
 *
 * @author <a href="http://88250.b3log.org">Liang Ding</a>
 * @version 1.0.0.3, Nov 22, 2018
 * @since 2.8.0
 */
@Service
public class BreezemoonMgmtService {
    @Inject private ContentModerationQueue moderationQueue;

    /**
     * Logger.
     */
    private static final Logger LOGGER = LogManager.getLogger(BreezemoonMgmtService.class);

    /**
     * Breezemoon repository.
     */
    @Inject
    private BreezemoonRepository breezemoonRepository;

    /**
     * User repository.
     */
    @Inject
    private UserRepository userRepository;

    /**
     * Option query service.
     */
    @Inject
    private OptionQueryService optionQueryService;

    /**
     * Language service.
     */
    @Inject
    private LangPropsService langPropsService;

    @Inject
    private ProfessionSourceEventCaptureService professionSourceEventCaptureService;

    /**
     * Adds a breezemoon with the specified request json object.
     *
     * @param requestJSONObject the specified request json object, for example,
     *                          "breezemoonContent": "",
     *                          "breezemoonAuthorId": "",
     *                          "breezemoonIP": "",
     *                          "breezemoonUA": "",
     *                          "breezemoonCity": ""
     * @throws ServiceException service exception
     */
    public String addBreezemoon(final JSONObject requestJSONObject) throws ServiceException {
        final var tx = ApiV3Transactions.strict(breezemoonRepository.beginTransaction());
        try {
            final String id = addBreezemoonInCurrentTransaction(requestJSONObject).getString(Keys.OBJECT_ID);
            tx.commit();
            return id;
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public JSONObject addBreezemoonInCurrentTransaction(final JSONObject requestJSONObject) throws ServiceException {
        if (!breezemoonRepository.hasTransactionBegun()) throw new IllegalStateException("breezemoon transaction required");
        requestJSONObject.put(Breezemoon.BREEZEMOON_CONTENT, ReservedWords.processReservedWord(requestJSONObject.optString(Breezemoon.BREEZEMOON_CONTENT)));
        final String content = requestJSONObject.optString(Breezemoon.BREEZEMOON_CONTENT);
        final JSONObject bm = new JSONObject();
        bm.put(Breezemoon.BREEZEMOON_CONTENT, content);
        bm.put(Breezemoon.BREEZEMOON_AUTHOR_ID, requestJSONObject.optString(Breezemoon.BREEZEMOON_AUTHOR_ID));
        bm.put(Breezemoon.BREEZEMOON_IP, requestJSONObject.optString(Breezemoon.BREEZEMOON_IP));
        String ua = requestJSONObject.optString(Breezemoon.BREEZEMOON_UA);
        if (StringUtils.length(ua) > Common.MAX_LENGTH_UA) {
            ua = StringUtils.substring(ua, 0, Common.MAX_LENGTH_UA);
        }
        bm.put(Breezemoon.BREEZEMOON_UA, ua);
        final long now = System.currentTimeMillis();
        bm.put(Breezemoon.BREEZEMOON_CREATED, now);
        bm.put(Breezemoon.BREEZEMOON_UPDATED, now);
        bm.put(Breezemoon.BREEZEMOON_STATUS, Breezemoon.BREEZEMOON_STATUS_C_VALID);
        bm.put(Breezemoon.BREEZEMOON_CITY, requestJSONObject.optString(Breezemoon.BREEZEMOON_CITY));

        try {
            final String id = breezemoonRepository.add(bm);
            bm.put(Keys.OBJECT_ID, id);
            if (PublicationModeration.from(requestJSONObject) != null)
                moderationQueue.capture(ContentModerationQueue.Scene.BREEZEMOON, id, bm, requestJSONObject, false);
            professionSourceEventCaptureService.breezemoonPublished(bm);
            return bm;
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Adds a breezemoon failed", e);

            throw new ServiceException(langPropsService.get("systemErrLabel"));
        }
    }

    /**
     * Updates a breezemoon with the specified request json object.
     *
     * @param requestJSONObject the specified request json object, for example,
     *                          "oId": "",
     *                          "breezemoonContent": "",
     *                          "breezemoonAuthorId": "",
     *                          "breezemoonIP": "",
     *                          "breezemoonUA": "",
     *                          "breezemoonStatus": "" // optional, 0 as default
     * @throws ServiceException service exception
     */
    public void updateBreezemoon(final JSONObject requestJSONObject) throws ServiceException {
        final var tx = ApiV3Transactions.strict(breezemoonRepository.beginTransaction());
        try {
            final JSONObject old = breezemoonRepository.getForUpdate(requestJSONObject.optString(Keys.OBJECT_ID));
            if (null == old) throw new ServiceException(langPropsService.get("queryFailedLabel"));
            if (PublicationModeration.from(requestJSONObject) != null
                    && old.optInt(Breezemoon.BREEZEMOON_STATUS) != Breezemoon.BREEZEMOON_STATUS_C_VALID)
                throw new ServiceException("该清风明月已下架，不能编辑");
            updateLocked(old, requestJSONObject);
            tx.commit();
        } catch (final RepositoryException e) {
            LOGGER.log(Level.ERROR, "Updates a breezemoon failed", e);
            throw new ServiceException(langPropsService.get("systemErrLabel"));
        } finally {
            if (tx.isActive()) tx.rollback();
        }
    }

    public JSONObject updateOwnedInCurrentTransaction(final String userId, final String id, final JSONObject request,
                                                      final Runnable beforeWrite) throws RepositoryException {
        final JSONObject old = breezemoonRepository.getOwnedForUpdate(userId, id);
        if (null == old || Breezemoon.BREEZEMOON_STATUS_C_VALID != old.optInt(Breezemoon.BREEZEMOON_STATUS)) throw ApiV3Requests.notFound();
        beforeWrite.run();
        final JSONObject updated = ApiV3BreezemoonEdit.apply(old,
                ReservedWords.processReservedWord(request.optString(Breezemoon.BREEZEMOON_CONTENT)), request.optString(Breezemoon.BREEZEMOON_IP),
                request.optString(Breezemoon.BREEZEMOON_UA), System.currentTimeMillis(), Common.MAX_LENGTH_UA);
        breezemoonRepository.update(id, updated);
        if (PublicationModeration.from(request) != null)
            moderationQueue.capture(ContentModerationQueue.Scene.BREEZEMOON, id, updated, request, true);
        return updated;
    }

    /**
     * 在当前外部事务内以管理员身份更新清风明月内容（统一保留敏感词替换与长度限制）。
     *
     * @param id    目标清风明月 ID
     * @param patch 需更新的字段集合
     * @return 更新后的清风明月对象；若记录不存在则返回 {@code null}
     * @throws RepositoryException 持久化异常
     */
    public JSONObject updateBreezemoonByAdminInCurrentTransaction(final String id, final JSONObject patch)
            throws RepositoryException {
        final JSONObject old = breezemoonRepository.getForUpdate(id);
        if (null == old) {
            return null;
        }
        updateLocked(old, patch, false);
        return old;
    }

    /**
     * 在当前外部事务内移除指定清风明月并撤销职业来源事件。
     *
     * @param id 目标清风明月 ID
     * @return 若目标存在并完成移除返回 {@code true}，若不存在返回 {@code false}
     * @throws RepositoryException 持久化异常
     */
    public boolean removeBreezemoonInCurrentTransaction(final String id) throws RepositoryException {
        final JSONObject breezemoon = breezemoonRepository.getForUpdate(id);
        if (null == breezemoon) {
            return false;
        }
        professionSourceEventCaptureService.targetRemoved("breezemoon", id);
        breezemoonRepository.remove(id);
        return true;
    }

    private void updateLocked(final JSONObject old, final JSONObject request) throws RepositoryException {
        updateLocked(old, request, true);
    }

    private void updateLocked(final JSONObject old, final JSONObject request, final boolean applyLegacyDefaults)
            throws RepositoryException {
        final JSONObject previous = new JSONObject(old.toString());
        if (applyLegacyDefaults || request.has(Breezemoon.BREEZEMOON_CONTENT)) {
            final String content = ReservedWords.processReservedWord(request.optString(Breezemoon.BREEZEMOON_CONTENT));
            old.put(Breezemoon.BREEZEMOON_CONTENT, content);
        }
        if (request.has(Breezemoon.BREEZEMOON_AUTHOR_ID)) {
            old.put(Breezemoon.BREEZEMOON_AUTHOR_ID,
                    request.optString(Breezemoon.BREEZEMOON_AUTHOR_ID, old.optString(Breezemoon.BREEZEMOON_AUTHOR_ID)));
        }
        if (applyLegacyDefaults || request.has(Breezemoon.BREEZEMOON_IP)) {
            old.put(Breezemoon.BREEZEMOON_IP, request.optString(Breezemoon.BREEZEMOON_IP));
        }
        if (applyLegacyDefaults || request.has(Breezemoon.BREEZEMOON_UA)) {
            old.put(Breezemoon.BREEZEMOON_UA,
                    StringUtils.substring(request.optString(Breezemoon.BREEZEMOON_UA), 0, Common.MAX_LENGTH_UA));
        }
        if (applyLegacyDefaults || request.has(Breezemoon.BREEZEMOON_STATUS)) {
            old.put(Breezemoon.BREEZEMOON_STATUS,
                    request.optInt(Breezemoon.BREEZEMOON_STATUS, Breezemoon.BREEZEMOON_STATUS_C_VALID));
        }
        old.put(Breezemoon.BREEZEMOON_UPDATED, System.currentTimeMillis());
        breezemoonRepository.update(old.optString(Keys.OBJECT_ID), old);
        if (PublicationModeration.from(request) != null)
            moderationQueue.capture(ContentModerationQueue.Scene.BREEZEMOON, old.optString(Keys.OBJECT_ID), old, request, true);
        else moderationQueue.invalidateChanged(ContentModerationQueue.Scene.BREEZEMOON, old.optString(Keys.OBJECT_ID), previous, old);
    }

    /**
     * Removes a breezemoon with the specified id.
     *
     * @param id the specified id
     * @throws ServiceException service exception
     */
    @Transactional
    public void removeBreezemoon(final String id) throws ServiceException {
        try {
            removeBreezemoonInCurrentTransaction(id);
        } catch (final Exception e) {
            LOGGER.log(Level.ERROR, "Removes a breezemoon [id=" + id + "] failed", e);

            throw new ServiceException(langPropsService.get("systemErrLabel"));
        }
    }
    public void removeOwnedInCurrentTransaction(final String userId, final String id) throws RepositoryException {
        final JSONObject row = breezemoonRepository.getOwnedForUpdate(userId, id);
        if (null == row) throw ApiV3Requests.notFound();
        professionSourceEventCaptureService.targetRemoved("breezemoon", id);
        breezemoonRepository.remove(id);
    }
}
