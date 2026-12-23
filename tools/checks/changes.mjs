// The window changes in the middle of a document: the page must stay the same one, with its text and its place.
import { DOCUMENT, drawn, inEditor, look, note, page, sh, shot, sleep, start, stop } from './lib.mjs'
sh('cmd uimode night no; settings put system accelerometer_rotation 0; settings put system user_rotation 0')
stop(); start(DOCUMENT); const p = await page(); await inEditor(p); await sleep(3000)
await p.run(() => { window.__mark = 1; document.querySelectorAll('.ProseMirror > *')[4].scrollIntoView({ block: 'start' }) }); await sleep(1500)
const activity = () => /ActivityRecord\{(\w+)/.exec(sh('dumpsys activity activities 2>/dev/null | grep -m1 -E "(top|m)ResumedActivity"'))?.[1]
const first = activity(), id = sh('pidof app.petalbook.android')
const cases = {
  turned: ['settings put system user_rotation 1', 'settings put system accelerometer_rotation 0; settings put system user_rotation 0'],
  dark: ['cmd uimode night yes', 'cmd uimode night no'],
  unfolded: ['wm size 2208x1840', 'wm size reset'],
  low: ['wm size 1080x1000', 'wm size reset'],
  density: ['wm density 320', 'wm density reset'],
  text: ['settings put system font_scale 1.5', 'settings put system font_scale 1.0'],
  language: ['cmd locale set-app-locales app.petalbook.android --locales en-US', 'cmd locale set-app-locales app.petalbook.android --locales zh-CN'],
}
for (const [name, [there, back]] of Object.entries(cases)) {
  sh(`${there} || true`); await sleep(5000); await drawn(p); shot(`change-${name}`)
  const one = await look(p); sh(`${back} || true`); await sleep(5000)
  note(`change: ${name}`, { there: one, back: await look(p), sameActivity: activity() === first, sameProcess: sh('pidof app.petalbook.android') === id })
}
process.exit(0)
