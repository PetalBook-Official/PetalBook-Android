#!/usr/bin/env node
// Google Play, through its Android Publisher API (docs/release.md):
//   node scripts/play.mjs settings                                 says what the environment lacks
//   node scripts/play.mjs publish --tag v1.2.0-rc.1 --file <signed AAB>
//   node scripts/play.mjs withdraw --tag v1.2.0
// PLAY_SERVICE_ACCOUNT holds the key file of the service account, and is never printed. All changes of a run are one edit, which counts as a whole or not at all.
import { createPrivateKey, sign } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { parseArgs } from 'node:util'
import { channelOf, codeOf } from './update-list.mjs'

const PACKAGE = 'app.petalbook.android'
/** Of the phones, at first. The rest is up to the owner, in the console. */
const FIRST_SHARE = 0.1

export class Refused extends Error {}
class DraftApp extends Error {}

function account(text) {
  try {
    const { client_email: email, private_key: key, type } = JSON.parse(text)
    if (type === 'service_account' && /^[^@\s]+@[^@\s]+$/.test(email) && createPrivateKey(key)) return { email, key }
  } catch {}
  return null
}

/** What is missing or has the wrong form, a line each; never a value. */
export function settings(env) {
  const wrong = []
  const need = (name, what, right) => {
    if (!env[name]?.trim()) wrong.push(`${name}: missing. It is ${what}`)
    else if (right && !right(env[name])) wrong.push(`${name}: not ${what}`)
  }
  need('PLAY_SERVICE_ACCOUNT', 'the key file (JSON) of the service account that may release this app', account)
  need('PLAY_UPLOAD_STORE', 'the upload key (.p12) in base64', (value) => /^[A-Za-z0-9+/=\s]{100,}$/.test(value))
  need('PLAY_UPLOAD_STORE_PASSWORD', 'the password of the upload key')
  return wrong
}

export class Play {
  constructor({ account: text, say = console.log, base = 'https://androidpublisher.googleapis.com', tokens = 'https://oauth2.googleapis.com/token' }) {
    this.account = account(text)
    if (!this.account) throw new Refused('PLAY_SERVICE_ACCOUNT is not the key file of a service account')
    Object.assign(this, { say, base, tokens })
  }

  async token() {
    const now = Math.floor(Date.now() / 1000), part = (value) => Buffer.from(JSON.stringify(value)).toString('base64url')
    const text = `${part({ alg: 'RS256', typ: 'JWT' })}.${part({ iss: this.account.email, scope: 'https://www.googleapis.com/auth/androidpublisher', aud: this.tokens, iat: now, exp: now + 3600 })}`
    const assertion = `${text}.${sign('RSA-SHA256', Buffer.from(text), this.account.key).toString('base64url')}`
    const answer = await fetch(this.tokens, { method: 'POST', body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }), signal: AbortSignal.timeout(60_000) })
    if (!answer.ok) throw new Error(`Google does not take the service account's key: HTTP ${answer.status}`)
    return (await answer.json()).access_token
  }

  async ask(method, path, body, isFile = false) {
    this.bearer ??= await this.token()
    const answer = await fetch(`${this.base}${isFile ? '/upload' : ''}/androidpublisher/v3/applications/${PACKAGE}/${path}`, {
      method, signal: AbortSignal.timeout(isFile ? 900_000 : 120_000),
      headers: { authorization: `Bearer ${this.bearer}`, ...(body ? { 'content-type': isFile ? 'application/octet-stream' : 'application/json' } : {}) },
      ...(body ? { body: isFile ? body : JSON.stringify(body) } : {}),
    })
    const text = await answer.text()
    if (answer.ok) return text ? JSON.parse(text) : null
    let said = text.slice(0, 300)
    try { said = JSON.parse(text).error.message } catch {}
    if (answer.status === 404 && path === 'edits') throw new Refused(`Google Play has no package of ${PACKAGE} yet, or does not know this app: the very first one has to be uploaded by hand in the Play Console (docs/release.md, "The very first upload"). Google says: ${said}`)
    if ([401, 403].includes(answer.status)) throw new Refused(`the service account may not do this: in the Play Console, "Users and permissions", it needs the rights to release for this app. Google says: ${said}`)
    if (/draft app/i.test(said)) throw new DraftApp(said)
    throw new Error(`Google Play: HTTP ${answer.status}: ${said}`)
  }

  /** Changes made by [change] take effect together, or none does. False: there was nothing to change. */
  async edit(change) {
    const { id } = await this.ask('POST', 'edits', {})
    try {
      const isChanged = await change(`edits/${id}`)
      if (isChanged) await this.ask('POST', `edits/${id}:commit`)
      else await this.ask('DELETE', `edits/${id}`)
      return isChanged
    } catch (error) {
      await this.ask('DELETE', `edits/${id}`).catch(() => {})
      throw error
    }
  }

  async publish(version, file) {
    try {
      return await this.send(version, file, false)
    } catch (error) {
      if (!(error instanceof DraftApp)) throw error
      const isChanged = await this.send(version, file, true)
      this.say(`::warning::Google Play still calls the app a draft, until its entry there is complete: ${version} waits in the Play Console as a draft, send it out there`)
      return isChanged
    }
  }

  send(version, file, isDraft) {
    const code = codeOf(version), isCandidate = channelOf(version) === 'beta'
    return this.edit(async (edit) => {
      const has = ((await this.ask('GET', `${edit}/bundles`)).bundles ?? []).some((one) => one.versionCode === code)
      const tracks = []
      if (!isCandidate) tracks.push(await this.track(edit, 'production', version))
      // A release goes to the testers too, or they would stay with its last candidate.
      const testing = await this.track(edit, 'internal', version, !isCandidate)
      if (testing) tracks.push(testing)
      const changes = tracks.filter((one) => one.releases)
      if (!has) {
        const sent = await this.ask('POST', `${edit}/bundles?uploadType=media`, readFileSync(file), true)
        if (sent.versionCode !== code) throw new Refused(`the package has the version code ${sent.versionCode}, and ${version} has ${code}`)
        this.say(`package ${code}: uploaded`)
      } else this.say(`package ${code}: there already`)
      for (const { track, releases, what } of tracks) {
        // What is out already stays beside the draft.
        const waiting = isDraft && releases ? [{ name: version, versionCodes: [String(code)], status: 'draft' }, ...(await this.ask('GET', `${edit}/tracks/${track}`)).releases?.filter((one) => one.status !== 'draft') ?? []] : releases
        if (releases) await this.ask('PUT', `${edit}/tracks/${track}`, { track, releases: waiting })
        this.say(`${track}: ${isDraft && releases ? `${version}, as a draft` : what}`)
      }
      return !has || changes.length > 0
    })
  }

  /** What a track is to hold with this version; without `releases` it stays as it is. */
  async track(edit, track, version, isExtra = false) {
    const code = String(codeOf(version))
    const now = ((await this.ask('GET', `${edit}/tracks/${track}`)).releases ?? []).filter((one) => one.status !== 'draft')
    const codes = (one) => one.versionCodes ?? []
    const own = now.find((one) => codes(one).includes(code))
    if (own?.status === 'halted') throw new Refused(`${version} was withdrawn from ${track}: a repair is a new version`)
    if (own) return { track, what: `${version} is there already (${own.status}${own.userFraction ? `, ${own.userFraction * 100} %` : ''})` }
    const higher = now.find((one) => codes(one).some((other) => Number(other) > Number(code)))
    if (higher) {
      if (isExtra) return { track, what: `stays as it is, with the later ${higher.name ?? codes(higher).join()}` }
      throw new Refused(`${track} has a later version already: ${higher.name ?? codes(higher).join()}`)
    }
    const one = { name: version, versionCodes: [code], status: 'completed' }
    // Google spreads an update only where there is something before it.
    const before = now.filter((other) => other.status === 'completed')
    if (track !== 'production' || before.length === 0) return { track, releases: [one], what: `${version}, for everybody there` }
    return { track, releases: [{ ...one, status: 'inProgress', userFraction: FIRST_SHARE }, ...before], what: `${version}, for ${FIRST_SHARE * 100} % at first; the rest in the Play Console` }
  }

  /** Whoever has it keeps it: Google Play puts no lower version in its place. */
  withdraw(version) {
    const code = String(codeOf(version))
    return this.edit(async (edit) => {
      const { releases = [] } = await this.ask('GET', `${edit}/tracks/production`)
      const own = releases.find((one) => one.versionCodes?.includes(code))
      if (own?.status !== 'inProgress') {
        this.say(`::warning::Google Play: ${version} is not on its way to a part of the phones, so there is nothing to stop. A higher version has to repair it`)
        return false
      }
      await this.ask('PUT', `${edit}/tracks/production`, { track: 'production', releases: releases.map((one) => (one === own ? { ...one, status: 'halted' } : one)) })
      this.say(`production: ${version} goes to no further phone`)
      return true
    })
  }
}

async function main() {
  const { values, positionals } = parseArgs({ allowPositionals: true, options: { tag: { type: 'string' }, file: { type: 'string' } } })
  if (positionals[0] === 'settings') {
    const wrong = settings(process.env)
    if (wrong.length) throw new Refused(`The environment "release" is not complete (docs/release.md):\n${wrong.join('\n')}`)
    return console.log('settings: complete')
  }
  const version = /^v(.+)$/.exec(values.tag ?? '')?.[1]
  if (!version) throw new Refused('--tag is of the form v1.2.0 or v1.2.0-rc.1')
  const play = new Play({ account: process.env.PLAY_SERVICE_ACCOUNT ?? '' })
  if (positionals[0] === 'publish' && values.file) await play.publish(version, values.file)
  else if (positionals[0] === 'withdraw') await play.withdraw(version)
  else throw new Refused('say "settings", "publish" with --file, or "withdraw"')
}

if (process.argv[1] === fileURLToPath(import.meta.url)) main().catch((error) => {
  console.error(error.message)
  process.exitCode = 1
})
