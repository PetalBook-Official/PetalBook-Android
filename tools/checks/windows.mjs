// Links that ask for a new window: there is only one.
import { atHome, HOME, note, page, sleep, start, stop, inFront } from './lib.mjs'
stop(); start(HOME); await sleep(3000)
const w = await page(); await atHome(w)
const open = (href) => w.touched((to) => { const a = Object.assign(document.createElement('a'), { href: to, target: '_blank', rel: 'noopener' }); document.body.append(a); a.click(); a.remove() }, href)
await w.run(() => { window.__mark = 1 })
await open('https://example.com/'); await sleep(4000); note('a link to a new window, another site', { front: inFront() }); start(); await sleep(2000)
await open('/me'); await sleep(5000); note('a link to a new window, ours', { ...(await w.run(() => ({ at: location.pathname }))), front: inFront() })
w.send('Page.crash').catch(() => {}); await sleep(8000); const v = await page(); note('the process ends after new windows', { at: await v.run(() => location.pathname), app: inFront() })
process.exit(0)
