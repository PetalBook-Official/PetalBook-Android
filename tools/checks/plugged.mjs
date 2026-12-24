// A keyboard and a mouse that come and go (made up by the system's own `uinput`), in the middle of a document.
import { spawn } from 'node:child_process'
import { DOCUMENT, inEditor, look, note, page, sh, sleep, start, stop } from './lib.mjs'
const keys = Array.from({ length: 127 }, (_, i) => i + 1)
const kinds = {
  keyboard: [{ type: 'UI_SET_EVBIT', data: ['EV_KEY'] }, { type: 'UI_SET_KEYBIT', data: keys }],
  mouse: [{ type: 'UI_SET_EVBIT', data: ['EV_KEY', 'EV_REL'] }, { type: 'UI_SET_KEYBIT', data: ['BTN_LEFT', 'BTN_RIGHT', 'BTN_MIDDLE'] }, { type: 'UI_SET_RELBIT', data: ['REL_X', 'REL_Y', 'REL_WHEEL', 'REL_HWHEEL'] }],
}
stop(); start(DOCUMENT); const p = await page(); await inEditor(p); await sleep(2500); await p.run(() => { window.__mark = 1 })
let id = 20
for (const [kind, configuration] of Object.entries(kinds)) {
  const device = spawn('adb', ['shell', 'uinput', '-'])
  device.stdin.write(`{"id":${++id},"command":"register","name":"Test ${kind}","vid":6353,"pid":${20000 + id},"bus":"usb","configuration":${JSON.stringify(configuration)}}\n`)
  await sleep(4000)
  const there = await look(p), seen = sh('dumpsys input | grep -c "Test ' + kind + '" || true')
  device.stdin.end(); device.kill(); await sleep(4000)
  note(`plugged: ${kind}`, { seen, there, back: await look(p) })
}
process.exit(0)
