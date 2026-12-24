// Starts that are not the usual one: without a network, after the page's process ended, and after the system's theme
// changed while the app was away.
import { adb, APP, atHome, drawn, HOME, look, note, page, sh, shot, sleep, start, stop } from './lib.mjs'
sh('cmd uimode night no')
const port = process.env.SERVER_PORT ?? 21500
// The test server is reached over the cable, which has to go too.
stop(); sh('cmd connectivity airplane-mode enable'); adb('reverse', '--remove', `tcp:${port}`); await sleep(2000); start(HOME)
let p = await page(); await p.until('the interface', () => !!window.petalbookShell && document.querySelector('#root')?.childElementCount > 0); await sleep(6000); shot('offline'); note('navigator.onLine without a network', { onLine: await p.run(() => { window.__heard = []; for (const name of ['online', 'offline']) addEventListener(name, () => window.__heard.push(name)); return navigator.onLine }) })
note('without a network', { ...(await look(p)), text: await p.run(() => document.body.innerText.slice(0, 80)) })
sh('cmd connectivity airplane-mode disable'); await sleep(5000); note('navigator.onLine with one again', await p.run(() => ({ onLine: navigator.onLine, heard: window.__heard }))); p.close()
adb('reverse', `tcp:${port}`, `tcp:${port}`)

stop(); start(HOME); p = await page(); await atHome(p); await p.run(() => document.querySelector('main a[href*="/p/"]').click()); await sleep(3000)
const at = await p.run(() => location.pathname)
p.send('Page.crash').catch(() => {}); await sleep(9000); p.close()
p = await page(); await sleep(3000); note('the page\'s process ended', { before: at, after: await p.run(() => location.pathname), app: sh(`pidof ${APP}`) !== '' }); p.close()

start(HOME); await sleep(1500); stop(); start(HOME); p = await page(); await atHome(p); await drawn(p); p.close()
const kept = () => sh(`run-as ${APP} cat shared_prefs/look.xml`).replace(/\s+/g, ' ')
note('kept, light', { kept: kept() }); stop(); sh('cmd uimode night yes'); await sleep(1500)
sh(`am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${APP}/.MainActivity`); for (let i = 0; i < 6; i++) { shot(`start-dark-${i}`); await sleep(150) }
await sleep(9000); note('kept, dark', { kept: kept() }); stop(); sh('cmd uimode night no'); await sleep(1500)
sh(`am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${APP}/.MainActivity`); for (let i = 0; i < 6; i++) { shot(`start-light-${i}`); await sleep(150) }
process.exit(0)
