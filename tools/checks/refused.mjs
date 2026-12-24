// A page that posts a form each time it opens: it ends at the app's notice, not in a circle.
import { atHome, HOME, note, page, sh, shot, sleep, start, stop } from './lib.mjs'
stop(); start(HOME); const p = await page(); await atHome(p); await sleep(2000)
await p.send('Page.enable');
await p.send('Page.addScriptToEvaluateOnNewDocument', { source: "if (top === self) addEventListener('DOMContentLoaded', () => { const f = document.createElement('form'); f.method = 'post'; f.action = '/api/x'; document.body.append(f); f.submit() })" })
p.run(() => void setTimeout(() => location.reload(), 50)).catch(() => {}); await sleep(12_000); shot('refused')
sh('uiautomator dump /sdcard/ui.xml >/dev/null 2>&1'); note('a page that is refused each time', { notice: /android\.widget\.Button/.test(sh('cat /sdcard/ui.xml')) })
process.exit(0)
