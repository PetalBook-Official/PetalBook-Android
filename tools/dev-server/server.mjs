// The server of a debug build, on this computer only: a proxy that knows the one name in server.json and refuses every
// other. It answers for it over https, with Core's sample data under /api.
//   tools/dev-server/certs.sh
//   node tools/dev-server/server.mjs [port] [port of Core's sample data]
import { readFileSync } from 'node:fs'
import { createServer, request } from 'node:http'
import { createServer as createSecure } from 'node:https'
import path from 'node:path'

const here = import.meta.dirname
const [port = 21500, data = 21510] = process.argv.slice(2).map(Number)
const host = new URL(JSON.parse(readFileSync(path.join(here, '../../server.json'), 'utf8')).origin).host
const file = (name) => readFileSync(path.join(here, 'certs', name))

const site = createSecure({ key: file('server.key'), cert: file('server.crt') }, (req, res) => {
  // The interface is in the app: whatever else is asked for here is a fault of the app.
  if (!req.url.startsWith('/api/')) return res.writeHead(404).end()
  const on = request({ host: '127.0.0.1', port: data, path: req.url, method: req.method, headers: { ...req.headers, host: `127.0.0.1:${data}` } }, (from) => {
    res.writeHead(from.statusCode, from.headers)
    from.pipe(res)
  })
  on.on('error', () => (res.headersSent ? res.destroy() : res.writeHead(502).end()))
  res.on('close', () => on.destroy())
  req.pipe(on)
})
const proxy = createServer((_, res) => res.writeHead(403).end())
proxy.on('connect', (req, socket, head) => {
  socket.on('error', () => {})
  if (req.url !== `${host}:443`) return socket.end('HTTP/1.1 403 Forbidden\r\n\r\n')
  socket.write('HTTP/1.1 200 OK\r\n\r\n')
  if (head.length) socket.unshift(head)
  site.emit('connection', socket)
})
proxy.listen(port, '127.0.0.1', () => console.log(`${host} on 127.0.0.1:${port}, data from ${data}`))
