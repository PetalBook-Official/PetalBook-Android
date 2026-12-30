// Google Play's side of a release, against a stand-in for its API: node --test tools/unit
import assert from 'node:assert/strict'
import { generateKeyPairSync } from 'node:crypto'
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:http'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { Play, settings } from '../../scripts/play.mjs'
import { codeOf } from '../../scripts/update-list.mjs'

const account = JSON.stringify({ type: 'service_account', client_email: 'releases@example.test', private_key: generateKeyPairSync('rsa', { modulusLength: 2048 }).privateKey.export({ type: 'pkcs8', format: 'pem' }) })

/** Holds what is committed; an edit is a copy until then. [fails]: path and answer of what goes wrong. */
async function google(t, { bundles = [], tracks = {}, fails = {}, isDraft = false } = {}) {
  const live = { bundles, tracks }, seen = []
  let edit = null
  const http = createServer(async (request, response) => {
    const parts = []
    for await (const part of request) parts.push(part)
    const body = Buffer.concat(parts), path = request.url.replace(/^.*app\.petalbook\.android\//, '').replace('edits/1', 'edit')
    const say = (value, status = 200) => response.writeHead(status, { 'content-type': 'application/json' }).end(JSON.stringify(value))
    if (request.url === '/token') return say({ access_token: 'bearer' })
    assert.equal(request.headers.authorization, 'Bearer bearer')
    seen.push(`${request.method} ${path}`)
    const wrong = fails[`${request.method} ${path}`]
    if (wrong) return say({ error: { message: wrong[1] } }, wrong[0])
    if (path === 'edits') { edit = structuredClone(live); return say({ id: '1' }) }
    if (path === 'edit:commit' && isDraft && Object.entries(edit.tracks).some(([track, all]) => all.some((r) => r.status !== 'draft' && !live.tracks[track]?.some((old) => old.name === r.name)))) return say({ error: { message: 'Only releases with status draft may be created on draft app.' } }, 400)
    if (path === 'edit:commit') { Object.assign(live, edit); return say({ id: '1' }) }
    if (request.method === 'DELETE') { edit = null; return response.writeHead(204).end() }
    if (path === 'edit/bundles') return say(edit.bundles.length ? { bundles: edit.bundles } : {})
    if (path.startsWith('edit/bundles?')) { const one = { versionCode: Number(body.toString()) }; edit.bundles.push(one); return say(one) }
    const track = /^edit\/tracks\/(\w+)$/.exec(path)?.[1]
    if (request.method === 'PUT') edit.tracks[track] = JSON.parse(body).releases
    return say({ track, releases: edit.tracks[track] })
  })
  await new Promise((go) => http.listen(0, '127.0.0.1', go))
  const folder = mkdtempSync(join(tmpdir(), 'pb-play-'))
  t.after(() => { http.closeAllConnections(); http.close(); rmSync(folder, { recursive: true }) })
  const base = `http://127.0.0.1:${http.address().port}`, said = []
  const play = new Play({ account, base, tokens: `${base}/token`, say: (line) => said.push(line) })
  const put = (version, code = codeOf(version)) => { writeFileSync(join(folder, 'aab'), String(code)); return play.publish(version, join(folder, 'aab')) }
  return { live, seen, said, play, put }
}
const held = (releases) => (releases ?? []).map((r) => `${r.name} ${r.status}${r.userFraction ? ` ${r.userFraction}` : ''}`)
const one = (version, status = 'completed') => ({ name: version, versionCodes: [String(codeOf(version))], status })

test('a candidate goes to internal testing, and a repeat changes nothing', async (t) => {
  const g = await google(t, { bundles: [{ versionCode: 10001 }], tracks: { internal: [one('0.1.0-rc.1')] } })
  await g.put('0.1.0-rc.2')
  assert.deepEqual([g.live.bundles.map((b) => b.versionCode), held(g.live.tracks.internal), g.live.tracks.production], [[10001, 10002], ['0.1.0-rc.2 completed'], undefined])
  g.seen.length = 0
  assert.equal(await g.put('0.1.0-rc.2'), false)
  assert.ok(!g.seen.some((line) => /PUT|commit|uploadType/.test(line)), g.seen.join())
  await assert.rejects(g.put('0.1.0-rc.1'), /later version/)
})

test('a release goes to a part of the phones first, and to the testers', async (t) => {
  const g = await google(t, { tracks: { internal: [one('1.1.0-rc.3')], production: [one('1.0.0')] } })
  await g.put('1.1.0')
  assert.deepEqual([held(g.live.tracks.production), held(g.live.tracks.internal)], [['1.1.0 inProgress 0.1', '1.0.0 completed'], ['1.1.0 completed']])
  // One that was not everywhere yet gives way, and what is everywhere stays.
  g.live.tracks.internal = [one('1.2.0-rc.1')]
  await g.put('1.1.1')
  assert.deepEqual([held(g.live.tracks.production), held(g.live.tracks.internal)], [['1.1.1 inProgress 0.1', '1.0.0 completed'], ['1.2.0-rc.1 completed']])
  // The very first is for everybody: there is nothing to spread it over.
  const first = await google(t)
  await first.put('1.0.0')
  assert.deepEqual(held(first.live.tracks.production), ['1.0.0 completed'])
})

test('withdrawn: it goes to no further phone, and never comes back by a repeat', async (t) => {
  const g = await google(t, { tracks: { production: [one('1.0.0')] } })
  await g.put('1.1.0')
  await g.play.withdraw('1.1.0')
  assert.deepEqual(held(g.live.tracks.production), ['1.1.0 halted 0.1', '1.0.0 completed'])
  await assert.rejects(g.put('1.1.0'), /was withdrawn/)
  assert.equal(await g.play.withdraw('1.0.0'), false)
  assert.match(g.said.at(-1), /^::warning::.*higher version/)
})

test('whatever fails, nothing of the edit is left, and the reason is said', async (t) => {
  const missing = await google(t, { fails: { 'POST edits': [404, 'Package not found: app.petalbook.android.'] } })
  await assert.rejects(missing.put('0.1.0-rc.1'), /very first one has to be uploaded by hand/)
  const denied = await google(t, { fails: { 'POST edits': [403, 'The caller does not have permission'] } })
  await assert.rejects(denied.put('0.1.0-rc.1'), /Users and permissions/)
  const full = await google(t, { fails: { 'POST edit:commit': [400, 'No room'] } })
  await assert.rejects(full.put('0.1.0-rc.1'), /No room/)
  assert.deepEqual([full.live.bundles, full.seen.at(-1)], [[], 'DELETE edit'])
  const other = await google(t)
  await assert.rejects(other.put('0.1.0-rc.1', 7), /version code 7/)
  assert.deepEqual(other.live.bundles, [])
})

test('while Google calls the app a draft, the package waits in the console for a click', async (t) => {
  const g = await google(t, { isDraft: true, tracks: { internal: [one('0.1.0-rc.1')] } })
  await g.put('0.1.0-rc.2')
  assert.deepEqual([held(g.live.tracks.internal), g.live.bundles.length], [['0.1.0-rc.2 draft', '0.1.0-rc.1 completed'], 1])
  assert.match(g.said.at(-1), /^::warning::.*send it out there/)
  // Sent out by hand meanwhile, a repeat leaves it.
  g.live.tracks.internal = [one('0.1.0-rc.2')]
  assert.equal(await g.put('0.1.0-rc.2'), false)
})

test('what the environment lacks is said by name, and no value is repeated', () => {
  const full = { PLAY_SERVICE_ACCOUNT: account, PLAY_UPLOAD_STORE: 'A'.repeat(200), PLAY_UPLOAD_STORE_PASSWORD: 'x' }
  assert.deepEqual(settings(full), [])
  assert.deepEqual(settings({}).map((line) => line.split(':')[0]), Object.keys(full))
  const wrong = settings({ ...full, PLAY_SERVICE_ACCOUNT: '{"secret-1":1}', PLAY_UPLOAD_STORE: 'secret-2' })
  assert.equal(wrong.length, 2)
  assert.ok(!wrong.join().includes('secret-'))
})
