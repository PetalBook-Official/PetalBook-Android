import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { createHash, generateKeyPairSync } from 'node:crypto'
import { mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { publicHalf, readList } from '../../scripts/update-list.mjs'

const tool = new URL('../../scripts/update-list.mjs', import.meta.url).pathname

test('a list is begun, continued, passed on to another key and thinned out', (t) => {
  const folder = mkdtempSync(join(tmpdir(), 'list-'))
  t.after(() => rmSync(folder, { recursive: true }))
  const at = (name) => join(folder, name)
  const keys = ['one', 'two'].map((name) => {
    const { privateKey } = generateKeyPairSync('ed25519')
    writeFileSync(at(`${name}.pem`), privateKey.export({ type: 'pkcs8', format: 'pem' }))
    return publicHalf(privateKey)
  })
  const build = (code, versionName, variantName = 'siteRelease') => {
    mkdirSync(at('built'), { recursive: true })
    writeFileSync(at('built/app.apk'), `package ${code}`)
    writeFileSync(at('built/output-metadata.json'), JSON.stringify({ applicationId: 'app.petalbook.android', variantName, elements: [{ versionCode: code, versionName, outputFile: 'app.apk' }] }))
  }
  const run = (...args) => execFileSync(process.execPath, [tool, ...args], { encoding: 'utf8', stdio: 'pipe' })
  const add = (key, ...more) => run('add', '--key', at(`${key}.pem`), '--files', at('built'), '--out', at('out'), ...more)
  const list = (key) => readList(readFileSync(at('out/updates.json'), 'utf8'), [key])
  const continues = ['--list', at('out/updates.json')]

  assert.equal(run('key', '--key', at('one.pem')).trim(), keys[0])
  build(3, '1.0.0')
  add('one')
  const sha512 = createHash('sha512').update('package 3').digest('hex')
  assert.deepEqual(list(keys[0]).releases[0].packages, [{ os: 'android', name: 'PetalBook-1.0.0-android.apk', size: 9, sha512, system: 30 }])
  assert.throws(() => add('one', ...continues), /raise versionCode/)
  build(4, '1.1.0')
  add('one', ...continues)
  assert.deepEqual([list(keys[0]).serial, list(keys[0]).releases.map((r) => r.code)], [2, [4, 3]])
  assert.throws(() => list(keys[1]), /not signed/)
  build(5, '1.2.0')
  assert.throws(() => add('two', ...continues), /not signed/)
  // While the key is changed both sign, and an app that knows either is served.
  add('two', ...continues, '--key', at('one.pem'))
  assert.deepEqual(list(keys[0]), list(keys[1]))
  run('withdraw', '--key', at('two.pem'), '--version', '1.1.0', '--out', at('out'), ...continues)
  assert.deepEqual([list(keys[1]).serial, list(keys[1]).releases.map((r) => r.version)], [4, ['1.2.0', '1.0.0']])
  assert.deepEqual(readdirSync(at('out')).sort(), ['PetalBook-1.0.0-android.apk', 'PetalBook-1.1.0-android.apk', 'PetalBook-1.2.0-android.apk', 'updates.json'])
  assert.throws(() => list(keys[0]), /not signed/)
  build(6, '1.3.0', 'playRelease')
  assert.throws(() => add('two', ...continues), /website/)
  // A candidate never comes into the list that everybody reads, and a release may come into the one of the testers.
  build(6, '1.3.0-rc.1')
  assert.throws(() => add('two', ...continues), /the one of stable/)
  assert.throws(() => add('two', ...continues, '--channel', 'stable'), /not offered to everybody/)
  add('two')
  build(7, '1.3.0')
  add('two', ...continues, '--channel', 'beta')
  assert.deepEqual([list(keys[1]).channel, list(keys[1]).releases.map((r) => r.version)], ['beta', ['1.3.0', '1.3.0-rc.1']])
})
