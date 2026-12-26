// The colors of the palette, in films to be looked through picture by picture: palette.mjs [tag]
// It goes on from first.mjs. Light and then dark, each with the default palette and two others, whichever the settings offer: chosen by a press in the
// settings, the bar and the page together on home, a start after the app was stopped, the system's animations off, and a
// message that is not right. SETTINGS: the page of the settings that has the palettes. FILM_SIZE: of the films.
import path from 'node:path'
import { adb, APP, atHome, drawn, entry, HOME, note, page, sh, shot, sleep, start, stop } from './lib.mjs'
const out = path.resolve(process.env.OUT ?? 'build/checks'), tag = process.argv[2] ?? 'palette'
const size = process.env.FILM_SIZE ?? '540x1200', SETTINGS = process.env.SETTINGS ?? '/settings/preferences'
const NAMES = ['ground', 'text', 'muted', 'accent', 'onAccent', 'bar', 'chosen', 'onChosen', 'danger', 'onDanger']
const FIRST = '(首页|Home)'
async function film(name, seconds, act) {
  sh(`rm -f /data/local/tmp/p.mp4; screenrecord --size ${size} --bit-rate 16000000 --time-limit ${seconds} /data/local/tmp/p.mp4 >/dev/null 2>&1 &`); await sleep(1500)
  await act()
  while (sh('pidof screenrecord || true').trim()) await sleep(300)
  await sleep(500); adb('pull', '/data/local/tmp/p.mp4', path.join(out, `${tag}-${name}.mp4`)); note(tag, { film: name })
}
/** What the app has kept: the theme, and the twenty colors as the page said them. */
const kept = () => {
  const file = sh(`run-as ${APP} cat shared_prefs/look.xml 2>/dev/null || true`)
  const of = (name) => new RegExp(`name="${name}">([^<]*)<`).exec(file)?.[1] ?? null
  return { theme: of('theme'), colors: of('colors') }
}
/** The same as `theme.colors` carries them. */
const said = (colors) => {
  const all = colors.split(' ').map((c) => `#${c}`), form = (from) => Object.fromEntries(NAMES.map((n, i) => [n, all[from + i]]))
  return { light: form(0), dark: form(10) }
}
let p
const open = async (at, there) => { p?.close(); stop(); start(at); await sleep(1500); p = await page(); await there(p); await drawn(p) }
const settings = () => open(SETTINGS, (p) => p.until('the palettes', () => !!document.querySelector('[data-palette-option]')))
const home = () => open(HOME, atHome)
const seen = () => p.run(() => ({ palette: document.documentElement.dataset.palette ?? 'default', dark: document.documentElement.classList.contains('dark'), ground: getComputedStyle(document.body).backgroundColor, theme: localStorage.getItem('theme') ?? 'system', less: matchMedia('(prefers-reduced-motion: reduce)').matches }))
/** A finger on the palette's card. */
const choose = async (id) => {
  await p.run((id) => document.querySelector(`[data-palette-option="${id}"]`).scrollIntoView({ block: 'center' }), id); await sleep(600)
  await p.tap(...(await p.run((id) => { const r = document.querySelector(`[data-palette-option="${id}"]`).getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2] }, id)))
}
/** Made by this script, on a page that has the bar and no palettes to press: what the web does as one is chosen, without its choice being kept. */
const made = (id, colors) => p.run((id, colors) => {
  const root = document.documentElement, change = () => { id === 'default' ? root.removeAttribute('data-palette') : root.setAttribute('data-palette', id) }
  if (matchMedia('(prefers-reduced-motion: reduce)').matches || !document.startViewTransition) change()
  else { root.classList.remove('pb-theme'); document.startViewTransition(() => { change(); root.classList.add('pb-theme') }).finished.then(() => root.classList.remove('pb-theme')) }
  return window.petalbookShell.call('theme.colors', colors).then(() => 'taken', (e) => e.code)
}, id, colors)
const SCALES = ['window_animation_scale', 'transition_animation_scale', 'animator_duration_scale']
/** As the device had them, or off. */
const had = SCALES.map((s) => { const v = sh(`settings get global ${s}`).trim(); return v === 'null' || v === '' ? '1' : v })
const animations = (on) => sh(SCALES.map((s, i) => `settings put global ${s} ${on ? had[i] : 0}`).join('; '))

const colors = {}
/** The first two that are not the default. */
let one, two
try {
  for (const form of ['light', 'dark']) {
    sh(`cmd uimode night ${form === 'dark' ? 'yes' : 'no'}`); await sleep(2000)
    // Chosen by a press, in the settings: the page, the ground at the edges and the icons of the status bar.
    await settings()
    ;[one, two] = await p.run(() => [...document.querySelectorAll('[data-palette-option]')].map((e) => e.dataset.paletteOption).filter((id) => id !== 'default'))
    note(tag, { form, what: 'the settings', one, two, ...(await seen()), bar: !!entry(FIRST) })
    for (const id of [one, two, 'default']) {
      await film(`${form}-pressed-${id}`, 5, async () => { await choose(id); await sleep(2500) })
      colors[id] = kept().colors
      shot(`${tag}-${form}-settings-${id}`); note(tag, { form, pressed: id, ...(await seen()), kept: kept() })
    }
    // On home, the bar and the page together: the system's change of light and dark, which is the web's own.
    await home(); shot(`${tag}-${form}-home-default`)
    await film(`${form}-system`, 8, async () => { sh(`cmd uimode night ${form === 'dark' ? 'no' : 'yes'}`); await sleep(3000); sh(`cmd uimode night ${form === 'dark' ? 'yes' : 'no'}`); await sleep(2500) })
    note(tag, { form, what: 'after the system changed and changed back', ...(await seen()), kept: kept() })
    // And from one palette to another, which no page with the bar offers: made by the script, with the colors that the page said above.
    for (const [id, next] of [[one, two], [two, 'default']]) {
      await made(id, said(colors[id])); await sleep(1500); shot(`${tag}-${form}-home-${id}`)
      await film(`${form}-together-${id}-to-${next}`, 5, async () => { note(tag, { form, made: next, answer: await made(next, said(colors[next])) }); await sleep(2500) })
    }
    // With the system's animations off: there at once.
    animations(false); await home()
    await film(`${form}-still`, 5, async () => { note(tag, { form, made: one, still: true, less: (await seen()).less, answer: await made(one, said(colors[one])) }); await sleep(2500) })
    animations(true)
    // After a start: chosen by a press, the app stopped, and opened again. The first pictures are the ones that count.
    for (const id of [one, two]) {
      await settings(); await choose(id); await sleep(2500); p.close(); p = null; stop(); await sleep(1500)
      await film(`${form}-start-${id}`, 9, async () => { sh(`am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${APP}/.MainActivity --es path '${HOME}'`); for (let i = 0; i < 6; i++) { shot(`${tag}-${form}-start-${id}-${i}`); await sleep(150) } await sleep(5000) })
      p = await page(); await atHome(p); await drawn(p); shot(`${tag}-${form}-started-${id}`); note(tag, { form, started: id, ...(await seen()), kept: kept(), bar: !!entry(FIRST) })
    }
    // A message that is not right changes nothing.
    const before = kept(), right = said(colors.default), wrong = []
    for (const [what, payload] of [['no dark', { light: right.light }], ['a color too many', { ...right, light: { ...right.light, line: '#000000' } }], ['a color missing', { ...right, dark: Object.fromEntries(Object.entries(right.dark).slice(1)) }], ['three digits', { ...right, light: { ...right.light, bar: '#fff' } }], ['large letters', { ...right, light: { ...right.light, bar: right.light.bar.toUpperCase() } }], ['a name of a color', { ...right, dark: { ...right.dark, ground: 'black' } }], ['a third form', { ...right, sepia: right.light }]])
      wrong.push({ what, answer: await p.run((x) => window.petalbookShell.call('theme.colors', x).then(() => 'taken', (e) => e.code), payload) })
    await sleep(1000); shot(`${tag}-${form}-after-wrong`); note(tag, { form, wrong, same: !!before.colors && JSON.stringify(before) === JSON.stringify(kept()) })
    // As it was found.
    await settings(); await choose('default'); await sleep(2500); note(tag, { form, what: 'at the end', ...(await seen()), kept: kept() })
  }
} finally { animations(true); sh('cmd uimode night no') }
process.exit(0)
