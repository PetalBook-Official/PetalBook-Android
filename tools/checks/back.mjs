// The system's back, by a swipe from the edge; and the contract Core does not use yet, spoken by the check in its place.
import { atHome, HOME, inFront, note, page, sh, sleep, start, stop, entry } from './lib.mjs'
const swipe = async () => { sh('input swipe 0 1100 600 1100 250'); await sleep(2500) }
stop(); start(HOME); const p = await page(); await atHome(p); await sleep(2500)
const at = () => p.run(() => ({ path: location.pathname, state: history.state && { idx: history.state.idx, layer: history.state.layer }, open: [...document.querySelectorAll('[role=dialog],[role=menu]')].filter((e) => e.getBoundingClientRect().height).length }))
const row = async (what) => { const before = await at(); await swipe(); const front = inFront(); note(`back: ${what}`, { before, after: await at(), front }); if (!front) { start(); await sleep(2000) } }
await p.run(() => document.querySelector('main a[href*="/p/"]').click()); await sleep(4000); await row('a document opened from home')
for (const name of ['搜索', '新建']) { entry(name)?.press(); await sleep(2500); await row(`${name}, over home`) }
entry('我')?.press(); await sleep(2500); note('Me', { ...(await at()), selected: entry('我')?.selected }); await row('Me')
while ((await at()).state?.idx > 0) await swipe()
await row('nothing before')
// From here on the app hears nav.back.state.
await p.run(() => { window.__heard = 0; petalbookShell.on('nav.back', () => window.__heard++); return petalbookShell.call('nav.back.state', { canGoBack: true }) })
await swipe(); note('nav.back after yes', { heard: await p.run(() => window.__heard), front: inFront() })
await p.run(() => petalbookShell.call('nav.back.state', { canGoBack: false }))
await swipe(); note('back after no', { front: inFront() })
// The system keeps a window that was started from the home screen, and ends one that was started by adb: a new page then.
stop(); start(HOME); const q = await page(); await atHome(q); await sleep(1500)
await q.run(() => petalbookShell.call('nav.back.state', { canGoBack: true })); await q.run(() => void setTimeout(() => location.reload(), 50)); await sleep(6000)
await swipe(); note('back after a reload, before the page says anything', { front: inFront() })
process.exit(0)
