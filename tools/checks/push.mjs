// The server's notices to a closed app, without Google (docs/checks.md). The debug app has a made-up address (`dev_push_address` in dev/res/values), the proxy
// in front of the server answers /api/app/push itself and writes what it got to PUSHES, a line each. The messages are sealed here for the keys in it and
// brought by adb. With what signin.mjs is given. The screen's lock is set to 1234 for `locked`, and taken away.
import { createCipheriv, createECDH, createHmac, hkdfSync, randomBytes, randomUUID } from 'node:crypto'
import { existsSync, readFileSync } from 'node:fs'
import { strict as assert } from 'node:assert'
import { APP, inFront, start } from './lib.mjs'
import { away, join, kill, note, now, open, sh, shot, signIn, sleep } from './signin.mjs'

const puts = () => existsSync(process.env.PUSHES) ? readFileSync(process.env.PUSHES, 'utf8').trim().split('\n').filter(Boolean).map((l) => JSON.parse(l)) : []
const last = () => puts().filter((p) => p.method === 'PUT').at(-1)?.body
const until = async (what, f, ms = 60_000) => { const end = Date.now() + ms; for (;;) { const v = await f(); if (v) return v; if (Date.now() > end) throw new Error('waited for ' + what); await sleep(300) } }
const call = (name, payload = {}) => now().run(async (name, payload) => { try { return await petalbookShell.call(name, payload) } catch (e) { return { code: e.code ?? String(e) } } }, name, payload)

/** RFC 8291, one record. */
const seal = (plain, { key, auth }) => {
  const to = Buffer.from(key, 'base64url'), own = createECDH('prime256v1'), salt = randomBytes(16), from = own.generateKeys()
  const ikm = hkdfSync('sha256', own.computeSecret(to), Buffer.from(auth, 'base64url'), Buffer.concat([Buffer.from('WebPush: info\0'), to, from]), 32)
  const cipher = createCipheriv('aes-128-gcm', Buffer.from(hkdfSync('sha256', ikm, salt, 'Content-Encoding: aes128gcm\0', 16)), Buffer.from(hkdfSync('sha256', ikm, salt, 'Content-Encoding: nonce\0', 12)))
  const size = Buffer.alloc(4); size.writeUInt32BE(4096)
  return Buffer.concat([salt, size, Buffer.from([from.length]), from, cipher.update(Buffer.from(plain + '\u0002')), cipher.final(), cipher.getAuthTag()]).toString('base64url')
}
const mark = (of, { auth }) => createHmac('sha256', Buffer.from(auth, 'base64url')).update(of).digest('hex').slice(0, 16)
const send = (data) => sh(`am broadcast -n ${APP}/.DevPush ${Object.entries(data).map(([k, v]) => `--es ${k} '${v}'`).join(' ')} >/dev/null`)
const says = { shares: 'New share or invitation', reminders: 'To-do reminder', account: 'Account and security notice', announcements: 'Urgent announcement', results: 'New notification' }
const sent = []
const push = (g, n, title, body, { to = last(), about = n, space, e } = {}) => { sent.push(n); return send({ n, g, s: says[g], e: e ?? seal(JSON.stringify({ n, title, body }), to), c: mark(about, to), ...(space ? { t: mark(space, to) } : {}) }) }
/** The app's notices, by tag and title. */
const list = () => sh('dumpsys notification --noredact').split(/NotificationRecord\(/).slice(1).filter((r) => r.includes(`pkg=${APP}`) && r.includes('android.title')).map((r) => `${/tag=(\S+)/.exec(r)?.[1].replace(/[0-9a-f]{16}/, '*')} ${/android\.title=String \(([^\n]*)\)/.exec(r)?.[1]}`)
const id = () => randomUUID()
const home = async () => { sh('input keyevent HOME'); await sleep(2000) }
const shade = async (name) => { sh('cmd statusbar expand-notifications'); await sleep(2500); shot(name) }
const tapNotice = async (title) => {
  sh('cmd statusbar expand-notifications'); await sleep(2500)
  const node = [...sh('uiautomator dump /sdcard/ui.xml >/dev/null; cat /sdcard/ui.xml').matchAll(/<node [^>]*>/g)].map(([n]) => n).find((n) => n.includes(`text="${title}"`))
  assert.ok(node, 'the notice is in the list')
  const [a, b, c, d] = /bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]/.exec(node).slice(1).map(Number)
  sh(`input tap ${(a + c) >> 1} ${(b + d) >> 1}`); await sleep(5000)
}

const steps = {
  async signed() { sh(`pm clear ${APP}`); away(false); await sleep(5000); start(); await join(); await signIn(); await open(); note('signed', { state: await call('push.state') }) },
  /** The question, and what the server is told. */
  async enable() {
    await now().run(() => { window.petalbookShell.call('push.enable', {}).then((r) => { window.pushed = r }, (e) => { window.pushed = { code: e.code } }) })
    await sleep(3000); shot('push-question')
    const node = [...sh('uiautomator dump /sdcard/ui.xml >/dev/null; cat /sdcard/ui.xml').matchAll(/<node [^>]*>/g)].map(([n]) => n).find((n) => /text="Allow"/.test(n))
    if (node) { const [a, b, c, d] = /bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]/.exec(node).slice(1).map(Number); sh(`input tap ${(a + c) >> 1} ${(b + d) >> 1}`) }
    const state = await until('the answer', () => now().run(() => window.pushed ?? null))
    const { key, auth, ...rest } = last()
    note('enable', { asked: !!node, state, sent: { ...rest, key: key.length, auth: auth.length }, channels: sh(`dumpsys notification | grep -o "mId='[a-z]*', mName=[^,]*.*mLockscreenVisibility=-*[0-9]*" | grep -E "shares|reminders|account|announcements|results" | sed -E "s/, mDesc.*mLockscreen/ mLockscreen/" | sort -u`).split('\n') })
  },
  async front() {
    await open(); await now().run(() => { window.news = 0; petalbookShell.on?.('notices.changed', () => { window.news++ }) })
    push('shares', id(), 'Not to be shown', ''); await sleep(1500)
    note('front', { shown: list(), told: await now().run(() => window.news) })
  },
  /** Google's library says the address each time it is asked: the app must not ask because of that. */
  async quiet() {
    const asked = () => Number(/"asked" value="(\d+)"/.exec(sh(`run-as ${APP} cat shared_prefs/dev.xml 2>/dev/null || true`))?.[1] ?? 0)
    const before = asked(), told = puts().length
    await open(); await sleep(150_000)
    note('quiet', { seconds: 150, asked: asked() - before, told: puts().length - told })
  },
  /** The pages of this device in front: they cannot tell of it, so the system does. */
  async device() {
    await open(); await call('places.open', { id: 'local' }).catch(() => {}); await sleep(8000); await join()
    const place = await now().run(() => petalbookShell.place), n = id()
    push('shares', n, 'Beside the pages of this device', ''); await sleep(2000)
    note('device', { place, inFront: inFront(), shown: list() }); send({ read: n })
    await call('places.open', { id: 'account' }).catch(() => {}); await sleep(6000); await join()
  },
  async shown() {
    await home()
    const space = id()
    push('shares', id(), 'Ben added you to “Garden”', 'You can edit', { space }); push('shares', id(), 'Ben shared “Roses” with you', 'You can read', { space })
    push('reminders', id(), 'Water the seedlings', 'Garden', { about: 'todo:elsewhere' })
    push('account', id(), 'New sign-in', 'Chrome on Windows')
    push('announcements', id(), 'Maintenance tonight', 'From 22:00 to 23:00')
    push('results', id(), 'never seen', '', { e: 'AAAA' })
    push('results', id(), 'never seen', '', { e: seal(JSON.stringify({ n: 'another', title: 'never seen', body: '' }), last()) })
    await sleep(2000); await shade('push-open'); note('shown', { shown: list() }); sh('cmd statusbar collapse')
  },
  /** As the phone is at first, and where the person has said that a locked screen hides what is private. */
  async locked() {
    for (const hides of [false, true]) await steps.lock(hides)
    sh('settings put secure lock_screen_allow_private_notifications 1')
  },
  async lock(hides) {
    await home(); sh(`settings put secure lock_screen_allow_private_notifications ${hides ? 0 : 1}`)
    const end = hides ? '-hides' : ''
    if (sent.length) send({ read: sent.splice(0).join() })
    sh('locksettings set-pin 1234')
    try {
      sh('input keyevent SLEEP'); await sleep(2000); sh('input keyevent WAKEUP'); await sleep(3000);
      push('shares', id(), 'Ben shared “Roses” with you', 'You can read'); push('account', id(), 'Password changed', 'On another device'); await sleep(2500)
      // The rest of them lie folded below the new one.
      sh('input tap 190 700'); await sleep(2000); shot('push-locked' + end)
      sh('wm dismiss-keyguard'); await sleep(1000); sh('input text 1234'); sh('input keyevent ENTER'); await sleep(2500)
      await shade('push-unlocked' + end); sh('cmd statusbar collapse')
    } finally { sh('locksettings clear --old 1234') }
    note('locked', { hides, channels: [...new Set(sh('dumpsys notification').match(/mLockscreenVisibility=-?\d+/g))] })
  },
  async read() {
    const one = id(), two = id()
    push('shares', one, 'Read elsewhere', ''); push('shares', two, 'Unread', ''); await sleep(1500)
    const before = list(); send({ read: `${one},announcement:0` }); await sleep(1500)
    note('read', { before, after: list() })
  },
  async keep() {
    await open(); await sleep(62_000); await call('notices.keep', { unread: [] }); await sleep(1000)
    note('keep', { after: list() })
  },
  async tap() {
    // The server does not know these, and the page goes on to the list: what counts is what the app asks for.
    await open(); await now().run(() => { window.asked = []; petalbookShell.on('nav.open', (e) => window.asked.push(e.path)) })
    await home(); let n = id()
    push('shares', n, 'Tapped warm', ''); await sleep(1500); await tapNotice('Tapped warm'); await join()
    const warm = [await now().run(() => window.asked), `/notifications/${n}`]; shot('push-tapped')
    await home(); kill(); n = id()
    push('shares', n, 'Tapped cold', ''); await sleep(4000); const alone = list(); sh(`am kill ${APP}`); await tapNotice('Tapped cold'); await join(); await sleep(3000)
    note('tap', { warm, alone, cold: [await now().run(() => new URL(performance.getEntriesByType('navigation')[0].name).pathname), `/notifications/${n}`], left: list(), foreign: sh(`am start -n ${APP}/.FromNotice 2>&1 || true`).includes('Permission Denial') ? 'refused' : 'STARTED' })
  },
  /** The phone's own reminder and the server's, of one to-do. */
  async twice() {
    // The page hands over its own list too, once it is up and each time it is hidden.
    await open(); await sleep(15_000); const key = `t${Date.now()}`, at = new Date(Date.now() + 25_000).toISOString().replace(/\.\d+/, ''), count = puts().length
    note('set', { is: await call('reminders.set', { items: [{ id: key, at, title: 'Once only', body: 'Garden', path: '/todos' }], asOf: new Date().toISOString() }) })
    await until('the server is told', () => puts().length > count); assert.ok(last().asOf)
    kill(); await home(); await until('the phone’s own', () => list().some((t) => t.includes('Once only')), 120_000); const own = list()
    push('reminders', id(), 'Once only', 'Garden', { about: `todo:${key}` }); await sleep(2000)
    note('twice', { own, after: list() })
  },
  /** Without a network, and then nobody hears of what still comes. */
  async out() {
    await home(); const to = last(); push('shares', id(), 'Before the sign-out', '', { to }); await sleep(1500); const before = list()
    start(); await join(); away(true)
    const said = call('account.signOut', {}).catch((e) => String(e)); await until('it is empty', () => !list().length, 30_000)
    push('shares', id(), 'After the sign-out', '', { to }); await sleep(2000)
    note('out', { before, after: list(), keys: sh(`run-as ${APP} ls no_backup`).split('\n').filter((f) => /push/.test(f)), said: await Promise.race([said, sleep(5000)]) })
    away(false)
  },
  /** The same person anew has another address and another key. */
  async again() {
    const before = last(); await sleep(3000); start(); await join(); await signIn(); await open(); const now = await until('the server is told', () => last().address !== before.address && last(), 90_000)
    push('shares', id(), 'Sealed for the one before', '', { to: before }); await home(); push('shares', id(), 'Sealed for the one before', '', { to: before }); await sleep(1500)
    note('again', { address: [before.address, now.address], sameKey: before.key === now.key, shown: list(), inFront: inFront() })
  },
}
for (const name of process.argv.slice(2)) { if (!now() && name !== 'signed') { start(); await join() } await steps[name]() }
process.exit()
