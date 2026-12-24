// What happens to the window or the page while a finger holds a page half way: nothing may stay lying over it.
import { inEditor, note, page, sh, shot, sleep } from './lib.mjs'
import { begin, hold, layers } from './gesture.mjs'
const cases = [
  ['turned', () => sh('cmd window user-rotation lock 1'), 'cmd window user-rotation lock 0'],
  ['unfolded', () => sh('wm size 2208x1840'), 'wm size reset'],
  ['a low window', () => sh('wm size 1080x1000'), 'wm size reset'],
  ['dark', () => sh('cmd uimode night yes'), 'cmd uimode night no'],
  ['loaded again', (p) => p.run(() => void setTimeout(() => location.reload(), 20))],
  ['its process ended', (p) => void p.send('Page.crash').catch(() => {})],
]
for (const [name, happens, undo] of cases) {
  let p = await begin(); await p.press('main a[href*="/p/"]'); await inEditor(p); await sleep(1500)
  try {
    const finger = hold(0.5); await sleep(200); const before = layers()
    await happens(p); await sleep(2500)
    // The system may take some seconds to say that a process has ended.
    for (let i = 0; name === 'its process ended' && layers() && i < 40; i++) await sleep(200)
    const after = layers(); shot(`held-${name.replaceAll(' ', '-')}`)
    finger.letGo(); await sleep(4000)
    p = await page(); note(`held: ${name}`, { layers: [before, after, layers()], at: await p.run(() => location.pathname) }); p.close()
  } finally { if (undo) sh(undo); await sleep(1500) }
}
process.exit(0)
