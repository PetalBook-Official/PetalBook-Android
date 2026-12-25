// Choosing, saving and sharing files (docs/checks.md): files.mjs <check>…, signed in before by signin.mjs, whose settings count here too.
// The other app is tools/files-app, installed beforehand. A file is compared by its SHA-256 on both ends.
import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { adb, as, away, checks as signs, endSessions, kill, note, open, page, press, server, sh, shot, sleep, words } from './signin.mjs'
import { APP } from './lib.mjs'

const FILES = 'app.petalbook.checks.files'
let p
const go = async (at) => { await open(at); p = await page() }
const heard = () => sh('logcat -d -s FilesForChecks:I -v raw').split('\n').filter((l) => l && !l.startsWith('---'))
const quiet = () => sh('logcat -c')
/** What the other app gives when it is asked next. */
const gives = (way, size = 1000) => { sh(`am start -n ${FILES}/.Give --es give '${way}' --ei size ${size} >/dev/null`); return sleep(1500) }
const waitFor = async (what, f, ms = 60_000) => { for (const end = Date.now() + ms; ; await sleep(400)) { const v = await f(); if (v) return v; if (Date.now() > end) throw new Error(`waited for ${what}`) } }
/** The other app writes a file only once, and its bytes depend on the size alone. */
const known = {}
const sumOf = (size) => { for (const l of heard()) { const m = /^gave size=(\d+) sum=(\w+)/.exec(l); if (m) known[m[1]] = m[2] } return known[size] }
/** The words that the system shows now, from the tree that a screen reader has. */
const nodes = () => { sh('uiautomator dump /sdcard/ui.xml >/dev/null 2>&1'); return [...sh('cat /sdcard/ui.xml').matchAll(/<node [^>]*>/g)].map(([n]) => ({ text: /text="([^"]*)"/.exec(n)[1], says: /content-desc="([^"]*)"/.exec(n)[1], at: /bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]/.exec(n).slice(1).map(Number) })) }
const tap = async (what, ms = 15_000) => { const n = await waitFor(what, () => nodes().find((n) => what.test(n.text) || what.test(n.says)), ms); sh(`input tap ${(n.at[0] + n.at[2]) >> 1} ${(n.at[1] + n.at[3]) >> 1}`); await sleep(1200) }
/** Only the other app answers for files, so that nobody has to be chosen by hand. As root, which an emulator allows. */
const OTHERS = ['com.google.android.documentsui', 'com.android.documentsui', 'com.google.android.photopicker', 'com.google.android.apps.docs', 'com.google.android.apps.photos', 'com.android.music', 'com.android.gallery3d']
const alone = (on) => { for (const id of OTHERS) sh(`pm ${on ? 'disable-user' : 'enable'} ${id} >/dev/null 2>&1 || true`) }
/** The system switches this one on again by itself, a moment later. */
const quietMedia = () => sh('su 0 pm disable --user 0 com.google.android.providers.media.module/com.android.providers.media.photopicker.PhotoPickerGetContentActivity >/dev/null 2>&1 || true')

/** Presses a file input of the page's, and says what it was given. [sends]: and sends it to the server, and compares what that has. */
const input = async (accept, multiple, sends = false) => {
  quietMedia()
  await p.touched(`() => {
    const e = Object.assign(document.createElement('input'), { type: 'file', accept: ${JSON.stringify(accept)}, multiple: ${multiple} })
    window.__given = null
    e.oncancel = () => (window.__given = 'cancelled')
    e.onchange = async () => {
      const sum = async (b) => [...new Uint8Array(await crypto.subtle.digest('SHA-256', b))].map((x) => x.toString(16).padStart(2, '0')).join('')
      const all = []
      for (const f of e.files) {
        const one = { name: f.name, size: f.size }
        try {
          one.sum = await sum(await f.arrayBuffer())
          if (${sends}) {
            const r = await fetch('/api/drop/files?name=' + encodeURIComponent(f.name), { method: 'POST', headers: { 'content-type': 'application/octet-stream' }, body: f })
            one.status = r.status
            const item = await r.json()
            if (r.ok) { one.there = await sum(await (await fetch('/api/drop/' + item.id + '/file')).arrayBuffer()); one.id = item.id }
          }
        } catch (x) { one.failed = String(x) }
        all.push(one)
      }
      window.__given = all
    }
    e.click()
  }`)
}
const given = (ms) => p.until('what was chosen', () => window.__given, ms)
const copies = () => sh(`run-as ${APP} find cache/chosen -type f 2>/dev/null | wc -l`).trim()

/** Every byte tells where it is, as in tools/dev-server/server.mjs. */
const sumOfServer = (size) => { const h = createHash('sha256'), b = Buffer.alloc(65_536); for (let at = 0; at < size; at += b.length) { const n = Math.min(b.length, size - at); for (let i = 0; i < n; i++) b[i] = ((at + i) * 31 + ((at + i) >> 8) * 17) & 255; h.update(b.subarray(0, n)) } return h.digest('hex') }
const quote = (s) => `'${s.replaceAll("'", `'\\''`)}'`
/** All of the phone's Downloads, also what the system keeps back as not finished. */
const saved = () => sh('ls -A /sdcard/Download').split('\n').filter(Boolean)
const sumOfSaved = (name) => sh(`sha256sum ${quote(`/sdcard/Download/${name}`)}`).split(' ')[0]
const empty = () => sh('rm -rf /sdcard/Download/* /sdcard/Download/.pending*; content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1 || true')
const state = () => p.run(() => window.petalbookShell.call('downloads.state', {}))
const list = () => { try { return JSON.parse(sh(`run-as ${APP} cat shared_prefs/downloads.xml`).match(/name="list">([^<]*)</)[1].replaceAll('&quot;', '"').replaceAll('&amp;', '&')) } catch { return [] } }
/** The list is on the disk, where these checks read it, a moment after the page has heard. */
const settled = async (ms = 60_000) => { const s = await waitFor('the download', async () => { const s = await state(); return s.state !== 'active' && s }, ms); await sleep(500); return s }
/** Presses a link of the page's, as its own code makes them. */
const link = (href, name) => p.touched(`() => { const a = document.createElement('a'); a.href = ${JSON.stringify(href)}; a.download = ${JSON.stringify(name ?? '')}; document.body.append(a); a.click(); a.remove() }`)
const file = (o) => '/api/check/file?' + new URLSearchParams(o)
const showList = () => p.run(() => window.petalbookShell.call('downloads.show', { x: 1, y: 1, width: 1, height: 1 }))
const forget = async () => { if (!list().length) return; await showList(); await tap(/^(Clear list|清空列表)$/) }

const checks = {
  async choose() {
    alone(true); await go('/drop')
    try {
      for (const [way, size] of [['good', 200_000], ['unsized', 200_000], ['wrong', 200_000], ['unnamed', 5000], ['slow', 5000], ['three', 5000], ['good', 100_000_000], ['unsized', 100_000_000]]) {
        quiet(); await gives(way, size); const from = Date.now(); await input('', true, true)
        if (way === 'slow') { await sleep(2500); shot('choose-slow') }
        const got = await given(170_000), gave = sumOf(size)
        note('chosen', { way, size, seconds: Math.round((Date.now() - from) / 1000), files: got.map?.(({ name, size, status, failed }) => ({ name, size, status, failed })) ?? got, whole: Array.isArray(got) && got.every((f) => f.status === 201 && f.sum === f.there && (way === 'three' || f.sum === gave)), copies: copies() })
        if (Array.isArray(got)) await p.run(`async () => { for (const id of ${JSON.stringify(got.map((f) => f.id))}) if (id) await fetch('/api/drop/' + id, { method: 'DELETE' }) }`)
      }
    } finally { alone(false) }
  },
  /** What must not be given, and an input that has to work again after each. */
  async bad() {
    alone(true); await go('/drop')
    const own = sh(`run-as ${APP} pwd`)
    try {
      for (const way of ['cancel', 'nothing', 'breaks', 'breaks-unsized', 'short', 'hangs', 'hangs-reading', 'path', `theirs content://${APP}.files/chosen/x`, `theirs content://0@${APP}.files/chosen/x`, `theirs file://${own}/shared_prefs/sign-in.xml`, 'theirs content://app.petalbook.nobody/x']) {
        quiet(); await gives(way, 300_000); await input('', false); if (way.startsWith('hangs')) await tap(/^(Cancel|取消|CANCEL)$/); const got = await given()
        const toast = nodes().map((n) => n.text).find((t) => /could not be read|无法读取/.test(t))
        await gives('good', 777); await input('', false); const again = await given()
        note('not given', { way: way.replace(own, '…'), got: got.map?.(({ name, size }) => ({ name, size })) ?? got, toast, again: again[0]?.size === 777 })
      }
    } finally { alone(false) }
  },
  /** Which types are asked for, the camera beside them, and its picture. */
  async types() {
    alone(true); await go('/drop')
    try {
      for (const [accept, several] of [['', false], ['.md,.markdown,.zip', true], ['', false]]) { quiet(); await gives('good', 10); await input(accept, several); await given(); note('asked for', { accept, several, heard: heard().findLast((l) => l.startsWith('asked')) }) }
      for (const accept of ['image/*', 'image/png,image/jpeg']) {
        quiet(); await gives('good', 3000); await input(accept, true); await sleep(2500); shot('choose-picture')
        note('pictures', { accept, offered: nodes().map((n) => n.text).filter(Boolean) }); sh('input keyevent 4'); note('put away', { got: await given() })
      }
      note('photos left', { copies: copies() })
    } finally { alone(false) }
  },
  /** The system's camera: from Android 11 on no other may answer. */
  async photo() {
    alone(true); await go('/drop')
    try {
      for (const way of ['taken', 'left']) {
        quiet(); await gives('good', 10); await input('image/*', true, true); await tap(/^(Camera|相机)$/); await sleep(4000)
        for (const first of [/^(While using the app|仅在使用中允许)/, /^(NEXT|Next|下一步)$/]) if (nodes().some((n) => first.test(n.text))) await tap(first)
        const place = sh('dumpsys activity activities').match(/content:\/\/app\.petalbook\.android\.files\/[^\s},]+/)?.[0]
        if (way === 'taken') { await tap(/^(Shutter|快门)/); await sleep(4000); shot('photo-taken'); await tap(/^(Done|完成)$/) } else sh('input keyevent 4')
        const got = await given()
        note('photo', { way, got: got.map?.(({ name, size, status }) => ({ name, size, status })) ?? got, whole: got[0]?.there !== undefined && got[0].there === got[0].sum, copies: copies(), place: !!place })
        if (way === 'left') continue
        // Nobody can read it who was not given it.
        const name = sh(`run-as ${APP} find cache/chosen -type f`).trim().replace('cache/chosen/', '')
        quiet(); sh(`am start -n ${FILES}/.Take --es probe content://${APP}.files/chosen/${name},content://${APP}.files/chosen/..%2F..%2Fshared_prefs%2Fsign-in.xml >/dev/null`); await sleep(1500); note('for another app', { heard: heard() })
      }
    } finally { alone(false) }
  },
  /** From the server and made by the page: whole, under the right name, twice. */
  async save() {
    empty(); await go('/drop'); await forget()
    for (const [name, size, more = {}] of [['会议 记录 #1%.pdf', 300_000], ['会议 记录 #1%.pdf', 300_000], ['../../up.txt', 3000], ['.hidden', 3000], ['photo\u202egpj.exe', 3000], ['长'.repeat(120) + '.docx', 3000], ['unsized.zip', 300_000, { length: 'no' }], ['empty.txt', 0], ['large.bin', 100_000_000]]) {
      const before = saved(), from = Date.now(); await link(file({ name, size, ...more })); await sleep(300); const s = await settled(170_000), now = saved().filter((f) => !before.includes(f))
      note('saved', { name: name.slice(0, 20), size, seconds: Math.round((Date.now() - from) / 1000), state: s.state, as: now, whole: now.length === 1 && sumOfSaved(now[0]) === sumOfServer(size) })
    }
    for (const [what, code] of Object.entries({
      'made by the page': "() => { const url = URL.createObjectURL(new Blob(['\\uFEFF名,1\\r\\n'.repeat(20000)], { type: 'text/csv;charset=utf-8' })); const a = document.createElement('a'); a.href = url; a.download = '统计.csv'; document.body.appendChild(a); a.click(); a.remove(); setTimeout(() => URL.revokeObjectURL(url), 10000) }",
      'made, in no document': "() => { const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob(['名,1'.repeat(1000)], { type: 'text/csv' })); a.download = 'x.csv'; a.click() }",
      'in the address': "() => { const a = document.createElement('a'); a.href = 'data:text/plain;base64,5L2g5aW9'; a.download = '你好.txt'; document.body.append(a); a.click(); a.remove() }",
      'of the server, in no document': `() => { const a = document.createElement('a'); a.href = ${JSON.stringify(file({ name: '附件.zip', size: 5000 }))}; a.download = ''; a.click() }`,
      'a file in a new window': "() => { const a = document.createElement('a'); a.href = '/api/spaces/none/files/assets/x/y.pdf'; a.target = '_blank'; document.body.append(a); a.click(); a.remove() }",
    })) {
      const before = saved(); await p.touched(code); await sleep(1500); const s = await settled(), now = saved().filter((f) => !before.includes(f))
      note(what, { state: s.state, as: now, bytes: now.map((f) => Number(sh(`stat -c %s ${quote(`/sdcard/Download/${f}`)}`))), last: list()[0]?.why ?? undefined })
    }
    shot('saved')
  },
  /** More of one name than the system numbers. */
  async many() {
    empty(); await go('/drop'); await forget()
    for (let i = 0; i < 36; i++) { await p.touched("() => { const a = document.createElement('a'); a.href = 'data:text/plain,x'; a.download = 'x.csv'; document.body.append(a); a.click(); a.remove() }"); await sleep(250); await settled() }
    const all = saved(); note('many', { count: all.length, last: all.filter((n) => !/^x( \(\d+\))?\.csv$/.test(n)), state: (await state()).state })
  },
  /** Ended while another app is in front. */
  async away() {
    empty(); await go('/drop'); await forget(); await link(file({ name: 'later.bin', size: 5_000_000, seconds: 5 })); await sleep(1000); sh('input keyevent 3'); await sleep(9000)
    sh(`am start -n ${APP}/.MainActivity >/dev/null`); await sleep(2000); shot('away'); note('back again', { said: nodes().map((n) => n.text).filter((t) => t.includes('later.bin')), there: saved() })
  },
  /** What fails leaves nothing, and says why. */
  async fail() {
    empty(); await go('/drop'); await forget()
    const origin = await p.run(() => location.origin)
    const tried = async (what, href, name) => {
      await link(href, name); await sleep(300); const s = await settled(90_000)
      note('not saved', { what, state: s.state, why: list()[0]?.why ?? null, listed: list().length, there: saved() }); await forget()
    }
    await tried('the line breaks', file({ name: 'cut.bin', size: 3_000_000, cut: 1_000_000 }))
    await tried('the line breaks, no size said', file({ name: 'cut.bin', size: 3_000_000, cut: 1_000_000, length: 'no' }))
    await tried('sent to another site', '/api/check/redirect?to=' + encodeURIComponent(origin.replace('://', '://elsewhere.') + '/file.zip'), 'file.zip')
    await tried('sent to another port', '/api/check/redirect?to=' + encodeURIComponent(origin + ':8443/file.zip'), 'file.zip')
    await tried('sent on within the server', '/api/check/redirect?to=' + encodeURIComponent('/api/check/file?size=10'), 'file.zip')
    await tried('no session', file({ status: 401, size: 10, type: 'application/json' }), 'file.zip')
    await tried('gone', file({ status: 404, size: 10 }), 'file.zip')
    await tried('a page in its place', file({ size: 10, type: 'text/html' }), 'file.zip')
    for (const [what, href] of [['another site', origin.replace('://', '://elsewhere.') + '/file.zip'], ['another port', origin + ':8443/file.zip'], ['a step of a sign-in', '/api/auth/oidc/company/start'], ['a file of the interface', '/favicon.svg']]) { await link(href, 'x.zip'); await sleep(2500); note('not asked for', { what, state: (await state()).state, at: await p.run(() => location.pathname), there: saved() }); sh('input keyevent 4'); await sleep(500); await go('/drop') }
  },
  async network() {
    empty(); await go('/drop'); await forget()
    const tried = async (what, href, name) => { await link(href, name); await sleep(300); const s = await settled(90_000); note('not saved', { what, state: s.state, why: list()[0]?.why ?? null, there: saved() }); await forget() }
    away(true); await sleep(1500); await tried('no network', file({ name: 'x.bin', size: 10 })); away(false); await sleep(3000)
    await tried('nothing more comes', file({ name: 'stalls.bin', size: 3_000_000, cut: 1_000_000, stalls: 'yes' }))
    await link(file({ name: 'later.bin', size: 20_000_000, cut: 9_000_000, once: Date.now() })); await sleep(500); const lost = await settled(90_000); note('the line breaks', { state: lost.state, why: list()[0]?.why, there: saved() }); shot('network-lost')
    await showList(); await sleep(1000); shot('list-failed'); await tap(/^(Try again|重试)$/); await sleep(500); await tap(/^(Close|关闭)$/); await settled(90_000); note('tried again', { there: saved(), whole: sumOfSaved('later.bin') === sumOfServer(20_000_000) })
  },
  async stop() {
    empty(); await go('/drop'); await forget()
    const slow = () => link(file({ name: '慢.bin', size: 30_000_000, seconds: 30 }))
    await slow(); await sleep(4000); note('under way', { ...(await state()), there: saved() }); shot('icon-active'); await showList(); await sleep(1000); shot('list-running')
    // Android 11 reads no window that changes all the time: there the place is pressed where it always is.
    await tap(/^(Cancel|取消)$/, 5000).catch(() => { const [w, h] = sh('wm size').match(/(\d+)x(\d+)/).slice(1); sh(`input tap ${Math.round(w * 0.945)} ${Math.round(h * 0.891)}`) }); await sleep(1500); note('cancelled', { ...(await state()), there: saved(), listed: list().length })
    await slow(); await sleep(4000); const before = saved(); kill(); await sleep(1500); const between = saved(); await go('/drop'); await sleep(1000); note('the app ended', { before, between, there: saved(), ...(await state()), why: list()[0]?.why }); await forget()
    await slow(); await sleep(4000); await p.run(() => location.reload()); await sleep(3000); p = await page(); note('another document', { ...(await state()), there: saved().length }); await settled(); note('and then', { there: saved(), whole: sumOfSaved('慢.bin') === sumOfServer(30_000_000) })
  },
  /** The phone has a few MB left. */
  async full() {
    empty(); await go('/drop'); await forget()
    const free = () => Number(sh('df -k /data | tail -1').split(/\s+/)[3])
    sh(`su 0 fallocate -l ${(free() - 60_000) * 1024} /data/local/tmp/fill`); note('left', { kB: free() })
    try {
      await link(file({ name: 'big.bin', size: 200_000_000 })); await sleep(300); const s = await settled(120_000)
      note('full', { state: s.state, why: list()[0]?.why, there: saved() }); shot('full')
      alone(true); await gives('unsized', 200_000_000); await input('', false); note('a copy for the page', { got: await given(120_000), copies: copies() })
    } finally { sh('su 0 rm -f /data/local/tmp/fill'); alone(false) }
  },
  /** Opened and shared from the list, and what the page shares. */
  async lend() {
    empty(); await go('/'); await forget(); await link(file({ name: '报告.pdf', size: 40_000 })); await settled(); await sleep(800); shot('message'); await tap(/^(Show|查看)$/)
    const sum = sumOfServer(40_000)
    await sleep(1500); shot('list-done'); note('seen', await state())
    quiet(); await tap(/^报告\.pdf$/); await sleep(1500); if (nodes().some((n) => n.text === 'Files for checks')) await tap(/^Files for checks$/); await tap(/^(Just once|仅此一次)$/, 3000).catch(() => {}); await sleep(2000)
    const opened = heard().find((l) => l.startsWith('taken')); note('opened', { heard: opened?.replace(sum, 'the same') })
    if (!nodes().some((n) => /^报告/.test(n.text))) { await go('/'); await showList() }
    quiet(); await tap(/^(Share|分享)$/); await sleep(1500); shot('share-file'); await tap(/^Files for checks$/); await sleep(2000)
    const taken = heard().find((l) => l.startsWith('taken')); note('shared', { heard: taken?.replace(sum, 'the same') })
    // Only the app that was given it.
    sh('rm -f "/sdcard/Download/报告.pdf"'); sh('content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1 || true'); await sleep(1500); await go('/'); await showList(); await sleep(800); await tap(/^报告\.pdf$/); shot('file-moved')
    await go('/')
    for (const what of [{ text: 'a note', url: 'https://a.test/x?y=1' }, { url: 'https://a.test/x' }]) {
      quiet(); await p.run(`() => window.petalbookShell.call('share.send', ${JSON.stringify(what)})`); await sleep(1500); await tap(/^Files for checks$/); await sleep(1500); note('share.send', { what, heard: heard().filter((l) => l.startsWith('taken')) })
    }
    for (const what of [{}, { url: 'javascript:alert(1)' }, { url: `content://${APP}.files/chosen/x` }]) note('share.send refused', { what, code: await p.run(`() => window.petalbookShell.call('share.send', ${JSON.stringify(what)}).catch((e) => e.code)`) })
  },
  /** The page's icon, as the first download of a list begins while the page is there. */
  async icon() {
    empty(); await go('/'); await forget(); await go('/'); await sleep(2000)
    const look = () => p.run(() => { const e = [...document.querySelectorAll('button')].find((b) => /^(Downloads|下载)/.test(b.getAttribute('aria-label') ?? '')); if (!e) return null; const all = []; for (let n = e; n && all.length < 4; n = n.parentElement) { const c = getComputedStyle(n), r = n.getBoundingClientRect(); all.push([n.dataset.slot ?? n.tagName, Math.round(r.x), Math.round(r.width), c.opacity, c.display, c.overflow, n.getAnimations().map((a) => a.playState + ':' + a.currentTime).join()].join(' ')) } return { says: e.getAttribute('aria-label'), all } })
    await link(file({ name: 'a.bin', size: 5_000_000, seconds: 6 }))
    for (const wait of [300, 1000, 3000, 5000]) { await sleep(wait); note('icon', { wait, ...(await look()) }) }
    shot('icon-first'); await go('/'); note('loaded again', await look()); shot('icon-again')
  },
  /** Signed out with one saved, one on its way and a copy made for the page. */
  async leave() {
    empty(); alone(true); await go('/drop'); await gives('unsized', 5000); await input('', false); await given(); alone(false)
    await link(file({ name: 'mine.bin', size: 5000 })); await settled(); await link(file({ name: '慢.bin', size: 30_000_000, seconds: 40 })); await sleep(3000)
    note('before', { ...(await state()), there: saved(), listed: list().length, copies: copies() })
    await signs.out(); p = await page(); await sleep(1000); note('signed out', { ...(await state()), there: saved(), listed: list().length, copies: copies() })
    await signs.password(); p = await page(); note('signed in again', await state())
  },
  /** A sign-in elsewhere that comes to nothing, and at once a link to another site: that goes to the browser, without the app's "not supported". */
  async site() {
    await go('/'); await p.run(() => fetch('/api/auth/oidc/company/start', { redirect: 'manual' }).then(() => 0, () => 0))
    await p.touched("() => { const a = document.createElement('a'); a.href = 'https://a.test/x'; document.body.append(a); a.click(); a.remove() }"); await sleep(2500); shot('site')
    note('another site', { front: /ResumedActivity.*petalbook/.test(sh('dumpsys activity activities')) ? 'the app' : 'another', told: nodes().some((n) => /does not support|不支持/.test(n.text)) }); await go('/')
  },
  /** The session ended on the server, and somebody else signs in. */
  async other() {
    as('ann'); await signs.password(); empty(); await go('/drop'); await link(file({ name: 'mine.bin', size: 5000 })); await settled(); note('before', { listed: list().length })
    endSessions(); await go('/drop'); await sleep(3000); note('ended', { ...(await p.run(async () => ({ user: !!(await (await fetch('/api/session')).json()).user }))), listed: list().length })
    as('bob'); await signs.password(); p = await page(); note('somebody else', { ...(await state()), listed: list().length, there: saved() }); await signs.out(); as('ann'); await signs.password()
  },
}
export { alone, checks, copies, given, gives, heard, input, nodes, quiet, tap, waitFor }
if (process.argv[1].endsWith('/files.mjs')) {
  for (const name of process.argv.slice(2)) try { await checks[name]() } catch (e) { note(name, { failed: e.message }); shot(`failed-${name}`) }
  process.exit(0)
}
