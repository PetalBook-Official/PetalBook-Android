// How a write of the page goes to the app in pieces, and a long answer comes back: node --test tools/unit
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import path from 'node:path'

const script = readFileSync(path.join(import.meta.dirname, '../../app/src/main/assets/bridge.js'), 'utf8')
  .replace('__CALLS__', '["engine.request"]').replace('__EVENTS__', '[]').replace('__SIGN_INS__', '[]')

// The app: `answers` gets each whole request and the reply to it.
function page(answers) {
  const port = {}, messages = []
  let writing
  const say = (m) => queueMicrotask(() => port.onmessage({ data: JSON.stringify(m) }))
  port.postMessage = (m) => {
    messages.push(m)
    const { id, name, payload } = JSON.parse(m)
    if (name === 'engine.request') writing = { ...payload, body: Buffer.alloc(0) }
    else if (name === 'engine.part') writing.body = Buffer.concat([writing.body, Buffer.from(payload.data, 'base64')])
    else return say({ id, result: {} })
    if (writing.body.length < writing.size) return say({ id, result: null })
    answers(writing, (m) => say({ id, ...m }))
  }
  const window = { petalbookNative: port, fetch: async () => {} }
  window.top = window
  const URLs = class extends URL {}
  URLs.createObjectURL = URLs.revokeObjectURL = () => ''
  vm.runInNewContext(script, { window, URL: URLs, Blob, location: new URL('https://a.test/'), addEventListener() {}, history: {}, navigator: {}, console, Headers, TypeError, TextEncoder })
  return { messages, write: (body, method = 'PUT') => window.petalbookShell.call('engine.request', { method, path: '/device/api/x', headers: { A: 'b' }, body }) }
}
const plain = (x) => JSON.parse(JSON.stringify(x))

test('what is written arrives byte for byte, and no message is long', async () => {
  const text = 'Ümlaut 🌼 marigold.\u0000\r\n'.repeat(20_000)
  let got
  const p = page((w, reply) => { got = w; reply({ result: { status: 200, headers: { ETag: '1' } } }) })
  assert.deepEqual(plain(await p.write(text)), { status: 200, headers: { ETag: '1' }, body: '' })
  assert.equal(got.body.toString(), text)
  assert.deepEqual([got.method, got.path, got.headers], ['PUT', '/device/api/x', { A: 'b' }])
  assert.ok(p.messages.every((m) => m.length < 64 * 1024))
})
test('one without a body is one message', async () => {
  const p = page((w, reply) => reply({ result: { status: 204, headers: {} } }))
  for (const body of ['', undefined]) assert.equal((await p.write(body, 'DELETE')).status, 204)
  assert.equal(p.messages.filter((m) => m.includes('engine.')).length, 2)
})
test('a long answer is put together', async () => {
  const p = page((w, reply) => { reply({ part: 'one 🌼' }); reply({ part: ' two' }); reply({ result: { status: 409, headers: {} } }) })
  assert.deepEqual(plain(await p.write('x')), { status: 409, headers: {}, body: 'one 🌼 two' })
})
test('two at once are not mixed, and one that waits for its answer holds up nobody', async () => {
  const got = [], long = 'a'.repeat(100_000)
  let answer
  const p = page((w, reply) => {
    got.push(w.body.toString())
    const say = () => reply({ result: { status: 200, headers: {} } })
    if (w.body.toString() === long) answer = say
    else say()
  })
  const first = p.write(long)
  assert.equal((await p.write('b'.repeat(100_000))).status, 200)
  assert.deepEqual(got.map((t) => t[0] + t.length), ['a100000', 'b100000'])
  answer()
  assert.equal((await first).status, 200)
})
test('a refusal is one, and the next goes on', async () => {
  let n = 0
  const p = page((w, reply) => reply(n++ ? { result: { status: 200, headers: {} } } : { code: 'failed' }))
  await assert.rejects(p.write('x'), { code: 'failed' })
  assert.equal((await p.write('y')).status, 200)
})
