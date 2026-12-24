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
