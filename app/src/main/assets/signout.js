// Runs before every other script of a new document, and only while a sign-out is not at its end (SigningOut.kt).
// `clear`: takes away what the page has stored on this device, except text that no server has. The web says of such a
// text that it is kept here, and shows it to its owner alone; it asks before a sign-out only about what it cannot keep.
// `ask`: the app was ended right after the page had asked the server to end the session. Only the server knows whether it did.
((step) => {
  // Where the web keeps text that was typed and not sent: a page, its source, a quick note, a template.
  // A draft that the server has confirmed says so.
  const isUnsent = (key, value) => {
    if (/^pb\.(source|capture|template-draft)\./.test(key)) return true
    if (!/^pb\.draft\d*\./.test(key)) return false
    try {
      return typeof JSON.parse(value).confirmed !== 'string'
    } catch {
      return true
    }
  }
  const clear = (storage) => {
    const keys = Array.from({ length: storage.length }, (_, i) => storage.key(i))
    for (const key of keys) if (!isUnsent(key, storage.getItem(key))) storage.removeItem(key)
  }
  if (typeof window === 'undefined') return void (globalThis.isUnsent = isUnsent)
  const port = window.petalbookNative
  if (window !== window.top || !port) return
  const say = port.postMessage.bind(port)
  const tell = (name, payload) => say(JSON.stringify({ id: 0, name, payload }))
  if (step === 'clear') {
    clear(localStorage)
    sessionStorage.clear()
    return tell('storage.cleared', {})
  }
  fetch('/api/session', { cache: 'no-store', redirect: 'error' })
    .then((answer) => (answer.ok ? answer.json() : null))
    // One that ended in another way has a reason, and what is here stays.
    .then((now) => now && 'user' in now && tell('session.said', { out: now.user === null && !now.endedReason }))
    .catch(() => {})
})('__STEP__')
