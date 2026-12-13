const assert = require('node:assert/strict');
const { createHash } = require('node:crypto');
const { readFile } = require('node:fs/promises');
const { chromium } = require(process.env.COURSESHARE_PLAYWRIGHT || 'playwright');

async function main() {
  const address = process.argv[2];
  assert(address, 'Pass the URL of the Android page');
  const executablePath = process.env.COURSESHARE_BROWSER;
  const browser = await chromium.launch({ executablePath, headless: true });
  try {
    for (const viewport of [{ width: 1440, height: 1000 }, { width: 360, height: 820 }]) {
      const page = await browser.newPage({ viewport, acceptDownloads: true });
      const failures = [];
      page.on('pageerror', error => failures.push(error.message));
      page.on('response', reply => { if (reply.status() >= 400) failures.push(reply.url()); });
      const response = await page.goto(address, { waitUntil: 'networkidle' });
      assert.equal(response.status(), 200);
      assert.equal(await page.title(), '课享 CourseShare · Android 下载');
      assert.equal(await page.locator('h1').count(), 1);
      assert.doesNotMatch(await page.locator('body').textContent(),
        /比赛|赛事|参赛|传智杯|指导教师|指导老师|王曼曼|唐琦|我要夺回属于我的一切/);
      const names = await page.locator('#makers .name').allTextContents();
      assert.deepEqual(names, ['姚翔宇', '郭军瑶', '焦宇飞']);
      assert.equal(await page.locator('a[href="mailto:orangeyao063@gmail.com"]').count(), 1);
      for (const img of await page.locator('main img').all()) {
        await img.scrollIntoViewIfNeeded();
        assert(await img.evaluate(async element => {
          try { await element.decode(); return !!element.naturalWidth; } catch { return false; }
        }), 'A screenshot failed to decode');
      }
      assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
        'The page overflows the viewport');
      await page.getByText('如何安装 APK？', { exact: true }).click();
      assert(await page.getByText('在系统下载列表中打开安装包', { exact: false }).isVisible());
      assert.deepEqual(failures, []);
      if (process.env.COURSESHARE_QA_SCREENSHOTS) {
        await page.locator('details[open] summary').click();
        await page.evaluate(() => scrollTo(0, 0));
        await page.screenshot({ path: process.env.COURSESHARE_QA_SCREENSHOTS + '/courseshare-' + viewport.width + '.png', fullPage: true });
      }
      const [download] = await Promise.all([
        page.waitForEvent('download', { timeout: 12000 }),
        page.locator('#hero-download').click(),
      ]);
      assert.equal(await download.failure(), null);
      assert.equal(download.suggestedFilename(), 'CourseShare-1.0.0.apk');
      const apk = await readFile(await download.path());
      assert.equal(apk.length, 5812545);
      const expected = '95422a60f484011425d01db87b22a6bcdadeea1c84c411ef2787c2388632217a';
      assert.equal(createHash('sha256').update(apk).digest('hex'), expected);
      assert.equal(await page.locator('#download code').textContent(), expected);
      console.log(`${viewport.width}px: page, images, credits, guide and APK download OK`);
      await page.close();
    }
  } finally { await browser.close(); }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
