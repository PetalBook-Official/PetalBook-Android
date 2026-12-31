// The app's own updates (docs/checks.md): updates.mjs <check>…, with a debug build of the website that was made with an address of this computer, and
// tools/dev-server/updates.mjs giving WWW, a folder that is filled here. LISTS: a folder with one for each `offer=<name>`, made by scripts/update-list.mjs.
// `fresh`, then signin.mjs `password` with the sample data's account, `document`, `offer=…`, `look`, `ready`, and `restart`; `tap=<words>` answers what Android asks; `there` says what runs.
import { copyFileSync, mkdirSync, readdirSync, rmSync } from 'node:fs'
import path from 'node:path'
import { adb, APP, DOCUMENT, inEditor, note, page, sh, shot, sleep, start, stop } from './lib.mjs'

let p
const until = async (what, f, ms = 120_000) => { const end = Date.now() + ms; for (;;) { const v = await f(); if (v) return v; if (Date.now() > end) throw new Error(`waited for ${what}`); await sleep(500) } }
const join = async () => { p?.close(); p = await page(); await p.until('the interface', () => !!window.petalbookShell && document.querySelector('#root')?.childElementCount > 0) }
const call = async (name) => { if (!p) await join(); return p.run(async (name) => { try { return await window.petalbookShell.call(name) } catch (e) { return { code: e.code ?? String(e) } } }, name) }
const pid = () => sh(`pidof ${APP} || true`)
const version = () => /versionName=(\S+)/.exec(sh(`dumpsys package ${APP}`))?.[1]
/** [words, x, y] of all that is on the screen, as the system's own reader finds it. */
const seen = () => [...sh('rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml 2>/dev/null || true').matchAll(/<node [^>]*>/g)].map(([n]) => { const [a, b, c, d] = /bounds="\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]/.exec(n).slice(1).map(Number); return [/ text="([^"]*)"/.exec(n)[1] || / content-desc="([^"]*)"/.exec(n)[1], (a + c) >> 1, (b + d) >> 1] }).filter(([t]) => t)
const tap = async (words, ms) => { const [t, x, y] = await until(String(words), () => seen().find(([t]) => words.test(t)), ms); sh(`input tap ${x} ${y}`); await sleep(1500); return t }

const checks = {
  async fresh() {
    sh(`pm clear ${APP}; appops set ${APP} REQUEST_INSTALL_PACKAGES default; cmd locale set-app-locales ${APP} --locales ${process.env.LANGUAGE ?? 'en-US'} 2>/dev/null || true`)
  },
  /** Signed in by signin.mjs. */
  async document() {
    stop(); start(DOCUMENT); await join(); await inEditor(p); await sleep(3000)
    await p.run(() => [...document.querySelectorAll('button')].find((b) => /^(Skip|跳过)$/.test(b.textContent))?.click()); await sleep(1500)
  },
  async offer(name) {
    const to = process.env.WWW, from = path.join(process.env.LISTS, name)
    mkdirSync(to, { recursive: true })
    for (const one of readdirSync(to)) rmSync(path.join(to, one))
    for (const one of readdirSync(from)) copyFileSync(path.join(from, one), path.join(to, one))
  },
  async look() { note('look', await call('update.check')) },
  async state() { note('state', await call('update.state')) },
  async download() { note('download', await call('update.download')) },
  async store() { note('store', { answer: await call('update.store') }); await sleep(1500); note('says', { words: seen().map(([t]) => t).filter((t) => /version|update|版本|更新/i.test(t)) }) },
  async ready() { await until('the package', async () => ['ready', 'none'].includes((await call('update.state')).step)); note('ready', await call('update.state')) },
  async folder() { note('folder', { files: sh(`run-as ${APP} ls -l no_backup/updates`).split('\n').slice(1).map((l) => l.trim().split(/\s+/)).map((l) => `${l.at(-1)} ${l[4]}`) }) },
  async shot(name) { shot(name) },
  async tap(words) { await tap(new RegExp(words, 'i')) },
  async words() { note('words', { on: seen().map(([t]) => t) }) },
  /** Text at the end of the page. After `server=off` it stays on the device alone. */
  async write(text) { if (!p) await join(); await p.run(() => { const e = document.querySelector('.ProseMirror'); e.focus(); getSelection().selectAllChildren(e.lastElementChild); getSelection().collapseToEnd() }); await p.send('Input.insertText', { text }); await sleep(300); note('written', { there: await p.run((t) => document.querySelector('.ProseMirror').textContent.includes(t), text) }) },
  async holds(text) { await join(); await inEditor(p); await sleep(2000); note('holds', { text, there: await p.run((t) => document.querySelector('.ProseMirror').textContent.includes(t), text) }) },
  async server(on) { adb('reverse', ...(on === 'on' ? [`tcp:${process.env.SERVER_PORT}`, `tcp:${process.env.SERVER_PORT}`] : ['--remove', `tcp:${process.env.SERVER_PORT}`])) },
  async allow() { sh(`appops set ${APP} REQUEST_INSTALL_PACKAGES allow`) },
  /** Text is typed, "Restart to update" pressed, and Back so many milliseconds later. What is there long after every delay of the app has passed. */
  async back(ms) {
    if (!p) await join()
    const text = `back${ms}`, was = version(), before = pid()
    await checks.write(text)
    const pressed = await p.run(() => { void petalbookShell.call('update.restart'); return true })
    p.close(); p = null
    await until('the window over the page', () => /ResumedActivity.*UpdateActivity/.test(sh('dumpsys activity activities | grep -E "(top|m)ResumedActivity" || true')) || version() !== was, 10_000)
    await sleep(Number(ms)); sh('input keyevent 4'); await sleep(1200)
    const front = /\/(\S+?)[ }]/.exec(sh('dumpsys activity activities | grep -m1 -E "(top|m)ResumedActivity" || true'))?.[1]
    await sleep(12_000)
    if (version() !== was) return note('back', { ms: Number(ms), pressed, installed: version(), front })
    await join()
    note('back', { ms: Number(ms), pressed, front, isSameProcess: pid() === before, ...(await p.run((t) => ({ at: location.pathname, there: !!document.querySelector('.ProseMirror')?.textContent.includes(t), seen: document.visibilityState }), text)), state: (await call('update.state')).step })
  },
  /** The person goes to the home screen so many milliseconds after "Restart to update", and comes back later: through the recent apps, or with `,icon` by the app's icon. */
  async home(how) {
    const [ms, by = 'recent'] = how.split(',')
    if (!p) await join()
    await p.run(() => { void petalbookShell.call('update.restart'); return true })
    p.close(); p = null
    await until('the window over the page', () => /ResumedActivity.*UpdateActivity/.test(sh('dumpsys activity activities | grep -E "(top|m)ResumedActivity" || true')), 10_000)
    await sleep(Number(ms)); sh('input keyevent 3'); await sleep(12_000)
    note('away', { version: version(), on: seen().map(([t]) => t).slice(0, 6) })
    if (by === 'icon') sh(`am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${APP}/.MainActivity >/dev/null`)
    else { sh('input keyevent 187'); await sleep(3000); const [w, h] = sh('wm size').match(/(\d+)x(\d+)/).slice(1).map(Number); sh(`input tap ${w / 2} ${Math.round(h * 0.45)}`) }
    await sleep(5000)
    note('back in front', { by, on: seen().map(([t]) => t).slice(0, 8), top: sh('dumpsys activity activities | grep -m1 -E "(top|m)ResumedActivity" || true').trim() })
  },
  /** Up to where Android asks, or the new version runs. */
  async restart() { note('restart', { answer: await Promise.race([call('update.restart'), sleep(4000)]) }); p?.close(); p = null },
  async there() {
    await sleep(3000)
    const top = sh('dumpsys activity activities | grep -m1 -E "(top|m)ResumedActivity" || true').trim()
    note('there', { version: version(), pid: pid(), top })
  },
  async join() { await join(); note('page', await p.run(() => ({ at: location.pathname, signedIn: !!localStorage.getItem('pb.signedIn'), text: document.querySelector('.ProseMirror')?.textContent.slice(0, 200) ?? null }))) },
  async open(at) { p?.close(); p = null; start(at || undefined); await sleep(3000); await join() },
}
for (const one of process.argv.slice(2)) { const [name, ...value] = one.split('='); await checks[name](value.join('=')) }
process.exit(0)
