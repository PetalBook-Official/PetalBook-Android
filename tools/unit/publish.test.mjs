// Publishing the package for the website, into a folder of this computer: node --test tools/unit
import assert from 'node:assert/strict'
import { generateKeyPairSync } from 'node:crypto'
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, readlinkSync, rmSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:http'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { infoOf, packageOf, publish, publishRelease, settings, withdraw } from '../../scripts/publish.mjs'
import { Folder } from '../../scripts/publish-target.mjs'
import { codeOf, publicHalf, readList, signList } from '../../scripts/update-list.mjs'

const pair = () => generateKeyPairSync('ed25519').privateKey
const key = pair(), half = publicHalf(key)
const whole = (...versions) => [...versions.flatMap((v) => [packageOf(v), infoOf(v)]), 'android.json', 'updates.json'].sort()
const data = (version, more = '') => Buffer.from(`package ${version} ${more}`.padEnd(3000, 'x'))

async function site(t) {
  const web = mkdtempSync(join(tmpdir(), 'pb-pub-'))
  for (const channel of ['stable', 'beta']) mkdirSync(join(web, channel))
  // The fixed addresses as the server's rules make them.
  const http = createServer((request, response) => {
    const [, channel, what] = /^\/(\w+)\/download\/([a-z.-]+)$/.exec(request.url) ?? [], link = channel && join(web, channel, 'android.json')
    if (what === 'android-apk') {
      const version = existsSync(link) && /^PetalBook-(.+)-android\.json$/.exec(readlinkSync(link))?.[1]
      return version ? response.writeHead(302, { location: `/${channel}/PetalBook-${version}-android.apk` }).end() : response.writeHead(404).end()
    }
    const file = what ? link : join(web, request.url)
    if (!existsSync(file)) return response.writeHead(404).end()
    response.end(readFileSync(file))
  })
  await new Promise((go) => http.listen(0, '127.0.0.1', go))
  t.after(() => { http.closeAllConnections(); http.close(); rmSync(web, { recursive: true }) })
  const at = `http://127.0.0.1:${http.address().port}`, said = []
  const read = (keys) => (text) => { const list = readList(text, keys); return { serial: list.serial, versions: list.releases.map((r) => r.version) } }
  const common = { key, keys: [half], knownTo: () => [half], read: read([half]), pause: 0, say: (line) => said.push(line) }
  const place = (channel) => ({ target: new Folder(join(web, channel)), address: `${at}/${channel}` })
  const options = (version, over = {}) => ({ ...common, version, channel: 'stable', ...place(over.channel ?? 'stable'), prerelease: version.includes('-'), data: data(version), ...over })
  return {
    web, at, said, read, common, place,
    put: (version, over) => publish(options(version, over)),
    back: (version, over) => withdraw(options(version, over)),
    all: (version) => publishRelease({ ...options(version), place }),
    names: (channel = 'stable') => readdirSync(join(web, channel)).sort(),
    list: (channel = 'stable') => readList(readFileSync(join(web, channel, 'updates.json'), 'utf8'), [half]),
    leads: async (channel = 'stable') => (await fetch(`${at}/${channel}/download/android-apk`, { redirect: 'manual' })).headers.get('location'),
  }
}
const versions = (list) => list.releases.map((r) => r.version)

/** Fails before the nth change of the target. */
function failing(target, at) {
  let changes = 0
  const change = (what) => (...args) => { if (++changes === at) throw new Error('interrupted'); return target[what](...args) }
  return { list: () => target.list(), get: (...args) => target.get(...args), put: change('put'), remove: change('remove'), link: change('link') }
}

test('interrupted at any point the version before stays whole, and a repeat finishes it', async (t) => {
  // The package, the list, the file about the version, the switch, the removal.
  for (let at = 1; at <= 5; at++) {
    const s = await site(t)
    await s.put('1.0.0'); await s.put('1.1.0')
    await assert.rejects(s.put('1.2.0', { target: failing(s.place('stable').target, at) }), /interrupted/, `change ${at}`)
    assert.deepEqual(versions(s.list()), at <= 2 ? ['1.1.0', '1.0.0'] : ['1.2.0', '1.1.0'])
    assert.equal(await s.leads(), `/stable/${packageOf(at <= 4 ? '1.1.0' : '1.2.0')}`)
    for (const r of s.list().releases) assert.ok(s.names().includes(r.packages[0].name))
    await s.put('1.2.0')
    assert.deepEqual([s.list().serial, versions(s.list()), s.names()], [3, ['1.2.0', '1.1.0'], whole('1.1.0', '1.2.0')])
    // And once more nothing is changed at all.
    await s.put('1.2.0', { target: failing(s.place('stable').target, 1) })
  }
})

test('a lower version, another file under the same one, and a release that GitHub sees otherwise are refused', async (t) => {
  const s = await site(t)
  await s.put('1.2.0')
  const before = s.names()
  await assert.rejects(s.put('1.1.0'), /1\.2\.0 is published already/)
  await assert.rejects(s.put('1.2.0', { data: data('1.2.0', 'other') }), /another file/)
  await assert.rejects(s.put('1.3.0', { prerelease: true }), /pre-release/)
  await assert.rejects(s.put('1.3.0-rc.1'), /channel beta only/)
  await assert.rejects(s.put('1.3.0', { key: pair() }), /not one of the app's keys/)
  assert.deepEqual(s.names(), before)
})

test('testers get the release that their candidates led to, and no one else gets a candidate', async (t) => {
  const s = await site(t)
  await s.all('1.0.0'); await s.all('1.1.0-rc.1'); await s.all('1.1.0-rc.10')
  assert.deepEqual([versions(s.list()), versions(s.list('beta'))], [['1.0.0'], ['1.1.0-rc.10', '1.1.0-rc.1']])
  await s.all('1.1.0')
  assert.deepEqual([versions(s.list()), versions(s.list('beta'))], [['1.1.0', '1.0.0'], ['1.1.0', '1.1.0-rc.10']])
  await s.all('1.2.0-rc.1')
  const signed = await s.all('1.1.1')
  assert.deepEqual([[...signed.keys()], versions(s.list('beta'))[0]], [['stable'], '1.2.0-rc.1'])
  assert.deepEqual([s.list().channel, s.list('beta').channel], ['stable', 'beta'])
  // The list of one in the place of the other is seen.
  writeFileSync(join(s.web, 'stable/updates.json'), readFileSync(join(s.web, 'beta/updates.json')))
  await assert.rejects(s.all('1.1.2'), /the one of beta/)
})

test('a version is withdrawn: the list, the fixed address and android.json go back', async (t) => {
  for (let at = 1; at <= 4; at++) {
    const s = await site(t)
    await s.put('1.0.0'); await s.put('1.1.0')
    // The list, the file about the version, the switch, the removal.
    await assert.rejects(s.back('1.1.0', { target: failing(s.place('stable').target, at) }), /interrupted/)
    await s.back('1.1.0')
    assert.deepEqual([s.list().serial, versions(s.list()), s.names()], [3, ['1.0.0'], whole('1.0.0')])
    assert.equal(await s.leads(), `/stable/${packageOf('1.0.0')}`)
    assert.equal(JSON.parse(readFileSync(join(s.web, 'stable/android.json'), 'utf8')).version, '1.0.0')
    await assert.rejects(s.back('1.0.0'), /no version before/)
    await s.put('1.1.1')
    assert.equal(s.list().serial, 4)
  }
})

test('a damaged android.json blocks nothing, and nothing that it may have named is lost on the way', async (t) => {
  for (const damage of ['', '{"version":', '{"version":"../x"}', 'null', null]) {
    const s = await site(t)
    await s.put('1.0.0'); await s.put('1.1.0')
    const file = join(s.web, 'stable', infoOf('1.1.0'))
    if (damage === null) rmSync(file); else writeFileSync(file, damage)
    await assert.rejects(s.put('1.2.0', { target: failing(s.place('stable').target, 2) }), /interrupted/)
    assert.ok(s.names().includes(packageOf('1.1.0')))
    await s.put('1.2.0')
    assert.deepEqual([await s.leads(), s.names()], [`/stable/${packageOf('1.2.0')}`, whole('1.1.0', '1.2.0').filter((name) => damage !== null || name !== infoOf('1.1.0'))])
    // Going back makes the file anew, whatever became of it.
    await s.back('1.2.0')
    assert.deepEqual([await s.leads(), s.names()], [`/stable/${packageOf('1.1.0')}`, whole('1.1.0')])
  }
})

test('a new signing key has to be known to the version before, or both sign', async (t) => {
  const s = await site(t)
  await s.put('1.0.0')
  const next = pair(), change = { key: next, keys: [publicHalf(next), half], read: s.read([publicHalf(next), half]) }
  await assert.rejects(s.put('1.1.0', change), /1\.0\.0 does not know the signing key/)
  assert.equal(s.list().serial, 1)
  const text = await s.put('1.1.0', { ...change, secondKey: key })
  for (const one of [half, publicHalf(next)]) assert.equal(readList(text, [one]).serial, 2)
  await s.put('1.2.0', { ...change, newKey: true })
  assert.throws(() => s.list(), /not signed/)
})

test('a list that the app would refuse, or reads otherwise, does not come into use', async (t) => {
  const s = await site(t)
  await s.put('1.0.0')
  const before = readFileSync(join(s.web, 'stable/updates.json'), 'utf8')
  await assert.rejects(s.put('1.1.0', { read: () => { throw new Error('the app would refuse this list') } }), /would refuse/)
  await assert.rejects(s.put('1.1.0', { read: () => ({ serial: 2, versions: ['1.0.0'] }) }), /reads something else/)
  // The public address still gives something else for the package.
  await assert.rejects(s.put('1.1.0', { fetch: async (url, o) => (url.endsWith('.apk') ? new Response('old') : fetch(url, o)) }), /public address.*android\.apk/)
  assert.equal(readFileSync(join(s.web, 'stable/updates.json'), 'utf8'), before)
})

test('the numbers go on from a list kept with a release if the server has lost its own', async (t) => {
  const s = await site(t)
  const first = await s.put('1.0.0'), second = await s.put('1.1.0')
  rmSync(join(s.web, 'stable/updates.json'))
  await s.put('1.2.0', { earlier: [first, 'nonsense', second, signList({ v: 1, channel: 'beta', serial: 90, releases: [] }, [key])] })
  assert.deepEqual([s.list().serial, versions(s.list())], [3, ['1.2.0', '1.1.0']])
})

test('version codes rise from candidate to release to the next, and stay within what Android takes', () => {
  const all = ['0.1.0-rc.1', '0.1.0-rc.2', '0.1.0-rc.10', '0.1.0', '0.1.1-rc.1', '0.1.1', '0.2.0-rc.98', '0.2.0', '1.0.0-rc.1', '1.0.0', '2099.99.99']
  const codes = all.map(codeOf)
  assert.deepEqual(codes, codes.toSorted((a, b) => a - b))
  assert.ok(new Set(codes).size === all.length && codes[0] > 2 && codes.at(-1) <= 2_100_000_000)
  for (const wrong of ['1.0', '1.0.0-rc.0', '1.0.0-rc.99', '1.100.0', '1.0.100', '2100.0.0', '01.0.0', '1.0.0-beta.1', 'main', '']) assert.throws(() => codeOf(wrong), wrong)
})

test('what the environment lacks is said by name, and no value is repeated', () => {
  const source = { address: 'https://updates.example/android', keys: [half] }
  const full = {
    UPDATES_KEY: key.export({ type: 'pkcs8', format: 'pem' }), UPLOAD_HOST: 'host.example', UPLOAD_PORT: '2022', UPLOAD_USER: 'someone', UPLOAD_KEY: '-----BEGIN OPENSSH PRIVATE KEY-----', UPLOAD_HOST_KEY: 'ssh-ed25519 AAAA',
    TAILSCALE_CLIENT_ID: 'a', TAILSCALE_AUDIENCE: 'b', TAILSCALE_TAG: 'tag:c',
  }
  assert.deepEqual(settings(full, source), [])
  const none = settings({}, { address: null, keys: [] })
  for (const name of [...Object.keys(full), 'updates.json']) assert.ok(none.some((line) => line.startsWith(name)), name)
  const wrong = settings({ ...full, UPDATES_KEY: 'secret-1', UPLOAD_HOST: '-osecret-2', UPLOAD_PORT: 'secret-3', APP_SIGNING_STORE: 'secret-4' }, source)
  assert.deepEqual(wrong.map((line) => line.split(/[: ]/)[0]), ['UPDATES_KEY', 'UPLOAD_HOST', 'UPLOAD_PORT', 'APP_SIGNING_STORE'])
  assert.ok(!wrong.join().includes('secret-'))
})
