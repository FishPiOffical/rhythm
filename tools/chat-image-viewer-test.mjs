// 在真正的 Viewer 入场动画里插入新消息，验证首次预览和关闭后的新图集。
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright')
const browser = await chromium.launch({ channel: 'chrome' })
const resources = 'src/main/resources'
const origin = 'https://chat.test'

async function test(variant, suffix, mobile) {
    const script = variant + suffix + '.js'
    const skin = mobile ? 'mobile' : 'pc'
    const template = await readFile(resources + '/skins/classic/' + skin + '/' + variant + '.ftl', 'utf8')
    assert.ok(template.includes('/js/' + variant + '${miniPostfix}.js?') && template.includes('/js/lib/viewer.min.js'))
    const page = await browser.newPage({
        viewport: { width: mobile ? 390 : 1280, height: 820 }, isMobile: mobile, hasTouch: mobile,
    })
    const errors = []
    page.on('pageerror', e => errors.push(e.message))
    page.setDefaultTimeout(5000)
    try {
        await page.route('**/*', route => {
            const url = new URL(route.request().url())
            if (url.origin !== origin) return route.abort()
            if (url.pathname === '/cr') return route.fulfill({ contentType: 'text/html', body: `
                <!doctype html><meta name="viewport" content="width=device-width">
                <div id="chats"><div class="chats__item">
                    <div class="avatar" aria-label="tester"></div>
                    <div class="chats__content">
                        <div class="ft__smaller"><span class="chat-game-anchor"></span></div>
                        <div class="vditor-reset ft__smaller"><p>
                            <img id="target" src="/message.svg"><img class="emoji" src="/emoji.svg">
                            <img id="sticker" src="/pet.svg">
                        </p></div>
                    </div>
                </div></div>` })
            if (!url.pathname.endsWith('.svg')) return route.abort()
            const color = url.pathname === '/message.svg' ? 'green' : 'orange'
            return route.fulfill({ contentType: 'image/svg+xml',
                body: `<svg xmlns="http://www.w3.org/2000/svg" width="80" height="80"><rect width="80" height="80" fill="${color}"/></svg>` })
        })
        await page.goto(origin + '/cr')
        await page.addStyleTag({ path: resources + '/css/viewer.min.css' })
        await page.addScriptTag({ path: resources + '/js/lib/jquery/jquery.min.js' })
        await page.addScriptTag({ content: 'window.Label = {servePath: ""}' })
        await page.addScriptTag({ path: resources + '/js/' + script })
        await page.addScriptTag({ path: resources + '/js/lib/viewer.min.js' })
        await page.evaluate(() => {
            const chats = document.querySelector('#chats')
            ChatRoom.imageViewer()
            // 名片比聊天记录晚到。正文里的同款宠物贴图仍然应该能看。
            chats.querySelector('.chat-game-anchor').innerHTML =
                '<button class="chat-game-trigger"><img class="chat-game-pet-art" src="/pet.svg"></button>'
            window.viewed = []
            chats.addEventListener('viewed', e => window.viewed.push(e.detail.originalImage.id))
            chats.addEventListener('click', () => {
                window.duringOpening = ChatRoom.imgViewer.showing
                ChatRoom.imageViewer()
                chats.insertAdjacentHTML('afterbegin', '<div class="chats__item"><div class="chats__content">' +
                    '<div class="vditor-reset"><p><img id="incoming" src="/new.svg"></p></div></div></div>')
                ChatRoom.imageViewer()
            }, { once: true })
        })
        const click = selector => mobile ? page.locator(selector).tap() : page.locator(selector).click()
        const list = () => page.evaluate(() => ChatRoom.imgViewer.images.map(image => image.id))
        await click('#target')
        await page.waitForFunction(() => window.viewed.length === 1)
        assert.equal(await page.evaluate(() => window.duringOpening), true)
        assert.equal(await page.locator('.viewer-canvas img').getAttribute('src'), origin + '/message.svg')
        assert.equal(await page.locator('.viewer-title').textContent(), 'From @tester')
        assert.deepEqual(await list(), ['target', 'sticker'])
        await page.evaluate(() => { ChatRoom.imageViewer(); ChatRoom.imgViewer.next() })
        await page.waitForFunction(() => window.viewed.length === 2)
        assert.deepEqual(await list(), ['target', 'sticker'])
        await page.evaluate(() => { ChatRoom.imgViewer.hide(); ChatRoom.imageViewer() })
        await page.waitForFunction(() => !ChatRoom.imgViewer.isShown)
        assert.deepEqual(await list(), ['incoming', 'target', 'sticker'])
        await click('#incoming')
        await page.waitForFunction(() => window.viewed.length === 3)
        assert.deepEqual(await page.evaluate(() => window.viewed), ['target', 'sticker', 'incoming'])
        assert.deepEqual(errors, [])
        console.log('PASS', skin, script, '首次预览、宠物图标与正文贴图、连续收图、翻页和关闭后更新')
    } finally {
        await page.close()
    }
}

try {
    for (const variant of ['chat-room', 'chat-room-2']) {
        for (const suffix of ['', '.min']) {
            for (const mobile of [false, true]) await test(variant, suffix, mobile)
        }
    }
} finally {
    await browser.close()
}
