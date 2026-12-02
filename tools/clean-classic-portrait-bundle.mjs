export function cleanClassicPortraitBundle(source, vueVersion) {
  const escapedVersion = vueVersion.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  const output = source
    .replace(new RegExp(`(@vue/[\\w-]+) v${escapedVersion}(?=\\s|$)`, 'g'), '$1')
    .replace(new RegExp(`(\\b(?:var|let|const) version = )(["'])${escapedVersion}\\2`, 'g'), '$1$2$2')
  if (!vueVersion || output.includes(vueVersion) || /sourceMappingURL\s*=/.test(output)) {
    throw new Error('经典立绘包仍包含 Vue 版本号或 source map 引用')
  }
  return output
}
