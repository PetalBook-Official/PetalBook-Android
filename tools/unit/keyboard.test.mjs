// What the page hears of a keyboard on the desk: node --test tools/unit
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import path from 'node:path'

const script = readFileSync(path.join(import.meta.dirname, '../../app/src/main/assets/bridge.js'), 'utf8').replace('__CALLS__', '[]').replace('__EVENTS__', '["keyboard.hardware"]').replace('__SIGN_INS__', '[]')

function page() {
  const port = { postMessage: () => {} }
  const window = { petalbookNative: port, fetch: async () => {} }
  window.top = window
  const URLs = class extends URL {}
  URLs.createObjectURL = URLs.revokeObjectURL = () => {}
  vm.runInNewContext(script, { window, URL: URLs, TextEncoder, location: new URL('https://a.test/'), addEventListener: () => {}, history: {}, navigator: {}, console })
  const says = (present) => port.onmessage({ data: JSON.stringify({ event: 'keyboard.hardware', payload: { present } }) })
  const listen = () => {
    const heard = []
    window.petalbookShell.on('keyboard.hardware', ({ present }) => heard.push(present))
    return heard
  }
  return { says, listen }
}

test('who listens from the start hears each word once', () => {
  const p = page(), heard = p.listen()
  assert.deepEqual(heard, [])
  p.says(false)
  p.says(true)
  assert.deepEqual(heard, [false, true])
})
test('who starts to listen later hears the last word, and only that', () => {
  const p = page()
  p.says(true)
  p.says(false)
  const heard = p.listen()
  assert.deepEqual(heard, [false])
  p.says(true)
  assert.deepEqual(heard, [false, true])
})
