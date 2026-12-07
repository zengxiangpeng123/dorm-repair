import fs from 'node:fs'
import path from 'node:path'

function rgb(hex) {
  const value = hex.trim().replace('#', '')
  return [0, 2, 4].map((i) => parseInt(value.slice(i, i + 2), 16) / 255)
}

function luminance(hex) {
  const [r, g, b] = rgb(hex).map((c) => c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4)
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

function contrast(a, b) {
  const [high, low] = [luminance(a), luminance(b)].sort((x, y) => y - x)
  return (high + 0.05) / (low + 0.05)
}

const apps = {
  'student-web': 'app/student-web/src/styles/app.css',
  'worker-web': 'app/worker-web/src/styles/app.css',
  'admin-web': 'app/admin-web/src/styles/app.css'
}
let failed = false
const report = { generatedAt: new Date().toISOString(), apps: {} }
for (const [app, file] of Object.entries(apps)) {
  const css = fs.readFileSync(path.resolve(file), 'utf8')
  const vars = Object.fromEntries([...css.matchAll(/--([\w-]+):\s*(#[0-9a-f]{6})/gi)]
    .map((match) => [match[1], match[2]]))
  const pairs = [
    ['ink/card', vars.ink, vars.card],
    ['ink-2/card', vars['ink-2'], vars.card],
    ['ink-3/card', vars['ink-3'], vars.card],
    ['ink-3/bg', vars['ink-3'], vars.bg],
    ['white/navy', '#ffffff', vars.navy],
    ['white/orange', '#ffffff', vars.orange]
  ]
  report.apps[app] = {}
  for (const [name, foreground, background] of pairs) {
    if (!foreground || !background) {
      console.log(app, 'FAIL', name, 'missing color token')
      failed = true
      continue
    }
    const ratio = contrast(foreground, background)
    const ok = ratio >= 4.5
    console.log(app, ok ? 'OK' : 'FAIL', name, ratio.toFixed(2))
    report.apps[app][name] = { foreground, background, ratio: Number(ratio.toFixed(2)), ok }
    failed ||= !ok
  }
}
if (process.env.CONTRAST_REPORT) {
  const output = path.resolve(process.env.CONTRAST_REPORT)
  fs.mkdirSync(path.dirname(output), { recursive: true })
  fs.writeFileSync(output, JSON.stringify(report, null, 2) + '\n')
}
if (failed) process.exit(1)
