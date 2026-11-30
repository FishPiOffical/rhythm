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
/* 旧版聊天室在昵称旁按需显示游园状态，沿用旧站登录会话。 */
;(function () {
    const chats = document.querySelector('#chats[data-pet-home-url]')
    const idPattern = /^[1-9][0-9]{0,18}$/
    const viewer = String(window.Label?.currentUserId || '')
    if (!chats || !idPattern.test(viewer) || !chats.dataset.petHomeUrl) return
    const scriptURL = new URL(document.currentScript.src, location.href)
    const images = new Map([
        ['abode-small', 'https://file.fishpi.cn/yui/files/2026/11/30/275018.webp'],
        ['gear-ember-banner', 'https://file.fishpi.cn/yui/files/2026/11/30/275075.webp'],
        ['gear-mist-bell', 'https://file.fishpi.cn/yui/files/2026/11/30/275077.webp'],
        ['gear-mountain-bell', 'https://file.fishpi.cn/yui/files/2026/11/30/275078.webp'],
        ['gear-scarlet-fist', 'https://file.fishpi.cn/yui/files/2026/11/30/275082.webp'],
        ['gear-tide-seal', 'https://file.fishpi.cn/yui/files/2026/11/30/275085.webp'],
        ['gear-water-mirror', 'https://file.fishpi.cn/yui/files/2026/11/30/275089.webp'],
        ['gear-wood-seal', 'https://file.fishpi.cn/yui/files/2026/11/30/275090.webp'],
        ['hexiaotun', 'https://file.fishpi.cn/yui/files/2026/11/13/271705.webp'],
        ['map-0', 'https://file.fishpi.cn/yui/files/2026/11/30/275098.webp'],
        ['map-1', 'https://file.fishpi.cn/yui/files/2026/11/30/275099.webp'],
        ['map-2', 'https://file.fishpi.cn/yui/files/2026/11/30/275100.webp'],
        ['map-3', 'https://file.fishpi.cn/yui/files/2026/11/30/275101.webp'],
        ['map-4', 'https://file.fishpi.cn/yui/files/2026/11/30/275102.webp'],
        ['map-5', 'https://file.fishpi.cn/yui/files/2026/11/30/275103.webp'],
        ['map-6', 'https://file.fishpi.cn/yui/files/2026/11/30/275104.webp'],
        ['map-7', 'https://file.fishpi.cn/yui/files/2026/11/30/275105.webp'],
        ['map-8', 'https://file.fishpi.cn/yui/files/2026/11/30/275106.webp'],
        ['momota', 'https://file.fishpi.cn/yui/files/2026/11/13/271706.webp'],
        ['paixiaoyu', 'https://file.fishpi.cn/yui/files/2026/11/13/271707.webp'],
        ['yubingmiao', 'https://file.fishpi.cn/yui/files/2026/11/13/271708.webp'],
    ])
    const species = new Set(['momota', 'hexiaotun', 'paixiaoyu', 'yubingmiao'])
    const activities = new Map([['idle', '洞府休憩'], ['meditate', '正在打坐'], ['hunt', '外出历练'], ['boss', '挑战首领']])
    let portraitScript
    const home = new URL(chats.dataset.petHomeUrl, location.href)
    if (!['http:', 'https:'].includes(home.protocol)) return
    home.pathname = home.pathname.replace(/\/$/, '')
    home.search = home.hash = ''

    const selector = '.chats__content > [id="userName"] > .chat-game-anchor'
    const anchors = new Map()
    const visible = new Set()
    const cache = new Map()
    let panel, opener, timer, reading = false, nextRun = Infinity, retryAfter = 0

    function element(tag, text, className) {
        const node = document.createElement(tag)
        if (text) node.textContent = text
        if (className) node.className = className
        return node
    }

    // 和新版使用同样的手柄、爱心与公文包轮廓。
    function icon(path) {
        const ns = 'http://www.w3.org/2000/svg'
        const svg = document.createElementNS(ns, 'svg')
        svg.setAttribute('viewBox', '0 0 24 24')
        svg.setAttribute('aria-hidden', 'true')
        const shape = document.createElementNS(ns, 'path')
        shape.setAttribute('d', path)
        svg.append(shape)
        return svg
    }

    function close(restoreFocus) {
        if (!panel) return
        panel.remove()
        panel = null
        opener.setAttribute('aria-expanded', 'false')
        opener.removeAttribute('aria-controls')
        if (restoreFocus && opener.isConnected) opener.focus({preventScroll: true})
        opener = null
    }

    function gameLink(page, key, author) {
        const url = new URL(page, home)
        if (author !== viewer) url.searchParams.set(key, author)
        return url.href
    }

    function formatValue(value) {
        const places = value.length > 8 ? 8 : 4
        if (value.length <= places) return value
        const fraction = value.slice(-places).replace(/0+$/, '')
        return value.slice(0, -places) + (fraction ? '.' + fraction : '') + (places === 8 ? ' 亿' : ' 万')
    }

    function addRow(parent, label, tile, kind, value, href, extra) {
        const link = element('a')
        link.href = href
        const badge = element('span', '', 'chat-game-tile ' + kind)
        badge.setAttribute('aria-hidden', 'true')
        badge.append(tile)
        const detail = element('span', value, 'chat-game-value')
        if (extra) detail.append(element('small', extra))
        link.append(badge, element('span', label), detail)
        parent.append(link)
    }

    function authorName(anchor) {
        return anchor.parentElement.querySelector('.ft-gray')?.textContent.trim() || '道友'
    }

    function portraitRenderer() {
        if (window.FishPiChatPortrait) return Promise.resolve(window.FishPiChatPortrait)
        if (portraitScript) return portraitScript
        const script = document.createElement('script')
        const url = new URL(scriptURL.pathname.endsWith('.min.js') ? 'chat-cultivation-art.min.js' : 'chat-cultivation-art.js', scriptURL)
        url.search = scriptURL.search
        script.src = url.href
        portraitScript = new Promise((resolve, reject) => {
            script.onload = () => window.FishPiChatPortrait ? resolve(window.FishPiChatPortrait) : reject(Error())
            script.onerror = () => reject(Error())
            document.head.append(script)
        }).catch(error => { portraitScript = undefined; throw error }).finally(() => script.remove())
        return portraitScript
    }

    function artImage(file, description, kind) {
        const image = element('img', '', kind)
        image.alt = description
        const url = images.get(file)
        if (url) image.src = url
        image.decoding = 'async'
        image.onerror = () => image.remove()
        return image
    }

    function addCultivation(container, card) {
        const scene = element('div', '', 'chat-cult-scene')
        const background = Number.isInteger(card.region) ? 'map-' + card.region : 'abode-small'
        scene.append(artImage(background, '', 'chat-cult-backdrop'))
        const canvas = element('canvas', '', 'chat-cult-portrait')
        canvas.setAttribute('role', 'img')
        canvas.setAttribute('aria-label', '道友当前的修仙装扮')
        scene.append(canvas)
        if (card.companion) scene.append(artImage(card.companion.species, '', 'chat-cult-companion'))
        const caption = element('div', '', 'chat-cult-caption')
        caption.append(element('strong', card.stageName), element('span',
            [card.mapName, activities.get(card.activity)].filter(Boolean).join(' · ')))
        if (card.companion) caption.append(element('small', '同行灵宠 · ' + card.companion.name))
        scene.append(caption)
        container.append(scene)
        portraitRenderer().then(art => {
            if (!scene.isConnected) return
            const look = art.wearOutfit(card.look, art.wornOutfit(card.look))
            const sitting = card.activity === 'meditate'
            art.paintAvatar(canvas, look, card.dyeColor, sitting ? 's' : 'se', 'map', false, window.devicePixelRatio || 1, sitting ? 'meditate' : 'standing')
            const relic = art.relicArt(card.relic)
            if (relic) scene.append(artImage('gear-' + card.relic, relic.name, 'chat-cult-relic'))
        }).catch(() => {
            if (scene.isConnected) canvas.replaceWith(element('small', '装扮暂未加载', 'chat-cult-art-error'))
        })
    }

    function readCultivation(value) {
        if (!value || !Number.isInteger(value.realm) || value.realm < 0 || value.realm > 8 ||
            typeof value.ascended !== 'boolean' || !activities.has(value.activity) ||
            typeof value.realmName !== 'string' || !value.realmName.trim() || value.realmName.length > 12 ||
            typeof value.stageName !== 'string' || !value.stageName.trim() || value.stageName.length > 40 ||
            !value.look || !['robe', 'hat', 'basket', 'sword'].every(key => typeof value.look[key] === 'boolean')) return
        const region = Number.isInteger(value.region) && value.region >= 0 && value.region <= 8 ? value.region : undefined
        const companion = value.companion
        return { realm: value.realm, ascended: value.ascended, realmName: value.realmName, stageName: value.stageName,
            activity: value.activity, look: value.look, region,
            mapName: region !== undefined && typeof value.mapName === 'string' ? value.mapName.slice(0, 30) : '',
            dyeColor: typeof value.dyeColor === 'string' && /^#[0-9a-f]{6}$/i.test(value.dyeColor) ? value.dyeColor : undefined,
            relic: typeof value.relic === 'string' ? value.relic : '',
            companion: companion && species.has(companion.species) && typeof companion.name === 'string' && companion.name.trim()
                ? { name: companion.name.slice(0, 256), species: companion.species } : undefined }
    }

    function toggle(anchor, button) {
        const same = opener === button
        close(false)
        const author = anchor.dataset.gameUser
        const entry = cache.get(author)
        if (same || !entry?.status || entry.until <= Date.now() || window.Label?.currentUserId !== viewer) {
            schedule()
            return
        }
        opener = button
        panel = element('section', '', 'chat-game-panel')
        panel.id = 'chat-game-status-panel'
        panel.setAttribute('role', 'dialog')
        panel.setAttribute('aria-label', button.getAttribute('aria-label'))
        const status = entry.status
        const card = status.cultivation
        const heading = element('div', '', 'chat-game-heading')
        const dismiss = element('button', '×')
        dismiss.type = 'button'
        dismiss.setAttribute('aria-label', '关闭名片')
        dismiss.onclick = () => close(true)
        const name = authorName(anchor)
        heading.append(element('strong', card ? name + '的修仙名片' : '游园状态'), dismiss)
        panel.append(heading)
        const pet = anchor.parentElement.querySelector('a.fp-chat-pet-status')
        let rows = panel
        if (card) {
            panel.classList.add('chat-cult-panel')
            addCultivation(panel, card)
            if (pet || typeof status.parkingFree === 'boolean' || status.partner) {
                rows = element('details', '', 'chat-game-more')
                rows.append(element('summary', '更多游园状态'))
                panel.append(rows)
            }
        }
        if (pet) {
            const parts = pet.querySelectorAll('.fp-chat-pet-name,.fp-chat-pet-state,.fp-chat-pet-level')
            addRow(rows, '宠物家园', icon('M12 20s-9-5-9-11a5 5 0 0 1 9-3 5 5 0 0 1 9 3c0 6-9 11-9 11Z'), 'pet', Array.from(parts, part => part.textContent).join(' · '), pet.href)
        }
        if (typeof status.parkingFree === 'boolean') {
            addRow(rows, '抢车位', 'P', 'parking', status.parkingFree ? '车位空闲' : '车位已占用', gameLink('parking', 'host', author))
        }
        if (status.partner) {
            const partner = status.partner
            addRow(rows, '抢搭子', icon('M8 7V4h8v3M3 7h18v13H3V7Zm0 5a22 22 0 0 0 18 0M10 12h4v3h-4v-3Z'), 'partner', partner.full ? '已满价' : '名片已开放', gameLink('partners', 'peer', author),
                partner.displayValue ? '身价 ' + formatValue(partner.displayValue) : '')
        }

        const rect = button.getBoundingClientRect()
        const gutter = 8
        const width = Math.min(card ? 330 : 276, innerWidth - gutter * 2)
        const below = innerHeight - rect.bottom
        const above = below < (card ? 320 : 210) && rect.top > below
        panel.style.left = Math.max(gutter, Math.min(rect.left, innerWidth - width - gutter)) + 'px'
        panel.style[above ? 'bottom' : 'top'] = (above ? innerHeight - rect.top : rect.bottom) + 4 + 'px'
        panel.style.maxHeight = Math.max(0, (above ? rect.top : below) - gutter - 4) + 'px'
        document.body.append(panel)
        button.setAttribute('aria-expanded', 'true')
        button.setAttribute('aria-controls', panel.id)
        dismiss.focus({preventScroll: true})
    }

    function render(anchor) {
        const status = cache.get(anchor.dataset.gameUser)?.status
        const card = status?.cultivation
        const line = anchor.parentElement
        line.classList.toggle('chat-cult-active', !!card)
        const label = card ? '修仙 · ' + card.realmName : '游园'
        const button = anchor.firstElementChild
        if (!status) {
            if (button && button === opener) close(false)
            if (button) button.remove()
            return
        }
        const variant = card ? (card.ascended ? 'ascended' : String(card.realm)) : 'park'
        if (button?.dataset.variant === variant) return
        if (button === opener && button) close(false)
        const trigger = button || element('button')
        trigger.className = card ? 'chat-game-trigger chat-cult-seal' : 'chat-game-trigger'
        trigger.dataset.variant = variant
        trigger.replaceChildren(document.createTextNode(label))
        if (card) {
            trigger.prepend(icon('M3 18l5-9 4 6 4-10 5 13H3Zm7-6 2-4 2 2'))
        } else trigger.prepend(icon('M8 8h8c3 0 4 2 5 8 1 4-3 4-5 0H8c-2 4-6 4-5 0 1-6 2-8 5-8ZM7 11v4m-2-2h4m7-1h.01m2 2h.01'))
        trigger.type = 'button'
        const name = authorName(anchor)
        trigger.setAttribute('aria-label', '查看' + name + (card ? '的修仙名片，' + card.realmName : '的游园状态'))
        trigger.setAttribute('aria-haspopup', 'dialog')
        trigger.setAttribute('aria-expanded', 'false')
        trigger.onclick = event => {
            event.stopPropagation()
            toggle(anchor, trigger)
        }
        if (!button) anchor.append(trigger)
    }

    function decode(result, ids) {
        const list = result?.data?.list
        if (result?.code !== 0 || !Array.isArray(list) || list.length > ids.size) throw Error()
        const statuses = new Map()
        for (const row of list) {
            if (!row || !ids.has(row.userId) || statuses.has(row.userId) ||
                (row.parkingFree !== undefined && typeof row.parkingFree !== 'boolean') ||
                (row.partner !== undefined && (typeof row.partner?.full !== 'boolean' ||
                    (row.partner.displayValue !== undefined && (typeof row.partner.displayValue !== 'string' ||
                        !/^[1-9][0-9]{0,41}$/.test(row.partner.displayValue)))))) throw Error()
            const cultivation = readCultivation(row.cultivation)
            statuses.set(row.userId, row.parkingFree !== undefined || row.partner || cultivation
                ? { parkingFree: row.parkingFree, partner: row.partner, cultivation } : null)
        }
        return statuses
    }

    // 只查询视口附近的作者，同一作者的多条消息及未开通游戏的结果均复用一分钟。
    function schedule() {
        if (document.hidden || reading || !visible.size || String(window.Label?.currentUserId || '') !== viewer) return
        let due = Infinity
        for (const anchor of visible) due = Math.min(due, cache.get(anchor.dataset.gameUser)?.until ?? 0)
        due = Math.max(Date.now() + 40, due, retryAfter)
        if (nextRun <= due) return
        clearTimeout(timer)
        nextRun = due
        timer = setTimeout(refresh, due - Date.now())
    }

    async function refresh() {
        nextRun = Infinity
        if (document.hidden || String(window.Label?.currentUserId || '') !== viewer) return
        const now = Date.now()
        for (const [id, entry] of cache) if (entry.until <= now) cache.delete(id)
        const ids = new Set()
        for (const anchor of visible) {
            if (!cache.has(anchor.dataset.gameUser)) ids.add(anchor.dataset.gameUser)
            if (ids.size >= 50) break
        }
        if (!ids.size) return schedule()
        reading = true
        const controller = new AbortController()
        const timeout = setTimeout(() => controller.abort(), 15000)
        try {
            const response = await fetch('/chat-room/game-status?' + new URLSearchParams({userIds: [...ids].join(',')}), {
                credentials: 'same-origin', mode: 'same-origin', cache: 'no-store', redirect: 'error', signal: controller.signal,
            })
            if (!response.ok) {
                if ([401, 403, 404].includes(response.status)) cache.clear()
                if (response.status === 404) retryAfter = Date.now() + 300000
                throw Error()
            }
            const statuses = decode(await response.json(), ids)
            if (String(window.Label?.currentUserId || '') === viewer) {
                for (const id of ids) cache.set(id, {status: statuses.get(id), until: Date.now() + 60000})
            }
        } catch {
            retryAfter = Math.max(retryAfter, Date.now() + 30000)
        } finally {
            clearTimeout(timeout)
            reading = false
            // 浮层是打开时的快照；状态刷新时收起旧内容，避免展示过期链接。
            if (opener && (ids.has(opener.parentElement?.dataset.gameUser) || !cache.has(opener.parentElement?.dataset.gameUser))) close(false)
            for (const anchor of anchors.values()) render(anchor)
            schedule()
        }
    }

    const observer = window.IntersectionObserver && new IntersectionObserver(entries => {
        for (const entry of entries) {
            const anchor = anchors.get(entry.target)
            if (!anchor) continue
            if (entry.isIntersecting) visible.add(anchor)
            else visible.delete(anchor)
        }
        schedule()
    }, {rootMargin: '100px'})

    function register(anchor) {
        const line = anchor.parentElement
        if (!line || anchors.has(line) || !idPattern.test(anchor.dataset.gameUser)) return
        anchors.set(line, anchor)
        // 空锚点还没有尺寸，观察所在的昵称行才能正确判断是否可见。
        if (observer) observer.observe(line)
        else visible.add(anchor)
        render(anchor)
    }
    chats.querySelectorAll(selector).forEach(register)
    new MutationObserver(changes => {
        let removed = false
        for (const change of changes) {
            if (change.target.closest?.('.chat-game-anchor')) continue
            if (change.removedNodes.length) removed = true
            for (const node of change.addedNodes) {
                if (node.nodeType !== 1) continue
                if (node.matches(selector)) register(node)
                node.querySelectorAll(selector).forEach(register)
            }
        }
        if (removed) {
            for (const [line, anchor] of anchors) {
                if (chats.contains(anchor)) continue
                observer?.unobserve(line)
                anchors.delete(line)
                visible.delete(anchor)
            }
            if (opener && !opener.isConnected) close(false)
        }
        schedule()
    }).observe(chats, {childList: true, subtree: true})
    function dismissOutside(event) {
        if (panel && !panel.contains(event.target) && !opener.contains(event.target)) close(false)
    }
    document.addEventListener('pointerdown', dismissOutside, true)
    document.addEventListener('focusin', dismissOutside)
    document.addEventListener('keydown', event => {
        if (panel && event.key === 'Escape') {
            event.preventDefault()
            event.stopPropagation()
            close(true)
        }
    }, true)
    window.addEventListener('scroll', event => {
        if (panel && !(event.target instanceof Node && panel.contains(event.target))) close(false)
    }, true)
    window.addEventListener('resize', () => close(false))
    document.addEventListener('visibilitychange', () => {
        if (document.hidden) close(false)
        else schedule()
    })
    schedule()
})()
