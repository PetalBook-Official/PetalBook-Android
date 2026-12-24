// Signing in and out, against PetalBook's own server on this computer (docs/checks.md): signin.mjs <check>…
// ACCOUNTS: a JSON file {name: {email, password}} of made-up accounts there. MAIL: a file with a line of JSON {to, code} for each mail
// that the server sent, which goes nowhere. PLACE: {space, page} that both accounts may write in. PERSON: whose account. Nothing of either file is printed.
import { readFileSync } from 'node:fs'
import { adb, APP, note, page, sh, shot, sleep, start, stop } from './lib.mjs'

const port = process.env.SERVER_PORT ?? 21500
const accounts = JSON.parse(readFileSync(process.env.ACCOUNTS, 'utf8'))
let { email, password } = accounts[process.env.PERSON ?? 'ann']
const as = (name) => ({ email, password } = accounts[name])
const place = process.env.PLACE ? JSON.parse(readFileSync(process.env.PLACE, 'utf8')) : null
const mails = () => { try { return readFileSync(process.env.MAIL, 'utf8').trim().split('\n').map((l) => JSON.parse(l)).filter((m) => m.to === email) } catch { return [] } }
let p
const open = async (at) => { p?.close(); stop(); start(at); await sleep(1500); p = await page(); await p.until('the interface', () => !!window.petalbookShell && document.querySelector('#root')?.childElementCount > 0); await sleep(1500) }
/** Presses what can be pressed and has this name, with a finger. */
const press = async (name, ms = 20_000) => {
  const at = await p.until(name, `() => { const e = [...document.querySelectorAll('button,a,[role=menuitem],[role=button]')].filter((e) => e.getClientRects().length && !e.disabled && new RegExp(${JSON.stringify(name)}, 'i').test((e.getAttribute('aria-label') ?? '') + '|' + e.textContent)).at(-1); if (!e) return null; e.scrollIntoView({ block: 'center' }); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2] }`, ms)
  await p.tap(...at); await sleep(700)
}
const type = async (text) => { sh(`input text '${text}'`); await sleep(500) }
const field = async (selector) => { await p.until(selector, `() => { const e = document.querySelector(${JSON.stringify(selector)}); e?.focus(); return !!e }`); await p.run(`() => { document.activeElement.select?.() }`); sh('input keyevent 67'); await sleep(300) }
const words = () => p.run(() => document.body.innerText.replace(/\s+/g, ' ').slice(0, 400))
const session = () => p.run(async () => { const s = await (await fetch('/api/session')).json(); return { user: !!s.user, why: s.endedReason } })
const kept = () => p.run(() => Object.keys(localStorage).map((k) => k.replace(/\/.*/, '/…')).sort())
const cookies = async () => (await p.send('Network.getAllCookies')).cookies.map(({ name, httpOnly, secure, sameSite, domain, path, expires }) => ({ name, httpOnly, secure, sameSite, ownHostOnly: !domain.startsWith('.'), path, days: Math.round((expires - Date.now() / 1000) / 86400) }))
const step = () => sh(`run-as ${APP} cat shared_prefs/sign-in.xml 2>/dev/null || true`).match(/>(\w+)<\/string>/)?.[1] ?? 'none'
const server = (what) => p.run(`() => fetch('/api/check/${what}').then((r) => r.status)`)
const away = (on) => { sh(`cmd connectivity airplane-mode ${on ? 'enable' : 'disable'}`); adb('reverse', ...(on ? ['--remove', `tcp:${port}`] : [`tcp:${port}`, `tcp:${port}`])) }

const signIn = async (at = '/login') => {
  await open(at)
  await field('input[type=email], input[name=username], input[autocomplete*=username]'); await type(email); await press('^\\|?Continue')
  await press('password'); await field('input[type=password]'); await type(password)
  sh('input keyevent 66')
  await p.until('home', () => location.pathname !== '/login')
}

const checks = {
  async fresh() { sh(`pm clear ${APP}`); sh(`cmd locale set-app-locales ${APP} --locales en-US || true`); await open(); shot('signin-first'); note('first', { at: await p.run(() => location.pathname), text: await words() }) },
  async offline() {
    await open('/login'); await field('input'); await type(email); away(true); await sleep(1500); await press('^\\|?Continue'); await sleep(6000)
    shot('signin-offline'); note('no network', { text: await words() }); away(false); await sleep(8000); note('network back', { text: await words() })
  },
  async wrong() {
    await open('/login'); await field('input'); await type(email); await press('^\\|?Continue'); await press('password')
    for (let i = 0; i < 12; i++) {
      await field('input[type=password]'); await type('wrong-' + i); sh('input keyevent 66'); await sleep(2500)
      const text = await p.run(() => [...document.querySelectorAll('[role=alert],[aria-live]')].map((e) => e.innerText).filter(Boolean).join(' / '))
      note('wrong password', { i, text }); if (i === 0) shot('signin-wrong')
      if (/minute|second|too many|wait/i.test(text)) { shot('signin-limited'); break }
    }
  },
  async code() {
    const before = mails().length
    await open('/login'); await field('input'); await type(email); await press('^\\|?Continue')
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
      await signIn(); sh(`run-as ${APP} kill -9 $(pidof ${APP})`); await sleep(1500); await open(); note('killed right after signing in', { i, ...(await session()) })
      if (i < 2) { await checks.out() }
    }
  },
  async out() {
    await open('/me'); await press('Sign out|Log out'); await sleep(1500)
    if (await p.run(() => !!document.querySelector('[role=alertdialog],[role=dialog]'))) { shot('signin-out-asks'); note('asks', { text: await words() }); await press('^\\|?(Sign out|Log out)') }
    await sleep(5000); p.close(); p = await page(); await p.until('sign-in', () => location.pathname === '/login')
    shot('signin-out'); note('signed out', { ...(await session()), step: step(), cookies: (await cookies()).map((c) => c.name), kept: await kept(), tab: await p.run(() => sessionStorage.length), entries: await p.run(() => history.length) })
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
export { adb, checks, cookies, kept, note, open, page, press, server, session, sh, shot, sleep, step, type, words }
if (process.argv[1].endsWith('signin.mjs')) {
  for (const name of process.argv.slice(2)) try { await checks[name]() } catch (e) { note(name, { failed: e.message }); shot(`failed-${name}`); break }
  process.exit(0)
}
