// The server of a debug build, on this computer only: a proxy that knows the one address in server.json, or in
// PETALBOOK_ORIGIN as the build does, and refuses every other. It answers for it over https, with what a server on this
// computer says under /api: Core's sample data, or PetalBook's own server (REAL=1), which has real sessions.
//   tools/dev-server/certs.sh
// `id.<host>` is a made-up company's sign-in (provider.mjs), for a server that is told to use it.
//   node tools/dev-server/server.mjs [port] [port of the server with the data] [port for the checks: /api/check/… and /company/check without the page]
// For the checks: /api/check/logout?hold=before|after|no has the next sign-outs wait for ever, before the server hears of them or
// after it has done them; /api/check/drafts?hold=yes|no has the server out of order for every text that is typed; /api/check/redirect?to=… sends on to another address, and the site
// `elsewhere.<host>`, or another port of the host, prints what reaches it. /api/check/file?size=… is a file to save: name, type, status; seconds, how long it takes; cut, the byte
// after which the line breaks, with once=yes the first time only, or with stalls=yes says nothing more; length=no, its size is not said. It prints whether the session came along.
// And for this computer itself, not through the app: http://127.0.0.1:<port>/slow?ms=… has every answer wait that long, with ms=never for ever.
// SECRETS names a file outside the repository that gets every token, session and code that passes, so that they can be looked for in the
// phone's log (made-up accounts only); /api/check/returned gives the last address a provider's sign-in came back with.
// /api/check/hold?path=…&hold=before|after|no does the same for any one path, and status=404 (or another) answers it in the server's place:
// for a server without a sign-in for apps, /api/app/signin; with json=… it says that, once. app=yes: only to the app itself, which asks with its credential, and not to the page. slow=… lets the answer wait so many milliseconds. What the app's sign-in asks for is printed, with the names of what it carries.
import { appendFileSync, readFileSync } from 'node:fs'
import { createServer, request } from 'node:http'
import { createServer as createSecure } from 'node:https'
import path from 'node:path'
import { provider } from './provider.mjs'

const here = import.meta.dirname
const [port = 21500, data = 21510, checkPort] = process.argv.slice(2).map(Number)
const { hostname, host, port: own } = new URL(process.env.PETALBOOK_ORIGIN || JSON.parse(readFileSync(path.join(here, '../../server.json'), 'utf8')).origin)
const file = (name) => readFileSync(path.join(here, 'certs', name))
const keys = { key: file('server.key'), cert: file('server.crt') }

/** Every byte tells where it is, so that a piece that is missing or twice there shows. */
const piece = (at, n) => Buffer.from(Uint8Array.from({ length: n }, (_, i) => ((at + i) * 31 + ((at + i) >> 8) * 17) & 255))
const seen = new Set()
async function give(req, res) {
  const q = new URL(req.url, 'https://x').searchParams, size = Number(q.get('size')), again = q.get('once') && seen.has(req.url), cut = again ? size : Number(q.get('cut') ?? size), name = q.get('name')
  seen.add(req.url)
  console.log('file', JSON.stringify({ name, method: req.method, session: /petalbook_session=/.test(req.headers.cookie ?? ''), names: Object.keys(req.headers) }))
  res.writeHead(Number(q.get('status') ?? 200), {
    'content-type': q.get('type') ?? 'application/octet-stream',
    ...(q.get('length') === 'no' ? {} : { 'content-length': size }),
    ...(name === null ? {} : { 'content-disposition': `attachment; filename="file"; filename*=UTF-8''${encodeURIComponent(name)}` }),
  })
  const step = 65_536, wait = (Number(q.get('seconds') ?? 0) * 1000 * step) / size
  for (let at = 0; at < cut && !res.destroyed; at += step) {
    if (!res.write(piece(at, Math.min(step, cut - at)))) await new Promise((r) => { res.once('drain', r); res.once('close', r) })
    if (wait) await new Promise((r) => setTimeout(r, wait))
  }
  if (cut < size) q.get('stalls') || setTimeout(() => res.destroy(), 300)
  else res.end()
}

let hold = 'no', drafts = 'no', pause = '0'
const holds = new Map()
let returned = null
const counts = new Map()
const secrets = (...all) => { for (const s of all.flat()) if (process.env.SECRETS && s && s.length > 11) appendFileSync(process.env.SECRETS, s + '\n', { mode: 0o600 }) }
const sessions = (cookies) => [cookies ?? []].flat().map((c) => /petalbook_session=([^;]+)/.exec(c)?.[1])
/** Every string of an answer that a person or a page must not find. */
const inside = (text) => { try { const { secret, access_token, refresh_token } = JSON.parse(text); return [secret, access_token, refresh_token] } catch { return [] } }
const site = createSecure(keys, async (req, res) => {
  // The interface is in the app: whatever else is asked for here is a fault of the app.
  if (!/^\/(api|oauth|app\/callback|\.well-known)\//.test(req.url)) return res.writeHead(404).end()
  const at = req.url.split('?')[0]
  if (at === '/api/check/hold') {
    const q = new URL(req.url, 'https://x').searchParams
    holds.set(q.get('path'), { hold: q.get('hold') ?? 'no', status: Number(q.get('status') ?? 0), json: q.get('json'), app: q.get('app') === 'yes', slow: Number(q.get('slow') ?? 0) })
    return res.writeHead(204).end()
  }
  if (at === '/api/check/count') return res.writeHead(200, { 'content-type': 'text/plain' }).end(String(counts.get(new URL(req.url, 'https://x').searchParams.get('path')) ?? 0))
  counts.set(at, (counts.get(at) ?? 0) + 1)
  if (at === '/api/check/returned') return res.writeHead(200, { 'content-type': 'text/plain' }).end(returned ?? '')
  secrets(req.headers['petalbook-signin'], req.headers.authorization?.slice(7), sessions(req.headers.cookie))
  const wish = holds.get(at)
  const { hold: isHeld = 'no', status, json, slow } = wish?.app && !req.headers.authorization ? {} : wish ?? {}
  if (/^\/(api\/(app|login|logout)|oauth|app)\b/.test(at) || 'petalbook-signin' in req.headers) console.log('signs', JSON.stringify({ time: new Date().toISOString().slice(11, 23), method: req.method, at, secret: 'petalbook-signin' in req.headers, bearer: 'authorization' in req.headers, session: /petalbook_session=/.test(req.headers.cookie ?? ''), app: req.headers['petalbook-client'], held: isHeld, status }))
  if (status) {
    if (json) holds.delete(at)
    return res.writeHead(status, { 'content-type': 'application/json', 'petalbook-api': '1' }).end(json ?? '{"error":"not_found"}')
  }
  // For tools/checks/push.mjs: what the app says of its address is taken, and written down.
  if (process.env.PUSHES && at === '/api/app/push') {
    let body = ''
    for await (const part of req) body += part
    appendFileSync(process.env.PUSHES, JSON.stringify({ method: req.method, body: body ? JSON.parse(body) : null }) + '\n', { mode: 0o600 })
    return res.writeHead(204).end()
  }
  const to = req.url.startsWith('/api/check/redirect?') && new URL(req.url, 'https://x').searchParams.get('to')
  if (to) return res.writeHead(307, { location: to }).end()
  if (req.url.startsWith('/api/check/file?')) return void give(req, res)
  if (req.url.startsWith('/api/check/logout?hold=')) {
    hold = req.url.split('=')[1]
    return res.writeHead(204).end()
  }
  if (req.url.startsWith('/api/check/drafts?hold=')) {
    drafts = req.url.split('=')[1]
    return res.writeHead(204).end()
  }
  if (pause === 'never') return
  if (pause !== '0') await new Promise((r) => setTimeout(r, Number(pause)))
  if (drafts === 'yes' && req.method === 'PUT' && /\/pages\/[^/]+(\/draft)?$/.test(req.url.split('?')[0])) return res.writeHead(503).end()
  const held = req.url === '/api/logout' && hold !== 'no' ? hold : isHeld
  if (held === 'before') return
  const on = request({ host: '127.0.0.1', port: data, path: req.url, method: req.method, headers: { ...req.headers, host: process.env.REAL ? host : `127.0.0.1:${data}` } }, async (from) => {
    if (held === 'after') return from.resume()
    if (slow) await new Promise((r) => setTimeout(r, slow))
    secrets(sessions(from.headers['set-cookie']))
    const to = from.headers.location
    if (to?.includes('/app/callback/')) { returned = to; secrets(new URL(to).searchParams.get('code'), new URL(to).searchParams.get('state')) }
    if (/^\/(oauth\/token|api\/app\/signin)/.test(at)) { let text = ''; from.on('data', (d) => (text += d)).on('end', () => secrets(inside(text))) }
    res.writeHead(from.statusCode, from.headers)
    from.pipe(res)
  })
  on.on('error', () => (res.headersSent ? res.destroy() : res.writeHead(502).end()))
  res.on('close', () => on.destroy())
  req.pipe(on)
})
const elsewhere = createSecure(keys, (req, res) => {
  // The names of the headers alone, but for those that may say something of the app or the page.
  const { origin, referer, 'x-requested-with': app } = req.headers
  console.log('elsewhere', JSON.stringify({ at: req.headers.host, method: req.method, url: req.url, names: Object.keys(req.headers), origin, referer, app }))
  res.writeHead(200, { 'content-type': 'image/svg+xml', 'access-control-allow-origin': '*' }).end('<svg xmlns="http://www.w3.org/2000/svg"/>')
})
const signsIn = provider(`https://id.${hostname}`)
const company = createSecure(keys, signsIn)
if (checkPort)
  createServer((req, res) => {
    if (req.url.startsWith('/company/check?')) { req.url = req.url.slice(8); void signsIn(req, res) }
    else if (req.url.startsWith('/api/check/')) site.emit('request', req, res)
    else res.writeHead(404).end()
  }).listen(checkPort, '127.0.0.1')
const proxy = createServer((req, res) => {
  if (!req.url.startsWith('/slow?ms=')) return res.writeHead(403).end()
  pause = req.url.split('=')[1]
  res.writeHead(204).end()
})
proxy.on('connect', (req, socket, head) => {
  socket.on('error', () => {})
  const [name, asked] = req.url.split(':')
  const to = req.url === `${hostname}:${own || 443}` ? site : req.url === `id.${hostname}:443` ? company : name === hostname || (name === `elsewhere.${hostname}` && asked === '443') ? elsewhere : null
  if (!to) return socket.end('HTTP/1.1 403 Forbidden\r\n\r\n')
  socket.write('HTTP/1.1 200 OK\r\n\r\n')
  if (head.length) socket.unshift(head)
  to.emit('connection', socket)
})
proxy.listen(port, '127.0.0.1', () => console.log(`${host} on 127.0.0.1:${port}, data from ${data}`))
