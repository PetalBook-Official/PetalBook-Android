// Runs before every other script of a new document, and only at the end of a sign-out (SigningOut.kt), or in place where somebody
// else has signed in: takes away what the
// page has stored on this device, except text that no server has and the answers that are asked once. The web says of such a text that it is kept here, and shows
// it to its owner alone; it asks before a sign-out only about what it cannot keep.
(() => {
  // Where the web keeps text that was typed and not sent: a page, its source, a quick note and what it went out with, a template,
  // what was done to to-dos, and what was done with what another app shared.
  // A draft that the server has confirmed says so.
  const isUnsent = (key, value) => {
    if (/^pb\.(source|capture|template-draft|todo-out|note-sent|shared)\./.test(key)) return true
    if (!/^pb\.draft\d*\./.test(key)) return false
    try {
      return typeof JSON.parse(value).confirmed !== 'string'
    } catch {
      return true
    }
  }
  // What is asked once on a device: a person's id and a mark, which stay whoever signs out.
  const isAskedOnce = (key) => /^pb\.(keep-asked|onboarding)\./.test(key)
  const takes = '__TAKES__'
  // Who has signed in since; null: nobody, or it is not known. This may run more than once (SignIn.kt), and then the word of who is
  // signed in is theirs: without it a start with no network shows them nothing.
  const there = '__THERE__'
  const isTheirs = (key) => key === 'pb.signedIn' && there !== null && localStorage.getItem(key) === there
  const port = window.petalbookNative
  if (window !== window.top || !port) return
  const keys = Array.from({ length: localStorage.length }, (_, i) => localStorage.key(i))
  // Of what is kept with its texts only the word of who is signed in goes, which the page empties after a sign-out itself: without it
  // none of the server's answers that it keeps is shown to whoever comes next.
  if (takes === 'NOTHING') localStorage.removeItem('pb.signedIn')
  else for (const key of keys) if (!isTheirs(key) && !isAskedOnce(key) && (takes === 'ALL' || !isUnsent(key, localStorage.getItem(key)))) localStorage.removeItem(key)
  // The page that is there goes on with what it has of its own.
  if (takes === 'IN_PLACE') return true
  sessionStorage.clear()
  port.postMessage(JSON.stringify({ id: 0, name: 'storage.cleared', payload: {} }))
})()
