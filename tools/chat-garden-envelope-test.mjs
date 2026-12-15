// 独立浏览器测试。所有页面、静态资源和交易响应仅从本地夹具读取。
import assert from 'node:assert/strict'
import { readFile, mkdir } from 'node:fs/promises'
import { join } from 'node:path'

const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright')
const resources = 'src/main/resources'
const origin = 'http://127.0.0.1:5173'
const root = '/api/garden/envelopes/'
const browser = await chromium.launch({ channel: 'chrome' })
const id = 'a'.repeat(32)
const link = 'https://new.fishpi.cn/garden?tab=envelope&id=' + id
const card = '游园币红包\n\n[查看游园红包](' + link + ')'
const shot = async (page, name) => {
    if (!process.env.GARDEN_OUTPUT) return
    await mkdir(process.env.GARDEN_OUTPUT, { recursive: true })
    await page.screenshot({ path: join(process.env.GARDEN_OUTPUT, name + '.png') })
}

async function test(width, variant, suffix) {
    const skin = width < 700 ? 'mobile' : 'pc'
    const template = await readFile(join(resources, 'skins/classic', skin, variant + '.ftl'), 'utf8')
    assert.ok(template.includes('/css/chat-garden-envelope.css?') && template.includes('/classic/shared/garden-chat.ftl'))
    const scriptPos = template.indexOf('/js/chat-garden-envelope$')
    assert.ok(scriptPos > 0 && scriptPos < template.indexOf('/js/' + variant + '$'))
    const page = await browser.newPage({ viewport: {width, height: 820}, serviceWorkers: 'block' })
    const errors = [], writes = []
    let reads = 0, received = 0, mode = 'normal', failedRead = false
    page.on('pageerror', e => errors.push(e.message))
    page.setDefaultTimeout(4000)
    const css = skin === 'pc' ? 'index' : 'mobile-base'
    const paths = new Set(['/css/' + css + '.css','/css/chat-garden-envelope.css', '/js/lib/jquery/jquery.min.js',
        '/js/chat-garden-envelope' + suffix + '.js','/js/' + variant + suffix + '.js'])
    await page.route('**/*', async route => {
        const req = route.request(), url = new URL(req.url()), path = url.pathname
        if (url.origin !== origin) return route.abort()
        if (paths.has(path)) return route.fulfill({ path: join(resources, path) })
        if (path === '/cr') return route.fulfill({ contentType: 'text/html', body: '<!doctype html><meta charset="utf-8">' +
            '<meta name="viewport" content="width=device-width"><link rel="stylesheet" href="/css/' + css + '.css">' +
            '<link rel="stylesheet" href="/css/chat-garden-envelope.css"><div class="chat-room" style="max-width:730px;margin:auto">' +
            '<div id="chats"></div><textarea id="draft">测试草稿</textarea><a id="garden-envelope-send" data-garden-actor="123">发游园红包</a></div>' +
            '<script src="/js/lib/jquery/jquery.min.js"></script><script>var Label = {currentUserId:"123", currentUser:"fixture", csrfToken:"fixture-only",chatRoomPictureStatus:"",servePath:""};' +
            'var Util={renderChatPetStatus:()=>"",renderChatGameAnchor:()=>"",renderChatTail:()=>""};$.fx.off=true;</script>' +
            '<script src="/js/chat-garden-envelope' + suffix + '.js"></script><script src="/js/' + variant + suffix + '.js"></script>' })
        if (!path.startsWith(root)) return route.abort()
        try {
            assert.equal(req.headers()['x-garden-actor'], '123')
            assert.equal(req.headers().authorization, undefined)
            const ok = data => route.fulfill({ json: { code: 0, data } })
            const fail = () => route.fulfill({status: 503, json: {code: 'unavailable'}})
            if (req.method() === 'GET') {
                assert.equal(path, root + id)
                ++reads
                if (failedRead) { failedRead = false; return fail() }
                if (mode === 'sect') return route.fulfill({status: 403, json: {code: 'guild_only', msg: '仅本宗成员可领取'}})
                return ok({serverNow: 100, claimedToday: mode === 'limited' ? 3 : received ? 1 : 0,
                    detail: {id, kind: 'lucky', count: 3, amount: 100, fee: 10, remainingCount: received ? 2 : 3,
                        remainingAmount: 100 - received, expiresAt: mode === 'expired' ? 100 : 9999999,
                        returned: false, mine: mode === 'mine', received}})
            }
            assert.equal(req.method(), 'POST')
            assert.equal(path, root + id + '/claim')
            assert.deepEqual(req.postDataJSON(), {id})
            assert.equal(req.headers().csrftoken, 'fixture-only')
            assert.ok(req.headers()['idempotency-key'])
            writes.push(req.headers()['idempotency-key'])
            if (writes.length === 1) return fail()
            received = 42
            failedRead = true
            return ok({action: 'envelope-claim', id})
        } catch (e) { errors.push(e.message); return route.abort() }
    })
    try {
        await page.goto(origin + '/cr')
        await page.evaluate(({card,link}) => {
            ChatRoom.setVipUserName = () => '鱼友'
            ChatRoom.remarkList = {}
            let i = 10
            const normal = JSON.stringify({msgType:'redPacket', type:'average', msg:'普通积分', money:128, count:2, got:0, who:[]})
            for (const source of [normal, link.replace('new.fishpi.cn', 'example.org'),'> '+ card,card + '附言', card, link]) {
                const message = {userName: 'example', userOId: '246', userAvatarURL: '', oId: String(++i), md: source,
                    content: '<p>普通消息</p>', time: '12:00', reactionDisabled: true}
                ChatRoom.renderMsg(message, source === link ? undefined : 'more')
            }
        }, {card,link})
        const dialog = page.getByRole('dialog')
        const click = name => dialog.getByRole('button', {name, exact: true}).click()
        const wait = text => dialog.getByText(text, {exact: false}).first().waitFor()
        const buttons = page.locator('button.garden-packet')
        assert.equal(await buttons.count(), 2)
        assert.equal(await page.getByText('普通消息').count(), 3)
        const points = page.locator('.hongbao__item')
        assert.equal(await points.count(), 1)
        assert.match(await points.getAttribute('onclick'), /ChatRoom.unpackRedPacket/)
        assert.equal(await page.locator('.chats__content--packet').count(), 3)
        assert.equal(await page.locator('.chats__content--packet .chats__arrow').count(), 0)
        assert.equal(await page.locator('.chats__content:not(.chats__content--packet) .chats__arrow').count(), 3)
        assert.ok(await buttons.first().evaluate(node => getComputedStyle(node).backgroundImage.includes('rgb(23, 123, 104)')))
        assert.equal(await page.locator('.chats__content--packet').evaluateAll(nodes => nodes.every(node => {
            const style = getComputedStyle(node)
            return style.backgroundColor === 'rgba(0, 0, 0, 0)' && style.paddingTop === '0px' && style.boxShadow === 'none'
        })), true)
        assert.equal(reads, 0)
        const where = await buttons.first().boundingBox()
        assert.ok(where.width > 120 && where.x + where.width <= width)
        const title = 'classic-' + variant + '-' + width + suffix
        await shot(page, title)
        for (const [state, expected] of [['mine','你发出的红包'],['expired','已过期'],['sect','仅本宗'],['limited','今天已领取']]) {
            mode = state
            await buttons.first().click()
            await wait(expected)
            assert.equal(await dialog.getByRole('button', {name:'领取红包'}).count(), 0)
            await page.keyboard.press('Escape')
            await dialog.waitFor({state:'hidden'})
        }
        mode = 'normal'
        await buttons.last().click()
        await wait('共 100 游园币')
        assert.equal(writes.length, 0)
        await shot(page, title + '-open')
        await click('领取红包')
        await click('重新读取')
        await click('核对领取结果')
        await wait('领取已确认')
        await click('重新读取')
        await wait('+42 游园币')
        await shot(page, title + '-claimed')
        await click('关闭红包')
        await buttons.first().click()
        await wait('+42 游园币')
        assert.deepEqual(writes, [writes[0], writes[0]])
        assert.equal(await page.getByText('已领取', {exact: true}).count(), 2)
        assert.equal(page.url(), origin + '/cr')
        assert.equal(await page.locator('#draft').inputValue(), '测试草稿')
        assert.deepEqual(errors, [])
        console.log('PASS', title, '实时与历史卡片、领取资格、原键重试、到账重读、草稿保留')
    } catch (error) {
        console.error(errors)
        throw error
    } finally { await page.close() }
}

try {
    for (const variant of ['chat-room', 'chat-room-2']) {
        for (const [width,suffix] of [[1440, ''], [390, '.min'], [320, ''], [1440, '.min']]) await test(width,variant,suffix)
    }
} finally { await browser.close() }
