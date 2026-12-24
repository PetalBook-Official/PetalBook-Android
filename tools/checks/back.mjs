// The system's back, by a swipe from the edge: one step each, and out of the app where nothing is before.
import { atHome, HOME, inFront, note, page, sh, sleep, start, stop, entry } from './lib.mjs'
const swipe = async () => { sh('input swipe 0 1100 600 1100 250'); await sleep(2500) }
stop(); start(HOME); const p = await page(); await atHome(p); await sleep(2500)
const at = () => p.run(() => ({ path: location.pathname, state: history.state && { idx: history.state.idx, layer: history.state.layer }, open: [...document.querySelectorAll('[role=dialog],[role=menu]')].filter((e) => e.getBoundingClientRect().height).length }))
const row = async (what) => { const before = await at(); await swipe(); const front = inFront(); note(`back: ${what}`, { before, after: front && await at(), front }) }
await p.run(() => document.querySelector('main a[href*="/p/"]').click()); await sleep(4000); await row('a document opened from home')
for (const name of ['搜索', '新建']) { entry(name)?.press(); await sleep(2500); await row(`${name}, over home`) }
entry('我')?.press(); await sleep(2500); note('Me', { ...(await at()), selected: entry('我')?.selected }); await row('Me')
while ((await at()).state?.idx > 0) await swipe()
await row('nothing before')
process.exit(0)
