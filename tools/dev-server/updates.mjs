// The app's updates from a folder of this computer, over https and with ranges, for a trial (docs/updates.md):
//   tools/dev-server/certs.sh
//   node tools/dev-server/updates.mjs <port> <folder that scripts/update-list.mjs filled>
// SPEED: bytes a second, so that a download can be watched or broken off. It prints what is asked for.
import { createReadStream, readFileSync, statSync } from 'node:fs'
import { createServer } from 'node:https'
import path from 'node:path'

const [port, folder] = process.argv.slice(2)
const speed = Number(process.env.SPEED ?? Infinity)
const file = (name) => readFileSync(path.join(import.meta.dirname, 'certs', name))
createServer({ key: file('server.key'), cert: file('server.crt') }, async (req, res) => {
  const name = decodeURIComponent(req.url.slice(1)), range = /^bytes=(\d+)-$/.exec(req.headers.range ?? '')
  console.log(JSON.stringify({ time: new Date().toISOString().slice(11, 19), name, range: req.headers.range, headers: Object.keys(req.headers).join(' '), agent: req.headers['user-agent'] }))
  const at = path.join(folder, name)
  if (!/^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(name) || !statSync(at, { throwIfNoEntry: false })?.isFile()) return res.writeHead(404).end()
  const { size } = statSync(at), from = Number(range?.[1] ?? 0)
  if (from >= size) return res.writeHead(416).end()
  res.writeHead(range ? 206 : 200, { 'content-length': size - from, 'accept-ranges': 'bytes', 'cache-control': 'no-store', ...(range ? { 'content-range': `bytes ${from}-${size - 1}/${size}` } : {}) })
  for await (const part of createReadStream(at, { start: from, highWaterMark: 256 * 1024 })) {
    if (res.destroyed) return
    if (!res.write(part)) await new Promise((go) => { const on = () => { res.off('drain', on).off('close', on); go() }; res.on('drain', on).on('close', on) })
    if (speed < Infinity) await new Promise((go) => setTimeout(go, (part.length / speed) * 1000))
  }
  res.end()
}).listen(Number(port), '127.0.0.1', () => console.log(`https://localhost:${port} gives ${folder}`))
