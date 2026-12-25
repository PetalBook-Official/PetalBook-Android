// The app in windows of all sizes, with a note that is being written: sizes.mjs <check>…
// After each change the page must be the same one, with its text, the cursor in it and in view, and its bars where Core's rule
// has them (docs/design/editor-and-frontend.md: at the top from 768 px wide and 600 tall, else above the keyboard).
// It types into the sample data: start that anew afterwards.
import { spawn } from 'node:child_process'
import { adb, APP, atHome, DOCUMENT, HOME, inEditor, note, page, sh, shot, sleep, start, stop } from './lib.mjs'
import { hold } from './gesture.mjs'

const WORD = `kept${Date.now() % 1e5}`
let p
const activity = () => sh(`dumpsys activity ${APP}/.MainActivity`)
/** The app's own bar, as its views have it. */
const ownBar = (dump) => { const m = /BottomBar\{\w+ (\S)\S* \S+ (-?\d+),(-?\d+)-(-?\d+),(-?\d+)/.exec(dump); return m && m[1] === 'V' ? m.slice(2).map(Number) : null }
export const keyboardUp = () => /mInputShown=true/.test(sh('dumpsys input_method | grep mInputShown || true'))
const listen = () => p.run(() => {
  if (window.__sizes) return
  window.__sizes = []; window.__mark = 1
  const say = () => window.__sizes.push([Math.round(performance.now()), innerWidth, innerHeight, Math.round(visualViewport.height), Math.round(devicePixelRatio * 100) / 100])
  addEventListener('resize', say); visualViewport.addEventListener('resize', say)
})
/** Every size that the page was told of since. */
const sizes = () => p.run(() => { const all = window.__sizes?.splice(0) ?? []; return all.filter((s, i) => !i || s.slice(1).join() !== all[i - 1].slice(1).join()).map((s) => s.slice(1).join('/')) })
const look = async () => {
  const said = await p.run((word) => {
    const box = (e) => { const r = e.getBoundingClientRect(); return [r.left, r.top, r.right, r.bottom].map(Math.round) }
    const isSeen = (e) => { const r = e.getBoundingClientRect(), c = getComputedStyle(e); return r.width > 0 && r.height > 0 && c.visibility !== 'hidden' && c.opacity !== '0' && r.right > 0 && r.left < innerWidth && r.bottom > 0 && r.top < innerHeight }
    const vv = visualViewport, editor = document.querySelector('.ProseMirror[contenteditable=true]')
    const top = [...document.querySelectorAll('[data-editor-toolbar]')].find(isSeen), low = [...document.querySelectorAll('[data-editor-bar]')].find((e) => isSeen(e) && !e.closest('[data-ahead]') && box(e)[2] - box(e)[0] > 200)
    const said = {
      same: window.__mark === 1, at: location.pathname, size: `${innerWidth}x${innerHeight}`, view: Math.round(vv.height), pan: Math.round(vv.offsetTop), wide: matchMedia('(min-width: 768px)').matches,
      sidebar: [...document.querySelectorAll('[data-slot=sidebar]')].some((e) => isSeen(e) && box(e)[2] - box(e)[0] > 100), sideways: document.documentElement.scrollWidth - innerWidth,
      dialog: [...document.querySelectorAll('[role=dialog],[role=alertdialog],[role=menu]')].filter(isSeen).map(box),
    }
    if (!editor) return said
    const at = getSelection(), inText = at.focusNode && editor.contains(at.focusNode)
    let caret = null, around = null
    if (inText) {
      const r = document.createRange(); r.setStart(at.focusNode, at.focusOffset); r.collapse(true)
      const c = r.getClientRects()[0] ?? at.focusNode.parentElement.getBoundingClientRect(); caret = [Math.round(c.left), Math.round(c.top), Math.round(c.bottom)]; around = (at.focusNode.textContent ?? '').slice(Math.max(0, at.focusOffset - 12), at.focusOffset)
    }
    const from = Math.max(0, top ? box(top)[3] : 0, ...[...document.querySelectorAll('[data-editor-shell] > header')].filter(isSeen).map((e) => box(e)[3])), to = Math.min(vv.height, low ? box(low)[1] : 1e5)
    const lines = new Set(), walk = document.createTreeWalker(editor, NodeFilter.SHOW_TEXT)
    for (let n; (n = walk.nextNode());) { const r = document.createRange(); r.selectNodeContents(n); for (const q of r.getClientRects()) if (q.top >= from - 1 && q.bottom <= to + 1 && q.height) lines.add(Math.round(q.top / 6)) }
    return { ...said, bar: top ? 'top' : low ? 'keyboard' : 'none', barBox: top || low ? box(top ?? low) : null, focus: editor.contains(document.activeElement), caret, around, caretSeen: !!caret && caret[1] >= from - 2 && caret[2] <= to + 2, lines: lines.size, text: editor.textContent.length, word: editor.textContent.includes(word), first: [...editor.children].find((e) => e.getBoundingClientRect().bottom > from)?.textContent.slice(0, 14) }
  }, WORD)
  const dump = activity()
  return { ...said, ownBar: ownBar(dump), keyboard: keyboardUp() }
}
/** What is wrong with it, in words; nothing if it is as it has to be. */
const faults = (now, before) => {
  const [w, h] = now.size.split('x').map(Number), wrong = []
  if (!now.same) wrong.push('another page')
  if (now.sideways > 0) wrong.push(`${now.sideways} px too wide`)
  if (now.wide !== w >= 768) wrong.push('wide')
  if (now.ownBar && (now.wide || now.keyboard && now.view < h - 120)) wrong.push('the app\'s bar is there')
  if (now.pan) wrong.push(`panned ${now.pan}`)
  if (before?.word !== undefined) {
    if (!now.word) wrong.push('the text is gone')
    if (now.text !== before.text) wrong.push(`text ${before.text} -> ${now.text}`)
    if (before.focus && !now.focus) wrong.push('no focus')
    if (before.focus && now.around !== before.around) wrong.push(`cursor after "${now.around}"`)
    if (before.keyboard && !now.keyboard) wrong.push('the keyboard has gone')
    if (now.focus && !now.caretSeen) wrong.push('the cursor is not in view')
    const covered = now.view < h - 120
    if (now.focus && now.bar !== (w >= 768 && h >= 600 ? 'top' : covered || w < 768 ? 'keyboard' : 'top')) wrong.push(`the bar: ${now.bar}`)
    if (now.focus && now.lines < 5) wrong.push(`${now.lines} lines`)
  }
  return wrong
}
const say = async (what, before, more = {}) => {
  const now = await look(), wrong = faults(now, before)
  note(what, { wrong, ...more, told: await sizes(), ...now })
  if (wrong.length) shot(`sizes-${what.replace(/\W+/g, '-')}`)
  return now
}
/** A paragraph in the middle of the note, written in. */
const write = async (path = DOCUMENT) => {
  stop(); start(path); p = await page(); await inEditor(p); await sleep(3500); await listen()
  // Long enough to scroll.
  if (await p.run(() => document.querySelectorAll('.ProseMirror > p').length < 24)) {
    await p.run(() => { const e = document.querySelector('.ProseMirror'); e.focus(); getSelection().selectAllChildren(e.lastElementChild); getSelection().collapseToEnd() }); await sleep(400)
    for (let i = 1; i < 25; i++) { for (const type of ['keyDown', 'keyUp']) await p.send('Input.dispatchKeyEvent', { type, key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, ...type === 'keyDown' && { text: '\r' } }); await p.send('Input.insertText', { text: `第 ${i} 段：沿着湖边慢慢走，看见一只白鹭停在水面的木桩上。` }) }
    await sleep(1500)
  }
  await p.run(() => document.querySelectorAll('.ProseMirror > p')[9].scrollIntoView({ block: 'center' })); await sleep(1200)
  const at = await p.run(() => { const r = document.querySelectorAll('.ProseMirror > p')[9].getBoundingClientRect(); return [r.x + 40, r.y + 12] })
  await tap(at); await sleep(3000); await p.send('Input.insertText', { text: WORD }); await sleep(800); await sizes()
  return look()
}
/** Where the window is on the screen, in the system's pixels. */
const bounds = () => { const m = /mBounds=Rect\((-?\d+), (-?\d+) - (-?\d+), (-?\d+)\)/.exec(activity().split('\n').filter((l) => /mCurrentConfig|mBounds/.test(l)).join('\n')); return m ? m.slice(1).map(Number) : [0, 0, 0, 0] }
/** A window of its own has the system's line with its buttons above the page. */
const tap = async ([x, y]) => { const b = bounds(), at = await p.run(() => ({ dpr: devicePixelRatio, top: visualViewport.offsetTop, height: innerHeight })); if (b[3]) b[1] = Math.max(b[1], Math.round(b[3] - at.height * at.dpr)); sh(`input tap ${Math.round(b[0] + x * at.dpr)} ${Math.round(b[1] + (y - at.top) * at.dpr + Number(process.env.PAGE_TOP ?? 0))}`) }
const task = (name) => { const all = sh('am stack list'), id = new RegExp(`taskId=(\\d+): ${name.replaceAll('.', '\\.')}/`).exec(all)?.[1]; if (!id) throw new Error(`no task of ${name}`); return id }
/** The middle of the line between the two windows, and whether it lies across; it is no window that the system names. */
const divider = () => { const [l, t, r, b] = bounds(), [w, h] = display(); return r - l === w && b - t < h ? [w >> 1, t > 0 ? t - 13 : b + 13, true] : b - t === h && r - l < w ? [l > 0 ? l - 13 : r + 13, h >> 1, false] : null }
const drag = (x, y, dx, dy, steps = 12) => sh([`input motionevent DOWN ${x} ${y}`, ...Array.from({ length: steps }, (_, i) => `input motionevent MOVE ${Math.round(x + dx * (i + 1) / steps)} ${Math.round(y + dy * (i + 1) / steps)}`), 'sleep 0.2', `input motionevent UP ${x + dx} ${y + dy}`].join('; '))
const display = () => { const m = /cur=(\d+)x(\d+)/.exec(sh('dumpsys window displays | grep -m1 cur=')); return [+m[1], +m[2]] }
const whole = () => { sh('input keyevent 3'); start(); }

// Before Android 12 the two halves of a split are always there, and a task is put into one.
const halves = () => [...sh('am stack list').matchAll(/Stack id=(\d+) bounds=\[(\d+),(\d+)\]\[(\d+),(\d+)\]/g)].map((m) => m.slice(1).map(Number)).filter(([, l, t, r, b]) => { const [w, h] = display(); return r - l < w || b - t < h }).sort((a, b) => a[1] + a[2] - b[1] - b[2]).map(([id]) => id)
const OLD = Number(sh('getprop ro.build.version.sdk')) < 31
const checks = {
  /** The other app is the system's settings; the app is above (or left), then below. */
  async split() {
    for (const [side, position] of [['first', 1], ['second', 0]]) {
      let before = await write(); await say(`split ${side}: whole window`, before)
      sh('am start -a android.settings.SETTINGS >/dev/null 2>&1'); await sleep(2500); start(); await sleep(2500)
      if (OLD) { const [above, below] = halves(); sh(`am stack move-task ${task(APP)} ${side === 'first' ? above : below} true; am stack move-task ${task('com.android.settings')} ${side === 'first' ? below : above} true`) }
      else sh(`dumpsys activity service SystemUIService WMShell splitscreen moveToSideStage ${task('com.android.settings')} ${position} >/dev/null`)
      await sleep(5000)
      before = { ...before, keyboard: false }
      await say(`split ${side}: beside another app`, before, { window: bounds() })
      const at = await p.run(() => { const s = getSelection(), r = document.createRange(); if (!s.focusNode) return null; r.setStart(s.focusNode, s.focusOffset); const c = r.getClientRects()[0]; return c && [c.left + 2, c.top + 8] })
      if (at) await tap(at)
      await sleep(3000); await p.run((word) => { const w = document.createTreeWalker(document.querySelector('.ProseMirror'), NodeFilter.SHOW_TEXT); for (let n; (n = w.nextNode());) { const i = n.textContent.indexOf(word); if (i >= 0) return getSelection().collapse(n, i + word.length) } }, WORD); await sleep(500)
      const typing = await say(`split ${side}: written in`, before)
      for (const part of [0.25, -0.45, 0.2]) {
        await sleep(300); const d = divider(); if (!d) { note(`split ${side}`, { divider: null }); break }
        const [w, h] = display(), [x, y, upright] = d
        // The system moves nothing while the keyboard is up.
        if (keyboardUp()) { sh('input keyevent 4'); await sleep(2000) }
        drag(x, y, upright ? 0 : Math.round(w * part), upright ? Math.round(h * part) : 0); await sleep(4000)
        if (!sh(`pidof ${APP} || true`)) break
        await say(`split ${side}: the divider by ${part}`, { ...typing, keyboard: false }, { window: bounds(), divider: divider() })
      }
      if (OLD) sh('am force-stop com.android.settings')
      else sh('dumpsys activity service SystemUIService WMShell splitscreen exitSplitScreen ' + task(APP) + ' >/dev/null'); await sleep(3500); start(); await sleep(3000)
      await say(`split ${side}: whole again`, { ...typing, keyboard: false })
    }
  },
  /** A window of its own, as small as the system lets it be, and pulled larger while the note is written in. */
  async popup() {
    sh('settings put global enable_freeform_support 1; settings put global force_resizable_activities 1')
    let before = await write(); const id = task(APP), dpr = await p.run(() => devicePixelRatio), [w, h] = display()
    sh(`am start -W --windowingMode 5 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${APP}/.MainActivity >/dev/null 2>&1`); await sleep(4000)
    await say('popup: opened', { ...before, keyboard: false }, { window: bounds() })
    for (const [x, y] of [[200, 200], [320, 400], [360, 560], [411, 700], [600, 500], [780, 560], [800, 700], [1000, 740]]) {
      if (x * dpr > w || y * dpr > h - 100) continue
      sh(`am task resize ${id} 40 120 ${Math.round(40 + x * dpr)} ${Math.round(120 + y * dpr)}`); await sleep(3000)
      await say(`popup: ${x} x ${y}`, { ...before, keyboard: false }, { window: bounds() })
      const line = await p.run(() => { const e = [...document.querySelectorAll('.ProseMirror > p')].find((e) => { const r = e.getBoundingClientRect(); return r.top > 60 && r.bottom < visualViewport.height - 20 }); const r = e?.getBoundingClientRect(); return r && [r.x + 40, r.y + 10] })
      if (!line) { note(`popup: ${x} x ${y}`, { line: null }); continue }
      await tap(line); await sleep(3000); const typing = before = await look()
      note(`popup: ${x} x ${y}, written in`, { window: bounds(), wrong: faults(typing, { ...typing }), ...typing }); shot(`popup-${x}x${y}`)
      sh('input keyevent 4'); await sleep(1500)
    }
  },
  /** A foldable: the states that the system names, with a note written in, on home, and with a dialog. */
  async fold() {
    const states = [...sh('cmd device_state print-states').matchAll(/identifier=(\d+), name='([A-Z_]+)'/g)].map((m) => [m[1], m[2]]); note('fold: states', { states })
    // The emulator changes its state without another display: the size of the outer one is set along with it.
    const fold = ([id, name]) => `cmd device_state state ${id}; wm size ${name === 'CLOSED' ? '1080x2364' : 'reset'}; input keyevent 224`
    const set = async (name) => { const s = states.find(([, n]) => n.startsWith(name)); if (s) { sh(fold(s)); await sleep(5000) } return !!s }
    await set('OPENED')
    const before = await write(); await say('fold: open', before)
    for (const name of ['HALF', 'OPENED', 'CLOSED', 'OPENED', 'CLOSED']) { if (await set(name)) await say(`fold: ${name.toLowerCase()}, a note`, { ...before, keyboard: false }) }
    stop(); start(HOME); p = await page(); await atHome(p); await sleep(3500); await listen()
    for (const name of ['OPENED', 'CLOSED', 'OPENED']) { await set(name); await say(`fold: ${name.toLowerCase()}, home`) }
    await p.run(() => [...document.querySelectorAll('button')].find((e) => /新建文件夹|New folder/.test(e.textContent + e.ariaLabel))?.click()); await sleep(1500)
    for (const name of ['CLOSED', 'OPENED']) { await set(name); await say(`fold: ${name.toLowerCase()}, a dialog`) }
    // Back under the finger as it folds.
    stop(); start(HOME); p = await page(); await atHome(p); await sleep(3500); await listen(); await set('CLOSED')
    await p.run(() => document.querySelector('main a[href*="/p/"]').click()); await sleep(4000)
    const finger = hold(0.5); await sleep(300); sh(fold(states.find(([, n]) => n === 'OPENED'))); await sleep(4000); shot('sizes-fold-held'); await say('fold: opened under the finger'); finger.letGo(); await sleep(3500); await say('fold: let go'); shot('sizes-fold-let-go')
    sh('cmd device_state state reset; wm size reset')
  },
  /** Turned, with the keyboard up and down. */
  async turned() {
    const before = await write(); await say('turned: as it was', before)
    for (const turn of [1, 0, 1, 0]) { sh(`settings put system accelerometer_rotation 0; settings put system user_rotation ${turn}`); await sleep(4500); await say(`turned: ${turn}`, before) }
    sh('input keyevent 4'); await sleep(2000); for (const turn of [1, 0]) { sh(`settings put system accelerometer_rotation 0; settings put system user_rotation ${turn}`); await sleep(4000); await say(`turned without the keyboard: ${turn}`, { ...before, keyboard: false }) }
  },
  /** The lists of tags and sources on a phone that lies on its side: what room the keyboard leaves them. */
  async lists() {
    sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); await sleep(2500)
    for (const label of ['添加标签|Add tag', '添加来源|Add source']) {
      stop(); start(DOCUMENT); p = await page(); await inEditor(p); await sleep(4000)
      await p.run(() => { window.__told = {}; for (const n of ['insets', 'keyboard']) petalbookShell.on(n, (what) => (window.__told[n] = what)) })
      const at = await p.run((label) => { const e = [...document.querySelectorAll('main input, main button, main [role=combobox]')].find((e) => new RegExp(label).test((e.placeholder ?? '') + e.textContent + (e.ariaLabel ?? ''))); if (!e) return null; e.scrollIntoView({ block: 'center' }); const r = e.getBoundingClientRect(); return [r.x + 30, r.y + r.height / 2] }, label)
      if (!at) { note('lists', { label, field: null }); continue }
      await tap(at); await sleep(3500)
      note('lists', { label, ...await p.run(() => {
        const box = (e) => { const r = e.getBoundingClientRect(); return [Math.round(r.top), Math.round(r.bottom)] }, view = Math.round(visualViewport.height), top = window.__told.insets?.top ?? 0
        return { clientHeight: document.documentElement.clientHeight, inner: innerHeight, view, told: window.__told, room: view - top, field: box(document.activeElement), lists: [...document.querySelectorAll('[role=listbox]')].map((e) => ({ at: box(e), rows: [...e.querySelectorAll('[role=option]')].map(box).filter(([a, b]) => a >= box(e)[0] - 1 && b <= box(e)[1] + 1).length, row: box(e.querySelector('[role=option]')) })) }
      }) }); shot(`sizes-lists-${label.slice(-6).trim()}`)
    }
    sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0')
  },
  /** Ended in the background in one size, and opened in another. */
  async ended() {
    const before = await write(); await sleep(500)
    sh('input keyevent 3'); await sleep(2500); sh(`am kill ${APP}`); await sleep(1500); const gone = !sh(`pidof ${APP} || true`)
    sh(process.env.RESIZE ?? 'settings put system accelerometer_rotation 0; settings put system user_rotation 1'); await sleep(2500); start(); p = await page(); await inEditor(p); await sleep(4000); await listen()
    const now = await look(); note('ended and opened in another size', { gone, wrong: [...!now.word ? ['the text is gone'] : [], ...now.sideways > 0 ? ['too wide'] : []], ...now }); shot('sizes-ended')
    sh(process.env.RESIZE_BACK ?? 'settings put system accelerometer_rotation 0; settings put system user_rotation 0'); await sleep(3000)
  },
  /** A keyboard and a mouse on the desk. */
  async desk() {
    const code = (type, name) => ({ type, data: name })
    const make = (id, name, configuration) => { const d = spawn('adb', ['shell', 'uinput', '-']); const send = (o) => d.stdin.write(JSON.stringify(o) + '\n'); send({ id, command: 'register', name, vid: 6353, pid: 20000 + id, bus: 'usb', configuration }); return { event: (...e) => send({ id, command: 'inject', events: e }), end: () => { d.stdin.end(); d.kill() } } }
    const keys = make(31, 'Test keys', [code('UI_SET_EVBIT', ['EV_KEY']), code('UI_SET_KEYBIT', Array.from({ length: 127 }, (_, i) => i + 1))])
    const mouse = make(32, 'Test mouse', [code('UI_SET_EVBIT', ['EV_KEY', 'EV_REL']), code('UI_SET_KEYBIT', ['BTN_LEFT', 'BTN_RIGHT', 'BTN_MIDDLE', 'BTN_SIDE', 'BTN_EXTRA']), code('UI_SET_RELBIT', ['REL_X', 'REL_Y', 'REL_WHEEL', 'REL_HWHEEL'])])
    const press = async (...codes) => { for (const c of codes) keys.event(1, c, 1, 0, 0, 0); for (const c of [...codes].reverse()) keys.event(1, c, 0, 0, 0, 0); await sleep(700) }
    const click = async (button) => { mouse.event(1, button, 1, 0, 0, 0); await sleep(80); mouse.event(1, button, 0, 0, 0, 0); await sleep(1500) }
    await sleep(3000); const shown = sh('settings get secure show_ime_with_hard_keyboard').trim(); sh('settings put secure show_ime_with_hard_keyboard 0')
    try {
      const before = await write(); await say('desk: written in, with a keyboard on the desk', { ...before }); shot('sizes-desk')
      await p.run(() => { window.__keys = []; for (const n of ['keydown', 'contextmenu', 'wheel', 'mousedown']) addEventListener(n, (e) => window.__keys.push([n, e.key ?? e.button ?? '', e.ctrlKey ? 'ctrl' : '', e.defaultPrevented].join(' ')), false) })
      const heard = () => p.run(() => window.__keys.splice(0))
      const CTRL = 29, S = 31, Z = 44, B = 48, K = 37, F = 33, A = 30, ESC = 1
      await press(A); for (const [name, ...codes] of [['a', A], ['Ctrl+Z', CTRL, Z], ['Ctrl+B', CTRL, B], ['Ctrl+S', CTRL, S], ['Ctrl+F', CTRL, F], ['Escape', ESC], ['Ctrl+K', CTRL, K], ['Escape again', ESC]]) { await press(...codes); const now = await look(); note(`desk: ${name}`, { heard: await heard(), at: now.at, dialog: now.dialog, focus: now.focus, word: now.word, text: now.text }) }
      mouse.event(2, 0, -3000, 2, 1, -3000, 0, 0, 0); await sleep(300); mouse.event(2, 0, 300, 2, 1, 700, 0, 0, 0); await sleep(600)
      mouse.event(2, 8, -3, 0, 0, 0); await sleep(1200); note('desk: wheel', { heard: (await heard()).slice(0, 4), scroll: await p.run(() => Math.round(scrollY || (document.querySelector('[data-keyboard-scroller]')?.scrollTop ?? 0))) })
      await click(273); note('desk: right click', { heard: await heard(), dialog: (await look()).dialog }); shot('sizes-desk-right'); await press(ESC)
      // From a page that was opened here; a page the app was started with has none before it, and back leaves the app.
      stop(); start(HOME); p = await page(); await atHome(p); await sleep(3500); await p.run(() => document.querySelector('main a[href*="/p/"]').click()); await sleep(3500)
      const from = await p.run(() => location.pathname); await click(275); await sleep(1500); note('desk: back by the mouse', { from, at: await p.run(() => location.pathname) })
    } finally { sh(`settings put secure show_ime_with_hard_keyboard ${shown}`); keys.end(); mouse.end() }
  },
}
const names = process.argv.slice(2)
for (const name of names.length ? names : Object.keys(checks)) try { await checks[name]() } catch (e) { note(name, { stopped: String(e.message).slice(0, 300) }); shot(`sizes-${name}-stopped`) }
note('crashes', { crashes: Number(sh(`logcat -d -b crash | grep -c ${APP} || true`)) })
process.exit(0)
