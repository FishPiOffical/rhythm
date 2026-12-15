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
// 经典站首页、侧栏和手机聊天室共享服务端进度。浏览器只读状态，签到和加分均由服务端负责。
;(() => {
    'use strict'
    const root = document.querySelector('[data-liveness-actor]')
    if (!root || !/^[1-9][0-9]{0,18}$/.test(root.dataset.livenessActor) || root.dataset.livenessReady) return
    root.dataset.livenessReady = 'true'

    const actor = root.dataset.livenessActor
    const status = root.querySelector('#checkedInStatus')
    const description = root.querySelector('#activityDesc')
    const details = root.querySelector('#livenessDetails')
    const button = root.querySelector('[data-liveness-refresh]')
    const percent = root.querySelector('#sp2')
    const bar = root.querySelector('#sp1')
    const endpoint = new URL((window.Label?.servePath || '') + '/api/checkin/status', location.href)
    let request, delayed, followUp, lastConfirmedDay, verifiedActor = false
    let retryAfterRead = false, lastRead = 0, stopped = false

    function progress(value, summary = '') {
        const formatted = value.toFixed(2) + '%'
        root.dataset.percent = String(value)
        if (percent) percent.textContent = formatted
        if (bar) bar.style.width = formatted
        if (root.id === 'liveliness') {
            root.style.width = formatted
            root.setAttribute('aria-valuenow', String(value))
        }
        if (root.querySelector('#activityProcessor')) Util._initActivity(value)
        const label = ['今日活跃度 ' + formatted, summary].filter(Boolean).join('，')
        if (button) {
            button.title = label + '，点击刷新'
            button.setAttribute('aria-label', button.title)
        } else {
            root.title = label
        }
    }

    function message(text, state, hint) {
        if (status) {
            status.textContent = text
            status.dataset.state = state
            description.textContent = hint
        } else {
            const target = button || root
            target.title = text + '，' + hint
            target.setAttribute('aria-label', target.title)
        }
    }

    function validPercent(value) {
        return Number.isFinite(value) && value >= 0 && value <= 100
    }

    function validPair(points, limit) {
        return Number.isSafeInteger(points) && Number.isSafeInteger(limit) && limit > 0 && points >= 0 && points <= limit
    }

    function display(data) {
        const {liveness, checkedIn, threshold, points, maxPoints, gamePoints, gameLimit} = data
        if (typeof checkedIn !== 'boolean' || !validPercent(liveness) || !validPercent(threshold)) {
            throw new Error('签到状态不完整')
        }
        const pending = !checkedIn && liveness >= threshold
        const title = checkedIn ? '今日已签到' : pending ? '等待自动签到' : '今日未签到'
        let hint = '达到 ' + threshold + '% 后自动签到'
        if (pending) hint = '今日活跃度已达标，系统将自动签到'
        if (checkedIn) hint = liveness === 100 ? '今日活跃度已满，次日可领取活跃奖励' : '活跃度满 100% 可获得免签卡'
        message(title, checkedIn ? 'done' : 'pending', hint)
        if (details) {
            // 老版本没有分项，不能把缺省分数补成 0 或根据百分比倒推。
            const parts = []
            if (validPair(points, maxPoints)) parts.push('活跃 ' + points + '/' + maxPoints + ' 分')
            if (validPair(gamePoints, gameLimit)) parts.push('游戏 ' + gamePoints + '/' + gameLimit + ' 分')
            details.textContent = parts.join(' · ')
            details.hidden = parts.length === 0
        }
        if (bar) bar.style.background = liveness < threshold ? '#c46b25' : liveness < 100 ? '#0f9289' : '#3caf36'
        progress(liveness, title)

        // 刚达标时只跟进一次定时签到结果。后续依靠用户操作，不启动循环查询。
        const day = data.date || 'legacy'
        if (!pending) {
            clearTimeout(followUp)
            followUp = undefined
        } else if (status && !followUp && lastConfirmedDay !== day) {
            followUp = setTimeout(() => {
                followUp = undefined
                lastConfirmedDay = day
                refresh()
            }, 65000)
        }
    }

    function changedAccount() {
        stopped = true
        clearTimeout(followUp)
        delete root.dataset.percent
        if (details) {
            details.textContent = ''
            details.hidden = true
        }
        if (percent) percent.textContent = '—'
        if (bar) bar.style.width = '0'
        if (root.id === 'liveliness') {
            root.style.width = '0'
            root.removeAttribute('aria-valuenow')
        }
        const wave = root.querySelector('.percent')
        if (wave) {
            wave.textContent = '—'
            root.querySelectorAll('.percent-wave-before, .percent-wave-after').forEach(node => { node.style.top = '20px' })
        }
        message('登录状态已变化', 'error', '请刷新页面')
    }

    async function refresh() {
        clearTimeout(delayed)
        if (stopped || document.hidden || !root.isConnected) return
        if (request) {
            retryAfterRead = true
            return
        }
        const controller = new AbortController()
        request = controller
        lastRead = Date.now()
        const timeout = setTimeout(() => controller.abort(), 10000)
        if (button) button.setAttribute('aria-busy', 'true')
        try {
            const response = await fetch(endpoint, {mode: 'same-origin', credentials: 'same-origin',
                redirect: 'error', cache: 'no-store', headers: {Accept: 'application/json'}, signal: controller.signal})
            if (controller !== request) return
            if (response.status === 401) return changedAccount()
            if (!response.ok) throw new Error('签到状态读取失败')
            const result = await response.json()
            if (controller !== request || !root.isConnected) return
            if (result?.code !== 0 || !result.data) throw new Error('签到状态读取失败')
            const {userId} = result.data
            // 兼容旧响应。已确认账号后不接受缺少身份的迟到结果。
            if ((userId !== undefined || verifiedActor) && userId !== actor) return changedAccount()
            verifiedActor = userId === actor
            display(result.data)
        } catch {
            if (controller === request) message('进度刷新失败', 'error', '保留上次进度，请重试')
        } finally {
            clearTimeout(timeout)
            if (controller === request) {
                request = undefined
                button?.removeAttribute('aria-busy')
                if (retryAfterRead) schedule()
                retryAfterRead = false
            }
        }
    }

    // 合并短时间内的成功操作和页面恢复。隐藏时废弃正在读取的旧账号状态。
    function schedule() {
        if (document.hidden || stopped || !root.isConnected) return
        clearTimeout(delayed)
        delayed = setTimeout(refresh, Math.max(250, lastRead + 5000 - Date.now()))
    }
    function pause() {
        clearTimeout(delayed)
        clearTimeout(followUp)
        followUp = undefined
        request?.abort()
        request = undefined
        retryAfterRead = false
        button?.removeAttribute('aria-busy')
    }
    document.addEventListener('visibilitychange', () => document.hidden ? pause() : schedule())
    window.addEventListener('pagehide', pause)
    window.addEventListener('pageshow', event => { if (event.persisted) schedule() })
    window.addEventListener('focus', () => { if (Date.now() - lastRead > 15000) schedule() })
    button?.addEventListener('click', () => { if (!request) refresh() })
    if (button?.tagName === 'DIV') button.addEventListener('keydown', event => {
        if (event.key === 'Enter' || event.key === ' ') {
            event.preventDefault()
            button.click()
        }
    })

    // 仅监听本人成功提交的相关操作。收到别人的消息、刷新列表和打开红包均不触发。
    const actions = new Set(['/chat-room/send', '/article', '/comment', '/article/thank', '/article/reward',
        '/comment/thank', '/comment/accept', '/vote/up/article', '/vote/down/article', '/vote/up/comment', '/vote/down/comment'])
    if (window.jQuery) jQuery(document).on('ajaxSuccess.liveness', (_event, _xhr, settings, response) => {
        if (settings.type !== 'POST' || response?.code !== 0) return
        const url = new URL(settings.url, location.href)
        if (url.origin === location.origin && actions.has(url.pathname)) schedule()
    })

    // 首页用异步综合查询替换原同步签到查询。其他页面只展示模板快照，直到交互或返回。
    const initial = Number(root.dataset.percent)
    if (validPercent(initial)) progress(initial)
    if (status) refresh()
})()
