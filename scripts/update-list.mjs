#!/usr/bin/env node
// Makes and signs the list of releases for the build of the website (docs/updates.md), where the key is kept:
//   node scripts/update-list.mjs key --key updates-key.pem
//   node scripts/update-list.mjs code --version 1.2.0-rc.1
//   node scripts/update-list.mjs add --key … --files app/build/outputs/apk/site/release [--list <the current updates.json>] [--channel beta] --out <folder>
//   node scripts/update-list.mjs withdraw --key … --version 1.1.0 --list … --out <folder>
// While the key is changed, --key is given twice: the new one, and the one that the apps in use know.
// It makes no key and prints none but the public half.
import { createHash, createPrivateKey, createPublicKey, sign, verify } from 'node:crypto'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { parseArgs } from 'node:util'

/** As the app has it: it refuses a larger one. */
const MOST_SERIAL = 1_000_000
const signedBytes = (text) => Buffer.from(`petalbook-android-updates-v1\n${text}`, 'utf8')
export const publicHalf = (key) => Buffer.from(createPublicKey(key).export({ format: 'jwk' }).x, 'base64url').toString('base64')

/** `versionCode`, as app/build.gradle.kts makes it of a version: a release comes after all of its candidates. */
export function codeOf(version) {
  channelOf(version)
  const [major, minor, patch, candidate = 99] = version.split(/[.-]rc\.|\./).map(Number)
  if (major > 2099 || minor > 99 || patch > 99 || (version.includes('-') && candidate > 98)) throw new Error('the version is too large for the version codes of Android: the second and third number stay below 100, a candidate below 99')
  return (major * 10_000 + minor * 100 + patch) * 100 + candidate
}

/** The channel of a version, whose list its app reads: `beta` for a candidate. */
export const channelOf = (version) => {
  if (!/^(0|[1-9]\d{0,8})(\.(0|[1-9]\d{0,8})){2}(-rc\.[1-9]\d{0,8})?$/.test(version)) throw new Error('a version is three numbers, and -rc.<number> for a candidate')
  return version.includes('-') ? 'beta' : 'stable'
}

export function signList(list, keys) {
  if (!keys.length || keys.some((key) => key.asymmetricKeyType !== 'ed25519')) throw new Error('a key is not an Ed25519 key')
  const signed = JSON.stringify(list)
  return `${JSON.stringify({ signed, signatures: keys.map((key) => sign(null, signedBytes(signed), key).toString('base64')) })}\n`
}

// The app looks more closely: this one only keeps a list from being continued that is not ours.
export function readList(text, keys) {
  const { signed, signatures } = JSON.parse(text)
  const good = keys.some((key) => {
    const raw = Buffer.from(key, 'base64')
    if (raw.length !== 32) throw new Error('a key must be the 32 bytes of an Ed25519 public key, in base64')
    const half = createPublicKey({ key: { kty: 'OKP', crv: 'Ed25519', x: raw.toString('base64url') }, format: 'jwk' })
    return signatures.some((one) => verify(null, signedBytes(signed), half, Buffer.from(one, 'base64')))
  })
  if (!good) throw new Error('the list is not signed with this key')
  const list = JSON.parse(signed)
  if (list.v !== 1 || !['stable', 'beta'].includes(list.channel) || !Number.isInteger(list.serial) || list.serial < 1 || list.serial >= MOST_SERIAL || !Array.isArray(list.releases)) throw new Error('the list has the wrong form')
  return list
}

// The package that Gradle made, with what it says of it.
export function packageIn(folder) {
  const { applicationId, variantName, elements } = JSON.parse(readFileSync(join(folder, 'output-metadata.json'), 'utf8'))
  if (applicationId !== 'app.petalbook.android' || !/^site/.test(variantName) || elements?.length !== 1) throw new Error(`${folder} does not hold the build for the website`)
  const { versionCode, versionName, outputFile } = elements[0]
  channelOf(versionName)
  return { version: versionName, code: versionCode, data: readFileSync(join(folder, outputFile)) }
}

/** The lowest Android the app runs on, as its build has it. */
export const lowestSystem = () => Number(/minSdk = (\d+)/.exec(readFileSync(new URL('../app/build.gradle.kts', import.meta.url), 'utf8'))[1])

export function withRelease(list, { version, code, data, arch }, system, channel = channelOf(version), date = new Date().toISOString().slice(0, 10)) {
  const before = list?.releases ?? []
  if (channel === 'stable' && channelOf(version) !== 'stable') throw new Error('a candidate is not offered to everybody')
  if (list && list.channel !== channel) throw new Error(`the list is the one of ${list.channel}`)
  if (before.some((r) => r.code >= code || r.version === version)) throw new Error('the list has this version already, or a later one: raise versionCode and versionName')
  const name = `PetalBook-${version}-android.apk`
  const one = { os: 'android', name, size: data.length, sha512: createHash('sha512').update(data).digest('hex'), system, ...(arch ? { arch } : {}) }
  return { list: { v: 1, channel, serial: (list?.serial ?? 0) + 1, releases: [{ version, code, date, packages: [one] }, ...before] }, name }
}

export function withoutRelease(list, version) {
  const releases = list.releases.filter((r) => r.version !== version)
  if (releases.length === list.releases.length) throw new Error('this version is not in the list')
  return { ...list, serial: list.serial + 1, releases }
}

function main() {
  const { values, positionals } = parseArgs({
    allowPositionals: true,
    options: { key: { type: 'string', multiple: true }, channel: { type: 'string' }, version: { type: 'string' }, files: { type: 'string' }, list: { type: 'string' }, out: { type: 'string' } },
  })
  const need = (name) => values[name] ?? (() => { throw new Error(`--${name} is missing`) })()
  if (positionals[0] === 'code') return console.log(codeOf(need('version')))
  const keys = need('key').map((file) => createPrivateKey(readFileSync(file)))
  const own = keys.map(publicHalf)
  if (positionals[0] === 'key') return console.log(own.join('\n'))
  const old = values.list ? readList(readFileSync(values.list, 'utf8'), own) : null
  const out = need('out')
  let list
  if (positionals[0] === 'add') {
    if (!old) console.error('No --list: this begins at number 1 and without earlier releases. An app that has seen another list refuses it.')
    const made = packageIn(need('files'))
    const added = withRelease(old, made, lowestSystem(), values.channel)
    list = added.list
    mkdirSync(out, { recursive: true })
    writeFileSync(join(out, added.name), made.data)
  } else if (positionals[0] === 'withdraw') {
    need('list')
    list = withoutRelease(old, need('version'))
    mkdirSync(out, { recursive: true })
  } else throw new Error('say "key", "add" or "withdraw"')
  writeFileSync(join(out, 'updates.json'), signList(list, keys))
  console.log(`${join(out, 'updates.json')}: ${list.channel}, list ${list.serial}, ${list.releases.map((r) => `${r.version} (${r.code})`).join(', ') || 'no release'}`)
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  try {
    main()
  } catch (error) {
    console.error(error.message)
    process.exit(1)
  }
}
