// The search and the bar at the bottom: the bar stays where it is, the keyboard lies over it, and nobody finds it there.
// Names of the bar's entries as the system has them: SEARCH, FIRST (Home). WORD: something the search finds.
import { HOME, atHome, entry, inFront, note, page, sh, shot, sleep, start, stop } from './lib.mjs'

const { SEARCH = 'Search', FIRST = 'Home', WORD = 'a' } = process.env
const tag = process.argv[2] ?? 'search'
const isUp = () => /mInputShown=true/.test(sh('dumpsys input_method | grep mInputShown || true'))
const bar = () => { for (let i = 0; i < 4; i++) { try { const e = entry(SEARCH); return e && { top: e.top, bottom: e.bottom, selected: e.selected } } catch {} } return 'unread' }
const field = () => { const e = document.activeElement; return e?.matches('input, textarea, [contenteditable]') ? e.tagName : null }
const open = () => !!document.querySelector('[data-slot="dialog-overlay"], [role=dialog]')
async function begin() {
  stop(); start(HOME); const p = await page(); await atHome(p); await sleep(3000)
  await p.run(() => { window.__in = []; petalbookShell.on('insets', (m) => window.__in.push(m.bottom)) })
  const press = async (name) => { const e = entry(name); if (!e) throw new Error(`no ${name}`); e.press(); await sleep(1800) }
  const type = async () => { if (isUp()) return; const [x, y] = await p.run(() => { const r = document.querySelector('[role=dialog] input, input[type=search]').getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2] }); await p.tap(x, y); await sleep(1800) }
  const say = async (what) => note(tag, { what, keyboard: isUp(), bar: bar(), insets: await p.run(() => window.__in.splice(0)), room: await p.run(() => document.documentElement.style.getPropertyValue('--shell-bottom')), visual: await p.run(() => Math.round(visualViewport.height)), open: await p.run(open), field: await p.run(field), at: await p.run(() => location.pathname), front: inFront() })
  return { p, press, type, say }
}
const { p, press, type, say } = await begin()
await say('home')
await press(SEARCH); await say('opened by the bar'); shot(`${tag}-opened`)
await type(); await say('keyboard up'); shot(`${tag}-keyboard`)
sh('input keyevent 4'); await sleep(1500); await say('keyboard gone'); shot(`${tag}-gone`)
await type(); sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); await sleep(3000); await say('turned with the keyboard')
sh('settings put system user_rotation 0'); await sleep(3000); await say('and back'); shot(`${tag}-turned-back`)
if (isUp()) { sh('input keyevent 4'); await sleep(1500) }
await say('before another entry'); await press(FIRST); await say('another entry pressed')
if (await p.run(open)) { sh('input keyevent 4'); await sleep(1200) }
await press(SEARCH); await type(); sh(`input text ${WORD}`); await sleep(2500)
const found = await p.run(() => { const r = [...document.querySelectorAll('[role=dialog] [role=option], [role=dialog] a[href*="/p/"]')].map((e) => e.getBoundingClientRect()).find((r) => r.top > 100 && r.height > 20); return r && [r.x + 80, r.y + r.height / 2] })
if (found) { await p.tap(...found); await sleep(3000); await say('a page found, with the keyboard up'); shot(`${tag}-found`); sh('input keyevent 4'); await sleep(2500); await say('and back from it') } else note(tag, { what: 'nothing found to press' })
process.exit(0)
