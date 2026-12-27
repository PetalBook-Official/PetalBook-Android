// What the page hands over to be saved: node --test tools/unit
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import path from 'node:path'

const script = readFileSync(path.join(import.meta.dirname, '../../app/src/main/assets/bridge.js'), 'utf8').replace('__CALLS__', '[]').replace('__EVENTS__', '[]').replace('__SIGN_INS__', '[]')

/** [refuses]: the number of the part that the app does not take. */
function page({ refuses } = {}) {
  const calls = [], on = {}, port = {}
  let parts = 0
  const reply = (id, name) => {
    const code = name === 'file.part' && ++parts === refuses ? 'failed' : undefined
    port.onmessage({ data: JSON.stringify({ id, ...(code ? { code } : { result: name === 'file.begin' ? 7 : name === 'document.starts' ? { insets: {}, carries: false } : null }) }) })
  }
  port.postMessage = (m) => { const { id, name, payload } = JSON.parse(m); calls.push([name, payload]); queueMicrotask(() => reply(id, name)) }
  class HTMLAnchorElement {
    constructor(href, download, target = '') { this.href = href; this.download = download; this.target = target; const u = new URL(href); this.origin = u.origin; this.pathname = u.pathname; this.protocol = u.protocol }
    hasAttribute() { return this.download !== undefined }
  }
  class FileReader {
    async readAsDataURL(blob) { this.result = `data:;base64,${Buffer.from(await blob.arrayBuffer()).toString('base64')}`; this.onload() }
  }
  const URLs = class extends URL {}
  let n = 0
  URLs.createObjectURL = () => `blob:https://a.test/${++n}`
  URLs.revokeObjectURL = () => {}
  const window = { petalbookNative: port, fetch: async () => {} }
  window.top = window
  const globals = { window, URL: URLs, Blob, Uint8Array, TextEncoder, atob, HTMLAnchorElement, FileReader, location: new URL('https://a.test/s/x'), addEventListener: (name, f) => (on[name] = f), history: {}, navigator: { userActivation: { isActive: true } }, console }
  vm.runInNewContext(script, globals)
  const press = (href, download, more = {}) => {
    let stopped = false
    on.click({ defaultPrevented: false, button: 0, composedPath: () => [{}, new HTMLAnchorElement(href, download, more.target)], preventDefault: () => (stopped = true), ...more })
    return stopped
  }
  const pressed = (is) => (globals.navigator.userActivation.isActive = is)
  const settled = () => new Promise((r) => setTimeout(r, 60))
  return { calls, press, pressed, settled, port, URLs, files: () => calls.filter(([name]) => name.startsWith('file.')), bytes: () => Buffer.concat(calls.filter(([name]) => name === 'file.part').map(([, p]) => Buffer.from(p.data, 'base64'))) }
}

test("a file of the server's is fetched by the app", async () => {
  const p = page()
  assert.equal(p.press('https://a.test/api/drop/1/file', '会议.pdf'), true)
  await p.settled()
  assert.deepEqual(p.files(), [['file.fetch', { url: 'https://a.test/api/drop/1/file', name: '会议.pdf' }]])
})
test("a file of the engine's is too, and not one of the other place's", async () => {
  const p = page()
  assert.equal(p.press('https://a.test/device/api/spaces/s/export?format=md', ''), true)
  assert.equal(p.press('https://a.test/device/local/api/spaces/s/export?format=md', ''), false)
  await p.settled()
  assert.deepEqual(p.files(), [['file.fetch', { url: 'https://a.test/device/api/spaces/s/export?format=md', name: '' }]])
})
test('any other link is left alone, and one that the page took', async () => {
  const p = page()
  for (const [href, name, more] of [['https://a.test/api/x', undefined], ['https://b.test/api/x', 'x'], ['https://b.test/x', undefined, { target: '_blank' }], ['https://b.test/x', undefined, { defaultPrevented: true }], ['mailto:a@b.test', undefined], ['https://a.test/assets/x.js', 'x'], ['https://a.test/api/x', 'x', { defaultPrevented: true }], ['https://a.test/api/x', 'x', { button: 1 }]])
    assert.equal(p.press(href, name, more), false)
  assert.deepEqual(p.files(), [])
})
test('a link to another site goes to the browser, and not through the web view', async () => {
  const p = page()
  assert.equal(p.press('https://b.test/x?y=1', undefined), true)
  assert.equal(p.press('https://a.test:8443/x', undefined, { target: '_self' }), true)
  await p.settled()
  p.pressed(false)
  assert.equal(p.press('https://b.test/unasked', undefined), false)
  assert.deepEqual(p.calls.filter(([name]) => name === 'link.openExternal').map(([, { url }]) => url), ['https://b.test/x?y=1', 'https://a.test:8443/x'])
})
test('what the page made comes whole, in parts', async () => {
  const p = page(), bytes = Buffer.alloc(100_001, 'päge')
  const url = p.URLs.createObjectURL(new Blob([bytes], { type: 'text/csv' }))
  assert.equal(p.press(url, '统计.csv'), true)
  await p.settled()
  assert.deepEqual(p.files().map(([name]) => name), ['file.begin', 'file.part', 'file.part', 'file.part', 'file.end'])
  assert.deepEqual(p.files()[0][1], { name: '统计.csv', type: 'text/csv', size: 100_001 })
  assert.deepEqual(p.files().at(-1)[1], { file: 7, whole: true })
  assert.ok(p.bytes().equals(bytes))
  // No message is longer than what the app reads.
  assert.ok(p.calls.every(([, payload]) => JSON.stringify(payload).length < 63_000))
})
test('an address that was given back leads nowhere', async () => {
  const p = page(), url = p.URLs.createObjectURL(new Blob(['x']))
  p.URLs.revokeObjectURL(url)
  p.press(url, 'x')
  await p.settled()
  assert.deepEqual(p.files(), [])
})
test('what is written into the address itself', async () => {
  for (const [url, text] of [['data:text/plain;base64,5L2g5aW9', '你好'], ['data:text/plain,a%2Cb%20%E4%BD%A0', 'a,b 你'], ['data:,', '']]) {
    const p = page()
    p.press(url, 'x.txt')
    await p.settled()
    assert.equal(p.bytes().toString(), text)
    assert.equal(p.files().at(-1)[1].whole, true)
  }
})
test('once the app takes no more, the rest is not sent', async () => {
  const p = page({ refuses: 2 })
  p.press(p.URLs.createObjectURL(new Blob([Buffer.alloc(200_000)])), 'x')
  await p.settled()
  assert.deepEqual(p.files().map(([name]) => name), ['file.begin', 'file.part', 'file.part', 'file.end'])
  assert.equal(p.files().at(-1)[1].whole, false)
})
test('a link that is in no document', async () => {
  const p = page(), url = p.URLs.createObjectURL(new Blob(['abc']))
  p.port.onmessage({ data: JSON.stringify({ event: 'file.wanted', payload: { url } }) })
  await p.settled()
  assert.equal(p.bytes().toString(), 'abc')
})
