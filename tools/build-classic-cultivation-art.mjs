// Refresh the standalone chat portrait from the same renderer and illustrations as the player's wardrobe.
// Run from Rhythm: node tools/build-classic-cultivation-art.mjs /path/to/website_v3
// Both checkouts use their own existing dependencies; the classic client loads no game framework.
import { copyFile, mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { execFileSync } from 'node:child_process'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { tmpdir } from 'node:os'

if (!process.argv[2]) throw new Error('请提供 website_v3 源码目录')
const site = resolve(process.argv[2])
const resources = resolve(dirname(fileURLToPath(import.meta.url)), '../src/main/resources')
const src = join(site, 'src/components/cultivation')
const temp = await mkdtemp(join(tmpdir(), 'classic-chat-art-'))
try {
  const entry = join(temp, 'portrait.ts')
  await writeFile(entry, [
    'export { paintAvatar } from ' + JSON.stringify(join(src, 'qAvatar.ts')),
    'export { relicArt } from ' + JSON.stringify(join(src, 'itemArt.ts')),
    'export { wornOutfit, wearOutfit } from ' + JSON.stringify(join(src, 'paperDoll.ts')),
  ].join('\n'))
  const header = (await readFile(join(resources, 'js/chat-game-status.js'), 'utf8')).match(/^\/\*[\s\S]*?\*\//)[0]
  const output = join(resources, 'js/chat-cultivation-art.js')
  execFileSync(join(site, 'node_modules/.bin/rolldown'), [
    entry, '--format', 'iife', '--name', 'FishPiChatPortrait', '--file', output,
    '--no-comments',
  ], { cwd: site, stdio: 'inherit' })
  await writeFile(output, header + '\n' + await readFile(output, 'utf8'))
} finally {
  await rm(temp, { recursive: true, force: true })
}

const dest = join(resources, 'images/chat-cultivation')
await mkdir(dest, {recursive: true})
const shared = join(site, 'public/images')
for (const file of ['abode-small', ...Array.from({length: 9}, (_, index) => 'map-' + index),
  ...['wood-seal', 'mist-bell', 'tide-seal', 'mountain-bell', 'scarlet-fist', 'water-mirror', 'ember-banner'].map(id => 'gear-' + id)]) {
  await copyFile(join(shared, 'cultivation', file + '.webp'), join(dest, file + '.webp'))
}
for (const species of ['momota', 'hexiaotun', 'paixiaoyu', 'yubingmiao']) {
  await copyFile(join(shared, 'pets', species + '.webp'), join(dest, species + '.webp'))
}
