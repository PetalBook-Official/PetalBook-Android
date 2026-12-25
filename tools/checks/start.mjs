// Films of starts, from the press on the icon to the page, to be looked through picture by picture: start.mjs <check>…
// It goes on from first.mjs. The app's icon is pressed in the launcher, as `am start` does not show what the launcher does.
import path from 'node:path'
import { adb, APP, atHome, HOME, inFront, note, page, sh, shot, sleep, start, stop } from './lib.mjs'
const out = path.resolve(process.env.OUT ?? 'build/checks'), tag = process.env.TAG ?? '', port = process.env.SERVER_PORT ?? 21500
const size = process.env.FILM_SIZE ?? '540x1200'
const icon = () => {
  sh('uiautomator dump /sdcard/ui.xml >/dev/null 2>&1')
  const node = [...sh('cat /sdcard/ui.xml').matchAll(/<node [^>]*>/g)].map((m) => m[0]).find((n) => /text="PetalBook"/.test(n) && /launcher/.test(n))
  if (!node) return null
  const [a, b, c, d] = /bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]/.exec(node).slice(1).map(Number)
  return [(a + c) >> 1, (b + d) >> 1]
}
/** The list of all apps, with ours in it: by the key for it, or by a swipe where the launcher does not know the key. */
async function launcher() {
  const [w, h] = /(\d+)x(\d+)/.exec(sh('wm size').split('\n').at(-1)).slice(1).map(Number)
  for (const open of ['keyevent 284', `swipe ${w >> 1} ${Math.round(h * 0.75)} ${w >> 1} ${Math.round(h * 0.2)} 250`, 'keyevent 284']) {
    sh('input keyevent 3'); await sleep(1200); sh(`input ${open}`); await sleep(1500)
    const at = icon()
    if (at) return at
  }
  throw new Error('no icon in the launcher')
}
async function film(name, seconds, act) {
  sh(`rm -f /data/local/tmp/f.mp4; screenrecord --size ${size} --bit-rate 16000000 --time-limit ${seconds} /data/local/tmp/f.mp4 >/dev/null 2>&1 &`); await sleep(1200)
  await act()
  while (sh('pidof screenrecord || true').trim()) await sleep(300)
  await sleep(500); adb('pull', '/data/local/tmp/f.mp4', path.join(out, `start-${tag}${name}.mp4`))
}
const press = ([x, y]) => sh(`input tap ${x} ${y}`)

/** How long the test server takes for each answer. */
const server = (ms) => fetch(`http://127.0.0.1:${port}/slow?ms=${ms}`)
const cold = async (name, seconds = 12) => { stop(); await sleep(800); const at = await launcher(); await film(name, seconds, () => press(at)) }
/** Whether the mark is in the window, by the system's own list of what is in it. */
const up = () => /StartScreen/.test(sh(`dumpsys activity ${APP}/.MainActivity | grep StartScreen || true`))

/** The mark is in the window. */
const standing = async () => { for (let i = 0; i < 40 && !up(); i++) await sleep(100) }

const checks = {
  async cold() { for (let i = 1; i <= Number(process.env.TIMES ?? 5); i++) await cold(`cold-${i}`) },
  async dark() { sh('cmd uimode night yes'); await sleep(1500); await cold('dark'); await cold('dark-2'); sh('cmd uimode night no'); await sleep(1000) },
  async slow() { await server('2500'); await cold('slow', 12); await server('0') },
  async never() { await server('never'); await cold('never', 45); note('after 45 s', { up: up() }); await server('0') },
  async offline() {
    stop(); sh('cmd connectivity airplane-mode enable'); adb('reverse', '--remove', `tcp:${port}`); await sleep(1500)
    await cold('offline', 12)
    sh('cmd connectivity airplane-mode disable'); adb('reverse', `tcp:${port}`, `tcp:${port}`); await sleep(3000)
  },
  async still() { sh('settings put global animator_duration_scale 0'); await cold('still'); sh('settings put global animator_duration_scale 1') },
  /** Left by back in the middle, and opened again. */
  async back() {
    stop(); await sleep(800); const at = await launcher()
    await film('back', 10, async () => { press(at); await standing(); const was = up(); sh('input keyevent 4'); await sleep(1500); note('back during it', { was, inFront: inFront() }); press(at) })
    note('and opened again', { inFront: inFront(), up: up() })
  },
  /** Pressed over the page and over the bar while the mark stands: the page hears nothing. And in the same places once it has gone. */
  async touch() {
    await server('never'); stop(); await sleep(800); const at = await launcher(), said = {}
    await film('touch', 18, async () => {
      press(at); await standing(); const p = await page()
      await p.run(() => { window.heard = 0; addEventListener('pointerdown', () => window.heard++, true) })
      const all = async (name) => { const before = up(); for (const y of [900, 1200, 2250]) sh(`input tap 540 ${y}`); await sleep(300); said[name] = { before, after: up(), heard: await p.run(() => window.heard), at: await p.run(() => location.pathname) } }
      await all('during it'); while (up()) await sleep(200); await sleep(500); await all('after it'); p.close()
    })
    note('pressed', said); await server('0')
  },
  /** A question of the page, and one of the system, while the mark stands. */
  async question() {
    await server('never'); stop(); await sleep(800); const at = await launcher()
    await film('question', 12, async () => { press(at); const p = await page(); p.run(() => alert('?')).catch(() => {}); await sleep(1500); note('a question of the page', { up: up() }); shot(`start-${tag}question`); sh('input keyevent 4'); await sleep(500); p.close() })
    await server('0')
  },
  /** What a screen reader finds while the mark stands. */
  async read() {
    await server('never'); stop(); await sleep(800); start(HOME); await sleep(1500); const stands = up(); sh('uiautomator dump /sdcard/ui.xml >/dev/null 2>&1')
    note('read aloud', { stands, still: up(), found: [...sh('cat /sdcard/ui.xml').matchAll(/<node [^>]*>/g)].map((m) => /class="([^"]*)"/.exec(m[0])[1] + ' ' + /content-desc="([^"]*)"/.exec(m[0])[1]) }); await server('0')
  },
  /** Every shape of a camera that the system can make up, upright and on its side: nothing but the ground at any edge, the mark in the middle. */
  async areas() {
    await server('never')
    const all = sh('cmd overlay list | grep cutout.emulation || true').split('\n').map((l) => l.trim().split(' ').at(-1)).filter(Boolean)
    for (const one of ['none', ...all]) {
      if (one !== 'none') sh(`cmd overlay enable-exclusive --category ${one}`)
      for (const side of [0, 1]) { sh(`settings put system accelerometer_rotation 0; settings put system user_rotation ${side}`); stop(); await sleep(3000); start(HOME); await standing(); await sleep(3500); shot(`area-${tag}${one.split('.').at(-1)}-${side}`) }
      if (one !== 'none') sh(`cmd overlay disable ${one}`)
    }
    sh('settings put system user_rotation 0'); await sleep(1500); await server('0')
  },
  async signedout() {
    stop(); start(HOME); const p = await page(); await sleep(3000); await p.run(async () => { await fetch('/api/logout', { method: 'POST' }) }); await sleep(3000); p.close(); await cold('signedout')
  },
  async away() {
    start(HOME); const p = await page(); await atHome(p); await sleep(2500); p.close(); const at = await launcher(), was = sh(`pidof ${APP}`)
    await film('away', 5, () => press(at)); note('back from the background', { sameProcess: was === sh(`pidof ${APP}`), up: up() })
  },
  /** Ended by the system in the background, opened again. */
  async restored() {
    start(HOME); const p = await page(); await atHome(p); await sleep(2500); p.close(); const at = await launcher()
    sh(`am kill ${APP}`); await sleep(1000); note('ended', { gone: sh(`pidof ${APP} || true`) === '' }); await film('restored', 8, () => press(at))
  },
  async turned() {
    stop(); await sleep(800); sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0'); const at = await launcher()
    await film('turned', 9, async () => { press(at); await sleep(700); sh('settings put system user_rotation 1'); await sleep(4000); shot(`start-${tag}turned`) })
    stop(); await sleep(500); start(HOME); await sleep(300); shot(`start-${tag}side`); await sleep(3000); sh('settings put system user_rotation 0'); await sleep(1500)
  },
  /** The page's process ends once, and twice, before the page has said anything. */
  async crash() {
    for (const times of [1, 2]) {
      await server(times === 1 ? '500' : '2000')
      stop(); await sleep(800); const at = await launcher(), said = []
      await film(`crash-${times}`, 30, async () => {
        press(at)
        for (let i = 0; i < times; i++) { const p = await page(); said.push(up()); p.send('Page.crash').catch(() => {}); await sleep(2500); p.close(); said.push(up()) }
      })
      shot(`start-${tag}crash-${times}`); note(`the page's process ended during it, ${times}`, { standsBeforeAndAfter: said, atTheEnd: up() })
    }
    await server('0')
  },
}
for (const name of process.argv.slice(2)) { console.log(`-- ${name}`); await checks[name]() }
process.exit(0)
