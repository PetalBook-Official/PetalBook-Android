// The menu of an entry of the bar: what the page asks for, what closes it, and that every question has one answer.
// NEW: the name of the entry, as the interface has it.
import { HOME, atHome, inFront, note, page, sh, shot, sleep, start, stop } from './lib.mjs'

const NEW = process.env.NEW ?? 'New'
export const tree = () => {
  sh('rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true; touch /sdcard/ui.xml')
  return [...sh('cat /sdcard/ui.xml').matchAll(/<node [^>]*>/g)].map(([node]) => {
    const of = (name) => new RegExp(` ${name}="([^"]*)"`).exec(node)?.[1] ?? ''
    const [a, b, c, d] = of('bounds').match(/-?\d+/g).map(Number)
    return { name: of('content-desc'), role: of('class').split('.').pop(), enabled: of('enabled') === 'true', focused: of('focused') === 'true', box: [a, b, c, d], x: (a + c) >> 1, y: (b + d) >> 1 }
  })
}
const seek = (f) => { for (let i = 0; i < 6; i++) { const found = tree().filter(f); if (found.length) return found } return [] }
stop(); start(HOME)
const p = await page()
await atHome(p)
await sleep(3000)
const bar = seek((n) => n.role === 'Button' && n.name === NEW)[0]
const [wide, tall] = /(\d+)x(\d+)/.exec(sh('wm size')).slice(1).map(Number)
const tap = (n) => sh(`input tap ${n.x} ${n.y}`)
const answers = () => p.run(() => window.__answers)
/** A question of the page's own making. */
const ask = (choices, entry = 'new') => p.run((choices, entry) => {
  window.__answers ??= []
  window.petalbookShell.call('menu.choose', { entry, choices }).then((a) => window.__answers.push(a), (e) => window.__answers.push(String(e.code ?? e.message ?? e)))
}, choices, entry)
const one = (id, more = {}) => ({ id, label: `Choice ${id}`, detail: `What ${id} does`, icon: { ios: 'doc', android: 'note_add' }, disabled: false, ...more })
const fresh = async (choices) => { await p.run(() => { window.__answers = [] }); await ask(choices); await sleep(900) }
const two = [one('a'), one('b', { disabled: true, icon: { android: 'rocket' } }), one('c')]
const isOpen = () => sh('dumpsys window windows | grep -c "PopupWindow:" || true') !== '0'
const result = async (what, more = {}) => { await sleep(700); note('menu', { what, answers: await answers(), open: isOpen(), front: inFront(), ...more }) }

// With the page itself: it must still know whether its menu is open.
for (const [what, close] of [['press on the entry', () => tap(bar)], ['press beside it', () => sh('input tap 200 700')], ['back', () => sh('input keyevent 4')], ['Escape', () => sh('input keyevent 111')], ['back with the finger', () => sh(`input swipe 2 ${tall >> 1} ${wide >> 1} ${tall >> 1} 250`)]]) {
  const seen = []
  for (let i = 0; i < 2; i++) { tap(bar); await sleep(1200); seen.push(isOpen()); close(); await sleep(900); seen.push(isOpen()) }
  note('page', { what, seen, front: inFront(), at: await p.run(() => location.pathname) })
}
tap(bar); tap(bar); await sleep(1500)
// Open where the second came before the page had asked, closed where the menu was there already.
note('page', { what: 'two presses at once', open: isOpen() })
if (isOpen()) sh('input keyevent 4')
await sleep(1500); tap(bar); await sleep(1200)
note('page', { what: 'and the one after', open: isOpen() })
sh('input keyevent 4'); await sleep(900)

// Within one touch's time, and another entry before the page has asked: no menu may stay that does nothing.
const home = seek((n) => n.role === 'Button' && n.box[1] === bar.box[1] && n.x < bar.x)[0]
for (const [what, second] of [['two presses within 0.1 s', bar], ['another entry right after it', home]]) for (const gap of [0, 0.05, 0.15, 0.3]) {
  sh(`input tap ${bar.x} ${bar.y} & sleep ${gap}; input tap ${second.x} ${second.y}; wait`); await sleep(1800)
  const open = isOpen(), row = open && seek((n) => n.role === 'Button' && n.box[3] < bar.box[1] && n.name.includes(', '))[1]
  // If one is open, it must still do what it says: the second choice opens the box of the quick note.
  if (row) { tap(row); await sleep(2500) }
  note('page', { what, gap, open, works: open && await p.run(() => !!document.querySelector('[role=dialog]')) })
  if (open) { await p.run(() => document.activeElement?.blur()); sh('input keyevent 4'); await sleep(1500); if (await p.run(() => !!document.querySelector('[role=dialog]'))) { sh('input keyevent 4'); await sleep(1500) } }
}

await fresh(two)
note('tree', { rows: seek((n) => n.name.startsWith('Choice')).map(({ name, role, enabled, box }) => ({ name, role, enabled, box })), bar: bar.box })
shot('menu-disabled')
tap(seek((n) => n.name.startsWith('Choice b'))[0]); await result('press on one that is disabled')
tap(seek((n) => n.name.startsWith('Choice c'))[0]); await result('choice')
await fresh(two); await ask([one('z')]); await result('asked again'); sh('input keyevent 4'); await result('and closed')
await fresh(two); sh('input keyevent 20'); sh('input keyevent 20'); await sleep(400); shot('menu-keys'); sh('input keyevent 66'); await result('two arrows and Enter')
await fresh(two); sh('input keyevent 3'); await sleep(1500); start(); await sleep(1500); await result('home screen')
await fresh(two); sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); await sleep(2500); await result('turned')
sh('settings put system user_rotation 0'); await sleep(2500)
await fresh(two); sh('cmd uimode night yes'); await sleep(2000); await result('theme'); sh('cmd uimode night no'); await sleep(1500)
if (isOpen()) sh('input keyevent 4')
await fresh(two); await p.run(() => document.querySelector('main a[href*="/p/"]').click()); await sleep(1500); await result('another page'); await p.run(() => { setTimeout(() => history.back(), 100) }); await sleep(2500); note('menu', { what: 'and back to the one before', open: isOpen(), at: await p.run(() => location.pathname) })
// The same with the page's own menu.
tap(bar); await sleep(1200); await p.run(() => { document.querySelector('main a[href*="/p/"]').click() }); await sleep(2000)
const left = isOpen(); await p.run(() => { setTimeout(() => history.back(), 100) }); await sleep(2500)
note('page', { what: 'another page, and back', left, open: isOpen(), at: await p.run(() => location.pathname) })
if (isOpen()) sh('input keyevent 4')
await sleep(900)
await fresh(two); await p.run(() => location.reload()); await sleep(6000); note('menu', { what: 'loaded again', open: isOpen() })
await sleep(2000)
for (const [what, choices, entry] of [['none', []], ['too many', Array.from({ length: 21 }, (_, i) => one(`${i}`))], ['twice the same', [one('a'), one('a')]], ['no list', 'x'], ['no label', [{ id: 'a' }]], ['another entry', two, 'calendar']]) {
  await p.run(() => { window.__answers = [] }); await ask(choices, entry); await result(what)
}
await p.run(() => { document.querySelector('main a[href*="/p/"]').click() }); await sleep(2000)
await fresh(two); await result('a document, which has no bar')
await p.run(() => { setTimeout(() => { location.href = '/s/default' }, 200) }).catch(() => {}); await sleep(6000)
await fresh(Array.from({ length: 20 }, (_, i) => one(`${i}`, { label: `Long ${'word '.repeat(300)}` }))); shot('menu-long')
note('menu', { what: 'long', rows: seek((n) => n.name.startsWith('Long')).map((n) => n.box) }); sh('input keyevent 4'); await result('long, closed')
p.close()
process.exit(0)
