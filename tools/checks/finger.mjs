// Back that follows the finger, seen while it is held and after it lets go. Android 14 and later, back by gesture.
import { inEditor, inFront, note, shot, sleep } from './lib.mjs'
import { begin, hold, layers } from './gesture.mjs'
const p = await begin(); const name = process.argv[2] ?? 'finger'
await p.run(() => scrollTo(0, 260)); await sleep(900); const before = await p.at(); shot(`${name}-0-list`)
await p.press('main a[href*="/p/"]'); await inEditor(p); await sleep(2000); shot(`${name}-1-document`)
for (const edge of ['left', 'right']) {
  const finger = hold(0.5, edge); await sleep(400); shot(`${name}-2-held-${edge}`); const while_ = layers()
  finger.giveUp(); await sleep(900); note(`given up, ${edge}`, { ...(await p.at()), layers: [while_, layers()] })
}
shot(`${name}-3-given-up`); await p.said()
const finger = hold(0.6); finger.letGo(); shot(`${name}-4-let-go`); await sleep(1500); shot(`${name}-5-there`)
note('let go', { before, after: await p.at(), said: await p.said(), layers: layers(), front: inFront() })
process.exit(0)
