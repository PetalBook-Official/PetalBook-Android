// The server of a debug build, on this computer only: a proxy that knows the one address in server.json, or in
// PETALBOOK_ORIGIN as the build does, and refuses every other. It answers for it over https, with what a server on this
// computer says under /api: Core's sample data, or PetalBook's own server (REAL=1), which has real sessions.
//   tools/dev-server/certs.sh
//   node tools/dev-server/server.mjs [port] [port of the server with the data]
// For the checks: /api/check/logout?hold=before|after|no has the next sign-outs wait for ever, before the server hears of them or
// after it has done them; /api/check/drafts?hold=yes|no has the server out of order for every text that is typed; /api/check/redirect?to=… sends on to another address, and the site `elsewhere.<host>`, or another port of the
// host, prints what reaches it.
import { readFileSync } from 'node:fs'
import { createServer, request } from 'node:http'
import { createServer as createSecure } from 'node:https'
import path from 'node:path'

const here = import.meta.dirname
const [port = 21500, data = 21510] = process.argv.slice(2).map(Number)
const { hostname, host, port: own } = new URL(process.env.PETALBOOK_ORIGIN || JSON.parse(readFileSync(path.join(here, '../../server.json'), 'utf8')).origin)
const file = (name) => readFileSync(path.join(here, 'certs', name))
const keys = { key: file('server.key'), cert: file('server.crt') }

let hold = 'no', drafts = 'no'
const site = createSecure(keys, (req, res) => {
  // The interface is in the app: whatever else is asked for here is a fault of the app.
  if (!req.url.startsWith('/api/')) return res.writeHead(404).end()
  const to = req.url.startsWith('/api/check/redirect?') && new URL(req.url, 'https://x').searchParams.get('to')
  if (to) return res.writeHead(307, { location: to }).end()
  if (req.url.startsWith('/api/check/logout?hold=')) {
    hold = req.url.split('=')[1]
    return res.writeHead(204).end()
  }
  if (req.url.startsWith('/api/check/drafts?hold=')) {
    drafts = req.url.split('=')[1]
    return res.writeHead(204).end()
  }
  if (drafts === 'yes' && req.method === 'PUT' && /\/pages\/[^/]+(\/draft)?$/.test(req.url.split('?')[0])) return res.writeHead(503).end()
  const held = req.url === '/api/logout' ? hold : 'no'
  if (held === 'before') return
  const on = request({ host: '127.0.0.1', port: data, path: req.url, method: req.method, headers: { ...req.headers, host: process.env.REAL ? host : `127.0.0.1:${data}` } }, (from) => {
    if (held === 'after') return from.resume()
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
const proxy = createServer((_, res) => res.writeHead(403).end())
proxy.on('connect', (req, socket, head) => {
  socket.on('error', () => {})
  const [name, asked] = req.url.split(':')
  const to = req.url === `${hostname}:${own || 443}` ? site : name === hostname || (name === `elsewhere.${hostname}` && asked === '443') ? elsewhere : null
  if (!to) return socket.end('HTTP/1.1 403 Forbidden\r\n\r\n')
  socket.write('HTTP/1.1 200 OK\r\n\r\n')
  if (head.length) socket.unshift(head)
  to.emit('connection', socket)
})
proxy.listen(port, '127.0.0.1', () => console.log(`${host} on 127.0.0.1:${port}, data from ${data}`))
