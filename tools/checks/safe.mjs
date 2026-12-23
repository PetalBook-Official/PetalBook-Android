// What the page may not do.
import { atHome, HOME, note, page, sleep, start, stop, inFront } from './lib.mjs'
stop(); start(HOME); const p = await page(); await atHome(p); await sleep(2000)
note('calls', await p.run(async () => {
  const code = (name, payload) => petalbookShell.call(name, payload).then((r) => ({ ok: r ?? null }), (e) => e.code)
  return { calls: petalbookShell.calls, events: petalbookShell.events, info: await code('shell.info'), unknown: await code('share.send', {}), badBar: await code('nav.bar', { active: 'x' }),
    script: await code('link.openExternal', { url: 'javascript:alert(1)' }), own: await code('link.openExternal', { url: location.origin + '/me' }), file: await code('link.openExternal', { url: 'file:///etc/hosts' }) }
}))
note('served', await p.run(async () => {
  const ask = async (path, options) => { const r = await fetch(path, options); return [r.status, r.headers.get('content-type')] }
  return { data: await ask('/api/meta'), page: await ask('/me'), missing: await ask('/nothing.js'), device: await ask('/device/api/x'), post: await ask('/me', { method: 'POST' }), policy: (await fetch('/')).headers.get('content-security-policy')?.slice(0, 40) }
}))
note('frames', await p.run(async () => {
  const frame = async (tag, at) => { const f = document.createElement(tag); f[tag === 'object' ? 'data' : 'src'] = at; document.body.append(f); await new Promise((r) => setTimeout(r, 2500)); let text, shell; try { text = f.contentDocument?.body?.innerText?.slice(0, 60); shell = typeof f.contentWindow?.petalbookShell } catch (e) { text = e.name } f.remove(); return { text, shell } }
  return { frame: await frame('iframe', '/api/meta'), object: await frame('object', '/api/meta'), encoded: await frame('iframe', '/%61pi/meta'), doubled: await frame('iframe', '//' + location.host + '//api/meta'), long: await frame('iframe', '/api/meta?' + 'x'.repeat(5000)), own: await frame('iframe', '/favicon.svg') }
}))
await p.run(() => { window.__mark = 1; const f = Object.assign(document.createElement('form'), { method: 'get', action: '/api/meta' }); document.body.append(f); f.submit() }); await sleep(3000)
note('a form to /api', await p.run(() => ({ at: location.pathname, same: window.__mark === 1, text: document.body.innerText.slice(0, 40) })).catch((e) => ({ page: e.message })))
stop(); start(HOME); await sleep(3000)
const q = await page(); await atHome(q)
await q.run(() => { window.__mark = 1; const f = Object.assign(document.createElement('form'), { method: 'post', action: '/api/meta' }); document.body.append(f); f.submit() }); await sleep(3000)
note('a posted form to /api', await q.run(() => ({ at: location.href, same: window.__mark === 1, text: document.body.innerText.slice(0, 40) })).catch((e) => ({ page: e.message })))
stop(); start(HOME); await sleep(3000)
const r = await page(); await atHome(r)
await r.run(() => { window.__mark = 1; location.href = 'https://example.com/' }); await sleep(4000)
note('another site', { ...(await r.run(() => ({ at: location.href, same: window.__mark === 1 }))), front: inFront() })
stop(); start(HOME); await sleep(3000)
const w = await page(); await atHome(w)
const open = (href) => w.run((to) => { const a = Object.assign(document.createElement('a'), { href: to, target: '_blank', rel: 'noopener' }); document.body.append(a); a.click(); a.remove() }, href)
await w.run(() => { window.__mark = 1 })
await open('https://example.com/'); await sleep(4000); note('a link to a new window, another site', { front: inFront() }); start(); await sleep(2000)
await open('/me'); await sleep(5000); note('a link to a new window, ours', { ...(await w.run(() => ({ at: location.pathname }))), front: inFront() })
w.send('Page.crash').catch(() => {}); await sleep(8000); const v = await page(); note('the process ends after new windows', { at: await v.run(() => location.pathname), app: inFront() })
process.exit(0)
