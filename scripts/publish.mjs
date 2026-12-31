#!/usr/bin/env node
// Publishes the package for the website to the address that the app looks at (docs/release.md). As in PetalBook-Desktop (scripts/publish.ts), to the same server:
//   node scripts/publish.mjs settings                             says what the environment lacks
//   node scripts/publish.mjs --tag v1.2.0 --prerelease false --files <folder> --to sftp|<folder> [--earlier <folder of lists>] [--out <folder for the signed lists>]
//   node scripts/publish.mjs --withdraw --tag v1.2.0 --files <folder> --to …
// The folder holds stable and beta, as the server does. The keys come from the environment and are never printed; the one that signs the list is
// never written to a file. A repeat changes nothing that is right already.
import { execFileSync, spawnSync } from 'node:child_process'
import { createHash, createPrivateKey } from 'node:crypto'
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { isDeepStrictEqual, parseArgs } from 'node:util'
import { Folder, hostKeyOf, isHost, isUser, Sftp } from './publish-target.mjs'
import { channelOf, codeOf, lowestSystem, publicHalf, readList, signList, withoutRelease, withRelease } from './update-list.mjs'

const LIST = 'updates.json'
/** A link to the file about the version in use. The server's fixed address, and the website, go by it. */
const IN_USE = 'android.json'
/** What the website links to, at <address>/download/android-apk. */
const DOWNLOAD = 'android-apk'
export const packageOf = (version) => `PetalBook-${version}-android.apk`
export const infoOf = (version) => `PetalBook-${version}-android.json`
const versionOf = (name) => /^PetalBook-(\d+\.\d+\.\d+(?:-rc\.\d+)?)-android\.(?:apk|json)(?:\.part)?$/.exec(name)?.[1]
const sha512 = (data) => createHash('sha512').update(data).digest('hex')

class Damaged extends Error {}
class Higher extends Error {}
class NothingBefore extends Error {}

function versionIn(info) {
  let version
  try { version = JSON.parse(info).version; channelOf(version) } catch { throw new Damaged('the file about the version is damaged') }
  return version
}
const infoText = (version, size) => `${JSON.stringify({ version, files: { [DOWNLOAD]: { size } } })}\n`

/**
 * One channel: its folder, and what everybody sees of it. Of [o]: channel, target; address: where the target is read by everybody; key, and secondKey, which
 * signs too while a key is changed; keys: the public ones that this version believes, oldKeys: of before, for reading the list in place only;
 * knownTo(version): those that an earlier version believes; newKey: go on although it knows none; earlier: lists kept with the releases;
 * read(text): the app's own reader, which throws at what the app would refuse, and answers with the number and versions; pause: between two tries, in ms.
 */
class Place {
  constructor(o) {
    this.o = o
    this.say = o.say ?? console.log
    this.signers = [o.key, ...(o.secondKey ? [o.secondKey] : [])]
    this.work = mkdtempSync(join(tmpdir(), 'pb-publish-'))
  }
  end() { rmSync(this.work, { recursive: true, force: true }) }

  believed(text) {
    const { keys, oldKeys = [], channel } = this.o
    const list = readList(text, [...keys, ...oldKeys, ...this.signers.map(publicHalf)])
    if (list.channel !== channel) throw new Error(`the list is the one of ${list.channel}`)
    return { text, list }
  }
  async read(name) {
    const file = join(this.work, 'got')
    await this.o.target.get(name, file)
    return readFileSync(file)
  }
  async inPlace() {
    return (await this.o.target.list()).has(LIST) ? this.believed((await this.read(LIST)).toString()) : null
  }
  /** The one the numbers go on from: in place, or a later one that was kept. */
  latest(used) {
    let base = used
    for (const text of this.o.earlier ?? []) {
      try {
        const kept = this.believed(text)
        if (kept.list.serial > (base?.list.serial ?? 0)) base = kept
      } catch (error) { this.say(`a list kept with an earlier release is left out: ${error.message}`) }
    }
    if (base !== used) this.say(`the list in place is missing or older than one published before; going on from number ${base.list.serial}`)
    return base
  }
  /** What the fixed address leads to. A damaged file, or none, counts as no link, and blocks nothing: `versions` then has all that it may have led to. */
  async linked() {
    const there = await this.o.target.list()
    if (!there.has(IN_USE)) return { info: null, versions: [] }
    try {
      const info = (await this.read(IN_USE).catch((error) => { throw /ENOENT|not found|no such file/i.test(error.message) ? new Damaged() : error })).toString()
      return { info, versions: [versionIn(info)] }
    } catch (error) {
      if (!(error instanceof Damaged)) throw error
      this.say(`${IN_USE} is damaged or leads nowhere, and is made anew`)
      return { info: null, versions: [...there.keys()].flatMap((name) => (name.endsWith('-android.json') ? versionOf(name) ?? [] : [])) }
    }
  }
  /** The apps out there must know one of the keys, or they stay behind for good. */
  checkKeys(previous) {
    if (!previous || this.o.newKey) return
    const known = this.o.knownTo(previous.version)
    if (!this.signers.some((key) => known.includes(publicHalf(key)))) throw new Error(`${previous.version} does not know the signing key (its updates.json): its apps would refuse the list. Sign with the key before as well, or allow it for this version (docs/release.md)`)
  }
  /** Our files of other versions, and what a broken upload left. */
  async tidy(lists, ...versions) {
    const kept = [...versions, ...lists.flatMap((list) => list?.releases ?? []).map((r) => r.version)]
    const old = [...(await this.o.target.list()).keys()].filter((name) => [`${LIST}.part`, `${IN_USE}.part`].includes(name) || (versionOf(name) && (name.endsWith('.part') || !kept.includes(versionOf(name)))))
    if (!old.length) return
    await this.o.target.remove(old)
    this.say(`removed: ${old.join(', ')}`)
  }

  /** What everybody gets at this address, tried again as a cache may be behind. */
  async readBack(path, check, method = 'GET', redirect = 'error') {
    for (let tries = 1; ; tries++) {
      try {
        const answer = await (this.o.fetch ?? fetch)(`${this.o.address}/${path}`, { method, redirect, headers: { 'accept-encoding': 'identity' }, cache: 'no-store', signal: AbortSignal.timeout(300_000) })
        return await check(answer)
      } catch (error) {
        if (tries === 3) throw new Error(`the public address does not give ${path} as published: ${error.message}`)
        await sleep(this.o.pause ?? 10_000)
      }
    }
  }
  same(path, data) {
    return this.readBack(path, async (answer) => {
      if (!answer.ok || !Buffer.from(await answer.arrayBuffer()).equals(Buffer.from(data))) throw new Error(`HTTP ${answer.status}, or it is another one`)
    })
  }

  /** Puts the list in place, unless that one says the same already. */
  async use(list, base, used) {
    const signedByAll = (text) => this.signers.every((key) => { try { return readList(text, [publicHalf(key)]) } catch { return false } })
    const text = base && isDeepStrictEqual(base.list.releases, list.releases) && signedByAll(base.text) ? base.text : signList(list, this.signers)
    const { serial, versions } = await this.o.read(text)
    const own = readList(text, this.signers.map(publicHalf))
    if (serial !== own.serial || !isDeepStrictEqual(versions, own.releases.map((r) => r.version))) throw new Error('the app reads something else in the new list')
    if (used?.text === text) this.say('list: there already')
    else {
      const file = join(this.work, 'list')
      writeFileSync(file, text)
      await this.o.target.put(file, LIST)
      this.say(`list: number ${serial} is in use`)
    }
    await this.same(LIST, text)
    if ((await this.inPlace())?.text !== text) throw new Error('the list on the server was replaced meanwhile')
    return { text, list: own }
  }
  /** Turns the fixed address to a version, in one step. */
  async turn(version, size, before) {
    const { target, address } = this.o, info = infoText(version, size)
    if (before === info) this.say('download address: there already')
    else {
      const file = join(this.work, 'info')
      writeFileSync(file, info)
      await target.put(file, infoOf(version))
      await target.link(infoOf(version), IN_USE)
      this.say(`download address: ${version}`)
    }
    await this.same(`download/${IN_USE}`, info)
    await this.readBack(`download/${DOWNLOAD}`, async (answer) => {
      const to = URL.parse(answer.headers.get('location') ?? '', `${address}/download/${DOWNLOAD}`)?.href
      if (answer.status !== 302 || to !== `${address}/${packageOf(version)}`) throw new Error(`HTTP ${answer.status}, or it leads elsewhere`)
    }, 'HEAD', 'manual')
  }
  async finish(now) {
    await this.tidy([now.list])
    this.say(`${this.o.channel}: ${now.list.releases.map((r) => r.version).join(', ')}`)
    return now.text
  }
}

const newestFirst = (a, b) => b.code - a.code

/** Answers with the signed list that is in use then. More of [o]: version, prerelease: what GitHub says; data: the signed package; arch: the one it has code for. */
export async function publish(o) {
  const { version, target, channel, data } = o, code = codeOf(version), name = packageOf(version)
  if ((channelOf(version) === 'beta') !== o.prerelease) throw new Error(`${version} is marked as a ${o.prerelease ? 'pre-release' : 'release'} on GitHub: a version with -rc is a pre-release, and no other is`)
  if (channel === 'stable' && channelOf(version) === 'beta') throw new Error(`${version} is a candidate and goes to the channel beta only`)
  if (!o.keys.includes(publicHalf(o.key))) throw new Error("the signing key is not one of the app's keys in updates.json: no app would take the list")
  const place = new Place(o), { say } = place
  try {
    const used = await place.inPlace(), linked = await place.linked(), base = place.latest(used)
    const before = (base?.list.releases ?? []).toSorted(newestFirst)
    if (before[0]?.code > code) throw new Higher(`${before[0].version} is published already, and ${version} is lower`)
    const again = before.find((r) => r.code === code), previous = before.find((r) => r.code < code)
    if (again && again.packages[0]?.sha512 !== sha512(data)) throw new Error(`${version} is published already, with another file: a change needs a new version`)
    place.checkKeys(previous)
    await place.tidy([used?.list, base?.list], version, ...linked.versions)

    if ((await target.list()).get(name) === data.length && (await place.read(name)).equals(data)) say(`${name}: there already`)
    else {
      const file = join(place.work, 'package')
      writeFileSync(file, data)
      await target.put(file, name)
      say(`${name}: uploaded`)
    }
    // Before the list: while the address does not give it, no app is told of it.
    await place.same(name, data)

    const there = await target.list()
    const kept = previous?.packages.every((p) => there.get(p.name) === p.size) ? [previous] : []
    if (previous && !kept.length) say(`${previous.version} is not whole on the server and leaves the list`)
    const { list } = withRelease(base && { ...base.list, releases: kept }, { version, code, data, arch: o.arch }, lowestSystem(), channel, again?.date)
    const now = await place.use(list, base, used)
    await place.turn(version, data.length, linked.info)
    return await place.finish(now)
  } finally { place.end() }
}

/** A candidate goes to beta. A release goes to both, so that those who had its candidates get it too, unless beta is ahead of it already. */
export async function publishRelease({ place, ...o }) {
  const signed = new Map()
  if (channelOf(o.version) === 'stable') signed.set('stable', await publish({ ...o, ...place('stable'), channel: 'stable' }))
  try {
    signed.set('beta', await publish({ ...o, ...place('beta'), channel: 'beta' }))
  } catch (error) {
    if (!(error instanceof Higher) || channelOf(o.version) === 'beta') throw error
    ;(o.say ?? console.log)(`beta stays as it is: ${error.message}`)
  }
  return signed
}

/** Takes a version out of the list and turns the fixed address back to the one before. Who has it keeps it. Null: the channel has no list. */
export async function withdraw(o) {
  const { version, target } = o, place = new Place(o)
  try {
    const used = await place.inPlace(), linked = await place.linked(), base = place.latest(used)
    if (!base) return null
    const newest = base.list.releases.filter((r) => r.version !== version).sort(newestFirst)[0]
    if (!newest) throw new NothingBefore(`there is no version before ${version} to go back to: publish a higher one`)
    const there = await target.list(), [{ name, size }] = newest.packages
    if (there.get(name) !== size) throw new Error(`${newest.version} is not whole on the server: publish a higher version`)
    place.checkKeys(newest)
    const has = base.list.releases.some((r) => r.version === version)
    const now = await place.use(has ? withoutRelease(base.list, version) : base.list, base, used)
    await place.turn(newest.version, size, linked.info)
    return await place.finish(now)
  } finally { place.end() }
}

const NEEDED = {
  UPDATES_KEY: 'the private key that signs the list (PEM)', UPLOAD_HOST: 'the name of the server in the private network', UPLOAD_PORT: "the port of the updates' own sshd",
  UPLOAD_USER: 'the upload account', UPLOAD_KEY: 'the private ssh key of the upload account', UPLOAD_HOST_KEY: "the public host key of the updates' own sshd",
  TAILSCALE_CLIENT_ID: 'the client ID of the federated identity', TAILSCALE_AUDIENCE: 'the audience of the federated identity', TAILSCALE_TAG: 'the tag of the runner in the private network',
}
const isKey = (value) => { try { return createPrivateKey(value).asymmetricKeyType === 'ed25519' } catch { return false } }

/** What is missing or has the wrong form, a line each; never a value. */
export function settings(env, source) {
  const wrong = Object.entries(NEEDED).flatMap(([name, what]) => (env[name]?.trim() ? [] : [`${name}: missing. It is ${what}`]))
  const check = (name, right, message) => { if (env[name]?.trim() && !right(env[name])) wrong.push(`${name}: ${message}`) }
  for (const name of ['UPDATES_KEY', 'UPDATES_SECOND_KEY']) check(name, isKey, 'not an Ed25519 private key in PEM')
  if (!source.address) wrong.push('updates.json: it has no address')
  else if (isKey(env.UPDATES_KEY ?? '') && !source.keys.includes(publicHalf(createPrivateKey(env.UPDATES_KEY)))) wrong.push('UPDATES_KEY: its public half is not in updates.json')
  check('UPLOAD_HOST', isHost, 'not a host name or an IPv4 address')
  check('UPLOAD_USER', isUser, 'not a user name')
  check('UPLOAD_KEY', (value) => value.includes('PRIVATE KEY-----'), 'not a private ssh key')
  check('UPLOAD_HOST_KEY', (value) => hostKeyOf(value) !== null, 'not a public host key')
  check('UPLOAD_PORT', (value) => /^\d{1,5}$/.test(value), 'not a port')
  // The website's package is signed on the owner's computer, or here with both of these.
  if (!env.APP_SIGNING_STORE?.trim() !== !env.APP_SIGNING_STORE_PASSWORD?.trim()) wrong.push('APP_SIGNING_STORE and APP_SIGNING_STORE_PASSWORD: one is missing. Both, or neither if the package is signed on your computer')
  return wrong
}

async function main() {
  const root = fileURLToPath(new URL('..', import.meta.url)), { env } = process
  const source = JSON.parse(readFileSync(join(root, 'updates.json'), 'utf8'))
  if (process.argv[2] === 'settings') {
    const wrong = settings(env, source)
    if (wrong.length) throw new Error(`The environment "release" is not complete (docs/release.md):\n${wrong.join('\n')}`)
    return console.log('settings: complete')
  }
  const { values } = parseArgs({ options: { tag: { type: 'string' }, prerelease: { type: 'string' }, files: { type: 'string' }, to: { type: 'string' }, earlier: { type: 'string' }, out: { type: 'string' }, withdraw: { type: 'boolean' } } })
  const need = (name) => values[name] || (() => { throw new Error(`--${name} is missing`) })()
  const version = /^v(.+)$/.exec(need('tag'))?.[1] ?? ''
  try { codeOf(version) } catch (error) { throw new Error(`--tag is of the form v1.2.3 or v1.2.3-rc.1: ${error.message}`) }
  if (!source.address) throw new Error('updates.json has no address')
  const jar = join(need('files'), `PetalBook-${version}-update-reader.jar`)
  if (!existsSync(jar)) throw new Error("the app's reader of the list is missing in the release")
  const open = []
  const target = (channel) => {
    const one = need('to') === 'sftp' ? new Sftp({ host: env.UPLOAD_HOST ?? '', port: Number(env.UPLOAD_PORT), user: env.UPLOAD_USER ?? '', key: env.UPLOAD_KEY ?? '', hostKey: env.UPLOAD_HOST_KEY ?? '' }, `android/${channel}`) : new Folder(join(need('to'), channel))
    open.push(one)
    return one
  }
  const read = (channel) => (text) => {
    const work = mkdtempSync(join(tmpdir(), 'pb-read-'))
    try {
      writeFileSync(join(work, 'list'), text)
      // Nothing of this process's environment, which holds the keys.
      const { status, stdout, stderr } = spawnSync('java', ['-cp', jar, join(root, 'scripts/ReadList.java'), join(work, 'list'), channel, ...source.keys], { encoding: 'utf8', env: { PATH: env.PATH, ...(env.JAVA_HOME ? { JAVA_HOME: env.JAVA_HOME } : {}) } })
      if (status !== 0) throw new Error(stderr?.trim() || 'java did not start')
      const [serial, ...offers] = stdout.trim().split('\n')
      return { serial: Number(serial), versions: offers.map((line) => line.split(' ')[1]) }
    } finally { rmSync(work, { recursive: true, force: true }) }
  }
  // Kept with the releases as updates-<channel>.json.
  const earlier = (channel) => (values.earlier ? readdirSync(values.earlier).filter((name) => name.endsWith(`updates-${channel}.json`)).map((name) => readFileSync(join(values.earlier, name), 'utf8')) : [])
  const place = (channel) => ({ target: target(channel), address: `${source.address}/${channel}`, earlier: earlier(channel), read: read(channel) })
  const common = {
    version, keys: source.keys, key: createPrivateKey(env.UPDATES_KEY ?? ''), secondKey: env.UPDATES_SECOND_KEY ? createPrivateKey(env.UPDATES_SECOND_KEY) : undefined,
    oldKeys: env.UPDATES_OLD_KEY ? [env.UPDATES_OLD_KEY.trim()] : [], newKey: env.UPDATES_NEW_KEY_FOR === version,
    knownTo: (before) => JSON.parse(execFileSync('git', ['show', `v${before}:updates.json`], { cwd: root, encoding: 'utf8', env: { PATH: env.PATH } })).keys,
  }
  try {
    let signed = new Map()
    if (values.withdraw) {
      for (const channel of channelOf(version) === 'stable' ? ['stable', 'beta'] : ['beta']) {
        try {
          const text = await withdraw({ ...common, ...place(channel), channel })
          if (text) signed.set(channel, text)
        } catch (error) {
          // Taken out of the other channel all the same; a candidate had only this one.
          if (!(error instanceof NothingBefore) || !signed.size) throw error
          console.log(`::warning::${channel} still offers it: ${error.message}`)
        }
      }
    } else {
      if (!['true', 'false'].includes(need('prerelease'))) throw new Error('--prerelease is true or false')
      const file = join(need('files'), packageOf(version))
      if (!existsSync(file)) throw new Error(`${packageOf(version)} is missing: the package is not signed (docs/release.md)`)
      // Of a package with the machine code of one kind alone, no other phone is told.
      const kinds = new Set((spawnSync('unzip', ['-Z1', file, 'lib/*'], { encoding: 'utf8' }).stdout ?? '').split('\n').map((name) => name.split('/')[1]).filter(Boolean))
      signed = await publishRelease({ ...common, place, prerelease: values.prerelease === 'true', data: readFileSync(file), arch: kinds.size === 1 ? [...kinds][0] : undefined })
    }
    if (values.out) {
      mkdirSync(values.out, { recursive: true })
      for (const [channel, text] of signed) writeFileSync(join(values.out, `updates-${channel}.json`), text)
    }
  } finally { for (const one of open) one.close() }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) main().catch((error) => {
  console.error(error.message)
  process.exitCode = 1
})
