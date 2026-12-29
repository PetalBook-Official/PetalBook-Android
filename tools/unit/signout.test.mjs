// What stays in the page's store after a sign-out: node --test tools/unit
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import path from 'node:path'

const script = (name) => readFileSync(path.join(import.meta.dirname, '../../app/src/main/assets', name), 'utf8')
class Store extends Map {
  get length() { return this.size }
  key(i) { return [...this.keys()][i] ?? null }
  getItem(k) { return this.get(k) ?? null }
  removeItem(k) { this.delete(k) }
}
async function run(name, { takes, there = null, local = {}, session = {}, answer, frame = false } = {}) {
  const said = [], asked = []
  const window = { petalbookNative: { postMessage: (m) => said.push(JSON.parse(m)) } }
  window.top = frame ? {} : window
  const localStorage = new Store(Object.entries(local)), sessionStorage = new Store(Object.entries(session))
  const fetch = async (...a) => { asked.push(a); if (!answer) throw new TypeError('no network'); return answer }
  vm.runInNewContext(script(name).replace('__TAKES__', takes ?? '__TAKES__').replace("'__THERE__'", JSON.stringify(there)), { window, localStorage, sessionStorage, fetch })
  await new Promise((r) => setTimeout(r, 5))
  return { said, asked, local: [...localStorage.keys()].sort(), session: sessionStorage.size }
}
const answer = (body, ok = true) => ({ ok, json: async () => body })

test('everything goes but text that was not sent', async () => {
  const unsent = { 'pb.draft.u/s/p': '{"v":1}', 'pb.draft.u/s/q/t': 'not json', 'pb.draft2.u/s/p': '{}', 'pb.source.u/s/p': '{}', 'pb.source.old.u/s/p': '[]', 'pb.capture.u.s': 'a note', 'pb.template-draft.u': '{}', 'pb.todo-out.u': '[{}]', 'pb.note-sent.u.s': '{}', 'pb.shared.a1': '{}', 'pb.shared.#made': '[]' }
  const rest = { 'pb.draft.u/s/r': '{"v":1,"confirmed":"3"}', 'pb.saved.u/s/p': '1', 'petalbook.lastAccount': '{}', 'pb.signedIn': 'u', 'pb.prefs.mirror': '{}', 'pb.share-to.u': '{}', other: 'x' }
  const r = await run('signout.js', { local: { ...rest, ...unsent }, session: { a: '1' } })
  assert.deepEqual(r.local, Object.keys(unsent).sort())
  assert.equal(r.session, 0)
  assert.deepEqual(r.said.map((m) => m.name), ['storage.cleared'])
  assert.equal(r.asked.length, 0)
})
test('where no text is to stay everything goes', async () => {
  const r = await run('signout.js', { takes: 'ALL', local: { 'pb.draft.u/s/p': '{}', 'pb.capture.u.s': 'a', x: '1' }, session: { a: '1' } })
  assert.deepEqual([r.local, r.session, r.said.length], [[], 0, 1])
})
test('what is asked once on a device is not asked again after a sign-out', async () => {
  for (const takes of ['ALL', 'ALL_BUT_TEXTS', 'IN_PLACE', 'NOTHING']) {
    const r = await run('signout.js', { takes, local: { 'pb.keep-asked.u': '1', 'pb.onboarding.u': '"done"', 'pb.onboarding': '1', 'pb.signedIn': 'u' } })
    assert.deepEqual([takes, r.local], [takes, takes === 'NOTHING' ? ['pb.keep-asked.u', 'pb.onboarding', 'pb.onboarding.u'] : ['pb.keep-asked.u', 'pb.onboarding.u']])
  }
})
test('in a page that goes on for somebody else, what was typed and the page itself stay', async () => {
  const r = await run('signout.js', { takes: 'IN_PLACE', local: { 'pb.draft.u/s/p': '{}', x: '1' }, session: { a: '1' } })
  assert.deepEqual([r.local, r.session, r.said], [['pb.draft.u/s/p'], 1, []])
})
test('where text is kept only the word of who was signed in goes', async () => {
  const rest = { 'pb.draft.u/s/p': '{}', 'pb.draft.u/s/r': '{"confirmed":"3"}', 'pb.prefs.mirror': '{}', x: '1' }
  const r = await run('signout.js', { takes: 'NOTHING', local: { ...rest, 'pb.signedIn': 'u' } })
  assert.deepEqual([r.local, r.said.map((m) => m.name)], [Object.keys(rest).sort(), ['storage.cleared']])
})
test('the word of somebody who has signed in since stays, and nobody else\'s', async () => {
  for (const takes of ['IN_PLACE', 'ALL_BUT_TEXTS']) for (const [mark, there, stays] of [['new', 'new', true], ['old', 'new', false], ['new', null, false], ['', null, false], ['null', null, false]]) {
    const r = await run('signout.js', { takes, there, local: { 'pb.draft.u/s/p': '{}', 'pb.signedIn': mark, x: '1' } })
    assert.deepEqual([takes, mark, r.local], [takes, mark, stays ? ['pb.draft.u/s/p', 'pb.signedIn'] : ['pb.draft.u/s/p']])
  }
})
test('a frame does nothing', async () => {
  const r = await run('signout.js', { local: { a: '1' }, frame: true })
  assert.deepEqual([r.local, r.said], [['a'], []])
})
test('in doubt the server is asked, no redirect followed, and nothing taken away', async () => {
  for (const [body, payload] of [[{ user: null }, { over: true, why: false }], [{ user: { id: 'u' } }, { over: false, why: false }], [{ user: null, endedReason: 'admin' }, { over: true, why: true }]]) {
    const r = await run('session.js', { local: { a: '1' }, answer: answer(body) })
    assert.deepEqual(r.said, [{ id: 0, name: 'session.said', payload }])
    assert.deepEqual(r.local, ['a'])
    assert.equal(r.asked[0][1].redirect, 'error')
  }
})
test('no answer, or not the server\'s, says nothing', async () => {
  for (const a of [undefined, answer({}, false), answer({ hello: 1 }), answer(null)]) assert.deepEqual((await run('session.js', { answer: a })).said, [])
})
