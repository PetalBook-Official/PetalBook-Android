// Where the capsule stands: the same place in a language that is written from the right, also in a window that the system's buttons
// make lopsided, and a finger beside it is the page's.
// Name of the bar's first entry as the system has it: FIRST; LAST is the one at the other end.
import { HOME, atHome, entry, inFront, note, page, sh, shot, sleep, start, stop } from './lib.mjs'
const { FIRST = 'Home', LAST = 'Me' } = process.env, tag = process.argv[2] ?? 'capsule'
const ends = () => { const all = [FIRST, LAST].map(edges); return { left: Math.min(...all.map((e) => e[0])), right: Math.max(...all.map((e) => e[1])), first: all[0][0] < all[1][0] ? 'left' : 'right' } }
const edges = (name) => { const e = entry(name); if (!e) throw new Error(`no ${name}`); return [e.left, e.right] }
const rtl = (on) => sh(`settings put global debug.force_rtl ${on}; setprop debug.force_rtl ${on}`)
const buttons = (on) => sh(`cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.${on ? 'threebutton' : 'gestural'} || true`)
sh('settings put system accelerometer_rotation 0')
const seen = {}
try {
  for (const window of ['upright', 'side']) for (const way of ['ltr', 'rtl']) {
    stop(); rtl(way === 'rtl' ? 1 : 0)
    if (window === 'side') { sh('wm density 540'); buttons(true) }
    await sleep(3000); start(HOME); const p = await page(); await atHome(p); await sleep(2500)
    if (window === 'side') { sh('settings put system user_rotation 1'); await sleep(4000) }
    const at = seen[`${window} ${way}`] = ends(); shot(`${tag}-${window}-${way}`)
    note(tag, { window, way, ...at, width: await p.run(() => Math.round(innerWidth * devicePixelRatio)) })
    if (window === 'upright' && way === 'ltr') {
      await p.run(() => { window.__touches = 0; addEventListener('pointerdown', () => window.__touches++, true) })
      const e = entry(FIRST), before = await p.run(() => location.pathname)
      for (const [x, y] of [[at.left >> 1, e.y], [e.left, e.top - 2], [e.x, e.bottom + 18]]) { sh(`input tap ${x} ${y}`); await sleep(500) }
      note(tag, { what: 'taps beside it that the page had', of: 3, had: await p.run(() => window.__touches), same: before === await p.run(() => location.pathname), front: inFront() })
    }
    sh('settings put system user_rotation 0')
  }
} finally { rtl(0); buttons(false); sh('wm density reset; settings put system user_rotation 0') }
for (const window of ['upright', 'side']) { const a = seen[`${window} ltr`], b = seen[`${window} rtl`]; note(tag, { window, same: a.left === b.left && a.right === b.right, turnedRound: a.first !== b.first }) }
process.exit(0)
