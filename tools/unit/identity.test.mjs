// What the page knows of the app without asking: node --test tools/unit
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import path from 'node:path'

test('the version is there before the first script of the page', () => {
  const app = path.join(import.meta.dirname, '../../app')
  const script = readFileSync(path.join(app, 'src/main/assets/bridge.js'), 'utf8')
  // What Bridge.kt puts in, of which nothing is left out.
  const version = /versionName = "([^"]+)"/.exec(readFileSync(path.join(app, 'build.gradle.kts'), 'utf8'))[1]
  const given = { __PLACE__: 'account', __VERSION__: version, __CALLS__: "['shell.info']", __EVENTS__: '[]', __SIGN_INS__: '[]' }
  const sent = [], window = { petalbookNative: { postMessage: (m) => sent.push(JSON.parse(m).name) }, fetch() {} }
  window.top = window
  vm.runInNewContext(Object.entries(given).reduce((all, [name, value]) => all.replace(name, value), script), { window, URL, Blob, location: new URL('https://a.test/'), addEventListener() {}, history: {}, navigator: {}, console, Headers })
  const shell = window.petalbookShell
  assert.deepEqual([shell.bridge, shell.platform, shell.os, shell.place, shell.version], [1, 'android', 'android', 'account', version])
  assert.ok(Object.isFrozen(shell))
  assert.doesNotMatch(JSON.stringify(shell), /__/)
  assert.ok(!sent.includes('shell.info'))
})
