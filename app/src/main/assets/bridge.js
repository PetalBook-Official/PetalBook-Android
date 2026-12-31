// `window.petalbookShell`, the contract with the web: Core's docs/design/apps.md §7. Runs before any script of the page,
// at the app's own address, and only in the page itself, never in a frame of it.
(() => {
  const port = window.petalbookNative
  if (window !== window.top || !port) return
  const send = port.postMessage.bind(port)
  const waiting = new Map()
  const handlers = new Map()
  let insets = null
  let keyboard = null
  let hardware = null
  let last = 0
  // While a sign-in is open the app itself sends the few requests that belong to it, with a secret that the page does not get. A web
  // view does not show it what they carry, so that is handed over here: of these alone, and at no other time. The app looks again.
  const SIGN_INS = new Set(__SIGN_INS__)
  let carries = false
  let isStarted = false
  const fetchAsIs = window.fetch.bind(window)
  window.fetch = (input, init) => {
    const method = (init?.method ?? 'GET').toUpperCase()
    const isSignIn = typeof input === 'string' && SIGN_INS.has(`${method} ${input.split('?')[0]}`)
    return isSignIn && (carries || !isStarted) ? carried(method, input, init) : fetchAsIs(input, init)
  }
  const carried = async (method, input, init) => {
    await started
    if (carries && method !== 'GET' && (init.body == null || typeof init.body === 'string')) {
      const body = await ask('request.body', { text: init.body ?? '' }).catch(() => null)
      if (body) init = { ...init, headers: { ...Object.fromEntries(new Headers(init.headers)), 'PetalBook-Body': body } }
    }
    const answer = await fetchAsIs(input, init)
    // It did not get there.
    if (answer.headers.has('PetalBook-Failed')) throw new TypeError('Failed to fetch')
    return answer
  }
  const ask = (name, payload) =>
    new Promise((resolve, reject) => {
      const id = ++last
      waiting.set(id, { resolve, reject, parts: [] })
      send(JSON.stringify({ id, name: String(name), payload: payload ?? {} }))
    })
  const emit = (name, payload) => {
    if (name === 'insets') insets = payload
    if (name === 'keyboard') keyboard = payload
    if (name === 'keyboard.hardware') hardware = payload
    for (const handler of [...(handlers.get(name) ?? [])]) handler(payload)
  }
  port.onmessage = ({ data }) => {
    const { id, event, payload, code, result, until, part } = JSON.parse(data)
    if (until) {
      // The app waits for a page that is slow, but not for ever: from then on the press is not the page's any more.
      const isLate = Date.now() >= until
      ask(isLate ? 'back.missed' : 'back.went', { press: payload.n }).catch(() => {})
      if (isLate) return
    }
    if (event === 'carries') return void (carries = payload.carries)
    if (event === 'file.wanted') return void save(payload.url, '')
    if (event) return emit(event, payload)
    const call = waiting.get(id)
    // Of a long answer, before the rest of it.
    if (part !== undefined) return void call?.parts.push(part)
    waiting.delete(id)
    if (code) call?.reject({ code, message: code })
    else call?.resolve(call.parts.length ? { ...result, body: call.parts.join('') } : result)
  }
  // `engine.request`. The bytes go in pieces, as one message is no place for a whole page, and the pieces of one request after
  // those of the other. Not after its answer: that may wait for the server.
  const PIECE = 45_000
  let sent = Promise.resolve()
  const write = async ({ body, ...head } = {}) => {
    const bytes = new TextEncoder().encode(body ?? '')
    const mine = sent.then(async () => {
      let answer = ask('engine.request', { ...head, size: bytes.length })
      for (let at = 0; at < bytes.length; at += PIECE) {
        await answer
        answer = ask('engine.part', { data: bytes.subarray(at, at + PIECE).toBase64() })
      }
      return { answer }
    })
    sent = mine.catch(() => {})
    return { body: '', ...(await (await mine).answer) }
  }
  // After a choice in the app's menu: tells of the first field that the page enters, for the keyboard. (The one that had the
  // focus before hears of it again as the menu goes, which is no entering.)
  let stopWatching = () => {}
  const watchFields = () => {
    stopWatching()
    const before = document.activeElement
    const heard = (event) => {
      const field = event.composedPath()[0]
      if (field === before || !(field.isContentEditable || field.matches?.('input, textarea'))) return
      stop()
      ask('field.entered').catch(() => {})
    }
    const stop = () => removeEventListener('focusin', heard, true)
    stopWatching = stop
    addEventListener('focusin', heard, true)
    setTimeout(stop, 5000)
  }
  const choose = async (payload) => {
    const answer = await ask('menu.choose', payload)
    if (answer?.id != null) watchFields()
    return answer
  }
  const shell = {
    bridge: 1, platform: 'android', os: 'android', place: '__PLACE__', version: '__VERSION__',
    calls: Object.freeze(__CALLS__), events: Object.freeze(__EVENTS__),
    // The app has to know which page is before this one. An older web does not say the entry's place: it is the number that
    // its router keeps.
    call: (name, payload) => name === 'menu.choose' ? choose(payload) : name === 'engine.request' ? write(payload) : ask(name, name === 'nav.page' ? { ...payload, index: payload?.index ?? history.state?.idx } : payload),
    on: (name, handler) => {
      if (!handlers.has(name)) handlers.set(name, new Set())
      handlers.get(name).add(handler)
      // Who starts to listen hears what covers the page now.
      if (name === 'insets' && insets) handler(insets)
      if (name === 'keyboard' && keyboard?.height) {
        const { began, ...there } = keyboard
        handler({ ...there, duration: 0 })
      }
      if (name === 'keyboard.hardware' && hardware) handler(hardware)
      return () => void handlers.get(name).delete(handler)
    },
  }
  Object.defineProperty(window, 'petalbookShell', { value: Object.freeze(shell) })
  // A new document: the bar goes until it is asked for, back is the system's again, and the page hears what covers it.
  const started = ask('document.starts').then(({ insets, carries: now }) => {
    isStarted = true
    carries = now
    emit('insets', insets)
  }, () => {})

  // Files to save. The web view saves none: the app fetches the server's, with the session, and the engine's, and is given those that the page
  // made. Only the page can read these, and not by their address, which its policy forbids: so they are remembered here.
  const PART = 45_000
  const made = new Map()
  const make = URL.createObjectURL.bind(URL), revoke = URL.revokeObjectURL.bind(URL)
  URL.createObjectURL = (thing) => {
    const url = make(thing)
    if (thing instanceof Blob) made.set(url, thing)
    return url
  }
  URL.revokeObjectURL = (url) => {
    made.delete(String(url))
    revoke(url)
  }
  const fromData = (url) => {
    const [, type, coded, text] = /^data:([^,]*?)(;base64)?,([^]*)$/i.exec(url) ?? []
    if (text === undefined) return null
    if (coded) return new Blob([Uint8Array.from(atob(decodeURIComponent(text)), (c) => c.charCodeAt(0))], { type })
    // Byte by byte: what is written with "%" need not be text.
    const bytes = []
    for (const [piece, hex] of text.matchAll(/%([0-9a-f]{2})|[^]/gi)) hex ? bytes.push(parseInt(hex, 16)) : bytes.push(...new TextEncoder().encode(piece))
    return new Blob([new Uint8Array(bytes)], { type })
  }
  const coded = (blob) =>
    new Promise((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(reader.result.slice(reader.result.indexOf(',') + 1))
      reader.onerror = () => reject(reader.error)
      reader.readAsDataURL(blob)
    })
  const save = async (url, name) => {
    let file
    try {
      const blob = url.startsWith('blob:') ? made.get(url) : fromData(url)
      if (!blob) return
      file = await ask('file.begin', { name, type: blob.type, size: blob.size })
      for (let at = 0; at < blob.size; at += PART) await ask('file.part', { file, data: await coded(blob.slice(at, at + PART)) })
      await ask('file.end', { file, whole: true })
    } catch {
      if (file) ask('file.end', { file, whole: false }).catch(() => {})
    }
  }
  // After everything of the page: it may have taken the press for itself.
  addEventListener('click', (event) => {
    if (event.defaultPrevented || event.button) return
    const link = event.composedPath().find((e) => e instanceof HTMLAnchorElement && e.href)
    if (!link) return
    if (!link.hasAttribute('download')) {
      // Another site goes to the browser at once, after a press only. Left to the web view, it looks like a sign-in elsewhere that went on from
      // our server, where the page started one a moment before that came to nothing.
      if ((event.isTrusted || navigator.userActivation?.isActive) && /^https?:$/.test(link.protocol) && link.origin !== location.origin && /^(_self|_top|_parent)?$/i.test(link.target)) {
        event.preventDefault()
        ask('link.openExternal', { url: link.href }).catch(() => {})
      }
      return
    }
    const isMade = /^(blob|data):/.test(link.href)
    if (!isMade && !(link.origin === location.origin && /^\/(device\/)?api\//.test(link.pathname))) return
    event.preventDefault()
    if (isMade) save(link.href, link.download)
    else ask('file.fetch', { url: link.href, name: link.download }).catch(() => {})
  })
})()
