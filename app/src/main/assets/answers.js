// The whole of a page of its own, at the app's address and before any page of the interface, at the end of a sign-out (Sweeping.kt):
// takes away what the interface keeps of the server's answers, which it would show at a start without a network. Text that no
// server has is in localStorage and stays: whether it goes is signout.js's part.
(async () => {
  // Who is signed in, which the interface itself empties after a sign-out. Without it nothing kept is shown, also where the rest fails.
  localStorage.removeItem('pb.signedIn')
  const drop = (name) =>
    new Promise((resolve, reject) => {
      const asked = indexedDB.deleteDatabase(name)
      asked.onsuccess = resolve
      asked.onerror = () => reject(asked.error)
    })
  // Each for itself: one that fails or does not answer keeps none of the others.
  const isGone = async (work) => {
    const late = new Promise((resolve) => setTimeout(resolve, 5000, false))
    return Promise.race([work().then(() => true, () => false), late])
  }
  const all = await Promise.all([
    isGone(async () => Promise.all((await indexedDB.databases()).map(({ name }) => drop(name)))),
    isGone(async () => Promise.all((await caches.keys()).map((name) => caches.delete(name)))),
    isGone(async () => Promise.all(((await navigator.serviceWorker?.getRegistrations()) ?? []).map((worker) => worker.unregister()))),
  ])
  window.petalbookAnswers.postMessage(all.every(Boolean) ? 'gone' : 'left')
})()
