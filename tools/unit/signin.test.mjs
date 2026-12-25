// Which requests' bodies the page's script hands over to the app: node --test tools/unit
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import path from 'node:path'

const script = readFileSync(path.join(import.meta.dirname, '../../app/src/main/assets/bridge.js'), 'utf8')
  .replace('__CALLS__', '[]').replace('__EVENTS__', '[]').replace('__SIGN_INS__', '["GET /api/session","POST /api/login"]')

function page({ carries = false, refuses = false, failed = false } = {}) {
  const calls = [], sent = [], port = {}
  const reply = (m) => queueMicrotask(() => port.onmessage({ data: JSON.stringify(m) }))
  port.postMessage = (m) => {
    const { id, name, payload } = JSON.parse(m)
    calls.push([name, payload])
    if (name === 'document.starts') return reply({ id, result: { insets: {}, carries } })
    reply(name === 'request.body' && refuses ? { id, code: 'denied' } : { id, result: '1' })
  }
  const window = { petalbookNative: port, fetch: async (url, init) => { sent.push([url, init]); return { headers: new Map(failed ? [['PetalBook-Failed', '1']] : []) } } }
  window.top = window
  const URLs = class extends URL {}
  URLs.createObjectURL = URLs.revokeObjectURL = () => ''
  vm.runInNewContext(script, { window, URL: URLs, Blob, location: new URL('https://a.test/'), addEventListener() {}, history: {}, navigator: {}, console, Headers, TypeError })
  return { sent, fetch: window.fetch, bodies: () => calls.filter(([name]) => name === 'request.body').map(([, p]) => p.text), event: (event, payload) => port.onmessage({ data: JSON.stringify({ event, payload }) }) }
}
const login = ['/api/login', { method: 'POST', body: '{"a":1}', headers: { Accept: 'x' } }]

test('nothing is handed over while no sign-in is open', async () => {
  const p = page()
  await p.fetch(...login)
  assert.deepEqual([p.bodies(), p.sent], [[], [login]])
})
test('the body of a sign-in is, and is numbered', async () => {
  const p = page({ carries: true })
  await p.fetch(...login)
  assert.deepEqual(p.bodies(), ['{"a":1}'])
  assert.deepEqual({ ...p.sent[0][1].headers }, { accept: 'x', 'PetalBook-Body': '1' })
  p.event('carries', { carries: false })
  await p.fetch(...login)
  assert.equal(p.bodies().length, 1)
})
test('of any other request it is not, open or not', async () => {
  const p = page({ carries: true })
  for (const [url, method] of [['/api/spaces/s/pages/p', 'PUT'], ['/api/spaces/s/pages', 'POST'], ['/api/login', 'PUT'], ['/api/login/x', 'POST'], ['https://b.test/api/login', 'POST'], ['/api/session', 'GET'], ['/api/session?x=1', undefined]])
    await p.fetch(url, { method, body: method && method !== 'GET' ? 'text' : undefined })
  await p.fetch('/api/login', { method: 'POST', body: new Blob(['x']) })
  assert.deepEqual(p.bodies(), [])
  assert.ok(p.sent.every(([, init]) => !init.headers))
})
test('what the app does not take goes as it is', async () => {
  const p = page({ carries: true, refuses: true })
  await p.fetch(...login)
  assert.deepEqual(p.sent, [login])
})
test('a request that did not get there fails as in a browser', async () => {
  await assert.rejects(page({ carries: true, failed: true }).fetch(...login), { name: 'TypeError' })
})
