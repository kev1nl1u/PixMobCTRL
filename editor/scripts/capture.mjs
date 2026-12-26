// Renders the editor in headless Chromium and saves review captures: node scripts/capture.mjs <url> <song> <show> <outDir>
import { chromium } from 'playwright-core'

const [url, song, show, out] = process.argv.slice(2)
const browser = await chromium.launch({
  executablePath: process.env.CHROME ?? `${process.env.HOME}/.cache/ms-playwright/chromium-1234/chrome-linux/chrome`,
  args: ['--no-sandbox', '--autoplay-policy=no-user-gesture-required'],
})
const errors = []

async function open(width, height) {
  const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: 1 })
  page.on('pageerror', (e) => errors.push(`pageerror: ${e.message}`))
  page.on('console', (m) => m.type() === 'error' && errors.push(`console: ${m.text()}`))
  await page.goto(url)
  await page.evaluate(() => document.fonts.ready)
  return page
}

const page = await open(1440, 900)
await page.screenshot({ path: `${out}/desktop-welcome.png` })

const inputs = page.locator('input[type=file]')
await inputs.nth(0).setInputFiles(song)
await page.waitForFunction(() => !document.body.innerText.includes('Lettura della forma'), null, { timeout: 15000 }).catch(() => {})
await page.waitForTimeout(800)
await inputs.nth(1).setInputFiles(show)
await page.waitForTimeout(500)
await page.mouse.move(700, 400)
await page.keyboard.down('Control')
await page.mouse.wheel(0, 300)
await page.keyboard.up('Control')
await page.waitForTimeout(300)
// put the playhead on the blue verse via the ruler
const tl = await page.locator('canvas.timeline').boundingBox()
await page.mouse.click(tl.x + 520, tl.y + 15)
await page.waitForTimeout(300)
await page.screenshot({ path: `${out}/desktop.png` })

// drag-select a passage on the lights lane, then the right-click menu
const box = await page.locator('canvas.timeline').boundingBox()
const laneY = box.y + box.height * 0.55
await page.mouse.move(box.x + 420, laneY)
await page.mouse.down()
await page.mouse.move(box.x + 760, laneY, { steps: 8 })
await page.mouse.up()
await page.mouse.click(box.x + 600, laneY, { button: 'right' })
await page.waitForTimeout(300)
await page.screenshot({ path: `${out}/desktop-menu.png` })
await page.getByRole('menuitem', { name: /Salva come macro/ }).click()
await page.waitForTimeout(300)
await page.screenshot({ path: `${out}/desktop-macro-dialog.png` })
await page.getByRole('button', { name: 'Salva macro' }).click()
await page.waitForTimeout(300)
// select one light for the inspector
await page.mouse.click(box.x + 300, laneY)
await page.waitForTimeout(300)
await page.screenshot({ path: `${out}/desktop-inspector.png` })

// a flash in the inspector, then the song playing: the dock takes the light's tint
await page.mouse.click(box.x + 1000, box.y + box.height * 0.78)
await page.waitForTimeout(300)
await page.screenshot({ path: `${out}/desktop-flash.png` })
await page.keyboard.press('Escape')
await page.mouse.click(tl.x + 640, tl.y + 15)
await page.keyboard.press('Space')
await page.waitForTimeout(1500)
await page.screenshot({ path: `${out}/desktop-playing.png` })
await page.keyboard.press('Space')

// a laptop screen, with the browser's own bars taking their share
const laptop = await open(1366, 650)
await laptop.locator('input[type=file]').nth(0).setInputFiles(song)
await laptop.waitForTimeout(800)
await laptop.locator('input[type=file]').nth(1).setInputFiles(show)
await laptop.waitForTimeout(500)
const ltl = await laptop.locator('canvas.timeline').boundingBox()
await laptop.mouse.click(ltl.x + 300, ltl.y + ltl.height * 0.5)
await laptop.waitForTimeout(300)
await laptop.screenshot({ path: `${out}/laptop-inspector.png` })

const mobile = await open(390, 844)
await mobile.screenshot({ path: `${out}/mobile.png` })

console.log(errors.length ? errors.join('\n') : 'no page errors')
await browser.close()
