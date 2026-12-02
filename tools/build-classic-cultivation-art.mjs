// 在 Rhythm 下运行：node tools/build-classic-cultivation-art.mjs /path/to/website_v3
// 复用衣橱及其子组件的原始绘制、图层和样式，只在经典名片展开时加载。
import { cp, mkdir, mkdtemp, readdir, readFile, rm, writeFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { dirname, join, resolve } from 'node:path'
import { tmpdir } from 'node:os'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { cleanClassicPortraitBundle } from './clean-classic-portrait-bundle.mjs'

if (!process.argv[2]) throw new Error('请提供 website_v3 源码目录')
const site = resolve(process.argv[2])
const resources = resolve(dirname(fileURLToPath(import.meta.url)), '../src/main/resources')
const siteRequire = createRequire(join(site, 'package.json'))
const { build } = await import(pathToFileURL(siteRequire.resolve('vite')).href)
const { default: vue } = await import(pathToFileURL(siteRequire.resolve('@vitejs/plugin-vue')).href)
const src = join(site, 'src/components/cultivation')
const temp = await mkdtemp(join(tmpdir(), 'classic-chat-art-'))
const entry = 'virtual:classic-cultivation-portrait'
try {
  await build({
    configFile: false, root: site, publicDir: false, base: './',
    resolve: { alias: { '@': join(site, 'src'), vue: siteRequire.resolve('vue/dist/vue.runtime.esm-bundler.js') } },
    define: { __VUE_OPTIONS_API__: false, __VUE_PROD_DEVTOOLS__: false, __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: false },
    plugins: [vue({ customElement: true }), {
      name: 'classic-portrait-entry',
      resolveId(id) { if (id === entry) return '\0' + entry },
      load(id) {
        if (id !== '\0' + entry) return
        return `
          import { defineCustomElement } from 'vue'
          import Portrait from ${JSON.stringify(join(src, 'LayeredCultivationPortrait.vue'))}
          import { defaultCultivationFace, wornOutfit } from ${JSON.stringify(join(src, 'paperDoll.ts'))}
          export { relicArt } from ${JSON.stringify(join(src, 'itemArt.ts'))}
          export function mountPortrait(host, card) {
            const tag = 'fishpi-cultivation-portrait'
            if (!customElements.get(tag)) customElements.define(tag, defineCustomElement(Portrait))
            const portrait = document.createElement(tag)
            Object.assign(portrait, {
              variant: card.portraitVariant === 'female' ? 'female' : 'male',
              outfit: wornOutfit(card.look),
              face: card.look.face ?? defaultCultivationFace,
              dye: card.dyeColor, compact: true,
              pose: card.activity === 'meditate' ? 'meditate' : 'standing'
            })
            portrait.style.cssText = 'display:block;width:100%;height:100%'
            host.replaceChildren(portrait)
          }
        `
      },
    }],
    build: {
      outDir: temp, copyPublicDir: false, assetsInlineLimit: 0, minify: false, sourcemap: false, reportCompressedSize: false,
      rolldownOptions: { input: entry, preserveEntrySignatures: 'strict', output: {
        format: 'iife', name: 'FishPiChatPortrait', entryFileNames: 'js/chat-cultivation-art.js',
        assetFileNames: 'images/chat-cultivation-portrait/[name]-[hash][extname]',
      } },
    },
  })
  const filename = 'js/chat-cultivation-art.js'
  const output = cleanClassicPortraitBundle(await readFile(join(temp, filename), 'utf8'),
    siteRequire('vue/package.json').version)
  if (!output.includes('mountPortrait') || !output.includes('relicArt')) throw new Error('经典名片入口未导出')
  const header = (await readFile(join(resources, 'js/chat-game-status.js'), 'utf8')).match(/^\/\*[\s\S]*?\*\//)[0]
  const imageDir = 'images/chat-cultivation-portrait'
  await mkdir(join(resources, imageDir), { recursive: true })
  await cp(join(temp, imageDir), join(resources, imageDir), { recursive: true })
  const assets = new Set(await readdir(join(temp, imageDir)))
  for (const asset of await readdir(join(resources, imageDir))) {
    if (!assets.has(asset)) await rm(join(resources, imageDir, asset))
  }
  const vueLicense = join(dirname(siteRequire.resolve('vue/package.json')), 'LICENSE')
  await cp(vueLicense, join(resources, 'js/chat-cultivation-art.LICENSE.txt'))
  await writeFile(join(resources, filename), header + '\n' + output)
} finally {
  await rm(temp, { recursive: true, force: true })
}
