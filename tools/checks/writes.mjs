// What a person writes in the spaces that are kept on this device, against PetalBook's own server on this computer (docs/checks.md): writes.mjs <check>…,
// with what engine.mjs is given, and DATA, the address of that server itself (http://127.0.0.1:21510). The page's requests are made in its name, as its
// interface makes them; the system's window for files is pressed as a person would. The emulator's language is English.
import { execFileSync } from 'node:child_process'
import { randomUUID } from 'node:crypto'
import { mkdtempSync, readFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { strict as assert } from 'node:assert'
import { adb, APP, start } from './lib.mjs'
import { as, away, join, kill, note, noTour, now, open, press as touch, sh, shot, signIn as enters, sleep, step } from './signin.mjs'

const accounts = JSON.parse(readFileSync(process.env.ACCOUNTS, 'utf8'))
const { ann: { space } } = JSON.parse(readFileSync(process.env.PLACES, 'utf8'))
const until = async (what, f, ms = 60_000) => { const end = Date.now() + ms; for (;;) { const v = await f(); if (v) return v; if (Date.now() > end) throw new Error('waited for ' + what); await sleep(250) } }
const signIn = () => enters().catch(async () => { await sleep(61_000); await enters() })

// ---- The page
const run = (f, ...a) => now().run(f, ...a)
const call = (name, payload = {}) => run(async (name, payload) => { try { return { is: await petalbookShell.call(name, payload) } } catch (e) { return { code: e.code ?? String(e) } } }, name, payload)
/** Below the space, as the interface asks: reads with `fetch`, writes over the bridge. */
const ask = (method, at, body) => run(async (method, path, body) => {
  const headers = { Accept: 'application/json', 'Content-Type': 'application/json', 'PetalBook-Request': crypto.randomUUID().replaceAll('-', '').slice(0, 22) }
  if (method === 'GET') { const r = await fetch(path, { headers }), text = await r.text(); return { status: r.status, api: r.headers.get('petalbook-api'), body: text ? JSON.parse(text) : null } }
  try {
    const at = performance.now(), r = await petalbookShell.call('engine.request', { method, path, headers, body: body === null ? '' : JSON.stringify(body) })
    return { status: r.status, api: new Headers(r.headers).get('petalbook-api'), body: r.body ? JSON.parse(r.body) : null, ms: Math.round(performance.now() - at) }
  } catch (e) { return { code: e.code ?? String(e) } }
}, method, `/device/api/spaces/${space}${at}`, body ?? null)
const create = async (title, body) => { const r = await ask('POST', '/pages', { meta: { title }, body }); assert.equal(r.status, 201, JSON.stringify(r)); return r.body.id }
const save = async (id, body) => { const { body: { rev, meta } } = await ask('GET', `/pages/${id}`); return ask('PUT', `/pages/${id}`, { baseRev: rev, meta, body }) }
const copy = async () => (await call('copies.list')).is?.find((s) => s.space === space)
const isSent = () => until('all is sent', async () => (await copy())?.unsent === 0, 90_000)
const keep = async () => { if (!(await copy())) { const r = await call('copies.set', { space, keep: true }); assert.ok(!r.code, r.code) } await until('the copy', async () => (await copy())?.state === 'ok') }
const signedIn = () => run(async () => !!(await (await fetch('/api/session')).json()).user)
/** Signed in, with the space kept, whatever the check before left. */
const ready = async () => { away(false); await open(); if (!(await call('copies.list')).is || !(await signedIn().catch(() => true))) { await signIn(); await open() } await keep() }
/** A connection that is open already goes on for a few seconds. */
const goAway = async () => { away(true); await sleep(8000) }
const again = async () => { kill(); await sleep(800); await open() }

// ---- The server, as another device of hers
const DATA = process.env.DATA, origin = JSON.parse(readFileSync(path.join(import.meta.dirname, '../../server.json'), 'utf8')).origin
let cookie
const server = async (method, at, body) => {
  const send = (at, method, body) => fetch(DATA + at, { method, headers: { Origin: origin, Host: new URL(origin).host, 'Content-Type': 'application/json', 'PetalBook-Request': randomUUID().replaceAll('-', '').slice(0, 22), ...(cookie ? { Cookie: cookie } : {}) }, body: body && JSON.stringify(body) })
  if (!cookie) cookie = (await send('/api/login', 'POST', { identifier: 'ann', password: accounts.ann.password })).headers.getSetCookie().map((c) => c.split(';')[0]).join('; ')
  const r = await send(at, method, body), text = await r.text()
  return { status: r.status, body: text ? JSON.parse(text) : null }
}
const onServer = (id) => server('GET', `/api/spaces/${space}/pages/${id}`)
const pages = async () => { const { body } = await server('GET', `/api/spaces/${space}/pages?limit=200`); return body.items }
const titled = async (title) => (await pages()).filter((p) => p.title === title)

// ---- The device
const inApp = (c) => sh(`run-as ${APP} sh -c '${c}'`)
const files = () => Number(inApp('find no_backup/engine -mindepth 1 2>/dev/null | wc -l'))
const left = () => Number(inApp('find no_backup/engine-files/left -type f 2>/dev/null | wc -l'))
const wanted = () => /"wanted">(\w+)</.exec(sh(`run-as ${APP} cat shared_prefs/sign-in.xml`))?.[1] ?? 'none'
/** What the screen says, as the system's own reader finds it: [words, x, y] of each. */
const seen = () => { const all = sh('rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml 2>/dev/null || true'); return [...all.matchAll(/<node [^>]*>/g)].map(([n]) => { const [a, b, c, d] = /bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]/.exec(n).slice(1).map(Number); return [/ text="([^"]*)"/.exec(n)[1], (a + c) >> 1, (b + d) >> 1, / package="([^"]*)"/.exec(n)[1]] }).filter(([t]) => t) }
const press = async (words) => { const [, x, y] = await until(words, () => seen().find(([t]) => t.toLowerCase() === words.toLowerCase()), 30_000); sh(`input tap ${x} ${y}`); await sleep(500) }
const picker = () => until('the window for files', () => seen().find(([t, , , from]) => /documentsui/.test(from) && /\.zip$/.test(t))?.[0], 30_000)
const isPicking = () => seen().some(([, , , from]) => /documentsui/.test(from))
const archives = () => sh('ls /sdcard/Download 2>/dev/null || true').split('\n').filter((n) => n.endsWith('.zip'))
const forget = () => sh('rm -f /sdcard/Download/*.zip')
/** Every file in what was saved, with its text. */
const saved = () => {
  const to = mkdtempSync(path.join(tmpdir(), 'saved-')), all = {}
  try {
    for (const [n, name] of archives().entries()) {
      adb('pull', `/sdcard/Download/${name}`, path.join(to, `${n}.zip`))
      for (const at of execFileSync('unzip', ['-Z1', path.join(to, `${n}.zip`)], { encoding: 'utf8' }).trim().split('\n')) all[`${name}: ${at}`] = execFileSync('unzip', ['-p', path.join(to, `${n}.zip`), at], { encoding: 'utf8', maxBuffer: 1e8 })
    }
    return all
  } finally { rmSync(to, { recursive: true }) }
}
/** A sign-out that is not waited for: the page may be gone, or the system's window over it. */
const leaves = (changes, more) => { const said = call('account.signOut', { keep: false, changes, ...more }).then((r) => r.code ?? 'ok', () => 'gone'); return { said: (ms = 30_000) => Promise.race([said, sleep(ms).then(() => 'nothing yet')]) } }
const out = async () => { await sleep(4000); await join(); return { at: await run(() => location.pathname), signedIn: await signedIn().catch(() => null), files: files(), left: left(), step: step() } }
/** What the page does as the person says "delete": what they were shown is given up, and nothing else. */
const agree = async () => {
  const r = await run(async (at) => {
    const { seen } = await (await fetch(at)).json(), said = await petalbookShell.call('engine.request', { method: 'POST', path: at + '/seen', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ seen }) })
    return said.status
  }, `/device/api/copies/${space}/unsent`)
  assert.equal(r, 200)
}
/** "Sign out" in the interface. On a device that is new to the page a tour lies over it first, and takes the first touch. */
const asksToLeave = async () => {
  await open('/me'); const is = () => run(() => !!document.querySelector('[role=alertdialog],[role=dialog]') || location.pathname === '/login').catch(() => false)
  for (let n = 0; n < 3; n++) { await noTour().catch(() => {}); await touch('Sign out|Log out'); if (await until('a question', is, 12_000).catch(() => false)) return }
}
/** Signs out in the interface, and presses "delete" for each question that it asks. */
const pressed = async (name) => {
  const asked = [], dialog = () => run(() => document.querySelector('[role=alertdialog],[role=dialog]')?.innerText.replace(/\s+/g, ' ') ?? null).catch(() => null)
  await asksToLeave()
  for (let n = 1; n < 5; n++) {
    const at = await until('a question, or the sign-in', async () => { await sleep(700); await join().catch(() => {}); if (await run(() => location.pathname === '/login').catch(() => false)) return '/login'; const w = await dialog(); return w && w !== asked.at(-1) && w }, 45_000)
    if (at === '/login') break
    await sleep(800); shot(`${name}-${n}`); asked.push(at); await touch('^\\|?(Delete|Delete and sign out|Sign out)$')
  }
  return { asked, ...(await out()) }
}
const run2 = () => ` ${Date.now() % 100_000}`

const checks = {
  /** What the page may not do over the bridge, and what the engine says itself. */
  async refused() {
    await ready()
    const write = (more) => call('engine.request', { method: 'PUT', path: `/device/api/spaces/${space}/pages/x`, headers: {}, body: '{}', ...more })
    note('refused', {
      calls: await run(() => petalbookShell.calls.filter((c) => /engine|copies|export/.test(c))), read: await write({ method: 'GET' }), elsewhere: await write({ path: '/api/session' }),
      fetched: await run(async (path) => { const r = await fetch(path, { method: 'PUT', body: '{}' }); return [r.status, r.headers.get('petalbook-api')] }, `/device/api/spaces/${space}/pages/x`),
      unknown: (await write({})).is?.status, long: (await ask('POST', '/pages', { meta: { title: 'Too long' }, body: 'a'.repeat(9_000_000) })).status, longer: await write({ body: 'a'.repeat(17_000_000) }),
      frame: await run(async () => { const f = document.createElement('iframe'); f.srcdoc = '<p>x'; document.body.append(f); await new Promise((r) => { f.onload = r }); const has = [!!f.contentWindow.petalbookShell, !!f.contentWindow.petalbookNative]; f.remove(); return has }),
    })
  },
  /** Written, moved and deleted without a network, the app ended, and then each once on the server. */
  async offline() {
    await ready(); const n = run2()
    const changed = await create('To change' + n, 'before\n'), moved = await create('To move' + n, 'x\n'), deleted = await create('To delete' + n, 'x\n'); await isSent()
    await goAway()
    assert.equal((await save(changed, 'after, without a network\n')).status, 200)
    const made = await create('Made' + n, 'new\n')
    for (const r of [await ask('POST', '/folders', { path: 'Far' + n }), await ask('POST', `/pages/${moved}/move`, { folder: 'Far' + n }), await ask('DELETE', `/pages/${deleted}`)]) assert.ok(r.status < 300, JSON.stringify(r))
    await again()
    assert.match((await ask('GET', `/pages/${changed}`)).body.body, /after, without/); assert.equal((await ask('GET', `/pages/${made}`)).status, 200)
    assert.match((await ask('GET', `/pages/${moved}`)).body.path, new RegExp(`^Far${n}/`)); assert.equal((await ask('GET', `/pages/${deleted}`)).status, 404)
    const { unsent } = await copy(); away(false); await isSent()
    const count = {}; for (const t of ['To change', 'Made', 'To move', 'To delete']) count[t] = (await titled(t + n)).length
    assert.deepEqual(count, { 'To change': 1, Made: 1, 'To move': 1, 'To delete': 0 })
    assert.match((await onServer(changed)).body.body, /after, without/); assert.match((await onServer(moved)).body.path, new RegExp(`^Far${n}/`))
    note('without a network', { unsent, onServer: count })
  },
  /** Typed in the interface itself, without a network. */
  async typed() {
    await ready(); const id = await create('Typed' + run2(), 'before\n'); await isSent(); await goAway()
    await run((path) => { history.pushState({}, '', path); dispatchEvent(new PopStateEvent('popstate')) }, `/s/${space}/p/${id}`)
    const find = () => run(() => { const e = [...document.querySelectorAll('[contenteditable=true]')].find((e) => e.textContent.includes('before')); if (!e) return null; const r = [...e.querySelectorAll('*')].find((c) => c.textContent === 'before').getBoundingClientRect(); return [(r.left + 60) * devicePixelRatio, (r.top + r.height / 2) * devicePixelRatio] })
    await until('the text', find, 20_000); await sleep(3000); const at = await find()
    sh(`input tap ${at.map(Math.round).join(' ')}`); await sleep(1500); sh('input keyevent KEYCODE_MOVE_END'); sh('input text typedbyhand'); await sleep(6000); shot('writes-typed')
    const here = (await ask('GET', `/pages/${id}`)).body.body, { unsent } = await copy(); await again(); away(false); await isSent()
    const there = (await onServer(id)).body.body; assert.match(there, /typedbyhand/); note('typed', { here, unsent, there })
  },
  /** Ended in a save, again and again: the new content or the old. */
  async ended() {
    await ready(); const id = await create('Cut off' + run2(), 'version 0\n'), seenAs = { answered: 0, there: 0, before: 0 }
    const text = (n) => `version ${n}\n${'grows. '.repeat(300_000)}\nend ${n}`
    for (let n = 1; n <= 22; n++) {
      await run(async (path, n) => { window.at = await (await fetch(path)).json(); window.text = `version ${n}\n${'grows. '.repeat(300_000)}\nend ${n}\n` }, `/device/api/spaces/${space}/pages/${id}`, n)
      let said; const wait = n <= 14 ? n * 40 : n * 130
      void run(async (path) => (await petalbookShell.call('engine.request', { method: 'PUT', path, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ baseRev: at.rev, meta: at.meta, body: text }) })).status, `/device/api/spaces/${space}/pages/${id}`).then((s) => { said = s }, () => {})
      await sleep(wait); kill(); const answered = said; await sleep(700); await open()
      const is = (await ask('GET', `/pages/${id}`)).body.body.trimEnd(), which = Number(/^version (\d+)/.exec(is)?.[1])
      assert.ok(which === 0 || is === text(which), `half a page: ${is.length}`); assert.ok(which >= n - 1 || !answered, `${which} after ${n}`)
      assert.ok(answered === undefined || answered === 200, `answered ${answered}`); if (answered) assert.equal(which, n, 'said to be saved, and is not')
      seenAs[answered ? 'answered' : which === n ? 'there' : 'before']++
    }
    await isSent(); note('ended in a save', { ...seenAs, onServer: (await onServer(id)).body.body.length })
  },
  /** The process stands still in the middle of a save, as Android does it to an app that is left. */
  async frozen() {
    await ready(); const id = await create('Frozen' + run2(), 'before\n'), all = []
    for (const wait of [30, 80, 150, 250, 400]) {
      const text = `frozen ${wait}\n${'stands. '.repeat(250_000)}`, said = save(id, text), pid = sh(`pidof ${APP}`)
      await sleep(wait); inApp(`kill -STOP ${pid}`); await sleep(6000); inApp(`kill -CONT ${pid}`)
      const { status, ms } = await said; assert.equal(status, 200); assert.equal((await ask('GET', `/pages/${id}`)).body.body.trimEnd(), text.trimEnd()); all.push(ms)
    }
    await again(); assert.match((await ask('GET', `/pages/${id}`)).body.body, /^frozen 400/); await isSent(); note('frozen in a save', { ms: all })
  },
  /** One line changed here and there: both are kept. */
  async both() {
    await ready(); const title = 'Both sides' + run2(), id = await create(title, 'one\n\nthe line\n\nthree\n'); await isSent(); await goAway()
    assert.equal((await save(id, 'one\n\nthe line from the phone\n\nthree\n')).status, 200)
    const { body: { rev, meta } } = await onServer(id); assert.equal((await server('PUT', `/api/spaces/${space}/pages/${id}`, { baseRev: rev, meta, body: 'one\n\nthe line from elsewhere\n\nthree\n' })).status, 200)
    away(false); await isSent(); const texts = []
    for (const p of await pages()) if (p.path.includes(title)) texts.push((await onServer(p.id)).body.body)
    assert.ok(texts.some((t) => t.includes('from the phone')) && texts.some((t) => t.includes('from elsewhere')), JSON.stringify(texts)); note('the same line on both sides', { pages: texts.length })
  },
  /** More than 5 MB in one page. */
  async long() {
    await ready(); await goAway()
    const made = await run(async (path) => { const at = performance.now(), r = await petalbookShell.call('engine.request', { method: 'POST', path, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ meta: { title: 'Long' }, body: 'Ümlaut 🌼 marigold. '.repeat(220_000) }) }); return { status: r.status, id: JSON.parse(r.body).id, ms: Math.round(performance.now() - at) } }, `/device/api/spaces/${space}/pages`)
    const way = await run(async () => { const at = performance.now(), r = await petalbookShell.call('engine.request', { method: 'POST', path: '/device/api/nowhere', headers: { 'Content-Type': 'application/json' }, body: 'a'.repeat(5_000_000) }); return [r.status, Math.round(performance.now() - at)] }), memory = Number(/TOTAL PSS:\s+(\d+)/.exec(sh(`dumpsys meminfo ${APP}`))?.[1]); await again()
    const size = await run(async (path) => { const { body } = await (await fetch(path)).json(); return [new TextEncoder().encode(body).length, body.split('🌼').length] }, `/device/api/spaces/${space}/pages/${made.id}`)
    assert.ok(size[0] > 5_000_000 && size[1] === 220_001, String(size)); away(false); await isSent()
    assert.equal((await onServer(made.id)).body.body.split('🌼').length, 220_001); note('a long page', { ...made, way, size, memory })
  },
  /** The day is the device's, where that is another than in Greenwich. */
  async day() {
    await ready(); const zone = sh('getprop persist.sys.timezone')
    try {
      for (const name of ['Pacific/Kiritimati', 'Pacific/Pago_Pago']) {
        sh(`cmd alarm set-timezone ${name}`); await sleep(1500); await again()
        const day = sh('date +%Y-%m-%d'), device = await run(() => ({ zone: Intl.DateTimeFormat().resolvedOptions().timeZone, tz: -new Date().getTimezoneOffset() }))
        const { body } = await ask('POST', '/pages', { meta: {}, body: '', tz: device.tz })
        assert.ok(body.path.startsWith(day), `${body.path} on ${day}`); note('the day', { device: day, greenwich: new Date().toISOString().slice(0, 10), ...device, untitled: body.path, created: body.meta.created })
      }
    } finally { sh(`cmd alarm set-timezone ${zone}`) }
  },
  /** Sent at the sign-out, and refused while it cannot be. */
  async send() {
    await ready(); const title = 'Not sent' + run2(); await goAway(); await create(title, 'only here\n')
    const refused = [await leaves('send').said(), (await call('account.signOut', { keep: false })).code]; assert.deepEqual(refused, ['unsent', 'unsent']); assert.ok((await copy()).unsent > 0)
    away(false); await sleep(4000); const said = await leaves('send').said(), after = await out(); assert.equal((await titled(title)).length, 1); note('sent at the sign-out', { refused, said, ...after })
  },
  /** One space's changes saved as files, and then a sign-out that saves all: given up first, then saved, and only then is anything deleted. */
  async export() {
    await ready(); forget(); const n = run2(); await goAway(); await create('Exported' + n, 'the text of an export\n')
    let one = call('copies.export', { space }); const name = await picker(); shot('writes-picker'); sh('input keyevent 4'); await sleep(500); if (isPicking()) sh('input keyevent 4')
    const canceled = await one; one = call('copies.export', { space }); await picker(); await press('Save'); const done = await one, had = saved()
    note('a space as files', { name, canceled, done, files: Object.keys(had), right: Object.values(had).some((t) => t.includes('the text of an export')), unsent: (await copy()).unsent }); forget()
    let all = leaves('export'); await picker(); const during = (await create('In between' + n, 'x').catch((e) => e.message)).slice(0, 60); sh('input keyevent 4'); await sleep(500); if (isPicking()) sh('input keyevent 4')
    const first = await all.said(), stays = { signedIn: await copy(), files: files(), archives: archives().length }
    all = leaves('export'); await picker(); await press('Save'); const said = await all.said(); const after = await out(), now = saved(); shot('writes-exported')
    note('a sign-out that saves files', { first, during, stays, said, ...after, archives: Object.keys(now), right: Object.values(now).some((t) => t.includes('the text of an export')) }); away(false)
  },
  /** The app ended while the system's window for a sign-out's files is there, and Save pressed in it after that. */
  async endedOver() {
    await ready(); forget(); await goAway(); const id = await create('Window' + run2(), 'only here\n'); void leaves('export').said(1); await picker(); const pid = sh(`pidof ${APP}`)
    inApp(`kill -9 ${pid}`); await sleep(1500); const isThere = isPicking(); if (isThere) { await press('Save'); await sleep(4000) }
    const archives1 = archives(); await again(); await sleep(3000); assert.equal((await ask('GET', `/pages/${id}`)).body?.body, 'only here\n')
    note('ended over the window', { isThere, archives: archives1, unsent: (await copy()).unsent, wanted: wanted() }); forget(); away(false); await isSent()
  },
  /** Android takes the app's window away under the system's: the one made in its place is cleared, and what somebody writes after it stays. It does so to every window that is left; the system reads that only as it starts. */
  async remade() {
    const finishes = async (on) => { sh(`settings put global always_finish_activities ${on}`); adb('reboot'); adb('wait-for-device'); await until('the device', () => { try { return sh('getprop sys.boot_completed') === '1' } catch { return false } }, 180_000); await sleep(15_000); sh('input keyevent 82'); away(false) }
    try { await finishes(1); await checks.underneath() } finally { await finishes(0) }
  },
  async underneath() {
    await ready(); forget(); await goAway(); await create('Remade' + run2(), 'only here\n')
    const stored = () => run(() => Object.keys(localStorage).filter((k) => k.startsWith('pb.draft.check-')).sort()), put = (key) => run((key) => localStorage.setItem(key, 'typed'), key)
    await put('pb.draft.check-before'); sh('logcat -b events -c'); void leaves('export').said(1); await picker(); await sleep(2000); await press('Save'); await sleep(8000)
    const windows = Number(sh('logcat -b events -d | grep -c wm_on_create_called.*MainActivity || true')); await join(); shot('writes-remade')
    const after = { windows, ...(await out()), stored: await stored(), archives: archives().length }; note('a window made anew under the system\'s', after)
    assert.ok(windows > 0, 'the window was not taken away'); assert.deepEqual([after.at, after.files, after.stored], ['/login', 0, []]); assert.notEqual(after.step, 'CLEARING')
    away(false); await signIn(); await open(); await put('pb.draft.check-after'); await sleep(35_000); await again(); await sleep(3000)
    const then = { signedIn: await signedIn(), stored: await stored(), step: step() }; note('signed in after it, and started anew', then); assert.deepEqual([then.signedIn, then.stored], [true, ['pb.draft.check-after']]); forget()
  },
  /** What the engine wrote as it deleted the account is offered until it is saved, also after an end of the app. */
  async left() {
    await ready(); forget(); inApp('mkdir -p "no_backup/engine-files/left/2026-01-02 03.04.05/Work"; echo "nowhere else" > "no_backup/engine-files/left/2026-01-02 03.04.05/Work/Late.md"')
    await again(); await until('the offer', () => seen().some(([t]) => /earlier sign-out/.test(t)), 20_000); shot('writes-left'); await press('Save as files'); const name = await picker(); sh('input keyevent 4'); await sleep(500); if (isPicking()) sh('input keyevent 4')
    await until('the offer again', () => seen().some(([t]) => /earlier sign-out/.test(t)), 20_000); const still = left(); await press('Save as files'); await picker(); await press('Save'); await sleep(2500)
    note('what was left', { name, still, left: left(), files: saved(), offered: seen().some(([t]) => /earlier sign-out/.test(t)) }); forget()
  },
  async discard() {
    await ready(); const title = 'Given up' + run2(); await goAway(); await create(title, 'only here\n'); const unseen = await leaves('discard').said(); assert.equal(unseen, 'unsent'); assert.ok((await copy()).unsent > 0)
    await agree(); const said = await leaves('discard').said(), after = await out()
    away(false); await sleep(3000); note('given up', { unseen, said, ...after, onServer: (await titled(title)).length }); await signIn(); await open(); note('afterwards', { copy: await copy() ?? null })
  },
  /** In the interface itself: something is not sent, the network is gone, "Delete" is pressed, and something more was written since the list was shown. */
  async shown() {
    await ready(); await isSent(); await goAway(); const n = run2(); await create('Shown' + n, 'only here\n')
    const words = () => run(() => document.querySelector('[role=alertdialog],[role=dialog]')?.innerText.replace(/\s+/g, ' ') ?? null), asks = (what) => until(what, async () => { const w = await words().catch(() => null); return w?.includes(what) && w }, 30_000)
    await asksToLeave(); const first = await asks('not sent?'); await touch('View changes'); await sleep(800); shot('writes-shown-1'); const list = await words()
    await create('Written since' + n, 'only here too\n'); await touch('^\\|?Delete$'); const again = await asks('The list has changed'); await sleep(800); shot('writes-shown-2'); await touch('View changes').catch(() => {}); await sleep(800); shot('writes-shown-3'); const list2 = await words()
    const stays = { signedIn: !!(await copy()), unsent: (await copy()).unsent, files: files(), wanted: wanted(), step: step() }; assert.ok(stays.signedIn && stays.unsent === 2, JSON.stringify(stays))
    note('something more since it was shown', { first, list, again, list2, stays }); await touch('^\\|?Delete$'); const after = await out(); shot('writes-shown-4'); away(false); await sleep(5000)
    note('shown again, and deleted', { ...after, onServer: [(await titled('Shown' + n)).length, (await titled('Written since' + n)).length] }); assert.deepEqual([after.at, after.files], ['/login', 0])
  },
  /** In the interface: nobody can say what is not sent, as the database is damaged. Pressed until they are out. */
  async unknown() {
    await ready(); await goAway(); await create('Damaged' + run2(), 'only here\n'); kill(); await sleep(500); inApp('for f in no_backup/engine/*/local.db; do echo "not a database, by far" > $f; rm -f $f-wal $f-shm; done')
    note('what cannot be checked', await pressed('writes-unknown')); away(false)
  },
  /** In the interface: the space is deleted on the server while something in it is not sent. The last check, as the space is no more. */
  async gone() {
    await ready(); await goAway(); await create('Gone' + run2(), 'only here\n'); cookie = null; const said = await server('DELETE', `/api/admin/spaces/${space}`, {}); assert.ok(said.status < 300, JSON.stringify(said))
    away(false); await sleep(3000); await open(); await until('held', async () => (await copy())?.state === 'readonly', 60_000).catch(() => {}); const is = await copy()
    note('a space that is no more', { is, ...(await pressed('writes-gone')) })
  },
  /** Ended after a sign-out was asked for, and before the engine could say that something is unsent. */
  async asked() {
    await ready(); const title = 'Asked' + run2(), id = await create(title, 'before\n'); await isSent(); await goAway(); await save(id, 'only here\n')
    for (const wait of [0, 5, 15, 40, 100]) {
      void leaves('send').said(1); await sleep(wait); kill(); const at = { wait, wanted: wanted(), step: step() }; await sleep(800); await open(); await sleep(3000)
      const text = (await ask('GET', `/pages/${id}`)).body?.body; assert.equal(text, 'only here\n', JSON.stringify({ ...at, text })); note('ended as it was asked for', { ...at, unsent: (await copy()).unsent, now: [wanted(), step()] })
    }
    // As the app's own file says it when the engine has not answered yet: with something unsent it is dropped, with nothing it is brought to its end.
    const asks = async () => { kill(); await sleep(800); inApp(`sed -i "s#</map>#<string name=\\"wanted\\">ALL</string></map>#" shared_prefs/sign-in.xml`); const before = wanted(); await open(); await sleep(3000); return before }
    const with1 = await asks(); assert.equal((await ask('GET', `/pages/${id}`)).body?.body, 'only here\n'); note('something unsent', { before: with1, now: wanted(), unsent: (await copy()).unsent, signedIn: !!(await copy()) })
    // Given up, and the app ended before the engine had it: only what they were shown goes.
    const givenUp = async (opens = start) => { kill(); await sleep(800); inApp(`sed -i "s#</map>#<string name=\\"wanted\\">ALL</string></map>#; s#<boolean name=\\"discards\\" value=\\"false\\" />#<boolean name=\\"discards\\" value=\\"true\\" />#" shared_prefs/sign-in.xml`); const before = [wanted(), /discards" value="true"/.test(sh(`run-as ${APP} cat shared_prefs/sign-in.xml`))]; opens(); await sleep(2500); await join(); await sleep(3000); return before }
    const windows = () => sh(`for i in 1 2 3; do am start -f 0x10008000 -n ${APP}/.MainActivity & sleep 0.15; done; wait`), unseen = await givenUp(); assert.equal((await ask('GET', `/pages/${id}`)).body?.body, 'only here\n'); note('given up, but not as shown', { before: unseen, now: wanted(), unsent: (await copy()).unsent })
    const twiceUnseen = await givenUp(windows); assert.equal((await ask('GET', `/pages/${id}`)).body?.body, 'only here\n'); note('given up, but not as shown, opened twice', { before: twiceUnseen, now: wanted(), unsent: (await copy()).unsent })
    await agree(); const seenIt = await givenUp(); note('given up as shown', { before: seenIt, ...(await out()) })
    // The same, and the app is opened a second time at once: that page is held too, and nothing can be typed in it that goes with the rest.
    away(false); await ready(); const twice = await create('Twice' + run2(), 'before\n'); await isSent(); await goAway(); await save(twice, 'only here\n'); await agree()
    const seconds = await givenUp(windows); note('given up as shown, opened twice', { before: seconds, ...(await out()) })
    away(false); await ready(); await isSent(); const before = await asks(); note('nothing unsent', { before, ...(await out()) })
  },
  /** No room on the device: nothing is said to be saved that is not, and a sign-out loses nothing. */
  async full() {
    await ready(); const id = await create('No room' + run2(), 'there is room\n'); await isSent(); await goAway(); assert.equal((await save(id, 'there is still room\n')).status, 200)
    try {
      const free = Number(sh('df -k /data | tail -1').split(/\s+/)[3]); sh(`fallocate -l ${Math.max(free - 40_000, 1)}K /data/local/tmp/fill || true; dd if=/dev/zero of=/data/local/tmp/fill2 bs=65536 2>/dev/null || true; dd if=/dev/zero of=/data/local/tmp/fill3 bs=4096 2>/dev/null || true`)
      const said = await save(id, 'there is none. '.repeat(300_000)), is = (await ask('GET', `/pages/${id}`)).body?.body?.slice(0, 40), send = await leaves('send').said(), files2 = await leaves('export').said(8000); if (isPicking()) sh('input keyevent 4')
      note('no room', { free: sh('df -k /data | tail -1').split(/\s+/)[3], said: [said.status, said.code, said.body?.error], is, send, export: files2, copy: await copy() })
    } finally { sh('rm -f /data/local/tmp/fill /data/local/tmp/fill2 /data/local/tmp/fill3') }
    await again(); assert.equal((await ask('GET', `/pages/${id}`)).body.body, 'there is still room\n'); assert.equal((await save(id, 'room again\n')).status, 200); away(false); await isSent(); note('with room again', { onServer: (await onServer(id)).body.body })
  },
  /** An engine that does not open: the sign-out is refused, and who gives everything up can go. */
  async broken() {
    await ready(); kill(); await sleep(500); inApp('for f in no_backup/engine/*/local.db; do echo "not a database, by far" > $f; rm -f $f-wal $f-shm; done'); await open()
    const read = (await ask('GET', '/pages')).status, send = await leaves('send').said(), files2 = await leaves('export').said(), stays = [await signedIn(), files()], discard = await leaves('discard').said(), still = files(), all = await leaves('discard', { everything: true }).said()
    note('a broken engine', { read, send, export: files2, stays, discard, still, all, ...(await out()) })
  },
  /** The server's list of copies, after a sign-out with a network and one without. */
  async listed() {
    const list = async () => { const { status, body } = await server('GET', '/api/admin/offline-copies?limit=200'); return status === 200 ? body.items.length : status }
    await ready(); await isSent(); const kept = await list(); await leaves('send').said(); await out(); const online = await list()
    await ready(); const again = await list(); await goAway(); const said = await leaves('send').said(); await out(); away(false); await sleep(15_000); note('listed by the server', { kept, online, again, said, offline: await list() })
  },
}
as('ann')
let failed = false
for (const name of process.argv.slice(2)) try { await checks[name]() } catch (e) { failed = true; note(name, { failed: e.message.slice(0, 600) }); try { shot(`failed-${name}`) } catch {} away(false) }
process.exit(failed ? 1 : 0)
