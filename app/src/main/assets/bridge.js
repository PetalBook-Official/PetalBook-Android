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
  let last = 0
  const ask = (name, payload) =>
    new Promise((resolve, reject) => {
      const id = ++last
      waiting.set(id, { resolve, reject })
      send(JSON.stringify({ id, name: String(name), payload: payload ?? {} }))
    })
  const emit = (name, payload) => {
    if (name === 'insets') insets = payload
    if (name === 'keyboard') keyboard = payload
    for (const handler of [...(handlers.get(name) ?? [])]) handler(payload)
  }
  port.onmessage = ({ data }) => {
    const { id, event, payload, code, result, until } = JSON.parse(data)
    if (until) {
      // The app waits for a page that is slow, but not for ever: from then on the press is not the page's any more.
      const isLate = Date.now() >= until
      ask(isLate ? 'back.missed' : 'back.went', { press: payload.n }).catch(() => {})
      if (isLate) return
    }
    if (event === 'file.wanted') return void save(payload.url, '')
    if (event) return emit(event, payload)
    const call = waiting.get(id)
    waiting.delete(id)
    if (code) call?.reject({ code, message: code })
    else call?.resolve(result)
  }
  // Whether a page slides in that has just been told of: the app's own bar goes with it. The slide is in place by the next
  // frame. The app hears of it once that is drawn, for the first picture comes next, and since when exactly as soon as the
  // page has time again, which may be after the slide.
  let key
  const slides = () => requestAnimationFrame(() => {
    const page = key
    const tell = (payload) => page === key && ask('document.slides', payload).catch(() => {})
    const wall = (time) => Math.round(Date.now() - performance.now() + time)
    const wide = (a) => a.playState === 'running' && a.effect?.getKeyframes().some((k) => k.transform?.includes('translateX'))
    const slide = document.querySelector('main')?.getAnimations().find(wide)
    if (!slide) return tell({ does: false })
    scheduler.postTask(() => tell({ does: true, drawn: wall(performance.now()) }), { priority: 'user-blocking' })
    slide.ready.then(() => {
      if (typeof slide.startTime === 'number') tell({ does: true, began: wall(slide.startTime) })
    }, () => {})
  })
  const paged = (page) => {
    if (page?.key !== key) slides()
    key = page?.key
    return { ...page, index: page?.index ?? history.state?.idx }
  }
  const shell = {
    bridge: 1, platform: 'android', os: 'android', place: 'account',
    calls: Object.freeze(__CALLS__), events: Object.freeze(__EVENTS__),
    // The app has to know which page is before this one. An older web does not say the entry's place: it is the number that
    // its router keeps.
    call: (name, payload) => ask(name, name === 'nav.page' ? paged(payload) : payload),
    on: (name, handler) => {
      if (!handlers.has(name)) handlers.set(name, new Set())
      handlers.get(name).add(handler)
      // Who starts to listen hears what covers the page now.
      if (name === 'insets' && insets) handler(insets)
      if (name === 'keyboard' && keyboard?.height) {
        const { began, ...there } = keyboard
        handler({ ...there, duration: 0 })
      }
      return () => void handlers.get(name).delete(handler)
    },
  }
  Object.defineProperty(window, 'petalbookShell', { value: Object.freeze(shell) })
  // A new document: the bar goes until it is asked for, back is the system's again, and the page hears what covers it.
  ask('document.starts').then((now) => emit('insets', now), () => {})

  // Files to save. The web view saves none: the app fetches the server's, with the session, and is given those that the page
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
    if (!isMade && !(link.origin === location.origin && link.pathname.startsWith('/api/'))) return
    event.preventDefault()
    if (isMade) save(link.href, link.download)
    else ask('file.fetch', { url: link.href, name: link.download }).catch(() => {})
  })

  // The color of the page's ground, for the window behind it: once it is loaded, and when its look changes. It is only
  // read, by drawing it, which turns every way to write a color into three numbers.
  let told = ''
  const look = () => {
    if (!document.body) return
    const canvas = Object.assign(document.createElement('canvas'), { width: 1, height: 1 }).getContext('2d')
    canvas.fillStyle = '#fff'
    canvas.fillRect(0, 0, 1, 1)
    canvas.fillStyle = getComputedStyle(document.body).backgroundColor
    canvas.fillRect(0, 0, 1, 1)
    const [r, g, b] = canvas.getImageData(0, 0, 1, 1).data
    if (told === `${r},${g},${b}`) return
    told = `${r},${g},${b}`
    ask('document.painted', { r, g, b }).catch(() => {})
  }
  addEventListener('load', () => {
    look()
    new MutationObserver(look).observe(document.documentElement, { attributes: true })
    matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => setTimeout(look, 50))
  })
})()
