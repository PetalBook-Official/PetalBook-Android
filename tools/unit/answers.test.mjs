// What a sign-out takes of the page's databases and caches, and what it leaves: node --test tools/unit
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import path from 'node:path'

const script = readFileSync(path.join(import.meta.dirname, '../../app/src/main/assets/answers.js'), 'utf8')
/** `stuck`: a database that cannot be deleted (`error`), or of which nothing is heard (`silent`). */
async function run({ local = {}, databases = [], stores = [], workers, stuck = {} } = {}) {
  const there = { local: new Map(Object.entries(local)), databases: new Set(databases), stores: new Set(stores), workers: new Set(workers) }
  const said = []
  const deleteDatabase = (name) => {
    const asked = {}
    if (stuck[name] !== 'silent') queueMicrotask(() => stuck[name] ? asked.onerror() : (there.databases.delete(name), asked.onsuccess()))
    return asked
  }
  await vm.runInNewContext(script, {
    window: { petalbookAnswers: { postMessage: (m) => said.push(m) } },
    localStorage: { removeItem: (k) => there.local.delete(k) },
    indexedDB: { databases: async () => [...there.databases].map((name) => ({ name, version: 1 })), deleteDatabase },
    caches: { keys: async () => [...there.stores], delete: async (name) => there.stores.delete(name) },
    navigator: workers ? { serviceWorker: { getRegistrations: async () => workers.map((w) => ({ unregister: async () => there.workers.delete(w) })) } } : {},
    // The 5 s are over at once, but after everything that answers.
    setTimeout: (work, ms, ...a) => setTimeout(work, ms / 100, ...a),
  })
  return { said, local: [...there.local.keys()], databases: [...there.databases], stores: [...there.stores], workers: [...there.workers] }
}
const texts = { 'pb.draft.u/s/p': '{}', 'pb.capture.u.s': 'a note', 'pb.source.u/s/p': '{}', 'pb.prefs.mirror': '{}' }

test('the answers of the server go, and every text stays', async () => {
  const r = await run({ local: { ...texts, 'pb.signedIn': 'u' }, databases: ['pb.answers', 'another'], stores: ['x'], workers: ['w'] })
  assert.deepEqual(r, { said: ['gone'], local: Object.keys(texts), databases: [], stores: [], workers: [] })
})
test('with nothing there it is said as well', async () => assert.deepEqual((await run()).said, ['gone']))
test('one that fails or says nothing keeps no other, nor the word of who was signed in', async () => {
  for (const how of ['error', 'silent']) {
    const r = await run({ local: { ...texts, 'pb.signedIn': 'u' }, databases: ['stuck', 'pb.answers'], stores: ['x'], stuck: { stuck: how } })
    assert.deepEqual(r, { said: ['left'], local: Object.keys(texts), databases: ['stuck'], stores: [], workers: [] })
  }
})
