// A made-up company's sign-in (OpenID Connect) for the checks: it asks nothing, and says who SUBJECT is. Never for anything else.
import { createHash, generateKeyPairSync, randomBytes, sign } from 'node:crypto'

const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
const b64 = (x) => Buffer.from(typeof x === 'string' || Buffer.isBuffer(x) ? x : JSON.stringify(x)).toString('base64url')
const codes = new Map()
let who = 'ann', wait = false

/** [origin]: its own address. `/check?who=…` says who signs in next; `wait=yes` has it show a page with a link, which goes on after `wait=no`. */
export const provider = (origin) => async (req, res) => {
  const url = new URL(req.url, origin), q = url.searchParams
  const json = (x, status = 200) => res.writeHead(status, { 'content-type': 'application/json' }).end(JSON.stringify(x))
  switch (url.pathname) {
    case '/.well-known/openid-configuration':
      return json({
        issuer: origin, authorization_endpoint: `${origin}/authorize`, token_endpoint: `${origin}/token`, jwks_uri: `${origin}/keys`, response_types_supported: ['code'],
        subject_types_supported: ['public'], id_token_signing_alg_values_supported: ['RS256'], code_challenge_methods_supported: ['S256'], scopes_supported: ['openid', 'profile', 'email'],
      })
    case '/keys':
      return json({ keys: [{ ...publicKey.export({ format: 'jwk' }), kid: 'one', use: 'sig', alg: 'RS256' }] })
    case '/check':
      who = q.get('who') ?? who
      wait = q.get('wait') === 'yes'
      return res.writeHead(204).end()
    case '/authorize': {
      if (wait) return res.writeHead(200, { 'content-type': 'text/html' }).end('<title>Company</title><h1>Company sign-in</h1><a href="" style="position:fixed;inset:0;display:grid;place-items:center">Continue</a>')
      const code = randomBytes(24).toString('base64url'), to = new URL(q.get('redirect_uri'))
      codes.set(code, { who, nonce: q.get('nonce'), client: q.get('client_id'), challenge: q.get('code_challenge') })
      to.searchParams.set('code', code)
      to.searchParams.set('state', q.get('state') ?? '')
      return res.writeHead(302, { location: to.href }).end()
    }
    case '/token': {
      let body = ''
      for await (const part of req) body += part
      const form = new URLSearchParams(body), it = codes.get(form.get('code'))
      codes.delete(form.get('code'))
      if (!it || createHash('sha256').update(form.get('code_verifier') ?? '').digest('base64url') !== it.challenge) return json({ error: 'invalid_grant' }, 400)
      const now = Math.floor(Date.now() / 1000)
      const said = `${b64({ alg: 'RS256', kid: 'one', typ: 'JWT' })}.${b64({ iss: origin, aud: it.client, sub: `sub-${it.who}`, iat: now, exp: now + 300, nonce: it.nonce, name: it.who, preferred_username: it.who, email: `${it.who}@example.test`, email_verified: true })}`
      return json({ access_token: randomBytes(16).toString('hex'), token_type: 'Bearer', expires_in: 300, id_token: `${said}.${b64(sign('sha256', Buffer.from(said), privateKey))}` })
    }
  }
  res.writeHead(404).end()
}
