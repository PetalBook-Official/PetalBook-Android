// The workflows of a release, and signing with keys that are made here: node --test tools/unit
import assert from 'node:assert/strict'
import { execFileSync, spawnSync } from 'node:child_process'
import { existsSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'

const root = fileURLToPath(new URL('../..', import.meta.url))
const workflows = join(root, '.github/workflows')
const text = (name) => readFileSync(join(workflows, name), 'utf8')
/** Name and text of each job. */
const jobs = (name) => new Map(text(name).split(/^jobs:\n/m)[1].split(/^(?= {2}[a-z]+:\n)/m).map((job) => [/^ {2}([a-z]+):/m.exec(job)?.[1], job]))

test('no name of a tag or input gets into a shell line as text', () => {
  for (const name of readdirSync(workflows)) {
    let inside = -1
    for (const line of text(name).split('\n')) {
      const indent = line.search(/\S/), run = /^(\s*(?:- )?)run:/.exec(line)
      if (run) inside = run[1].length
      else if (indent >= 0 && indent <= inside) inside = -1
      if (inside >= 0) assert.ok(!line.includes('${{'), `${name}: ${line.trim()}`)
    }
  }
})

test('keys are in the jobs that publish, and never beside Gradle or npm', () => {
  const secrets = (job) => [...new Set([...job.matchAll(/secrets\.([A-Z_]+)/g)].map((m) => m[1]))].sort()
  const build = jobs('build.yml'), publish = jobs('publish.yml')
  assert.deepEqual([...build].filter(([, job]) => secrets(job).length).map(([name, job]) => [name, secrets(job)]), [['packages', ['FIREBASE_FILE', 'TEST_SERVER']]])
  for (const [name, job] of publish) {
    assert.ok(!/gradlew|npm |npx |setup-java|cache: (npm|gradle)/.test(job), name)
    if (secrets(job).length) assert.match(job, /\n {4}environment: release\n/, name)
    if (/contents: write/.test(job)) assert.deepEqual(secrets(job), [], name)
  }
  assert.deepEqual([secrets(publish.get('check')), secrets(publish.get('attach'))], [[], []])
  assert.ok(secrets(publish.get('play')).every((name) => name.startsWith('PLAY_')))
  assert.ok(secrets(publish.get('website')).every((name) => !name.startsWith('PLAY_')))
  // The proof comes before every job that signs or sends.
  assert.match(publish.get('check'), /gh attestation verify/)
  for (const name of ['play', 'website']) assert.match(publish.get(name), /\n {4}needs: check\n/)
  // Actions are named by their content.
  for (const name of readdirSync(workflows)) for (const [, used] of text(name).matchAll(/uses: (\S+)/g)) assert.match(used, /@[0-9a-f]{40}$/)
})

test('a package is signed with the key that is given, and only with the right one for the website', (t) => {
  const folder = mkdtempSync(join(tmpdir(), 'pb-sign-')), at = (name) => join(folder, name), STORE_PASSWORD = 'throwaway-1'
  t.after(() => rmSync(folder, { recursive: true }))
  execFileSync('keytool', ['-genkeypair', '-storetype', 'PKCS12', '-keystore', at('key.p12'), '-storepass', STORE_PASSWORD, '-alias', 'some name', '-keyalg', 'RSA', '-keysize', '2048', '-dname', 'CN=test'], { stdio: 'ignore' })
  const zip = (name, ...files) => execFileSync('python3', ['-Ic', 'import sys,zipfile\nz=zipfile.ZipFile(sys.argv[1],"w")\nfor f in sys.argv[2:]: z.writestr(f,f*9)', at(name), ...files])
  zip('PetalBook-1.0.0-play-unsigned.aab', 'base/a', 'base/b'); zip('PetalBook-1.0.0-android-unsigned.apk', 'a')
  const sign = (env, ...args) => spawnSync(join(root, 'scripts/sign-release.sh'), args, { encoding: 'utf8', env: { ...process.env, STORE_PASSWORD, ...env } })
  const aab = at('PetalBook-1.0.0-play-unsigned.aab')
  const wrong = sign({ STORE_PASSWORD: 'other-1' }, 'play', aab, at('key.p12'))
  assert.deepEqual([wrong.status, /password/.test(wrong.stderr), existsSync(at('PetalBook-1.0.0-play.aab'))], [1, true, false])
  const done = sign({}, 'play', aab, at('key.p12'))
  assert.equal(done.status, 0, done.stderr)
  assert.ok(!(done.stdout + done.stderr).includes(STORE_PASSWORD))
  assert.match(execFileSync('jarsigner', ['-verify', at('PetalBook-1.0.0-play.aab')], { encoding: 'utf8' }), /jar verified/)
  const site = sign({}, 'site', at('PetalBook-1.0.0-android-unsigned.apk'), at('key.p12'))
  assert.deepEqual([site.status, /not the app signing key/.test(site.stderr), existsSync(at('PetalBook-1.0.0-android.apk'))], [1, true, false])
  assert.deepEqual(readdirSync(folder).filter((name) => name.startsWith('.sign')), [])

  const same = (one, two) => spawnSync('python3', ['-I', join(root, 'scripts/same-package.py'), at(one), at(two)]).status
  assert.equal(same('PetalBook-1.0.0-play-unsigned.aab', 'PetalBook-1.0.0-play.aab'), 0)
  for (const [name, ...files] of [['more', 'base/a', 'base/b', 'c'], ['less', 'base/a'], ['twice', 'base/a', 'base/b', 'base/b']]) {
    zip(name, ...files)
    assert.equal(same('PetalBook-1.0.0-play-unsigned.aab', name), 1, name)
  }
})
