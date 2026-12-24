// A finger at the edge, and what the app and the page say to each other about it.
import { adb, APP, HOME, atHome, page, sh, sleep, start, stop } from './lib.mjs'
export const window_ = () => { const [, w, h] = /init=\d+x\d+ .*?cur=(\d+)x(\d+)/.exec(sh('dumpsys window displays | grep -m1 init=')); return { wide: +w, tall: +h } }
const x = (part, edge, wide) => { const far = Math.round((wide - 2) * part); return edge === 'left' ? 1 + far : wide - 2 - far }
/** Puts a finger at the edge and takes it to a part of the width. It stays there until [letGo] or [giveUp]. */
export function hold(part, edge = 'left', { from = 0, steps = 6, at = 0.6 } = {}) {
  const { wide, tall } = window_(), y = Math.round(tall * at)
  sh(Array.from({ length: steps + 1 }, (_, i) => `input motionevent ${i || from ? 'MOVE' : 'DOWN'} ${x(from + (part - from) * i / steps, edge, wide)} ${y}`).join('; '))
  const place = x(part, edge, wide)
  return {
    place, letGo: () => sh(`input motionevent UP ${place} ${y}`),
    giveUp: () => { const home = x(0, edge, wide); sh(`input motionevent MOVE ${Math.round((place + home) / 2)} ${y}; input motionevent MOVE ${home} ${y}; sleep 0.3; input motionevent UP ${home} ${y}`) },
  }
}
export const flick = (edge = 'left', ms = 250) => { const { wide, tall } = window_(), y = Math.round(tall * 0.6); sh(`input swipe ${x(0, edge, wide)} ${y} ${x(0.6, edge, wide)} ${y} ${ms}`) }
/** The app's own layers that are to be seen: none when nothing lies over the page or under it. */
export const layers = () => (sh(`dumpsys activity ${APP}/.MainActivity`).match(/^ {14}android\.widget\.ImageView\{\S+ V\S*/gm) ?? []).length
/** The start page, with what the page hears of back written down. */
export async function begin(path = HOME, ready = atHome) {
  stop(); start(path); const p = await page()
  await ready(p); await sleep(3500)
  await p.run(() => { window.__heard = []; for (const name of ['nav.back', 'nav.backing']) petalbookShell.on(name, (what) => window.__heard.push([Math.round(performance.now()), name, what])) })
  const said = () => p.run(() => window.__heard.splice(0).map(([, name, m]) => m.phase ? `${m.phase} ${m.progress.toFixed(2)} ${m.edge}` : m.began ? 'back, began' : 'back'))
  const press = async (sel, text = '') => { const place = await p.run((s, t) => { const r = [...document.querySelectorAll(s)].filter((e) => e.textContent.includes(t) || e.getAttribute('aria-label')?.includes(t)).map((e) => e.getBoundingClientRect()).find((r) => r.width && r.top > 0 && r.bottom < innerHeight); return r && [r.left + Math.min(60, r.width / 2), (r.top + r.bottom) / 2] }, sel, text); if (!place) throw new Error(`no ${sel} ${text}`); await p.tap(...place) }
  const at = () => p.run(() => ({ path: location.pathname, scroll: Math.round(scrollY), idx: history.state?.idx }))
  return { ...p, said, press, at }
}
