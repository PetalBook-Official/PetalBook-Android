// Drives the app on the one emulator or phone that is connected: real touches over adb, and what the page says over its
// debugging port. OUT: where pictures go, outside the repository. DEVTOOLS_PORT: a free port of this computer.
import { execFileSync } from 'node:child_process'
import { appendFileSync, mkdirSync, writeFileSync } from 'node:fs'
import path from 'node:path'

export const APP = 'app.petalbook.android'
const out = path.resolve(process.env.OUT ?? 'build/checks')
const port = Number(process.env.DEVTOOLS_PORT ?? 21520)
mkdirSync(out, { recursive: true })
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
export const adb = (...a) => execFileSync('adb', a, { encoding: 'utf8', maxBuffer: 1e8 }).trimEnd()
export const sh = (c) => adb('shell', c)
export const shot = (name) => writeFileSync(path.join(out, `${name}.png`), execFileSync('adb', ['exec-out', 'screencap', '-p'], { maxBuffer: 1e8 }))
export const note = (check, what) => { const line = JSON.stringify({ check, ...what }); appendFileSync(path.join(out, 'results.jsonl'), line + '\n'); console.log(line) }
export const stop = () => sh(`am force-stop ${APP}`)
export const start = (at) => sh(`am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${APP}/.MainActivity${at ? ` --es path '${at}'` : ''}`)
export const inFront = () => /ResumedActivity[:=].*app\.petalbook\.android/.test(sh('dumpsys activity activities | grep -E "(top|m)ResumedActivity" || true'))

export async function page(limit = 90_000) {
  const end = Date.now() + limit
  // Not the one that is never shown, at the end of a sign-out.
  let target
  while (!target) {
    try {
      const pid = sh(`pidof ${APP}`).split(' ')[0]
      adb('forward', `tcp:${port}`, `localabstract:webview_devtools_remote_${pid}`)
      target = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find((t) => t.type === 'page' && t.url.startsWith('http') && !t.url.endsWith('/device/answers'))
    } catch {}
    if (!target && Date.now() > end) throw new Error('no page to talk to')
    if (!target) await sleep(300)
  }
  const socket = new WebSocket(target.webSocketDebuggerUrl)
  await new Promise((ok, no) => { socket.onopen = ok; socket.onerror = no })
  const waiting = new Map()
  let n = 0
  socket.onmessage = ({ data }) => { const m = JSON.parse(data); waiting.get(m.id)?.(m); waiting.delete(m.id) }
  const send = (method, params = {}) => new Promise((ok, no) => {
    const id = ++n
    const timer = setTimeout(() => no(new Error(`${method}: no answer`)), 60_000)
    waiting.set(id, (m) => { clearTimeout(timer); m.error ? no(new Error(m.error.message)) : ok(m.result) })
    socket.send(JSON.stringify({ id, method, params }))
  })
  const evaluate = (userGesture) => async (f, ...args) => {
    const r = await send('Runtime.evaluate', { userGesture, expression: `(${f})(${args.map((a) => JSON.stringify(a)).join(',')})`, awaitPromise: true, returnByValue: true })
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? r.exceptionDetails.text)
    return r.result.value
  }
  const run = evaluate(false)
  const until = async (what, f, ms = 60_000) => { const end = Date.now() + ms; for (;;) { const v = await run(f).catch((e) => { if (!/navigated/.test(e.message)) throw e }); if (v) return v; if (Date.now() > end) throw new Error(`waited for ${what}`); await sleep(300) } }
  /** Presses a point of the page. The page begins where the app has put it, which before WebView 144 is not the corner. */
  const tap = async (x, y) => {
    const at = await run(() => ({ dpr: devicePixelRatio, top: visualViewport.offsetTop, tall: innerHeight, safe: getComputedStyle(document.documentElement).getPropertyValue('--safe-top') }))
    const top = Number(process.env.PAGE_TOP ?? 0)
    sh(`input tap ${Math.round(x * at.dpr)} ${Math.round((y - at.top) * at.dpr + top)}`)
  }
  return { send, run, touched: evaluate(true), until, tap, close: () => socket.close() }
}

/** An entry of the app's bar, as the system's own reader finds it. */
export function entry(name) {
  // It gives up where the screen does not come to rest. What an earlier one has left is not this screen.
  let seen = ''
  for (let i = 0; i < 4 && !seen.includes('<node'); i++) seen = sh('rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml 2>/dev/null || true')
  if (!seen.includes('<node')) throw new Error('the screen was not read')
  const node = [...seen.matchAll(/<node [^>]*>/g)].map((m) => m[0]).find((n) => n.includes('class="android.widget.Button"') && new RegExp(`content-desc="${name}`).test(n))
  if (!node) return null
  const [a, b, c, d] = /bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]/.exec(node).slice(1).map(Number)
  return { x: (a + c) >> 1, y: (b + d) >> 1, left: a, right: c, top: b, bottom: d, selected: node.includes('selected="true"'), press: () => sh(`input tap ${(a + c) >> 1} ${(b + d) >> 1}`) }
}

export const HOME = '/s/default', DOCUMENT = process.env.DOCUMENT ?? '/s/default/p/01FX00000Z'
export const atHome = (p) => p.until('home', () => !!document.querySelector('main a[href*="/p/"]'))
export const inEditor = (p) => p.until('the editor', () => document.querySelectorAll('.ProseMirror[contenteditable=true] > *').length > 0)
/** The page has drawn what it is now. */
export const drawn = (p) => p.run(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(() => setTimeout(r, 1500, true)))))
/** What the page knows of its edges, and whether it is still the one that was marked. */
export const look = (p) => p.run(() => {
  const d = document.createElement('div')
  d.style.cssText = 'position:fixed;visibility:hidden;padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)'
  document.body.append(d)
  const c = getComputedStyle(d), env = [c.paddingTop, c.paddingRight, c.paddingBottom, c.paddingLeft].map(parseFloat)
  d.remove()
  return { same: window.__mark === 1, at: location.pathname, size: `${innerWidth}x${innerHeight}`, visual: Math.round(visualViewport.height), env, shellBottom: document.documentElement.style.getPropertyValue('--shell-bottom'), top: Math.round([...document.querySelectorAll('.ProseMirror > *')].find((e) => e.getBoundingClientRect().bottom > 60)?.getBoundingClientRect().top ?? 0), dark: document.documentElement.classList.contains('dark'), line: Math.round(document.querySelector('.ProseMirror > p')?.getBoundingClientRect().height ?? 0), sideways: document.documentElement.scrollWidth > innerWidth }
})
