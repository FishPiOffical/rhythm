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
;(async () => {
    'use strict'
    const body = document.querySelector('.long-article-content')
    const id = Label.articleOId
    if (!body || !Label.csrfToken || !/^[1-9][0-9]{0,18}$/.test(id)) return
    const send = (action, data) => fetch('/article/' + id + '/reading-' + action, {
        method: 'POST', credentials: 'same-origin', redirect: 'error',
        headers: {'Content-Type': 'application/json', csrfToken: Label.csrfToken},
        body: JSON.stringify(data)
    })
    try {
        const response = await send('start', {})
        if (!response.ok) return
        const result = await response.json()
        if (result.code !== 0 || result.data.articleId !== id || typeof result.data.recorded !== 'boolean') return
    } catch (_) { return }
    let elapsed = 0, progress = 0, last = 0
    const reset = () => { last = 0 }
    const stop = () => {
        clearInterval(timer)
        document.removeEventListener('visibilitychange', reset)
        window.removeEventListener('blur', reset)
    }
    const timer = setInterval(() => {
        if (!body.isConnected) return stop()
        const rect = body.getBoundingClientRect(), viewport = window.innerHeight
        if (document.hidden || !document.hasFocus() || rect.height <= 0 || rect.top >= viewport || rect.bottom <= 0) return reset()
        const now = performance.now()
        if (last && now - last < 1500) elapsed += now - last
        last = now
        const range = rect.height - viewport
        const percent = range > 0 ? Math.floor(-rect.top * 100 / range) : rect.top >= 0 && rect.bottom <= viewport ? 100 : 0
        progress = Math.max(progress, Math.min(100, percent))
        if (elapsed < 15000 || progress < 20) return
        stop()
        send('progress', {visibleSeconds: Math.min(86400, Math.floor(elapsed / 1000)), progress})
            .catch(() => { /* 阅读统计失败不影响正文，不自动重发。 */ })
    }, 500)
    document.addEventListener('visibilitychange', reset)
    window.addEventListener('blur', reset)
})()
