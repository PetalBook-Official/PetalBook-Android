// A new installation signs in to Core's sample data; then home, a document, the keyboard and dark: first.mjs <name>
import { APP, atHome, DOCUMENT, entry, HOME, inEditor, look, note, page, sh, shot, drawn, sleep, start, stop } from './lib.mjs'
const name = process.argv[2] ?? 'phone'
sh(`pm clear ${APP}; cmd uimode night no; cmd locale set-app-locales ${APP} --locales zh-CN; settings put secure show_ime_with_hard_keyboard 1`)
start()
let p = await page()
await p.until('the interface', () => !!window.petalbookShell && document.querySelector('#root')?.childElementCount > 0)
await sleep(3000); shot(`${name}-first`)
// As the page's own form does it: the app hears first that a sign-in begins, and without that the server's answer is 409.
note('sign in', await p.run(async () => {
  const begun = await window.petalbookShell.call('account.signIn', {})
  const body = JSON.stringify({ identifier: 'admin', username: 'admin', password: 'petalbook-admin' })
  return { begun, status: (await fetch('/api/login', { method: 'POST', headers: { 'content-type': 'application/json' }, body })).status }
}))
p.close(); stop(); start(HOME); await sleep(2000); p = await page(); await atHome(p); await sleep(2500)
await p.run(() => [...document.querySelectorAll('button')].find((b) => /^(Skip|跳过)$/.test(b.textContent))?.click()); await sleep(2000)
await p.run(() => { window.__mark = 1 })
shot(`${name}-home`); note('home', { ...(await look(p)), bar: entry('首页') })
sh('cmd uimode night yes'); await sleep(4000); await drawn(p); await sleep(2000); shot(`${name}-home-dark`); note('dark', await look(p))
sh('cmd uimode night no'); await sleep(3000)
p.close(); stop(); start(DOCUMENT); await sleep(2000); p = await page(); await inEditor(p); await sleep(3000)
await p.run(() => { window.__mark = 1 })
shot(`${name}-document`); note('document', { ...(await look(p)), bar: entry('首页') })
// The last line but one, or the only one.
const line = () => p.run(() => { const all = [...document.querySelectorAll('.ProseMirror > p')], r = (window.__line = all.at(-2) ?? all.at(-1)).getBoundingClientRect(); return [r.x + 60, r.y + 10] })
await line(); await p.run(() => window.__line.scrollIntoView({ block: 'center' })); await sleep(1200)
await p.tap(...(await line()))
await p.until('the keyboard', () => visualViewport.height < innerHeight - 120, 30_000).catch(() => {}); await sleep(4000)
shot(`${name}-keyboard`); note('keyboard', { ...(await look(p)), bar: entry('首页') })
sh('input keyevent 4'); await sleep(2000); note('keyboard away', await look(p))
process.exit(0)
