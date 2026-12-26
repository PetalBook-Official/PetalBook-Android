// Signing in and out, against PetalBook's own server on this computer (docs/checks.md): signin.mjs <check>…
// ACCOUNTS: a JSON file {name: {email, password}} of made-up accounts there. MAIL: a file with a line of JSON {to, code} for each mail
// that the server sent, which goes nowhere. PLACE: {space, page} that both accounts may write in. END_SESSIONS: a command that ends
// the sessions of `ann` there, given her password. PERSON: whose account. Nothing of either file is printed.
import { execFileSync } from 'node:child_process'
import { readFileSync } from 'node:fs'
import { adb, APP, note, page, sh, shot, sleep, start, stop } from './lib.mjs'

const port = process.env.SERVER_PORT ?? 21500
const accounts = JSON.parse(readFileSync(process.env.ACCOUNTS, 'utf8'))
let username = process.env.PERSON ?? 'ann'
let { email, password } = accounts[username]
const as = (name) => { username = name; ({ email, password } = accounts[name]) }
const place = process.env.PLACE ? JSON.parse(readFileSync(process.env.PLACE, 'utf8')) : null
const mails = () => { try { return readFileSync(process.env.MAIL, 'utf8').trim().split('\n').map((l) => JSON.parse(l)).filter((m) => m.to === email) } catch { return [] } }
let p
const open = async (at) => { p?.close(); stop(); start(at); await sleep(1500); p = await page(); await p.until('the interface', () => !!window.petalbookShell && document.querySelector('#root')?.childElementCount > 0); await sleep(1500) }
/** The page of a window that the app has opened by itself. */
const join = async () => { p?.close(); p = await page() }
/** Presses what can be pressed and has this name, with a finger. */
const press = async (name, ms = 20_000) => {
  const at = await p.until(name, `() => { const e = [...document.querySelectorAll('button,a,[role=menuitem],[role=button]')].filter((e) => e.getClientRects().length && !e.disabled && new RegExp(${JSON.stringify(name)}, 'i').test((e.getAttribute('aria-label') ?? '') + '|' + e.textContent)).at(-1); if (!e) return null; e.scrollIntoView({ block: 'center' }); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2] }`, ms)
  await p.tap(...at); await sleep(700)
}
/** Not by `input text`: a slow emulator loses letters of it. */
const type = async (text) => {
  await p.send('Input.insertText', { text }); await sleep(700)
  // A page that has just opened may draw the field anew.
  if (await p.run(() => document.activeElement.tagName === 'INPUT' ? document.activeElement.value === '' : document.activeElement === document.body)) { await p.run(() => document.querySelector('input:not([type=hidden])')?.focus()); await p.send('Input.insertText', { text }); await sleep(700) }
}
const field = async (selector) => { await p.until(selector, `() => { const e = document.querySelector(${JSON.stringify(selector)}); e?.focus(); return !!e }`); await p.run(() => document.activeElement.select?.()) }
/** The page has either asked for the password at once, or first offers a code by email. */
const usePassword = async () => { await p.until('the next step', `() => !!document.querySelector('input[type=password]') || [...document.querySelectorAll('button,a')].some((e) => /Use a password|使用密码|用密码/i.test(e.textContent))`); if (!(await p.run(() => !!document.querySelector('input[type=password]')))) await press('Use a password|使用密码|用密码') }
/** Of a page that may be gone: signing out replaces it. */
const ifThere = async (f) => Promise.race([p.run(f), sleep(2500).then(() => null)])
const words = async () => p.run(() => document.body.innerText.replace(/\s+/g, ' ').slice(0, 400))
const session = () => p.run(async () => { const s = await (await fetch('/api/session')).json(); return { user: !!s.user, client: s.client, why: s.endedReason } })
const kept = () => p.run(() => Object.keys(localStorage).map((k) => k.replace(/\/.*/, '/…')).sort())
const cookies = async () => (await p.send('Network.getAllCookies')).cookies.map(({ name, httpOnly, secure, sameSite, domain, path, expires }) => ({ name, httpOnly, secure, sameSite, ownHostOnly: !domain.startsWith('.'), path, days: Math.round((expires - Date.now() / 1000) / 86400) }))
/** How often this device has been cleared. */
const clearings = () => Number(sh(`run-as ${APP} cat shared_prefs/sign-in.xml 2>/dev/null || true`).match(/"count" value="(\d+)"/)?.[1] ?? 0)
const step = () => sh(`run-as ${APP} cat shared_prefs/sign-in.xml 2>/dev/null || true`).match(/"signing-out">(\w+)</)?.[1] ?? 'none'
/** Whether the app was told that what the page keeps of the server's answers is gone. */
const swept = () => /name="sweeps" value="false"/.test(sh(`run-as ${APP} cat shared_prefs/sign-in.xml 2>/dev/null || true`))
const endSessions = () => execFileSync('sh', ['-c', process.env.END_SESSIONS], { input: password + '\n', stdio: 'pipe' })
const server = (what) => p.run(`() => fetch('/api/check/${what}').then((r) => r.status)`)
/** Without a word to the app. Android 11 does not let the app's own user do it. */
const kill = () => sh(`p=$(pidof ${APP}) || exit 0; run-as ${APP} kill -9 $p 2>/dev/null || su 0 kill -9 $p`)
const away = (on) => { sh(`cmd connectivity airplane-mode ${on ? 'enable' : 'disable'}`); adb('reverse', ...(on ? ['--remove', `tcp:${port}`] : [`tcp:${port}`, `tcp:${port}`])) }

/** Who it is and their password, up to the last key. The page knows whoever was here last, and asks them for the password at once. */
const enter = async () => {
  const known = await p.until('the first step', () => { const t = document.body.innerText; return document.querySelector('input[type=password]') ? t : document.querySelector('input') ? ' ' : null })
  if (known !== ' ' && !known.includes(email)) await press('Use another account')
  if (known === ' ' || !known.includes(email)) { await field('input[type=email], input[name=username], input[autocomplete*=username]'); await type(username); await press('^\\|?(Continue|继续)') }
  await usePassword(); await field('input[type=password]'); await type(password)
  // A key that comes as the keyboard does is lost.
  await sleep(1500)
}
const submit = () => press('^\\|?(Sign in|登录)$')
const signIn = async () => {
  await open('/login')
  if ((await session()).user) { await checks.out(); await open('/login') }
  await enter()
  await submit()
  const before = clearings()
  await p.until('home', () => location.pathname !== '/login')
  await sleep(1500)
  const { user, client } = await session()
  if (!user || client === 'signin') { await sleep(3000); throw new Error(`not signed in: ${await words()}`) }
  await noTour()
  if (clearings() !== before) throw new Error('cleared by a sign-in')
}
/** The web shows a new account around: once, and not here. */
const noTour = async () => {
  await sleep(2500)
  if (await p.run(() => /Step 1 of|第 1 步/.test(document.body.innerText))) { await press('^\\|?(Skip|跳过)'); await sleep(1500) }
  if (await p.run(offers)) { await press('^\\|?(Continue|继续)$'); await sleep(1500) }
}
/** The sheet that offers once to keep the personal space here. It is a dialog too, and no question about a sign-out. */
const offers = () => [...document.querySelectorAll('[role=dialog]')].some((d) => /Keep your pages at hand|离线时也能使用/.test(d.innerText))

const checks = {
  async fresh() { sh(`pm clear ${APP}`); sh(`cmd locale set-app-locales ${APP} --locales en-US 2>/dev/null || true`); await open(); shot('signin-first'); note('first', { at: await p.run(() => location.pathname), text: await words() }) },
  async offline() {
    await open('/login'); await field('input'); await type(email); away(true); await sleep(1500); await press('^\\|?(Continue|继续)'); await sleep(6000)
    shot('signin-offline'); note('no network', { text: await words() }); away(false); await sleep(8000); note('network back', { text: await words() })
  },
  async wrong() {
    await open('/login'); await field('input'); await type(username); await press('^\\|?(Continue|继续)'); await usePassword()
    for (let i = 0; i < 12; i++) {
      await field('input[type=password]'); await type('wrong-' + i); sh('input keyevent 66'); await sleep(2500)
      const text = await p.run(() => [...document.querySelectorAll('[role=alert],[aria-live]')].map((e) => e.innerText).filter(Boolean).join(' / '))
      note('wrong password', { i, text }); if (i === 0) shot('signin-wrong')
      if (/minute|second|too many|wait/i.test(text)) { shot('signin-limited'); break }
    }
  },
  async code() {
    const before = mails().length
    await open('/login'); await field('input'); await type(email); await press('^\\|?(Continue|继续)')
    for (let i = 0; i < 40 && mails().length === before; i++) await sleep(500)
    shot('signin-code'); note('code step', { mailed: mails().length > before, text: await words() })
    await p.until('the field for the code', () => !!document.querySelector('input[autocomplete=one-time-code], input[inputmode=numeric]'))
    await field('input[autocomplete=one-time-code], input[inputmode=numeric]'); await type(mails().at(-1).code); sh('input keyevent 66'); await sleep(4000)
    shot('signin-code-done'); note('after the code', { at: await p.run(() => location.pathname), text: await words() })
  },
  async password() { await signIn(); await sleep(3000); shot('signin-home'); note('signed in', { at: await p.run(() => location.pathname), ...(await session()) }) },
  async cookie() { await open(); note('cookie', { page: await p.run(() => document.cookie), all: await cookies() }) },
  /** Ended without a word as soon as the page knows that it is signed in. */
  async killed() {
    for (let i = 0; i < 3; i++) {
      await signIn(); kill(); await sleep(1500); await open(); note('killed right after signing in', { i, ...(await session()) })
      if (i < 2) { await checks.out() }
    }
  },
  /** "Keep on this device", and the app ended before the page has done its part; then no network. PLACE. Nothing of the person is shown, and the text is there. */
  async keptCut() {
    const answers = () => p.run(async () => {
      let n = 0
      for (const { name } of await indexedDB.databases()) {
        const db = await new Promise((ok, no) => { const asked = indexedDB.open(name); asked.onsuccess = () => ok(asked.result); asked.onerror = () => no(asked.error) })
        for (const table of db.objectStoreNames) n += await new Promise((ok) => { const asked = db.transaction(table).objectStore(table).count(); asked.onsuccess = () => ok(asked.result) })
        db.close()
      }
      return n
    })
    for (const wait of [0, 150, 400]) {
      await signIn(); await open(`/s/${place.space}/p/${place.page}`); await sleep(4000)
      await p.run(() => localStorage.setItem('pb.draft.check/kept/words', 'no server has this')); await sleep(9000)
      const before = await answers(); await p.run(() => window.petalbookShell.call('account.signOut', { keep: true, changes: 'discard' })); await sleep(wait); kill()
      const cut = step(); away(true); await sleep(1500); const seen = []
      for (let n = 0; n < 2; n++) { await open(); await sleep(1500); seen.push({ at: await p.run(() => location.pathname), swept: swept(), answers: await answers(), text: await p.run(() => localStorage.getItem('pb.draft.check/kept/words')), words: (await words()).slice(0, 80) }) }
      away(false); await sleep(4000); note('kept, cut off', { wait, cut, before, seen, isRight: before > 0 && seen.every((s) => s.swept && s.answers === 0 && s.text === 'no server has this') })
    }
  },
<<<<<<< HEAD
=======
  /** `ann` signs out and `bob` signs in at once; the app is opened, ended soon after, and started twice without a network: his pages, none of hers, and the text that she kept. */
  async nextAway() {
    const seen = () => p.run(async () => {
      const keys = []
      for (const { name } of await indexedDB.databases()) {
        const db = await new Promise((ok, no) => { const asked = indexedDB.open(name); asked.onsuccess = () => ok(asked.result); asked.onerror = () => no(asked.error) })
        for (const table of db.objectStoreNames) keys.push(...await new Promise((ok) => { const asked = db.transaction(table).objectStore(table).getAllKeys(); asked.onsuccess = () => ok(asked.result) }))
        db.close()
      }
      return { at: location.pathname, mark: localStorage.getItem('pb.signedIn'), whose: [...new Set(keys.map((k) => String(k).split('|')[0]))], text: localStorage.getItem('pb.draft.check/next/words'), words: document.body.innerText.replace(/\s+/g, ' ').slice(0, 120) }
    })
    const id = () => p.run(async () => (await (await fetch('/api/session')).json()).user?.id)
    for (const keep of [true, null, false]) {
      as('ann'); await signIn(); const ann = await id(); await sleep(6000)
      await p.run(() => localStorage.setItem('pb.draft.check/next/words', '{"v":0}')); await sleep(6000)
      await p.run((keep) => window.petalbookShell.call('account.signOut', { ...(keep === null ? {} : { keep }), changes: 'discard' }), keep); await sleep(8000)
      as('bob'); await signIn(); const bob = await id(); await open(); await sleep(12_000)
      const at = step(); kill(); away(true); await sleep(1500); const starts = []
      for (let n = 0; n < 2; n++) { await open(); await sleep(2500); starts.push(await seen()) }
      shot(`signin-next-${keep}`); away(false); await sleep(4000)
      note('the next one, without a network', { keep, step: at, ann, bob, starts, isRight: ann !== bob && starts.every((s) => s.mark === bob && s.whose.join() === bob && !/cannot be reached/.test(s.words) && s.text === (keep === false ? null : '{"v":0}')) })
    }
    as('ann')
  },
>>>>>>> fix/second-person
  async out() {
    await open('/me'); await press('Sign out|Log out|退出登录'); await sleep(1500)
    if (await ifThere(() => /Step 1 of|第 1 步/.test(document.body.innerText)) || await ifThere(offers)) { await noTour(); await press('Sign out|Log out|退出登录'); await sleep(1500) }
    if (await ifThere(() => location.pathname !== '/login' && !!document.querySelector('[role=alertdialog],[role=dialog]'))) { shot('signin-out-asks'); note('asks', { text: await words() }); await press('^\\|?(Keep on this device|留在此设备|Sign out|Log out|退出登录)$') }
    await sleep(5000); p.close(); p = await page(); await p.until('sign-in', () => location.pathname === '/login')
    shot('signin-out'); note('signed out', { ...(await session()), step: step(), cookies: (await cookies()).map((c) => c.name), kept: await kept(), tab: await p.run(() => sessionStorage.length), entries: await p.run(() => history.length) })
  },
  /** The web asks before a sign-out where text would be lost: here the server takes none, and the page's store is full. Cancelled, nothing goes. */
  async cancel() {
    await signIn(); sh('wm user-rotation lock 1'); await sleep(4000); await open(`/s/${place.space}/p/${place.page}`)
    await p.until('the editor', () => !!document.querySelector('.ProseMirror[contenteditable=true]')); await server('drafts?hold=yes')
    await p.run(() => { for (let n = 1e6; n >= 1; n = Math.floor(n / 2)) try { for (let i = 0; ; i++) localStorage.setItem(`fill.${n}.${i}`, 'x'.repeat(n)) } catch {} })
    await p.run(() => document.querySelector('.ProseMirror').focus()); await type('giraffe'); await sleep(6000)
    const names = async () => (await kept()).filter((k) => !k.startsWith('fill')), before = JSON.stringify(await names())
    await press('Show or hide the sidebar'); await press('Account menu'); await press('Sign out|Log out|退出登录'); await sleep(1500); shot('signin-cancel')
    const asks = await p.until('the question', () => document.querySelector('[role=alertdialog]')?.innerText)
    await press('^\\|?(Cancel|Stay|Keep)'); await sleep(8000)
    note('cancelled', { asks, ...(await session()), step: step(), same: JSON.stringify(await names()) === before, text: await p.run(() => document.body.innerText.includes('giraffe')) })
    await server('drafts?hold=no'); await p.run(() => { for (const k of Object.keys(localStorage)) if (k.startsWith('fill')) localStorage.removeItem(k) }); await sleep(3000)
    sh('wm user-rotation lock 0')
  },
  /** The app is ended while the server has the request, before it is heard of (`before`) or after it was done (`after`). */
  async cut() {
    for (const hold of ['before', 'after']) for (const wait of [300, 26_000]) {
      await signIn(); await p.run(() => localStorage.setItem('pb.left-behind', 'x')); await sleep(6000); await open('/me'); await server(`logout?hold=${hold}`)
      await press('Sign out|Log out|退出登录'); await sleep(wait)
      const at = step()
      kill(); await sleep(1500)
      const seen = step(); await open(); await sleep(9000); p.close(); p = await page()
      note('cut off', { hold, wait, at, seen, then: step(), ...(await session()), kept: await kept(), cookies: (await cookies()).length })
      await server('logout?hold=no'); if ((await session()).user) await checks.out()
    }
  },
  /** Ended in the middle of clearing, at several moments after the press. */
  async clearing() {
    for (const wait of [0, 150, 400, 900, 2000]) {
      await signIn(); await p.run(() => localStorage.setItem('pb.left-behind', 'x')); await sleep(6000); await open('/me')
      await press('Sign out|Log out|退出登录').catch(() => {}); await sleep(wait); const at = step()
      kill(); await sleep(1000); const seen = step()
      await open(); await sleep(6000); p.close(); p = await page()
      note('ended while clearing', { wait, at, seen, then: step(), ...(await session()), kept: await kept(), cookies: (await cookies()).length })
      if ((await session()).user) await checks.out()
    }
  },
  /** An account that signs out on another device: the session ends on the server, and what is here stays. */
  async ended() {
    // What a sign-out before has cleared is on the disk after 30 s.
    await signIn(); await sleep(32_000); await p.run(() => localStorage.setItem('pb.left-behind', 'x'))
    endSessions()
    await press('Inbox'); await sleep(12_000); shot('signin-ended')
    note('ended on the server', { at: await p.run(() => location.pathname), text: await words(), ...(await session()), step: step(), kept: await kept() })
  },
  /** Left for the home screen as the sign-out goes on, ended by Android, and opened again: nothing that it had saved comes back. */
  async saved() {
    await signIn(); await open(`/s/${place.space}/p/${place.page}`); await sleep(2000); await open('/me')
    await press('Sign out|Log out|退出登录').catch(() => {}); sh('input keyevent 3'); await sleep(8000); sh(`am kill ${APP}`); await sleep(1500)
    const ended = sh(`pidof ${APP} || true`) === ''; start(); await sleep(4000); p.close(); p = await page(); await sleep(3000)
    note('opened from what was saved', { ended, at: await p.run(() => location.pathname), entries: await p.run(() => history.length), ...(await session()), step: step() })
  },
  /** The server has done it, but its answer is lost, and somebody else signs in at once: they stay signed in. */
  async other() {
    await signIn(); await p.run(() => localStorage.setItem('pb.left-behind', 'x')); await open('/me'); await server('logout?hold=after')
    await press('Sign out|Log out|退出登录'); await sleep(1000); await p.run(() => location.assign('/login')); await sleep(2500); p.close(); p = await page()
    as('bob'); await field('input'); await type(username); await press('^\\|?(Continue|继续)'); await usePassword(); await field('input[type=password]'); await type(password); sh('input keyevent 66')
    await sleep(9000); p.close(); p = await page(); await sleep(2000)
    note('somebody else meanwhile', { bob: await p.run(async () => (await (await fetch('/api/session')).json()).user?.username), at: await p.run(() => location.pathname), kept: await kept(), step: step() })
    await server('logout?hold=no'); await checks.out(); as('ann')
  },
  /** Requests to another address, redirects to one, and the other port. The proxy prints what reached elsewhere. */
  async elsewhere() {
    await signIn(); const host = new URL(await p.run(() => location.origin)).hostname
    const get = (u, o = {}) => p.run(`() => fetch(${JSON.stringify(u)}, ${JSON.stringify(o)}).then((r) => r.status, (e) => String(e))`)
    const picture = (u) => p.run(`() => new Promise((r) => { const i = new Image(); i.onload = () => r('loaded'); i.onerror = () => r('refused'); i.src = ${JSON.stringify(u)} })`)
    const to = (u) => `/api/check/redirect?to=${encodeURIComponent(u)}`
    note('elsewhere', {
      fetch: await get(`https://elsewhere.${host}/fetch`), redirected: await get(to(`https://elsewhere.${host}/redirected`), { method: 'POST', body: 'x' }),
      picture: await picture(`https://elsewhere.${host}/picture`), otherPort: await picture(`https://${host}:8443/port`), plain: await picture(`http://${host}/plain`),
      pictureRedirected: await picture(to(`https://${host}:8443/redirected-picture`)),
    })
  },
  /** The ways over another site: a step to one, and an answer that names one. */
  async ways() {
    await signIn(); const box = () => { sh('uiautomator dump /sdcard/ui.xml >/dev/null 2>&1'); return /does not support this way of signing in|此应用暂不支持这种登录方式/.test(sh('cat /sdcard/ui.xml')) }
    await p.touched(() => { location.assign('/api/auth/oidc/company/start') }); await sleep(4000); shot('signin-way'); note('provider', { told: box(), at: await p.run(() => location.pathname), front: /petalbook/.test(sh('dumpsys activity activities | grep ResumedActivity')) })
    sh('input keyevent 4'); await sleep(1500)
    await p.touched(() => { fetch('/api/account/links/github/start', { method: 'POST' }).catch(() => {}).then(() => location.assign('https://elsewhere.example/authorize')) }); await sleep(2500)
    note('link an account', { told: box(), front: /petalbook/.test(sh('dumpsys activity activities | grep ResumedActivity')) }); sh('input keyevent 4')
  },
  /** An upload and the stream of events, which the web view sends itself. */
  async long() {
    await signIn()
    note('events', { got: await p.run(() => new Promise((r) => { const e = new EventSource('/api/drop/events'); e.onopen = () => { r('open'); e.close() }; setTimeout(r, 8000, 'nothing') })) })
    note('upload', await p.run(`async () => { const png = new Uint8Array(3_000_000); png.set([0x89,0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a]); const r = await fetch('/api/spaces/${place.space}/pages/${place.page}/assets?name=large.png', { method: 'POST', headers: { 'content-type': 'application/octet-stream' }, body: png }); return { status: r.status, body: (await r.text()).slice(0, 200) } }`))
  },
  /** Text of one account that never reached the server, and another account on the same phone, in the same space and page. */
  async two() {
    const at = `/s/${place.space}/p/${place.page}`, mark = 'zebra' + Date.now() % 1e5, noted = 'walrus' + Date.now() % 1e5
    const onServer = () => p.run(`async () => JSON.stringify(await (await fetch('/api/spaces/${place.space}/pages/${place.page}')).json()).includes('${mark}')`)
    const seen = (w) => p.run(`() => document.body.innerText.includes('${w}') || [...document.querySelectorAll('textarea,input')].some((e) => e.value.includes('${w}'))`)
    const notes = async () => { await open(`/s/${place.space}`); await sleep(2500); return seen(noted) }
    as('ann'); await signIn(); await open(`/s/${place.space}`)
    await field('[data-slot=home-quick-note] textarea'); await type(noted); await sleep(500)
    await open(at); await p.until('the editor', () => !!document.querySelector('.ProseMirror[contenteditable=true]')); await server('drafts?hold=yes')
    const spot = await p.run(() => { const r = document.querySelector('.ProseMirror > p').getBoundingClientRect(); return [r.x + 30, r.y + r.height / 2] })
    await p.tap(...spot); await sleep(1500); await type(mark); await sleep(4000)
    note('first, typed', { page: await seen(mark), kept: await kept() })
    await checks.out()
    as('bob'); await signIn(); await sleep(3000)
    const home = await seen(mark) || await seen(noted), note2 = await notes()
    await server('drafts?hold=no'); await open(at); await sleep(20_000); shot('two-second')
    note('second', { home, note: note2, page: await seen(mark), server: await onServer(), kept: await kept() })
    await checks.out()
    as('ann'); await signIn(); await server('drafts?hold=no'); const back = await notes(); shot('two-note'); await open(at); await sleep(6000); shot('two-first')
    note('first again', { note: back, page: await seen(mark) }); await sleep(12_000); note('first, sent', { server: await onServer() })
  },
}
const now = () => p
export { adb, as, away, checks, endSessions, enter, submit, field, join, kill, cookies, kept, noTour, note, now, open, page, press, server, session, sh, shot, signIn, sleep, step, type, words }
if (process.argv[1].endsWith('/signin.mjs')) {
  for (const name of process.argv.slice(2)) try { await checks[name]() } catch (e) { note(name, { failed: e.message, text: await ifThere(() => document.body?.innerText.replace(/\s+/g, ' ').slice(0, 300)).catch(() => null) }); shot(`failed-${name}`); break }
  process.exit(0)
}
