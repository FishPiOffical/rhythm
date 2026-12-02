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
    let panel, opener, spaceBelow, timer, reading = false, nextRun = Infinity, retryAfter = 0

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
        spaceBelow?.remove()
        spaceBelow = null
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

    const games = {pet: '宠物', cultivation: '修仙', parking: '抢车位', partner: '搭子'}
    const petStates = {idle: '空闲', rest: '休息中', outing: '外出中', course: '上课中', work: '兼职中', claimable: '待领取'}
    const speciesNames = {momota: '摸摸獭', hexiaotun: '荷小豚', paixiaoyu: '派小鱼', yubingmiao: '鱼饼喵'}
    const drawings = {
        cultivation: 'M3 18l5-9 4 6 4-10 5 13H3Zm7-6 2-4 2 2',
        pet: 'M12 20s-9-5-9-11a5 5 0 0 1 9-3 5 5 0 0 1 9 3c0 6-9 11-9 11Z',
        parking: 'M5 3h14v18H5z M10 17V7h3a3 3 0 0 1 0 6h-3',
        partner: 'M3 5h18v14H3z M7 9h3v4H7z M14 9h4m-4 4h3'
    }
    function readPet(value) {
        if (!value || !species.has(value.speciesId) || !Object.hasOwn(petStates, value.state) ||
            typeof value.name !== 'string' || !value.name.trim() || value.name.length > 256) return
        const level = Number.isInteger(value.level) && value.level >= 1 && value.level <= 30 ? 'Lv.' + value.level : ''
        return {name: value.name, speciesId: value.speciesId, activity: petStates[value.state], level,
            petId: typeof value.petId === 'string' && idPattern.test(value.petId) ? value.petId : ''}
    }
    function messagePet(anchor) {
        const pet = anchor.parentElement.querySelector('template.chat-game-pet-snapshot')?.content.firstElementChild
        if (!pet) return
        return {name: pet.querySelector('.fp-chat-pet-name').textContent, activity: pet.querySelector('.fp-chat-pet-state').textContent,
            speciesId: pet.dataset.species, level: pet.querySelector('.fp-chat-pet-level')?.textContent, href: pet.href}
    }
    function gameModel(kind, status, author, pet) {
        if (kind === 'cultivation' && status.cultivation) {
            const card = status.cultivation
            return {kind, label: '修仙 · ' + card.stageName, title: '修仙名片', card, variant: card.ascended ? 'ascended' : String(card.realm)}
        }
        if (kind === 'pet' && pet) {
            const url = author === viewer ? home.href : pet.petId ? new URL('pets/profile/' + pet.petId, home).href : pet.href
            return {kind, label: [pet.name, pet.level].filter(Boolean).join(' · '), title: '宠物名片', detail: [speciesNames[pet.speciesId], pet.activity].filter(Boolean).join(' · '),
                value: [pet.name, pet.level].filter(Boolean).join(' · '), asset: pet.speciesId, href: url}
        }
        if (kind === 'parking' && typeof status.parkingFree === 'boolean') {
            return {kind, label: '车位 · ' + (status.parkingFree ? '空闲' : '已占用'), title: '车位名片', value: status.parkingFree ? '车位空闲' : '车位已占用',
                href: gameLink('parking', 'host', author)}
        }
        if (kind === 'partner' && status.partner) {
            const text = status.partner.full ? '已满价' : '名片已开放'
            return {kind, label: '搭子 · ' + text, title: '搭子名片', value: text, detail: status.partner.displayValue ? '身价 ' + formatValue(status.partner.displayValue) : '',
                href: gameLink('partners', 'peer', author)}
        }
    }
    function badgeFor(anchor) {
        const entry = cache.get(anchor.dataset.gameUser)
        if (!entry || entry.until <= Date.now()) return
        const status = entry.status || {}
        const author = anchor.dataset.gameUser
        if (status.gameDisplay) return gameModel(status.gameDisplay, status, author, status.petStatus)
        return gameModel('cultivation', status, author) || gameModel('pet', status, author, messagePet(anchor)) ||
            gameModel('parking', status, author) || gameModel('partner', status, author)
    }
    function decorate(button, model) {
        button.className = 'chat-game-trigger' + (model.kind === 'cultivation' ? ' chat-cult-seal' : '')
        button.dataset.variant = model.variant || model.kind
        button.replaceChildren(model.asset && images.has(model.asset) ? artImage(model.asset, '', 'chat-game-pet-art') : icon(drawings[model.kind]),
            document.createTextNode(model.label))
    }
    function positionPanel() {
        if (!panel || !opener?.isConnected) return close(false)
        const rect = opener.getBoundingClientRect()
        if (rect.bottom < 0 || rect.top > innerHeight) return close(false)
        const width = panel.getBoundingClientRect().width
        const top = rect.bottom + 4
        panel.style.left = Math.max(8, Math.min(rect.left + (rect.width - width) / 2, innerWidth - width - 8)) + 'px'
        panel.style.top = top + 'px'
        panel.style.maxHeight = Math.max(0, innerHeight - top - 8) + 'px'
    }
    function makeRoom(button) {
        const required = Math.min(panel.offsetHeight, innerHeight / 2) + 12
        if (innerHeight - button.getBoundingClientRect().bottom >= required) return
        button.scrollIntoView({block: 'center', inline: 'nearest', behavior: 'instant'})
        const missing = required - (innerHeight - button.getBoundingClientRect().bottom)
        if (missing <= 0) return
        // 在消息列表底端预留临时滚动空间，收起名片时归还。
        let container = button.parentElement
        while (container && !/^(auto|scroll|overlay)$/.test(getComputedStyle(container).overflowY)) {
            container = container.parentElement
        }
        const scroll = container || document.scrollingElement
        spaceBelow = element('div')
        spaceBelow.setAttribute('aria-hidden', 'true')
        spaceBelow.style.cssText = 'pointer-events:none;flex:none;height:' + Math.ceil(missing) + 'px'
        ;(container || document.body).append(spaceBelow)
        scroll.scrollBy({top: missing, behavior: 'instant'})
    }
    function toggle(button, model, author, parent = document.body) {
        const same = opener === button
        close(false)
        if (same || !stillViewer()) return
        if (!model) return schedule()
        opener = button
        panel = element('section', '', 'chat-game-panel')
        panel.id = 'chat-game-status-panel'
        panel.setAttribute('role', 'dialog')
        const title = author + '的' + model.title
        panel.setAttribute('aria-label', title)
        const heading = element('div', '', 'chat-game-heading')
        const dismiss = element('button', '×')
        dismiss.type = 'button'
        dismiss.setAttribute('aria-label', '关闭名片')
        dismiss.onclick = () => close(true)
        heading.append(element('strong', title), dismiss)
        panel.append(heading)
        if (model.card) {
            panel.classList.add('chat-cult-panel')
            addCultivation(panel, model.card)
        } else {
            const art = model.asset && images.has(model.asset) ? artImage(model.asset, '', 'chat-game-pet-art') : icon(drawings[model.kind])
            if (model.href) addRow(panel, games[model.kind], art, model.kind, model.value, model.href, model.detail)
            else panel.append(element('p', [model.value, model.detail].filter(Boolean).join(' · ')))
        }
        parent.append(panel)
        makeRoom(button)
        positionPanel()
        if (!panel) return
        button.setAttribute('aria-expanded', 'true')
        button.setAttribute('aria-controls', panel.id)
        dismiss.focus({preventScroll: true})
    }
    function render(anchor) {
        const model = badgeFor(anchor)
        const button = anchor.firstElementChild
        if (!model) {
            if (button && button === opener) close(false)
            button?.remove()
            return
        }
        const trigger = button || element('button')
        decorate(trigger, model)
        trigger.type = 'button'
        trigger.setAttribute('aria-label', '查看' + authorName(anchor) + '的' + model.title + '，' + model.label)
        trigger.setAttribute('aria-haspopup', 'dialog')
        trigger.setAttribute('aria-expanded', String(trigger === opener))
        trigger.onclick = event => { event.stopPropagation(); toggle(trigger, badgeFor(anchor), authorName(anchor)) }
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
            statuses.set(row.userId, { parkingFree: row.parkingFree, partner: row.partner, cultivation,
                gameDisplay: row.gameDisplay === undefined ? undefined : Object.hasOwn(games, row.gameDisplay) ? row.gameDisplay : 'unsupported',
                petStatus: readPet(row.petStatus) })
        }
        return statuses
    }

    // A closed settings window never applies a delayed read to its replacement.
    const settingsButton = document.getElementById('chat-game-display-settings')
    let preferenceDialog, pendingSave, preferenceSaving = false, selfRevision = 0
    const stillViewer = () => String(window.Label?.currentUserId || '') === viewer
    async function gameRead(url, options) {
        const response = await fetch(url, {credentials: 'same-origin', mode: 'same-origin', redirect: 'error', cache: 'no-store', ...options})
        const result = await response.json()
        if (!response.ok || result?.code !== 0 || !result.data || typeof result.data !== 'object') {
            const error = new Error(typeof result?.msg === 'string' && result.msg ? result.msg : '游戏展示暂时无法读取')
            error.known = response.status >= 400 && response.status < 500
            throw error
        }
        return result
    }
    function openSettings() {
        if (!stillViewer() || preferenceDialog) return
        close(false)
        const dialog = element('dialog', '', 'chat-game-settings')
        preferenceDialog = dialog
        dialog.setAttribute('aria-labelledby', 'game-display-title')
        const header = element('header', '', 'chat-game-heading')
        const title = element('strong', '昵称旁的游戏展示')
        title.id = 'game-display-title'
        const closeButton = element('button', '×')
        closeButton.type = 'button'
        closeButton.setAttribute('aria-label', '关闭游戏展示设置')
        closeButton.onclick = () => dialog.close()
        header.append(title, closeButton)
        const preview = element('div', '', 'chat-game-preview')
        const previewTitle = element('small', '发言预览')
        const line = element('div')
        const nick = String(window.Label?.currentUser || '我')
        const previewBadge = element('button')
        previewBadge.type = 'button'
        previewBadge.hidden = true
        previewBadge.setAttribute('aria-haspopup', 'dialog')
        previewBadge.setAttribute('aria-expanded', 'false')
        line.append(element('b', nick), previewBadge)
        preview.append(previewTitle, line)
        const field = element('fieldset')
        field.append(element('legend', '选择展示的玩法'))
        const options = element('div', '', 'chat-game-options')
        field.append(options)
        const foot = element('footer')
        const feedback = element('span')
        feedback.setAttribute('role', 'status')
        const save = element('button', '保存选择')
        save.type = 'button'
        foot.append(feedback, save)
        dialog.append(header, preview, field, foot)
        document.body.append(dialog)
        const controller = new AbortController()
        const current = () => preferenceDialog === dialog && stillViewer()
        dialog.addEventListener('close', () => {
            controller.abort()
            if (opener === previewBadge) close(false)
            dialog.remove()
            if (preferenceDialog === dialog) preferenceDialog = null
            settingsButton.focus({preventScroll: true})
        }, {once: true})
        dialog.showModal()
        let ready = false, saved, selected, own = {}, ownPet, publicKnown = false
        const summaries = new Map()
        function update(note) {
            if (opener === previewBadge) close(false)
            const model = gameModel(selected, own, viewer, ownPet)
            previewBadge.hidden = !model
            if (model) {
                decorate(previewBadge, model)
                previewBadge.setAttribute('aria-label', '预览' + nick + '的' + model.title + '，' + model.label)
                previewBadge.onclick = () => toggle(previewBadge, model, nick, dialog)
            } else {
                previewBadge.replaceChildren()
                previewBadge.onclick = null
            }
            for (const [kind, {input, detail}] of summaries) {
                input.checked = kind === selected
                const data = gameModel(kind, own, viewer, ownPet)
                detail.textContent = data?.label || (kind === 'pet' || publicKnown ? '暂无可展示状态' : '状态暂未读到')
            }
            field.disabled = !ready || !!pendingSave || preferenceSaving
            save.disabled = preferenceSaving || (ready && !pendingSave && (!selected || selected === saved))
            save.textContent = preferenceSaving ? '正在保存…' : pendingSave ? '重试原保存' : ready ? '保存选择' : '重新读取'
            feedback.textContent = note || (selected === saved && saved ? '当前展示' + games[saved] : saved || selected ? '预览中 · 尚未保存' : '尚未选择，当前按已有玩法展示')
        }
        for (const [kind, name] of Object.entries(games)) {
            const label = element('label')
            const input = element('input')
            input.type = 'radio'; input.name = 'chat-game-display'; input.value = kind
            input.onchange = () => { selected = kind; update() }
            const desc = element('span')
            const detail = element('small')
            desc.append(element('strong', name), detail)
            summaries.set(kind, {input, detail})
            label.append(input, kind === 'pet' ? artImage('hexiaotun', '', 'chat-game-pet-art') : icon(drawings[kind]), desc)
            options.append(label)
        }
        async function load() {
            ready = false; save.disabled = field.disabled = true
            feedback.textContent = '正在读取展示设置…'
            const dataURL = '/chat-room/game-status?' + new URLSearchParams({userIds: viewer})
            try {
                const [preference, publicResult] = await Promise.all([gameRead('/chat-room/game-display', {signal: controller.signal}),
                    gameRead(dataURL, {signal: controller.signal}).catch(() => null)])
                if (!current()) return
                const value = preference.data.gameDisplay
                if (value !== undefined && !Object.hasOwn(games, value)) throw Error('当前客户端无法识别此设置')
                saved = value
                publicKnown = !!publicResult
                own = publicResult ? decode(publicResult, new Set([viewer])).get(viewer) || {} : {}
                ownPet = readPet(preference.data.petStatus)
                selected = pendingSave?.kind || saved || (own.cultivation ? 'cultivation' : ownPet ? 'pet' : typeof own.parkingFree === 'boolean' ? 'parking' : own.partner ? 'partner' : undefined)
                ready = true
                update(pendingSave ? '上次保存结果待确认' : !saved ? '尚未设置，可选择一种玩法' : '')
            } catch (error) {
                if (current()) update(error.message || '设置读取失败，请重试')
            }
        }
        save.onclick = async () => {
            if (!current() || preferenceSaving) return
            if (!ready) return load()
            if (!selected) return
            const command = pendingSave || {kind: selected, key: crypto.randomUUID()}
            pendingSave = command
            preferenceSaving = true
            update()
            try {
                const result = await gameRead('/chat-room/game-display', {method: 'PUT', headers: {'Content-Type': 'application/json',
                    'Idempotency-Key': command.key}, body: JSON.stringify({gameDisplay: command.kind})})
                if (!stillViewer()) return
                if (result.data.gameDisplay !== command.kind) throw Error('保存结果待确认')
                pendingSave = null
                selfRevision++
                cache.delete(viewer)
                for (const anchor of anchors.values()) if (anchor.dataset.gameUser === viewer) render(anchor)
                schedule()
                if (current()) { saved = selected = command.kind; update('已保存') }
            } catch (error) {
                if (error.known) pendingSave = null
                if (current()) feedback.textContent = pendingSave ? '保存结果待确认，请重试原保存' : error.message
            } finally {
                preferenceSaving = false
                if (current()) update(feedback.textContent)
                else if (preferenceDialog) preferenceDialog.dispatchEvent(new Event('preference-settled'))
            }
        }
        dialog.addEventListener('preference-settled', load)
        load()
    }
    settingsButton?.addEventListener('click', openSettings)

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
        const now = Date.now(), capturedRevision = selfRevision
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
                for (const id of ids) if (id !== viewer || selfRevision === capturedRevision) cache.set(id, {status: statuses.get(id), until: Date.now() + 60000})
            }
        } catch {
            retryAfter = Math.max(retryAfter, Date.now() + 30000)
        } finally {
            clearTimeout(timeout)
            reading = false
            // 浮层是打开时的快照；状态刷新时收起旧内容，避免展示过期链接。
            const openAuthor = opener?.parentElement?.dataset.gameUser
            if (openAuthor && (ids.has(openAuthor) || !cache.has(openAuthor))) close(false)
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
        if (panel && !(event.target instanceof Node && panel.contains(event.target))) positionPanel()
    }, true)
    window.addEventListener('resize', positionPanel)
    document.addEventListener('visibilitychange', () => {
        if (document.hidden) close(false)
        else schedule()
    })
    schedule()
})()
