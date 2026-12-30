// The app updated over an older one, against PetalBook's own server on this computer (docs/checks.md): upgrade.mjs write, then `adb install -r` of the
// newer package, then upgrade.mjs converted sent newer. With what writes.mjs is given, and KEEP, a file for what was written. python3 is needed for `newer`.
import { execFileSync } from 'node:child_process'
import { randomUUID } from 'node:crypto'
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { strict as assert } from 'node:assert'
import { adb, APP, start } from './lib.mjs'
import { away as cut, join, kill, note, noTour, now, open, press as touch, sh, shot, signIn, sleep } from './signin.mjs'

const accounts = JSON.parse(readFileSync(process.env.ACCOUNTS, 'utf8'))
const { ann: { space, page: first } } = JSON.parse(readFileSync(process.env.PLACES, 'utf8'))
/** Also where the network is cut already. */
const away = (on) => { if (!on || adb('reverse', '--list').includes(`tcp:${process.env.SERVER_PORT ?? 21500}`)) cut(on) }
const KEEP = process.env.KEEP, WORDS = /A newer version of the app saved what is on this device\. Update the app to open it\./
const until = async (what, f, ms = 60_000) => { const end = Date.now() + ms; for (;;) { const v = await f(); if (v) return v; if (Date.now() > end) throw new Error('waited for ' + what); await sleep(300) } }
const run = (f, ...a) => now().run(f, ...a)
const call = (name, payload = {}) => run(async (name, payload) => { try { return { is: await petalbookShell.call(name, payload) } } catch (e) { return { code: e.code ?? String(e) } } }, name, payload)
/** As the interface asks the engine of its place: reads with `fetch`, writes over the bridge. */
const ask = (method, at, body) => run(async (method, path, body) => {
  const headers = { Accept: 'application/json', 'Content-Type': 'application/json', 'PetalBook-Request': crypto.randomUUID().replaceAll('-', '').slice(0, 22) }
  if (method === 'GET') { const r = await fetch(path, { headers }), text = await r.text(); return { status: r.status, body: text ? JSON.parse(text) : null } }
  try { const r = await petalbookShell.call('engine.request', { method, path, headers, body: JSON.stringify(body) }); return { status: r.status, body: r.body ? JSON.parse(r.body) : null } } catch (e) { return { code: e.code ?? String(e) } }
}, method, `/device/api${at}`, body ?? null)
const ok = (r) => { assert.ok(r.status >= 200 && r.status < 300, JSON.stringify(r)); return r.body }
const copy = async () => (await call('copies.list')).is?.find((s) => s.space === space)
const place = () => run(() => petalbookShell.place ?? null).catch(() => null)
const goTo = async (id) => { const r = await call('places.open', { id }).catch(() => ({})); await sleep(6000); await join(); return r.code ?? 'ok' }
const inApp = (c) => sh(`run-as ${APP} sh -c '${c}'`)
/** What the screen says, as the system's own reader finds it: [words, x, y] of each. */
const seen = () => [...sh('rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml 2>/dev/null || true').matchAll(/<node [^>]*>/g)].map(([n]) => { const [a, b, c, d] = /bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]/.exec(n).slice(1).map(Number); return [/ text="([^"]*)"/.exec(n)[1], (a + c) >> 1, (b + d) >> 1] }).filter(([t]) => t)
const says = (ms = 60_000) => until('the message', () => seen().find(([t]) => WORDS.test(t)), ms)
const closes = async () => { const [, x, y] = seen().find(([t]) => /^close$/i.test(t)); sh(`input tap ${x} ${y}`); await sleep(1500) }
/** Every file, by what is in it. An empty log beside a database has nothing in it, and SQLite takes it away as it reads. */
const sums = (at) => inApp(`find ${at} -type f ! -name "*-shm" -size +0 -exec sha256sum {} + | sort -k2`)

let cookie
const server = async (at) => {
  const { origin } = JSON.parse(readFileSync(path.join(import.meta.dirname, '../../server.json'), 'utf8'))
  const send = (at, method, body) => fetch(process.env.DATA + at, { method, headers: { Origin: origin, 'Content-Type': 'application/json', 'PetalBook-Request': randomUUID().replaceAll('-', '').slice(0, 22), ...(cookie ? { Cookie: cookie } : {}) }, body: body && JSON.stringify(body) })
  if (!cookie) cookie = (await send('/api/login', 'POST', { identifier: 'ann', password: accounts.ann.password })).headers.getSetCookie().map((c) => c.split(';')[0]).join('; ')
  const r = await send(at, 'GET')
  return { status: r.status, body: JSON.parse(await r.text() || 'null') }
}
const account = '/spaces/' + space
/** What is on this device of the account, as the engine has it. */
const ofAccount = async (ids) => ({ unsent: (await copy())?.unsent, pages: await Promise.all(ids.map(async (id) => { const { meta, body } = ok(await ask('GET', `${account}/pages/${id}`)); return [id, meta.title, body] })) })
const ofDevice = async (its) => ({ pages: await Promise.all(its.ids.map(async (id) => { const { meta, body } = ok(await ask('GET', `/spaces/${its.space}/pages/${id}`)); return [id, meta.title, body] })) })

/** Gives a database of the app's the number of a later version of its tables. */
const later = (at, by = 1) => {
  const to = mkdtempSync(path.join(tmpdir(), 'later-'))
  try {
    for (const end of ['', '-wal']) { const b = execFileSync('adb', ['exec-out', `run-as ${APP} sh -c 'cat ${at}${end} 2>/dev/null'`], { maxBuffer: 1e9 }); if (b.length || !end) writeFileSync(path.join(to, 'db' + end), b) }
    const said = execFileSync('python3', ['-I', '-c', 'import sqlite3,sys\nc=sqlite3.connect(sys.argv[1])\nv=c.execute("pragma user_version").fetchone()[0]\nc.execute("pragma user_version=%d"%(v+int(sys.argv[2])))\nc.commit()\nc.execute("pragma wal_checkpoint(truncate)")\nc.close()\nprint(v,"->",v+int(sys.argv[2]))', path.join(to, 'db'), `${by}`], { encoding: 'utf8' }).trim()
    adb('push', path.join(to, 'db'), '/data/local/tmp/later.db')
    sh('chmod 644 /data/local/tmp/later.db')
    inApp(`rm -f ${at}-wal ${at}-shm; cat /data/local/tmp/later.db > ${at}`)
    sh('rm -f /data/local/tmp/later.db')
    return said
  } finally { rmSync(to, { recursive: true }) }
}
const DEVICE = 'files/pages/local.db'
const db = () => inApp('find no_backup/engine -name local.db').trim()

const checks = {
  /** With the older app. */
  async write() {
    away(false); await open()
    // A busy computer may need a second time, and the server lets nobody try at once again.
    if (!(await call('copies.list')).is || !(await run(async () => !!(await (await fetch('/api/session')).json()).user))) await signIn().catch(async () => { await sleep(61_000); await open(); if (await run(() => location.pathname === '/login')) await signIn() })
    await open()
    if (!(await copy())) assert.ok(!(await call('copies.set', { space, keep: true })).code)
    await until('the copy', async () => (await copy())?.state === 'ok')
    away(true); await sleep(8000)
    const ids = []
    for (const n of [1, 2, 3]) ids.push(ok(await ask('POST', `${account}/pages`, { meta: { title: `Offline ${n}` }, body: `written without a network, ${n} 离线\n` })).id)
    const { rev, meta } = ok(await ask('GET', `${account}/pages/${first}`))
    ok(await ask('PUT', `${account}/pages/${first}`, { baseRev: rev, meta, body: 'changed without a network\n' }))
    ids.push(first)
    const was = await ofAccount(ids)
    assert.equal(await goTo('local'), 'ok')
    const garden = ok(await ask('POST', '/spaces', { name: 'Garden' })).id, its = { space: garden, ids: [] }
    for (const n of [1, 2]) its.ids.push(ok(await ask('POST', `/spaces/${garden}/pages`, { meta: { title: `Dahlias ${n}` }, body: `of this device alone, ${n} 花\n` })).id)
    const device = await ofDevice(its)
    kill()
    writeFileSync(KEEP, JSON.stringify({ ids, was, its, device }))
    note('write', { version: sh(`dumpsys package ${APP} | grep -E "versionCode|lastUpdateTime"`).replace(/\s+/g, ' ').trim(), unsent: was.unsent, pages: was.pages.length, ofDevice: device.pages.length })
  },
  /** With the newer app over it, still without a network. */
  async converted() {
    const { ids, was, its, device } = JSON.parse(readFileSync(KEEP, 'utf8'))
    away(true); sh('logcat -c'); await open()
    const at = await place(), here = await ofDevice(its)
    assert.deepEqual(here, device)
    shot('converted-device')
    assert.equal(await goTo('account'), 'ok')
    await until('the engine', async () => (await copy())?.unsent !== undefined)
    assert.deepEqual(await ofAccount(ids), was)
    shot('converted-account')
    note('converted', { startsIn: at, unsent: was.unsent, same: true, log: sh('logcat -d -s PetalBookEngine | grep -v "beginning of" || true').split('\n').filter(Boolean).slice(0, 8) })
  },
  async sent() {
    const { ids, was } = JSON.parse(readFileSync(KEEP, 'utf8'))
    away(false); await open()
    await until('all is sent', async () => (await copy())?.unsent === 0, 120_000)
    const there = await Promise.all(ids.map(async (id) => { const { status, body } = await server(`/api${account}/pages/${id}`); return [id, body?.meta?.title ?? status, body?.body] }))
    assert.deepEqual(there, was.pages)
    note('sent', { onServer: there.length, unsent: (await copy()).unsent })
  },
  /** Both databases of a later version than the app knows, with something unsent in the account's. */
  async newer() {
    away(false); await open(); if (await place() === 'local') await goTo('account')
    away(true); await sleep(8000)
    // A title of this run's own: the server may have those of runs before it.
    const waits = `Before the older app ${Date.now()}`
    ok(await ask('POST', `${account}/pages`, { meta: { title: waits }, body: 'only here\n' }))
    writeFileSync(KEEP, JSON.stringify({ ...JSON.parse(readFileSync(KEEP, 'utf8')), waits }))
    kill(); await sleep(1500)
    const versions = [later(db()), later(DEVICE)]
    away(false)
    const was = [sums('no_backup/engine'), sums('files/pages')]
    const same = () => assert.deepEqual([sums('no_backup/engine'), sums('files/pages')], was)
    // The account's place: said once, and the server's pages are there all the same.
    await open(); await says(); shot('newer-account'); await closes(); same()
    assert.ok(!seen().some(([t]) => WORDS.test(t)))
    const signedIn = await run(async () => (await (await fetch('/api/session')).json()).user?.name)
    sh('input keyevent HOME'); await sleep(1500); start(); await sleep(4000); const again = seen().some(([t]) => WORDS.test(t))
    // The pages of this device, asked for: the page stays, and has the words for it itself.
    const refused = await call('places.open', { id: 'local' }); await sleep(3000); shot('newer-asked'); same()
    const isSaid = seen().some(([t]) => WORDS.test(t))
    assert.deepEqual([signedIn, again, refused.code, isSaid, await place()], [accounts.ann.name ?? signedIn, false, 'newer', false, 'account'])
    note('newer', { versions, signedIn, again, refused: refused.code, at: await place() })
  },
  /** The app was in the pages of this device when it was last seen. */
  async startsThere() {
    const was = [sums('no_backup/engine'), sums('files/pages')]
    kill(); inApp(`sed -i s/account/local/ shared_prefs/places.xml`)
    await open(); await says(); await join(); shot('newer-start'); const at = await place(); await closes()
    assert.deepEqual([sums('no_backup/engine'), sums('files/pages')], was)
    const kept = /local|account/.exec(inApp('cat shared_prefs/places.xml').replace(/[^]*name="last">/, ''))?.[0]
    assert.deepEqual([at, kept], ['account', 'account'])
    note('startsThere', { at, kept })
  },
  /** The person signs out: whatever they agree to nothing goes, and they are let out only to leave it all here. */
  async leaves() {
    const was = sums('no_backup/engine'), said = [], out = async (more) => (await call('account.signOut', { keep: false, ...more })).code ?? 'ok'
    for (const more of [{}, { changes: 'send' }, { changes: 'export' }, { changes: 'discard' }, { changes: 'discard', everything: true }]) said.push([Object.values(more).join(' '), await out(more)])
    assert.ok(said.every(([, word]) => word === 'newer'), JSON.stringify(said))
    assert.equal(sums('no_backup/engine'), was)
    // The page may go before it hears the answer.
    await Promise.race([out({ changes: 'leave' }), sleep(8000)])
    await open(); shot('newer-left')
    assert.equal(sums('no_backup/engine'), was)
    const user = await run(async () => (await (await fetch('/api/session')).json()).user)
    assert.equal(user, null)
    note('leaves', { said, at: await run(() => location.pathname) })
  },
  /** As after the update that it asks for: the app knows the version again. */
  async updated() {
    const { its, device, waits } = JSON.parse(readFileSync(KEEP, 'utf8'))
    kill(); await sleep(1500); later(db(), -1); later(DEVICE, -1)
    away(false); await open(); if (await place() === 'account') await goTo('local')
    assert.deepEqual(await ofDevice(its), device)
    assert.equal(await goTo('account'), 'ok')
    // Who has signed out in between, and signs in again, finds what was left.
    if (!(await run(async () => !!(await (await fetch('/api/session')).json()).user))) { await signIn(); await open() }
    await until('all is sent', async () => (await copy())?.unsent === 0, 120_000)
    const { status, body } = await server(`/api${account}/pages?limit=200`)
    assert.equal(status, 200, JSON.stringify(body))
    assert.equal(body.items.filter((p) => p.title === waits).length, 1)
    note('updated', { unsent: 0, ofDevice: device.pages.length })
  },
}
for (const name of process.argv.slice(2)) try { await checks[name]() } catch (e) { note(name, { failed: e.message.slice(0, 1500) }); shot(`failed-${name}`); process.exit(1) }
process.exit(0)
