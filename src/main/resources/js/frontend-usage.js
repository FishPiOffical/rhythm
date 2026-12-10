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
// 只在真实可见的经典页面上报。多标签、重载与换设备最终由服务端按账号去重。
(function () {
    const script = document.currentScript;
    if (!script || window.top !== window.self || /^\/(?:admin|manage|api)(?:\/|$)/i.test(location.pathname)) return;
    const {user, csrf, endpoint} = script.dataset;
    if (!user || !csrf || !endpoint || typeof fetch !== 'function') return;

    const cacheKey = 'fishpi.classic.frontend-usage';
    let confirmed = '';
    try { confirmed = sessionStorage.getItem(cacheKey) || ''; } catch (_) { /* 仍可在本页去重。 */ }
    let pending = false;
    let nextAttempt = 0;

    async function record() {
        if (document.visibilityState !== 'visible' || pending || Date.now() < nextAttempt) return;
        const day = new Date(Date.now() + 8 * 3600000).toISOString().slice(0, 10);
        if (confirmed === day + ':' + user) return;
        pending = true;
        nextAttempt = Date.now() + 60000;
        try {
            const response = await fetch(endpoint, {
                method: 'POST', mode: 'same-origin', credentials: 'same-origin', redirect: 'error',
                cache: 'no-store', headers: {csrfToken: csrf}
            });
            if (!response.ok) return;
            const receipt = await response.json();
            if (receipt.code !== 0 || !receipt.data || typeof receipt.data.date !== 'string' ||
                !/^\d{4}-\d{2}-\d{2}$/.test(receipt.data.date)) return;
            confirmed = receipt.data.date + ':' + user;
            if (receipt.data.date === day) nextAttempt = 0;
            try { sessionStorage.setItem(cacheKey, confirmed); } catch (_) { /* 浏览器禁用存储。 */ }
        } catch (_) {
            // 统计不可用时，下一次可见交互再尝试。
        } finally {
            pending = false;
        }
    }

    document.addEventListener('visibilitychange', record);
    window.addEventListener('pageshow', record);
    document.addEventListener('pointerdown', record, {passive: true});
    document.addEventListener('keydown', record);
    record();
})();
