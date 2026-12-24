// Back on a page that is busy: it goes back once and in time, or not at all.
import { atHome, HOME, inFront, note, page, sh, sleep, start, stop } from './lib.mjs'
// Together, and with the time each ended: a second press after the page is free again is one of its own.
const swipes = (n) => sh(Array(n).fill('input swipe 0 1100 600 1100 60; date +%s%3N').join('; ')).split('\n').map(Number)
const busy = (p, ms) => p.run((t) => void setTimeout(() => { const end = Date.now() + t; while (Date.now() < end); window.__free = Date.now() }, 200), ms)
for (const [name, says] of [['asked', false], ['told', true]]) for (const [ms, presses] of [[900, 1], [900, 2], [6000, 2]]) {
  stop(); start(HOME); const p = await page(); await atHome(p); await sleep(2500)
  // Three steps, so that one too many is seen.
  for (let i = 0; i < 3; i++) await p.run((n) => { const { idx = 0 } = history.state ?? {}; history.pushState({ ...history.state, idx: idx + 1 }, '', `/s/default?step=${n}`) }, i)
  if (says) await p.run(() => { window.__heard = 0; petalbookShell.on('nav.back', () => { window.__heard++; history.back() }); return petalbookShell.call('nav.back.state', { canGoBack: true }) })
  await busy(p, ms); await sleep(300)
  const pressed = swipes(presses)
  await sleep(ms + 2500)
  const front = inFront()
  const after = await Promise.race([p.run(() => ({ idx: history.state?.idx, heard: window.__heard, free: window.__free })), sleep(5000)])
  if (!after) throw new Error('the page does not say where it is')
  note(`${name}, busy for ${ms} ms, ${presses} press(es)`, { before: 3, after: after && { idx: after.idx, heard: after.heard }, front, freeAfterPress: after && pressed.map((at) => after.free - at) }); p.close()
}
process.exit(0)
