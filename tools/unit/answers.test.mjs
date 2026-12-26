// What a sign-out takes of the page's databases and caches, and what it leaves: node --test tools/unit
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import path from 'node:path'

const script = readFileSync(path.join(import.meta.dirname, '../../app/src/main/assets/answers.js'), 'utf8')
/**
 * `stuck`: a database that cannot be deleted (`error`), or of which nothing is heard (`silent`). `answered`: false for a page that a web view was
 * given as a text (`loadDataWithBaseURL`): it has databases and caches, but asked for its service workers it refuses.
 */
async function run({ databases = [], stores = [], workers = [], stuck = {}, answered = true } = {}) {
  const there = { databases: new Set(databases), stores: new Set(stores), workers: new Set(workers) }
  const said = []
  const deleteDatabase = (name) => {
    const asked = {}
    if (stuck[name] !== 'silent') queueMicrotask(() => stuck[name] ? asked.onerror() : (there.databases.delete(name), asked.onsuccess()))
    return asked
  }
  await vm.runInNewContext(script, {
    window: { petalbookAnswers: { postMessage: (m) => said.push(m) } },
    // The person's texts: this script has no business there.
    localStorage: new Proxy({}, { get: () => assert.fail('localStorage') }),
    indexedDB: { databases: async () => [...there.databases].map((name) => ({ name, version: 1 })), deleteDatabase },
    caches: { keys: async () => [...there.stores], delete: async (name) => there.stores.delete(name) },
    navigator: { serviceWorker: { getRegistrations: async () => {
      if (!answered) throw new DOMException("Failed to execute 'getRegistrations' on 'ServiceWorkerContainer': The document is in an invalid state.", 'InvalidStateError')
      return [...there.workers].map((w) => ({ unregister: async () => there.workers.delete(w) }))
    } } },
    // The 2 s are over at once, but after everything that answers.
    setTimeout: (work, ms, ...a) => setTimeout(work, ms / 100, ...a),
  })
  return { said, databases: [...there.databases], stores: [...there.stores], workers: [...there.workers] }
}

test('databases, caches and service workers go', async () => {
  assert.deepEqual(await run({ databases: ['pb.answers', 'another'], stores: ['x'], workers: ['w'] }), { said: ['gone'], databases: [], stores: [], workers: [] })
})
test('with nothing there it is said as well', async () => assert.deepEqual((await run()).said, ['gone']))
test('one that fails or says nothing keeps no other', async () => {
  for (const how of ['error', 'silent']) assert.deepEqual(await run({ databases: ['stuck', 'pb.answers'], stores: ['x'], workers: ['w'], stuck: { stuck: how } }), { said: ['left'], databases: ['stuck'], stores: [], workers: [] })
})
test('in a page that cannot say which service workers there are, it is not said that they are gone', async () => {
  assert.deepEqual(await run({ databases: ['pb.answers'], workers: ['w'], answered: false }), { said: ['left'], databases: [], stores: [], workers: ['w'] })
})
