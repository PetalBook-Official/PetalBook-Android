// The app's own sign-in, against PetalBook's own server on this computer (docs/checks.md): appsignin.mjs <check>…, with what
// signin.mjs is given, CHECK_PORT (the third of tools/dev-server/server.mjs) and DATA_PORT. The server knows the build by its certificate (--android-app) and has `id.<host>` as a provider named Company.
import { readFileSync } from 'node:fs'
import { adb, as, away, checks as before, cookies, endSessions, enter, submit, field, join, kept, kill, noTour, note, now, open, press, server, sh, shot, signIn, sleep, step, type, words } from './signin.mjs'
import { APP, page, start } from './lib.mjs'

const HOST = 'https://' + new URL(JSON.parse(readFileSync(new URL('../../server.json', import.meta.url))).origin).host
const run = (f) => now().run(f)
/** Asked of the server by the page, which the app's script does not touch. */
const who = () => run(async () => { const s = await (await fetch('/api/session')).json(); return s.user?.username ?? null }).catch((e) => String(e.message).slice(0, 60))
const at = () => run(() => location.pathname)
const hold = (path, what) => server(`hold?path=${path}&${what}`)
const front = () => /ResumedActivity.* ([\w.]+)\//.exec(sh('dumpsys activity activities 2>/dev/null | grep ResumedActivity'))?.[1]
const until = async (what, f, ms = 30_000) => { const end = Date.now() + ms; while (!(await f())) { if (Date.now() > end) throw new Error('waited for ' + what); await sleep(300) } }
/** Without the page: it may have no session to say it with. */
const direct = (path) => fetch(`http://127.0.0.1:${process.env.CHECK_PORT}${path}`).then((r) => r.text())
const company = (what) => direct(`/company/check?${what}`)
const held = (path, what) => direct(`/api/check/hold?path=${path}&${what}`)
// Not -W: Android 11 waits for ever for a window that this activity never shows.
const comeBack = (address, to = `-n ${APP}/app.petalbook.android.ReturnActivity`) => sh(`am start -a android.intent.action.VIEW ${to} -d '${address}'`)
/** What the app holds: whether there is a file, and nothing of it, which is closed to us as well. */
const file = () => sh(`run-as ${APP} ls no_backup 2>/dev/null || true`).split('\n').filter((f) => /sign-in/.test(f))
const signedOut = async () => { await open('/login'); if ((await who()) !== null) { await before.out(); await open('/login') } }
const home = async () => { await now().until('home', () => location.pathname !== '/login'); await noTour() }
const again = async () => { kill(); await sleep(1200); await open(); await sleep(2500) }
/** Left for the home screen, the app writes at once that they are gone. */
const noCookies = async () => { await now().send('Network.clearBrowserCookies'); sh('input keyevent 3'); await sleep(1500); kill(); await sleep(800) }
/** An emulator's plain browser may open its first page before it has heard of the proxy: its own button loads it once more. */
const reload = async () => {
  for (let n = 0; n < 10 && front() === APP; n++) await sleep(500)
  for (let n = 0; n < 3 && front() === 'org.chromium.webview_shell'; n++) {
    await sleep(2000); const seen = sh('uiautomator dump /sdcard/seen.xml > /dev/null; cat /sdcard/seen.xml; rm /sdcard/seen.xml')
    if (!seen.includes('ERR_NAME_NOT_RESOLVED')) return
    const [x1, y1, x2, y2] = /content-desc="Load URL"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/.exec(seen).slice(1).map(Number); sh(`input tap ${(x1 + x2) >> 1} ${(y1 + y2) >> 1}`)
  }
}
const toCompany = async (is = 'carol', wait = 'no') => { await company(`who=${is}&wait=${wait}`); /* The page moves while it opens. */ await sleep(2000); await press('with Company|使用 Company'); await reload(); if (wait === 'yes') await until('the browser', () => front() !== APP) }

/** Between two windows there is nothing to be read for a moment. No answer is never taken for an empty screen. */
const screen = () => {
  for (let n = 0; n < 8; n++) { const seen = sh('uiautomator dump /sdcard/seen.xml > /dev/null 2>&1; cat /sdcard/seen.xml 2>/dev/null; rm -f /sdcard/seen.xml'); if (seen.includes('<node')) return seen }
  throw new Error('the screen cannot be read')
}
const LATE = /no longer valid|此次登录已失效/
/** How often the app's own message is on the screen. The page has none of these words. */
const saysLate = () => screen().split(LATE).length - 1
const windows = () => Number(sh(`dumpsys activity activities | grep -c 'Hist .*${APP}/.*MainActivity' || true`))
/** Presses the button on the server's return page, which the browser has open: false if the app came by itself, which reading the screen shows as well. */
const pressBack = async () => {
  let place; await until('the button', () => { const seen = screen(); place = /(?:text|content-desc)="(?:Open PetalBook|打开 PetalBook)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/.exec(seen); return place || LATE.test(seen) }, 25_000)
  if (!place) return false
  const [a, b, c, d] = place.slice(1).map(Number); sh(`input tap ${(a + c) >> 1} ${(b + d) >> 1}`); return true
}
const checks = {
  /** A return to a sign-in that is not there any more: from the button on the server's page, for a server that has it. */
  async late() {
    const old = `${HOST}/app/callback/android?code=made-up&state=made-up&iss=${encodeURIComponent(HOST)}`
    const page = async () => { sh(`am start -a android.intent.action.VIEW -p ${process.env.BROWSER} -d '${old}'`); await sleep(4000) }
    const seen = async (name) => { const says = saysLate(); note(name, { front: front(), says, windows: windows() }) }
    await signedOut(); kill(); await page(); await pressBack(); await until('the app', () => front() === APP); await sleep(2500); await seen('ended, nobody signed in'); shot('late-ended')
    await sleep(3000); await join(); note('its page', { who: await who(), at: await at() })
    await sleep(6000); await run(() => { window.isSame = true }); await page(); await pressBack(); await until('the app', () => front() === APP); await sleep(1000); await seen('running, nobody signed in')
    for (let n = 0; n < 3; n++) comeBack(old); await sleep(1500); await seen('three more'); await sleep(9000); await seen('and later'); note('the page', { same: await run(() => window.isSame === true) })
    comeBack(old.replace('/android?', '/android/?')); comeBack(old.replace(/iss=.*/, 'iss=https%3A%2F%2Fevil.test')); await sleep(1500); await seen('not the server\'s')
    await signIn(); await sleep(3000); await field('[data-slot=home-quick-note] textarea'); await type('not sent'); await run(() => { window.isSame = true })
    const asked = Number(await direct('/api/check/count?path=/api/app/signin')); await page(); await pressBack(); await until('the app', () => front() === APP); await sleep(1500); await seen('signed in')
    note('its page', { who: await who(), same: await run(() => window.isSame === true), text: await run(() => document.querySelector('[data-slot=home-quick-note] textarea').value), asked: (await direct('/api/check/count?path=/api/app/signin')) - asked })
    kill(); await page(); await pressBack(); await until('the app', () => front() === APP); await sleep(5000); await seen('signed in, ended')
    await before.out(); await toCompany('carol', 'yes'); await sleep(3000); const browser = front(); comeBack(old); await sleep(2000); note('one is open', { same: front() === browser, front: front() })
    sh('input keyevent 4'); await until('the app', () => front() === APP); await sleep(1500); await seen('and closed')
  },
  /** Somebody signs in while it is still said: the first person of a fresh app, then the same one. Android's own setting makes it stay for a minute. */
  async lateEnters() {
    const old = `${HOST}/app/callback/android?code=made-up&state=made-up&iss=${encodeURIComponent(HOST)}`, setting = 'secure accessibility_interactive_ui_timeout_ms', was = sh(`settings get ${setting}`).trim()
    sh(`settings put ${setting} 60000`)
    try {
      for (const name of ['the first', 'the same']) {
        await signedOut(); await sleep(1500); comeBack(old); await sleep(1500); const says = saysLate()
        await enter(); const typed = saysLate(); await submit(); await home(); await sleep(1000); note(name, { says, typed, after: saysLate(), who: await who() }); shot(`late-${name.slice(4)}`)
      }
    } finally { sh(was === 'null' ? `settings delete ${setting}` : `settings put ${setting} ${was}`) }
  },
  /** The app is ended while an Auth Tab is open, which gives its address to the app that Android starts anew. */
  async lateTab() {
    await signedOut(); await toCompany('carol', 'yes'); await sleep(5000); kill(); await sleep(1500); note('ended', { front: front() })
    await company('who=carol&wait=no'); const [wide, tall] = sh('wm size').match(/\d+x\d+/)[0].split('x'); sh(`input tap ${wide >> 1} ${tall >> 1}`)
    // A browser's tab may stay on the server's page, or open the app by itself after the touch.
    const pressed = process.env.PRESSES ? await pressBack() : null
    await until('the app', () => front() === APP, 40_000); if (pressed !== false) await sleep(2500); note('back', { pressed, says: pressed === false ? 'seen' : saysLate(), windows: windows() }); shot('late-tab'); await sleep(3000); await join(); note('its page', { who: await who(), at: await at() })
  },
  /** In the browser over the app, and back by itself. */
  async provider() {
    await signedOut(); await toCompany(); await until('the way back', () => front() === APP, 40_000); await home()
    shot('app-provider'); note('provider', { who: await who(), at: await at(), file: file() })
    await again(); note('provider, after another start', { who: await who() })
  },
  /** The person closes the browser, and tries once more. */
  async closed() {
    await signedOut(); await toCompany('carol', 'yes'); await sleep(3000); shot('app-company'); const browser = front()
    sh('input keyevent 4'); await until('the app', () => front() === APP); await sleep(1500); shot('app-closed')
    note('closed', { browser, at: await at(), who: await who(), text: await words() })
    await toCompany(); await until('the way back', () => front() === APP, 40_000); await home(); note('once more', { who: await who() })
  },
  /** Android takes the app's window away while the person is in the browser. */
  async gone() {
    sh('settings put global always_finish_activities 1')
    try {
      await signedOut(); await toCompany('carol', 'yes'); await sleep(4000); note('in the browser', { windows: Number(sh(`dumpsys activity activities | grep -c 'Hist .*${APP}/.*MainActivity' || true`)), front: front() })
      await company('who=carol&wait=no'); const [wide, tall] = sh('wm size').match(/\d+x\d+/)[0].split('x'); sh(`input tap ${wide >> 1} ${tall >> 1}`)
      await until('the way back', () => front() === APP, 40_000); await sleep(3000); await join(); await home(); note('back in a new window', { who: await who(), at: await at() })
    } finally { sh('settings put global always_finish_activities 0') }
  },
  /** Android's own keeper of the keys is not there for a while (an emulator that gives us root). */
  async silent() {
    const daemon = Number(sh('getprop ro.build.version.sdk')) < 31 ? 'keystore' : 'keystore2'
    // Whether Android gives a key again before the phone has started anew is its own affair: looked at first, and then after a restart.
    const back = async (isOpen) => {
      sh(`su 0 start ${daemon}`); await sleep(3000)
      // The page that was open all the while: by itself, and then by its button.
      if (isOpen) try {
        await sleep(30_000); await join(); note('left open', { who: await who(), at: await at(), text: await words() }); shot('app-keystore-left-open')
        if (await run(() => /Try again|重试/.test(document.body.innerText))) { await press('Try again|重试'); await sleep(5000); await join(); note('and tried again', { who: await who(), at: await at(), text: await words() }) }
      } catch (e) { note('left open', { failed: e.message, front: front() }) }
      try { await open(); await sleep(5000); note('the service is back', { who: await who(), at: await at(), file: file() }) } catch (e) { note('the service is back', { failed: e.message, front: front() }) }
      adb('reboot'); adb('wait-for-device'); await until('the phone', () => { try { return sh('getprop sys.boot_completed') === '1' } catch { return false } }, 180_000); await sleep(25_000)
      sh('input keyevent 82'); adb('reverse', `tcp:${process.env.SERVER_PORT}`, `tcp:${process.env.SERVER_PORT}`); await sleep(2000)
    }
    await signIn(); note('signed in', { who: await who(), file: file() }); await noCookies(); sh(`su 0 stop ${daemon}`)
    try { await open().catch(() => {}); await sleep(6000); shot('app-keystore-away'); note('without a keystore', { front: front(), at: await at(), text: await words() }) } catch (e) { note('without a keystore', { failed: e.message, front: front() }) } finally { await back(true) }
    await open(); await sleep(3000); note('and the phone started anew', { who: await who(), at: await at(), file: file() })
    await open('/me'); await sleep(5000); sh(`su 0 stop ${daemon}`); const seen = Number(await direct('/api/check/count?path=/oauth/revoke'))
    try { await press('Sign out|退出登录'); await sleep(6000); await join(); note('signed out without a keystore', { at: await at(), step: step() }) } finally { await back() }
    await open(); await sleep(4000); note('and started anew', { who: await who(), at: await at(), told: (await direct('/api/check/count?path=/oauth/revoke')) - seen })
  },
  /** Somebody who has added as many devices today as they may. */
  async limit() {
    await open('/login'); await enter(); await submit(); await sleep(7000); shot('app-limit'); note('too many devices', { at: await at(), text: await words(), file: file() })
    await open(); await sleep(2000); note('after another start', { at: await at(), who: await who(), file: file() })
  },
  /** The file cannot be opened any more, as after a key that was lost. */
  async damaged() {
    await signIn(); await sleep(1000); await run(() => localStorage.setItem('pb.left-behind', 'x')); kill()
    sh(`run-as ${APP} sh -c 'f=no_backup/sign-in; head -c 60 $f > $f.x; mv $f.x $f'`); await open(); await sleep(3000); note('damaged', { who: await who(), at: await at() })
    await noCookies(); await open(); await sleep(2500); note('and no session', { who: await who(), at: await at(), kept: (await kept()).includes('pb.left-behind') })
    await signIn(); await again(); note('signed in again', { who: await who(), kept: (await kept()).includes('pb.left-behind') })
  },
  /** Signing out where the file cannot be opened: the page's session ends on the server at least. */
  async damagedOut() {
    await signIn(); await sleep(1000); await open('/me')
    sh(`run-as ${APP} sh -c 'f=no_backup/sign-in; head -c 60 $f > $f.x; mv $f.x $f'`)
    const count = () => direct('/api/check/count?path=/api/logout').then(Number), seen = await count()
    await press('Sign out|退出登录'); await sleep(8000); await join(); note('signed out with a damaged file', { at: await at(), who: await who(), told: (await count()) - seen, step: step() })
    await again(); note('after another start', { who: await who(), at: await at(), told: (await count()) - seen })
    await signIn(); await again(); note('signed in again', { who: await who() })
  },
  /** Nothing can be written: before the server is asked to complete the sign-in, and only once it has. */
  async full() {
    const mode = (m) => sh(`run-as ${APP} chmod ${m} no_backup`), count = (path) => direct(`/api/check/count?path=${path}`).then(Number)
    await open('/login'); mode(500)
    try {
      const seen = await count('/api/app/signin/finish'); await enter(); await submit(); await sleep(6000); shot('app-full')
      note('nothing can be written', { asked: (await count('/api/app/signin/finish')) - seen, who: await who(), at: await at(), text: await words(), file: file() })
    } finally { mode(700) }
    await signIn(); note('and once more', { who: await who() }); await before.out(); await open('/login')
    const [finished, revoked] = [await count('/api/app/signin/finish'), await count('/oauth/revoke')]
    await held('/api/app/signin/finish', 'slow=3000'); await enter()
    try {
      await submit(); await until('the end of the sign-in', async () => (await count('/api/app/signin/finish')) > finished); mode(500); await sleep(8000); await held('/api/app/signin/finish', 'hold=no')
      note('not after the answer', { asked: (await count('/api/app/signin/finish')) - finished, revoked: (await count('/oauth/revoke')) - revoked, at: await at(), text: await words() })
      // More than a minute, and then the app comes to the front.
      sh('input keyevent 3'); await sleep(60_000); start('/login'); await sleep(8000)
      note('a minute later', { asked: (await count('/api/app/signin/finish')) - finished, revoked: (await count('/oauth/revoke')) - revoked })
    } finally { mode(700) }
    await signIn(); await again(); note('with room again', { who: await who() })
  },
  /** A temporary password, and longer than ten minutes until there is a new one: `dan` of ACCOUNTS has both. The server's refusal is made up by the proxy, once; the rest is the server's own. */
  async password() {
    const { dan } = JSON.parse(readFileSync(process.env.ACCOUNTS)); as('dan'); await open('/login'); await enter(); await submit()
    await now().until('a new password', () => document.querySelectorAll('input[type=password]').length === 3); await sleep(1500); shot('app-password'); note('a new password is asked for', { at: await at(), file: file() })
    const refusal = JSON.stringify({ error: 'reverify_required', message: 'Verify yourself to do this. It is asked every time.', purpose: 'password', methods: ['password'], addresses: [], signin: [] })
    await held('/api/account/password', `status=403&json=${encodeURIComponent(refusal)}`)
    for (const [n, text] of [dan.password, dan.next, dan.next].entries()) { await run(`() => document.querySelectorAll('input[type=password]')[${n}].focus()`); await type(text) }
    await run(() => document.querySelector('input[type=password]').form.requestSubmit()); await sleep(4000); shot('app-verify'); note('and who it is', { text: await words() })
    await field('[role=dialog] input[type=password]'); await type(dan.password); await run(() => document.querySelector('[role=dialog] input[type=password]').form.requestSubmit()); await until('home', async () => (await run(() => document.querySelectorAll('input[type=password]').length)) === 0); await sleep(4000); await home()
    note('with the new one', { who: await who(), at: await at(), file: file() }); await again(); note('after another start', { who: await who() }); await before.out(); as('ann')
  },
  /** The app's sign-in is gone between its beginning and the password: the page has to begin once more, and no session of a browser is made. */
  async dropped() {
    await signedOut(); await enter()
    await held('/api/session', `status=409&json=${encodeURIComponent('{"error":"signin_expired"}')}`); const count = () => direct('/api/check/count?path=/api/app/signin').then(Number), seen = await count()
    await run(() => { const as = window.fetch; window.fetch = async (at, how) => { if (at === '/api/login') { window.fetch = as; window.__said = [(await as('/api/session')).status]; const answer = await as(at, how); window.__said.push(answer.status, await answer.clone().text()); return answer } return as(at, how) } })
    await submit(); await sleep(1500); const said = await run(() => window.__said); await home()
    note('dropped', { said, begun: (await count()) - seen, who: await who(), file: file(), cookies: (await cookies()).map((c) => c.name) }); await again(); note('after another start', { who: await who() })
  },
  /** Addresses that nobody asked for, from another app: before, while and after a sign-in is open. */
  async foreign() {
    await signedOut(); const bad = `${HOST}/app/callback/android?code=forged&state=forged&iss=${encodeURIComponent(HOST)}`
    comeBack(bad); await sleep(1500); note('return without a sign-in', { front: front(), who: await who(), at: await at() })
    await toCompany('carol', 'yes'); await sleep(2500)
    for (const [name, address] of [['wrong state', bad], ['no state', bad.replace('state=forged&', '')], ['another path', bad.replace('/android', '/ios')], ['refused, wrong state', bad.replace('code=forged', 'error=access_denied')]]) {
      comeBack(address); await sleep(1500); note(name, { front: front(), who: await who() })
    }
    sh('input keyevent 4'); await until('the app', () => front() === APP); await sleep(1000)
    await toCompany(); await until('the way back', () => front() === APP, 40_000); await home()
    const used = await direct('/api/check/returned'); note('signed in', { who: await who() })
    comeBack(used); await sleep(2500); note('the same return again', { front: front(), who: await who(), at: await at() })
    await before.out(); comeBack(used); await sleep(2500); note('and after a sign-out', { who: await who(), at: await at() })
  },
  /** Ended at each step of a sign-in: what the server has done and the app has not heard, and the other way round. */
  async cutIn() {
    for (const path of ['/api/login', '/api/app/signin/finish', '/api/app/session']) for (const what of ['before', 'after']) {
      await signedOut(); await enter()
      await held(path, `hold=${what}`); await submit(); await sleep(3500); kill(); await held(path, 'hold=no'); await sleep(1200); await open(); await sleep(3500)
      const is = await who(); note('sign-in cut off', { path, what, who: is, at: await at() })
      if (is === null) { await signIn(); note('and once more', { who: await who() }) }
      await before.out()
    }
  },
  /** Somebody else signs in where the first one's sign-in has ended on the server, and the app is ended in the middle of it: what is still to be seen of the first. */
  async next() {
    const place = JSON.parse(readFileSync(process.env.PLACE)), saved = () => { const all = sh(`run-as ${APP} cat shared_prefs/downloads.xml 2>/dev/null || true`); return (all.match(/ann-saved/g) ?? []).length }
    const switcher = () => { sh('input keyevent KEYCODE_APP_SWITCH') }
    const look = async (name) => {
      const text = await run(() => document.body.innerText)
      const seen = { who: await who(), at: await at(), saved: saved(), list: await run(() => window.petalbookShell.call('downloads.state', {})), ann: /\bann\b/i.test(text), kept: await kept(), recent: await run(`() => Object.keys(localStorage).filter((k) => (k + localStorage.getItem(k)).includes('${place.page}')).map((k) => k.replace(/\\/.*/, '/…'))`) }
      switcher(); await sleep(2500); shot(`next-switcher-${name}`); sh('input keyevent 3'); await sleep(1000); note(name, seen)
    }
    for (const what of ['before', 'after']) {
      as('ann'); await signIn(); await open(`/s/${place.space}/p/${place.page}`); await sleep(2500)
      await now().touched(() => { const a = document.createElement('a'); a.href = '/api/check/file?size=20000&name=ann-saved.txt'; a.download = 'ann-saved.txt'; document.body.append(a); a.click(); a.remove() }); await sleep(4000)
      await run(() => localStorage.setItem('pb.left-behind', 'x')); await sleep(6000); await look(`first ${what}`)
      endSessions(); await sleep(1000); await open('/login'); await sleep(4000); note('ended', { who: await who(), at: await at(), saved: saved() })
      as('bob'); await enter(); await held('/api/app/signin/finish', `hold=${what}`); await submit(); await sleep(4000); kill(); await held('/api/app/signin/finish', 'hold=no'); await sleep(1000)
      switcher(); await sleep(2500); shot(`next-switcher-cut-${what}`); sh('input keyevent 3'); await sleep(800)
      await open(); await sleep(4000); note('cut off', { what, who: await who(), at: await at(), saved: saved() }); shot(`next-cut-${what}`)
      if ((await who()) !== 'bob') await signIn(); await sleep(5000); await open(); await sleep(4000); shot(`next-second-${what}`); await look(`second ${what}`)
      await open('/me'); await before.out(); as('ann')
    }
    sh('rm -f /sdcard/Download/ann-saved*')
  },
  /** Ended while the credential is renewed. A start asks for it when the page's session is missing. */
  async cutRenewal() {
    await signIn()
    for (const what of ['before', 'after']) for (const path of ['/oauth/token', '/api/app/session']) {
      await sleep(1000); await noCookies(); await held(path, `hold=${what}`)
      await open().catch(() => {}); await sleep(3000); kill(); await held(path, 'hold=no'); await again()
      note('renewal cut off', { path, what, who: await who(), at: await at() })
    }
  },
  /** The page's session ends, the device's does not. */
  async renewal() {
    await signIn(); await now().send('Network.clearBrowserCookies'); await sleep(300)
    await run(() => { window.__mark = 1 }); await press('Inbox|Recent|Search'); await sleep(5000)
    note('renewed under the page', { same: await run(() => window.__mark === 1), who: await who(), at: await at() })
  },
  /** Signed out on the server: the page asks for a sign-in, and what is stored stays. */
  async revoked() {
    await signIn(); await sleep(1000); await run(() => localStorage.setItem('pb.left-behind', 'x')); endSessions(); await sleep(500)
    await press('Inbox'); await sleep(9000); shot('app-revoked'); note('ended on the server', { at: await at(), who: await who(), text: await words(), kept: (await kept()).includes('pb.left-behind') })
    await signIn(); note('signed in again', { who: await who(), kept: (await kept()).includes('pb.left-behind') })
  },
  /** Signing out without a network, ended at once, and told to the server when there is one. */
  async offlineOut() {
    await signIn(); await run(() => localStorage.setItem('pb.left-behind', 'x')); await open('/me'); away(true); await sleep(1500)
    await press('Sign out|退出登录'); await sleep(6000); await join(); shot('app-out-offline')
    note('signed out without a network', { at: await at(), kept: await kept(), cookies: (await cookies()).map((c) => c.name), step: step() })
    kill(); away(false); await sleep(1000); const seen = await direct('/api/check/count?path=/oauth/revoke'); await open(); await sleep(4000)
    note('with a network again', { told: (await direct('/api/check/count?path=/oauth/revoke')) - seen, who: await who(), at: await at() })
  },
  async cutOut() {
    for (const wait of [0, 100, 300, 800, 2000]) {
      await signIn(); await run(() => localStorage.setItem('pb.left-behind', 'x')); await sleep(5500); await open('/me'); await press('Sign out|退出登录').catch(() => {}); await sleep(wait); kill()
      await sleep(1000); await open(); await sleep(6000); note('sign-out cut off', { wait, who: await who(), at: await at(), kept: (await kept()).includes('pb.left-behind'), step: step() })
      if ((await who()) !== null) await before.out()
    }
  },
  /** A sign-in and a start without a network. */
  async offlineStart() {
    await signIn(); kill(); away(true); await sleep(1500); await open(); await sleep(5000); shot('app-start-offline'); note('started without a network', { at: await at(), text: await words() })
    away(false); await sleep(12_000); note('network back', { who: await who(), at: await at() })
  },
  /** A server that has no sign-in for apps: the page signs in by itself, as before. */
  async older() {
    await signedOut(); await held('/api/app/signin', 'status=404'); await open('/login'); await signIn()
    note('older server', { who: await who(), file: file(), cookies: (await cookies()).map((c) => c.name) }); await again(); note('after another start', { who: await who() })
    await before.out(); await open('/login'); await press('with Company'); await sleep(3000); shot('app-older-company'); note('its provider', { front: front(), text: await words() })
    await held('/api/app/signin', 'status=0')
  },
  /** With no browser on the phone, or with one that has no Custom Tabs. BROWSER: the package to take away. */
  async none() {
    await signedOut(); sh(`pm disable-user ${process.env.BROWSER}`); await sleep(1500)
    try { await press('with Company'); await sleep(3000); shot('app-no-browser'); note('no browser', { front: front(), at: await at(), text: await words() }) } finally { sh(`pm enable ${process.env.BROWSER}`) }
    await signIn(); note('by password', { who: await who() })
  },
  /** What a page's script can do with the ways that are there for the sign-in. */
  async forged() {
    const call = (name, payload) => run(`() => new Promise((r) => { const id = 9e6 + Math.floor(Math.random() * 1e6), p = window.petalbookNative, old = p.onmessage; p.onmessage = (e) => { const m = JSON.parse(e.data); if (m.id === id) { p.onmessage = old; r(m.code ? 'refused: ' + m.code : 'answered: ' + JSON.stringify(m.result)) } else old?.(e) }; p.postMessage(JSON.stringify({ id, name: ${JSON.stringify(name)}, payload: ${JSON.stringify(payload ?? {})} })) })`)
    const get = (method, path, headers = {}, body) => run(`() => new Promise((r) => { const x = new XMLHttpRequest(); x.open(${JSON.stringify(method)}, ${JSON.stringify(path)}); x.setRequestHeader('Content-Type', 'application/json'); for (const [k, v] of Object.entries(${JSON.stringify(headers)})) x.setRequestHeader(k, v); x.onload = () => r(x.status + ' ' + x.responseText.slice(0, 80)); x.onerror = () => r('refused'); x.send(${JSON.stringify(body ?? null)}) })`)
    const text = JSON.stringify({ identifier: 'x', password: 'y' })
    await signIn(); note('signed in, none open', { body: await call('request.body', { text }), session: await get('POST', '/api/app/session'), token: await get('POST', '/oauth/token'), slashes: await get('POST', '//api//app/signin'), upper: await get('POST', '/API/app/signin') })
    await before.out(); await open('/login'); await call('account.signIn', {})
    const id = JSON.parse((await call('request.body', { text })).replace('answered: ', ''))
    note('open', {
      id: typeof id, write: await get('POST', '/api/spaces', { 'PetalBook-Body': id }, '{"name":"real"}'), put: await get('PUT', '/api/login', { 'PetalBook-Body': id }, '{}'),
      madeUp: await get('POST', '/api/login', { 'PetalBook-Body': '999' }, text), app: await get('POST', '/api/app/signin/finish', { 'PetalBook-Body': id }), secret: await get('GET', '/api/session', { 'PetalBook-Signin': 'pbs_forged' }),
      large: await call('request.body', { text: 'x'.repeat(40_000) }), used: await get('POST', '/api/login', { 'PetalBook-Body': id }, '{}'), twice: await get('POST', '/api/login', { 'PetalBook-Body': id }, '{}'),
    })
    note('frame', { calls: await run(() => new Promise((r) => { const f = document.createElement('iframe'); f.srcdoc = '<p>x'; f.onload = () => { r(typeof f.contentWindow.petalbookNative); f.remove() }; document.body.append(f) })) })
  },
  /** An app from before this sign-in, with a session and a text that was not sent, is replaced by this one: OLD and NEW are the two builds. */
  async update() {
    const place = JSON.parse(readFileSync(process.env.PLACE)), path = `/s/${place.space}/p/${place.page}`, mark = 'heron' + (Date.now() % 1e5)
    sh(`pm uninstall ${APP} || true`); adb('install', process.env.OLD); sh(`cmd locale set-app-locales ${APP} --locales en-US 2>/dev/null || true`); await signIn(); note('before', { who: await who(), file: file() })
    await open(path); await now().until('the editor', () => !!document.querySelector('.ProseMirror[contenteditable=true]')); await server('drafts?hold=yes'); await run(() => document.querySelector('.ProseMirror').focus()); await type(mark); await sleep(7000)
    note('typed', { page: await run(`() => document.body.innerText.includes('${mark}')`), kept: await kept() })
    adb('install', '-r', process.env.NEW); sh(`pm set-app-links --package ${APP} 1 all 2>/dev/null || true`)
    // Android opens an app again by itself that it has ended for the update.
    await sleep(8000); await open(path); await now().until('the editor', () => !!document.querySelector('.ProseMirror')); await sleep(4000); shot('app-update')
    note('updated', { who: await who(), at: await at(), page: await run(`() => document.body.innerText.includes('${mark}')`), file: file(), app: await run(() => window.petalbookShell.calls?.includes('account.signIn') ?? null) })
    endSessions(); await press('Show or hide the sidebar').catch(() => {}); await open(path); await sleep(6000); note('session ended', { at: await at(), who: await who(), kept: await kept() })
    await signIn(); await open(path); await sleep(6000); note('signed in to the app', { who: await who(), file: file(), page: await run(`() => document.body.innerText.includes('${mark}')`) })
    await server('drafts?hold=no'); await open(path); await sleep(20_000)
    note('sent', { server: await run(`async () => JSON.stringify(await (await fetch('/api/spaces/${place.space}/pages/${place.page}')).json()).includes('${mark}')`) })
  },
  /** Both a session of the page's own and the app's credential, of two people: the page's goes on, and a sign-out ends both. */
  async both() {
    await signIn(); as('bob'); const { bob } = JSON.parse(readFileSync(process.env.ACCOUNTS))
    // Of the server itself, as a build from before had it.
    const said = await fetch(`http://127.0.0.1:${process.env.DATA_PORT}/api/login`, { method: 'POST', headers: { 'content-type': 'application/json', origin: HOST }, body: JSON.stringify({ identifier: 'bob', password: bob.password }) })
    const [name, value] = (said.headers.get('set-cookie') ?? '').split(';')[0].split('=')
    if (!value) throw new Error('no second session')
    await now().send('Network.setCookie', { url: HOST, name, value, path: '/', secure: true, httpOnly: true, sameSite: 'Lax', expires: Date.now() / 1000 + 86400 }); await sleep(1500); await again()
    note('both', { who: await who(), file: file() }); await again(); note('another start', { who: await who() })
    const seen = [await direct('/api/check/count?path=/oauth/revoke'), await direct('/api/check/count?path=/api/logout')]; await before.out(); await sleep(2500)
    note('signed out', { revoked: (await direct('/api/check/count?path=/oauth/revoke')) - seen[0], loggedOut: (await direct('/api/check/count?path=/api/logout')) - seen[1] }); as('ann')
  },
}
for (const name of process.argv.slice(2)) try { await checks[name]() } catch (e) { note(name, { failed: e.message, text: await words().catch(() => null), front: front() }); shot(`failed-${name}`); break }
process.exit(0)
