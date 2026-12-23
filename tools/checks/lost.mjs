// A page whose process ends again and again, more slowly than every ten seconds; then "Try again".
import { DOCUMENT, inEditor, note, page, sh, shot, sleep, start, stop } from './lib.mjs'
stop(); start(DOCUMENT)
for (let i = 1; i <= 3; i++) { const p = await page(); await inEditor(p); note(`lost, ${i}`, { at: await p.run(() => location.pathname) }); p.send('Page.crash').catch(() => {}); await sleep(i < 3 ? 12_000 : 3000); p.close() }
shot('lost'); sh('uiautomator dump /sdcard/ui.xml >/dev/null 2>&1')
const button = [...sh('cat /sdcard/ui.xml').matchAll(/<node [^>]*>/g)].map((m) => m[0]).filter((n) => n.includes('class="android.widget.Button"')).at(-1)
const [a, b, c, d] = /bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]/.exec(button).slice(1).map(Number)
note('the notice', { button: /text="([^"]*)"/.exec(button)[1] }); sh(`input tap ${(a + c) >> 1} ${(b + d) >> 1}`); await sleep(4000)
const p = await page(); await sleep(4000); note('after trying again', { at: await p.run(() => location.pathname) })
process.exit(0)
