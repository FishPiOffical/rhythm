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
// 历史和实时消息共用同一张卡片。只有点开才读取本人详情，只有点「领取」才发起操作。
;(() => {
    'use strict'
    const packetId = /^[0-9a-f]{32}$/
    const link = 'https://new.fishpi.cn/garden?tab=envelope&id='
    const names = new Map([['normal', '普通红包'], ['lucky', '拼手气红包'], ['festival', '节日红包'], ['sect', '宗门红包']])
    const pending = new Map()
    let dialog, title, number, note, action, current, trigger, generation = 0

    function card(markdown) {
        if (typeof markdown !== 'string' || markdown.length > 160) return ''
        const raw = markdown.replace(/\r\n/g, '\n')
        const start = raw.indexOf(link)
        if (start < 0) return ''
        const id = raw.slice(start + link.length, start + link.length + 32)
        if (!packetId.test(id)) return ''
        if (raw !== link + id && raw !== '游园币红包\n\n[查看游园红包](' + link + id + ')') return ''
        // 只插入白名单编号。发件人、余额、领取结果都不能从聊天正文推断。
        return '<button type="button" class="garden-packet" data-garden-packet="' + id + '" aria-haspopup="dialog">' +
            '<span class="garden-packet-icon" aria-hidden="true"><i></i></span>' +
            '<span><strong>游园币红包</strong><span class="garden-packet-label">查看红包</span></span></button>'
    }
    window.ChatGardenEnvelope = Object.freeze({card})

    function mark(id, label) {
        document.querySelectorAll('button[data-garden-packet="' + id + '"]').forEach(button => {
            const text = button.querySelector('.garden-packet-label')
            if (!text) return
            text.textContent = label
            button.classList.toggle('is-finished', ['已领取', '已领完', '已过期', '已退回'].includes(label))
        })
    }

    function makeDialog() {
        dialog = document.createElement('dialog')
        dialog.className = 'garden-packet-dialog'
        dialog.setAttribute('aria-labelledby', 'garden-packet-title')
        dialog.innerHTML = '<button class="garden-packet-close" type="button" aria-label="关闭红包" autofocus>×</button>' +
            '<header><span class="garden-packet-icon" aria-hidden="true"><i></i></span>' +
            '<h2 id="garden-packet-title">游园币红包</h2></header>' +
            '<div role="status" aria-live="polite"><strong></strong><p></p></div>' +
            '<button class="garden-packet-action" type="button"></button>'
        title = dialog.querySelector('h2')
        number = dialog.querySelector('strong')
        note = dialog.querySelector('p')
        action = dialog.querySelector('.garden-packet-action')
        dialog.querySelector('.garden-packet-close').onclick = () => dialog.close()
        dialog.addEventListener('close', () => {
            if (dialog.open) return
            generation++
            current = null
            action.onclick = null
            if (trigger?.isConnected) trigger.focus({preventScroll: true})
        })
        document.body.append(dialog)
    }

    function show(amount, text, label, callback) {
        number.textContent = amount
        note.textContent = text
        action.hidden = !label
        action.textContent = label || ''
        action.onclick = callback || null
    }

    function owner() {
        const id = document.getElementById('garden-envelope-send')?.dataset.gardenActor
        return id && /^[1-9][0-9]{0,18}$/.test(id) && id === String(Label.currentUserId) ? id : ''
    }

    async function request(item, key) {
        if (!item.actor || item.actor !== owner()) throw new Error('账号已变化，请刷新聊天室')
        const headers = {'X-Garden-Actor': item.actor, Accept: 'application/json'}
        const init = {credentials: 'same-origin', mode: 'same-origin', referrerPolicy: 'same-origin',
            cache: 'no-store', redirect: 'error', headers}
        if (key) {
            if (!Label.csrfToken) throw new Error('请刷新聊天室后再领取')
            headers.csrfToken = Label.csrfToken
            headers['Idempotency-Key'] = key
            headers['Content-Type'] = 'application/json'
            init.method = 'POST'
            init.body = JSON.stringify({id: item.id})
        }
        const controller = new AbortController()
        const timer = setTimeout(() => controller.abort(), 15000)
        try {
            const res = await fetch('/api/garden/envelopes/' + item.id + (key ? '/claim' : ''), {...init, signal: controller.signal})
            const result = await res.json()
            if (item.actor !== owner()) throw new Error('账号已变化，请刷新聊天室')
            if (!res.ok || result?.code !== 0) {
                const problem = new Error(typeof result?.msg === 'string' && result.msg || '红包读取失败')
                problem.rejected = res.status >= 400 && res.status < 500 && res.status !== 408 &&
                    typeof result?.code === 'string' && result.code !== 'operation_outcome_unknown'
                throw problem
            }
            return result.data
        } finally {
            clearTimeout(timer)
        }
    }

    function valid(data, id) {
        const p = data?.detail
        const whole = value => Number.isSafeInteger(value) && value >= 0
        return p && p.id === id && names.has(p.kind) && typeof p.mine === 'boolean' && typeof p.returned === 'boolean'
            && [data.serverNow, data.claimedToday, p.expiresAt, p.amount, p.count, p.remainingCount, p.remainingAmount, p.received].every(whole)
            && data.serverNow > 0 && p.expiresAt > 0 && p.amount >= 10 && p.amount <= 2000 && p.count > 0 && p.count <= 20
            && p.remainingCount <= p.count && p.remainingAmount >= p.remainingCount && p.received + p.remainingAmount <= p.amount
            && (!p.mine || !p.received) && (!p.returned || !p.remainingCount)
    }

    async function read(item) {
        const seq = ++generation
        const cmd = pending.get(item.key)
        const confirmed = cmd?.confirmed
        show('', confirmed ? '已领取，正在核对金额…' : '正在查看红包…')
        try {
            const data = await request(item)
            if (seq !== generation || !dialog.open) return
            if (!valid(data, item.id)) throw new Error('红包详情不完整')
            const p = data.detail
            if (confirmed && !p.received) throw new Error('等待金额更新')
            title.textContent = names.get(p.kind)
            if (p.received) {
                pending.delete(item.key)
                mark(item.id, '已领取')
                show('+' + p.received + ' 游园币', '已领取，游园币已存入你的钱包。')
                return
            }
            const status = p.returned ? '已退回' : !p.remainingCount ? '已领完' : data.serverNow >= p.expiresAt ? '已过期' : ''
            const summary = '共 ' + p.amount + ' 游园币'
            const progress = '已领 ' + (p.count - p.remainingCount) + ' / ' + p.count + ' 份'
            if (!status && !p.mine) mark(item.id, '查看红包')
            if (status || p.mine) {
                mark(item.id, status || '查看详情')
                show(summary, (status || '你发出的红包') + ' · ' + progress)
            } else if (data.claimedToday >= 3) {
                show(summary, '今天已领取 3 个游园币红包。')
            } else if (cmd) {
                show(summary, '上次领取结果待确认，将核对同一笔操作。', '核对领取结果', () => claim(item))
            } else {
                show(summary, progress + ' · 今天还可领 ' + (3 - data.claimedToday) + ' 个', '领取红包', () => claim(item))
            }
        } catch (error) {
            if (seq !== generation || !dialog.open) return
            const reason = error.rejected ? error.message : '暂时无法读取红包'
            show('', confirmed ? '领取已确认，暂时读不到金额。' : reason, '重新读取', () => read(item))
        }
    }

    async function claim(item) {
        if (current !== item || !dialog.open || pending.get(item.key)?.flight) return
        const previous = pending.get(item.key)
        if (previous?.confirmed) return read(item)
        const cmd = previous || {key: crypto.randomUUID()}
        pending.set(item.key, cmd)
        const seq = ++generation
        show('', '正在领取…')
        cmd.flight = request(item, cmd.key)
        try {
            const receipt = await cmd.flight
            if (receipt?.id !== item.id || receipt.action !== 'envelope-claim') throw new Error('回执不完整')
            cmd.confirmed = true
            mark(item.id, '已领取')
            if (seq === generation && dialog.open) await read(item)
        } catch (error) {
            // 恢复时的拒绝无法说明首次命令是否已提交。先重读，本页始终复用未确认的键。
            if (!previous && error.rejected) pending.delete(item.key)
            if (seq !== generation || !dialog.open) return
            show('', error.rejected ? error.message : '未收到完整结果，请核对领取记录。', '重新读取', () => read(item))
        } finally {
            cmd.flight = null
        }
    }

    document.addEventListener('click', async event => {
        const button = event.target.closest?.('button.garden-packet[data-garden-packet]')
        if (!button) return
        const id = button.dataset.gardenPacket
        if (!packetId.test(id)) return
        event.preventDefault()
        if (!dialog) makeDialog()
        if (dialog.open) return
        trigger = button
        title.textContent = '游园币红包'
        show('', '正在查看红包…')
        dialog.showModal()
        const actor = owner()
        if (!actor) return show('', '请登录并刷新聊天室后再试')
        const item = {id, actor, key: actor + ':' + id}
        current = item
        // 关闭弹窗不撤销已发出的领取。重开时等原请求结束，避免并发的旧读取覆盖结果。
        const flight = pending.get(item.key)?.flight
        if (flight) await flight.catch(() => {})
        if (current === item && dialog.open) await read(item)
    })
})()
