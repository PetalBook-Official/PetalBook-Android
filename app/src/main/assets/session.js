// The page had asked the server to end the session, and no answer came: whether it did, only the server knows.
// Says nothing when there is no answer to this either; the app asks again (SigningOut.kt).
(() => {
  const port = window.petalbookNative
  if (!port) return
  fetch('/api/session', { cache: 'no-store', redirect: 'error' })
    .then((answer) => (answer.ok ? answer.json() : null))
    // A session that ended in another way has a reason, and what is here stays.
    .then((now) => {
      if (!now || !('user' in now)) return
      port.postMessage(JSON.stringify({ id: 0, name: 'session.said', payload: { out: now.user === null && !now.endedReason } }))
    })
    .catch(() => {})
})()
