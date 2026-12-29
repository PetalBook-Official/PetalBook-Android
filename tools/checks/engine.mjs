// The spaces that are kept on this device, against PetalBook's own server on this computer (docs/checks.md): engine.mjs <check>…, with
// what signin.mjs is given; CHECK_PORT, the third of tools/dev-server/server.mjs; and PLACES, a JSON file {name: {space, page, second, file}}: for each
// account a space that is theirs alone, a page of more than 500 KB in it, another one, and the path of an attachment of 700,000 bytes. What the page's interface
// would ask is asked in its name; writing is in writes.mjs. DELETE_SPACE, for `held`: a command that deletes the space it is given there, with Ann's password on its input.
import { execFileSync } from 'node:child_process'
import { readFileSync } from 'node:fs'
import { APP } from './lib.mjs'
import { as, away, checks as before, endSessions, kill, note, now, open, sh, shot, signIn as enters, sleep, step } from './signin.mjs'

/** The server takes few sign-ins a minute, and ten new devices of a person a day: then its data is made anew. */
const signIn = () => enters().catch(async () => { await sleep(61_000); await enters() })
const accounts = JSON.parse(readFileSync(process.env.ACCOUNTS, 'utf8'))
const places = JSON.parse(readFileSync(process.env.PLACES, 'utf8'))
const run = (f, ...a) => now().run(f, ...a)
const direct = (path) => fetch(`http://127.0.0.1:${process.env.CHECK_PORT}${path}`).then((r) => r.text())
const call = (name, payload = {}) => run(async (name, payload) => { try { return { is: await petalbookShell.call(name, payload) } } catch (e) { return { code: e.code ?? String(e) } } }, name, payload)
/** What the engine says to the page, and how long that takes. */
const get = (path, headers = {}) => run(async (path, headers) => {
  const at = performance.now(), r = await fetch(path, { headers }).catch((e) => String(e))
  if (typeof r === 'string') return { failed: r }
  const bytes = new Uint8Array(await r.arrayBuffer())
  return { status: r.status, api: r.headers.get('petalbook-api'), bytes: bytes.length, ms: Math.round(performance.now() - at), text: new TextDecoder().decode(bytes.slice(0, 160)), right: bytes.every((b, i) => b === ((i * 31 + (i >> 8) * 17) & 255)), first: bytes[0], range: r.headers.get('content-range') }
}, path, headers)
const pageOf = (who, which = 'page') => `/device/api/spaces/${places[who].space}/pages/${places[who][which]}`
/** What is on the disk, by the app's own user. */
const files = () => sh(`run-as ${APP} find no_backup/engine -mindepth 1 2>/dev/null | wc -l`).trim()
const persons = () => (sh(`run-as ${APP} cat shared_prefs/engine.xml 2>/dev/null || true`).match(/<string>/g) ?? []).length
/** Whether a word of the pages is anywhere in what the app has. */
const finds = (word) => sh(`run-as ${APP} grep -rla '${word}' . 2>/dev/null | grep -v '^./app_webview' || true`).split('\n').filter(Boolean).length
const list = async () => (await call('copies.list')).is
const until = async (what, f, ms = 60_000) => { const end = Date.now() + ms; for (;;) { const v = await f(); if (v) return v; if (Date.now() > end) throw new Error('waited for ' + what); await sleep(250) } }
/** Without the questions of the page's, which it cannot always ask. A new page follows. */
const leave = async () => { const said = await call('account.signOut', { keep: false, changes: 'send' }).catch((e) => ({ code: e.message })); await sleep(5000); await open(); return said }
const keep = async (who) => {
  const at = Date.now(), said = await call('copies.set', { space: places[who].space, keep: true })
  if (said.code) throw new Error('not kept: ' + said.code)
  await until('the copy', async () => (await list())?.some((s) => s.space === places[who].space && s.state === 'ok'))
  return Date.now() - at
}
const memory = () => Number(/TOTAL PSS:\s+(\d+)/.exec(sh(`dumpsys meminfo ${APP}`))?.[1])

const checks = {
  /** Kept, and read by the page. */
  async kept() {
    await signIn(); await open()
    note('told', await run(() => ({ calls: petalbookShell.calls.filter((c) => /^copies|engine/.test(c)), events: petalbookShell.events?.filter((c) => /^copies/.test(c)) })))
    note('info', await call('shell.info')); const first = memory()
    await run(() => { window.__said = []; petalbookShell.on('copies.changed', (e) => window.__said.push(e)) })
    const ms = await keep('ann'); await sleep(500)
    note('kept', { ms, list: await list(), events: await run(() => window.__said.length), last: await run(() => window.__said.at(-1)), files: files(), persons: persons(), memory: [first, memory()] })
    note('page', await get(pageOf('ann'))); note('head', await get(pageOf('ann', 'second'), { 'If-None-Match': 'x' }))
    for (const [name, headers] of [['whole', {}], ['from', { Range: 'bytes=600000-' }], ['middle', { Range: 'bytes=1000-1999' }]]) if (places.ann.file) {
      const r = await get(`/device/api/spaces/${places.ann.space}/files${places.ann.file}`, headers), start = Number(/bytes (\d+)-/.exec(r.range ?? '')?.[1] ?? 0)
      note('attachment, ' + name, { failed: r.failed, status: r.status, bytes: r.bytes, range: r.range, right: r.first === ((start * 31 + (start >> 8) * 17) & 255) })
    }
    note('many at once', await run(async (path) => { const all = await Promise.all(Array.from({ length: 30 }, () => fetch(path).then(async (r) => [r.status, (await r.text()).length].join()))); return { all: [...new Set(all)] } }, pageOf('ann')))
  },
  /** What the page must not get, or not in this way. */
  async refused() {
    await open()
    const ask = (path, init) => run(async (path, init) => { const r = await fetch(path, init).catch((e) => String(e)); return typeof r === 'string' ? r : { status: r.status, text: (await r.text()).slice(0, 80) } }, path, init)
    note('written', await ask(pageOf('ann'), { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: '{}' }))
    note('elsewhere', { device: await ask('/device'), other: await ask('/device/x'), up: await ask('/device/api/%2e%2e/x'), twice: await ask('/device/api//spaces'), of: await ask(`/device/api/spaces/${places.bob.space}`) })
    note('a frame', { shown: await run(async (path) => { const f = document.createElement('iframe'); f.src = path; document.body.append(f); await new Promise((r) => { f.onload = r; setTimeout(r, 3000) }); let text = null; try { text = f.contentDocument?.body?.innerText.slice(0, 60) } catch {} f.remove(); return text }, pageOf('ann')) })
    note('calls', { no: await call('copies.set', { space: 5 }), export: await call('copies.export', { space: 5 }), request: await call('engine.request', {}), signOut: await call('account.signOut', { changes: 'all' }) })
  },
  /** No network: a new start, and the pages are there. */
  async offline() {
    // Until 30 s after a sign-out each start clears the page's store once more.
    await open(); await until('the end of the last sign-out', () => step() !== 'WRITING', 40_000)
    const go = async (path) => { await run((path) => { history.pushState({}, '', path); dispatchEvent(new PopStateEvent('popstate')) }, path); await sleep(3000) }
    const page = `/s/${places.ann.space}/p/${places.ann.second}`; await go(page); await go(`/s/${places.ann.space}`)
    away(true); await sleep(1500); kill(); await sleep(1500)
    await open(); const at = await get(pageOf('ann', 'second'))
    note('after a start without a network', { at: await run(() => location.pathname), page: at, large: await get(pageOf('ann')), list: await list(), online: await run(() => navigator.onLine) }); shot('engine-offline')
    note('the interface', { start: await run(() => document.body.innerText.replace(/\s+/g, ' ').slice(0, 120)) }); await go(page); shot('engine-offline-page')
    note('a page that was opened before', { shown: await run(() => /heliotrope/.test(document.body.innerText)), text: await run(() => document.body.innerText.replace(/\s+/g, ' ').slice(0, 160)) })
    note('kept anew', { other: await call('copies.set', { space: 'NOSUCH0000', keep: true }) })
    away(false); await sleep(4000); note('back', { page: (await get(pageOf('ann', 'second'))).status })
  },
  /** What was changed on the server while the app was away comes as it is opened, and not before. */
  async paused() {
    await open(); await keep('ann'); await sleep(1000)
    const heads = async () => Number(await direct('/api/check/count?path=/api/app/copies/heads'))
    sh('input keyevent 3'); await sleep(1500); const start = await heads(), kept = (await run(async (space) => { try { await petalbookShell.call('copies.set', { space, keep: true }); return 'taken' } catch (e) { return e.code } }, 'NOSUCH0000').catch((e) => e.message))
    // Android stops the app 10 s after it was left.
    await sleep(12_000); const left = await heads(), stopped = sh(`pid=$(pidof ${APP}); cat /proc/$pid/cgroup | head -1; cat /sys/fs/cgroup$(cat /proc/$pid/cgroup | head -1 | cut -d: -f3)/cgroup.freeze 2>/dev/null || true`).split('\n').at(-1)
    sh(`am start -n ${APP}/.MainActivity`); await sleep(3000)
    note('away', { kept, asked: left - start, stopped, afterwards: (await heads()) - left, page: (await get(pageOf('ann'))).status })
  },
  /** On mobile data the first copy waits, and goes on by itself as there is Wi-Fi. */
  async metered() {
    const state = async () => (await list())?.map((s) => s.state).join()
    await open(); await call('copies.set', { space: places.ann.space, keep: false, sure: true }); await sleep(1000); const none = await state()
    sh('svc data enable; svc wifi disable'); await sleep(8000); const said = await call('copies.set', { space: places.ann.space, keep: true }); await sleep(8000); const mobile = await state()
    sh('svc wifi enable'); const at = Date.now(); const done = await until('the copy', async () => (await state()) === 'ok', 40_000).catch(() => false)
    note('metered', { none, said, mobile, done, ms: Date.now() - at })
  },
  /** Signed out by the page: nothing is left. */
  async out() {
    await open(); note('before', { files: files(), persons: persons(), word: finds('heliotrope of ann') })
    await before.out(); await sleep(1500)
    note('after', { files: files(), persons: persons(), word: finds('heliotrope of ann'), page: await get(pageOf('ann')), list: await call('copies.list') })
  },
  /** The same with no network, and with a server that says nothing while the copy is being made. */
  async outOffline() {
    await signIn(); await keep('ann'); // A connection that is open already goes on for a few seconds.
    away(true); await sleep(8000); const gone = await leave(); shot('engine-out-offline'); note('without a network', { gone, at: await run(() => location.pathname), online: await run(() => navigator.onLine), files: files(), persons: persons(), word: finds('heliotrope of ann') }); away(false); await sleep(3000)
    const held = (how) => direct(`/api/check/hold?path=/api/app/spaces/${places.ann.space}/changes&hold=${how}`)
    await signIn(); await held('before'); await call('copies.set', { space: places.ann.space, keep: true }); await sleep(2500)
    const state = await list(), at = Date.now(), said = await call('account.signOut', { keep: false, changes: 'send' }), ms = Date.now() - at; await sleep(3000)
    note('while it is made', { state, said, ms, files: files(), persons: persons() }); await held('no')
  },
  /** Somebody else on the same device: after a sign-out, and in the place of one whose sign-in the server has ended. */
  async other() {
    // By the call: on a first start the interface has a sheet of its own over the button.
    as('ann'); await signIn(); await keep('ann'); await leave(); await sleep(4000); as('bob'); await signIn(); await open()
    note('bob after ann', { list: await list(), hers: await get(pageOf('ann')), files: files(), persons: persons(), word: finds('heliotrope of ann') }); await keep('bob')
    note('his own', { status: (await get(pageOf('bob'))).status }); await before.out()
  },
  /** Ended by the server on all devices, and somebody else signs in in her place, without a sign-out. */
  async ended() {
    as('ann'); await signIn(); await keep('ann'); const all = files()
    endSessions(); await sleep(1500)
    kill(); await sleep(1500); await sleep(1500)
    // The server itself hears of it within some minutes.
    await until('the sign-in page', async () => { await open(); await sleep(8000); return run(() => location.pathname === '/login') }, 400_000); await sleep(2000)
    note('ended by the server', { before: all, files: files(), persons: persons(), page: (await get(pageOf('ann'))).status, list: await call('copies.list') })
    as('bob'); await signIn(); await open(); await sleep(2000)
    note('bob in her place', { files: files(), persons: persons(), word: finds('heliotrope of ann'), hers: (await get(pageOf('ann'))).status, list: await list() }); as('ann')
  },
  /** Ended in the middle of a sign-out, right after the first step. */
  async cut() {
    as('ann'); await signIn(); await keep('ann')
    for (const wait of [0, 40, 150, 400]) {
      if (!(await call('copies.list')).is) { await signIn(); await keep('ann') }
      void run(() => { petalbookShell.call('account.signOut', { keep: false, changes: 'send' }) }).catch(() => {}); await sleep(wait); kill(); await sleep(1500); await open(); await sleep(4000)
      note('ended in a sign-out', { wait, at: await run(() => location.pathname), files: files(), persons: persons(), signedIn: await run(async () => !!(await (await fetch('/api/session')).json()).user) })
    }
  },
}
/** Of the next start, after the app was ended. */
const afterwards = async () => { await open(); await sleep(6000); return { at: await run(() => location.pathname), files: files(), persons: persons(), signedIn: await run(async () => !!(await (await fetch('/api/session')).json()).user) } }
/** Ended in a sign-out while the engine waits for a server that does not answer it. */
checks.cutStalled = async () => {
  as('ann'); await signIn(); await keep('ann'); const held = (how) => direct(`/api/check/hold?path=/api/app/copies/${places.ann.space}&hold=${how}`)
  await held('before'); void run(() => { petalbookShell.call('account.signOut', { keep: false, changes: 'send' }) }).catch(() => {}); await sleep(1200)
  const at = step(); kill(); await sleep(1000); await held('no'); note('ended while the server says nothing', { at, wanted: wanted(), ...(await afterwards()), then: step() })
}
const wanted = () => /"wanted">(\w+)</.exec(sh(`run-as ${APP} cat shared_prefs/sign-in.xml`))?.[1] ?? 'none'
/** The space is deleted on the server, and its copy is held: refused with a network and without, until it is given up. The space is gone after it. */
checks.held = async () => {
  as('ann'); await signIn(); await keep('ann')
  note('deleted on the server', { said: execFileSync('sh', ['-c', `${process.env.DELETE_SPACE} ${places.ann.space}`], { input: accounts.ann.password + '\n' }).toString().trim() })
  sh('input keyevent 3'); await sleep(1000); sh(`am start -n ${APP}/.MainActivity`); await until('held', async () => (await list())?.some((s) => s.state === 'readonly'), 30_000)
  const out = (changes) => call('account.signOut', { keep: false, changes })
  note('with a network', { list: await list(), said: await out('send'), files: files() })
  away(true); await sleep(8000); const said = await out('send'); await sleep(1000)
  note('without', { said, wanted: wanted(), step: step(), files: files(), persons: persons(), page: (await get(pageOf('ann'))).status })
  // As the page does where the person says "delete".
  const unseen = await out('discard'), at = `/device/api/copies/${places.ann.space}/unsent`, { seen } = JSON.parse(await run((at) => fetch(at).then((r) => r.text()), at))
  const agreed = (await call('engine.request', { method: 'POST', path: at + '/seen', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ seen }) })).is?.status
  const gone = await out('discard'); await sleep(5000); note('given up', { unseen, agreed, gone, files: files(), persons: persons(), word: finds('heliotrope of ann') }); away(false)
}
for (const name of process.argv.slice(2)) try { await checks[name]() } catch (e) { note(name, { failed: e.message }); shot(`failed-${name}`); break }
process.exit(0)
