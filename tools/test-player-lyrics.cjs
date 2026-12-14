// Same Playwright/Chromium environment variables as test-mini-progress.cjs.
const { chromium } = require(process.env.CM_PLAYWRIGHT_MODULE || 'playwright');
const { fixture } = require('./test-mini-progress.cjs');
const assert = require('node:assert/strict');

(async () => {
  const browser = await chromium.launch({ ...(process.env.CM_CHROMIUM_EXECUTABLE
    ? { executablePath: process.env.CM_CHROMIUM_EXECUTABLE } : {}), args: ['--no-sandbox'] });
  try {
    const { page, errors } = await fixture(browser, 1280);
    const requests = [];
    const wrapped = '山海星河'.repeat(20);
    let releaseAuto;
    const pendingAuto = new Promise(resolve => { releaseAuto = resolve; });
    await page.route(url => url.pathname === '/cm/ncm/lyric', async route => {
      const auto = new URL(route.request().url()).searchParams.get('strategy') === 'auto';
      requests.push(auto);
      if (auto) await pendingAuto;
      return route.fulfill({ json: auto
        ? { source: 'lddc:qm', wordLevel: true, lines: [{ t: 0, txt: 'QQ 逐字', w: [[0, 'QQ'], [3000, ' 逐字']],
          words: [{ start: 0, end: 500, text: 'QQ' }, { start: 3000, end: 4000, text: ' 逐字' }] },
          { t: 5000, txt: wrapped, words: [{ start: 5000, end: 9000, text: wrapped }] }] }
        : { source: 'ncm:lrc', wordLevel: false, lines: [{ t: 0, txt: '网易云逐行' }] } });
    });
    await page.locator('.cm-mini-inner').click();
    await page.locator('#plMore').click();
    const toggle = page.locator('#mAutoLyrics');
    assert.equal(await toggle.evaluate(el => el.checked), true);
    assert.deepEqual(requests, [true]);
    await toggle.click();
    await page.getByText('网易云音乐 · 逐行', { exact: true }).waitFor();
    const source = page.locator('#plLyricSource');
    assert.equal(await source.isVisible(), false);
    await page.locator('#mShowSource').click();
    assert.equal(await source.textContent(), '网易云音乐 · 逐行 · 估算动画');
    await page.locator('#mEstimatedKara').click();
    assert.equal(await source.textContent(), '网易云音乐 · 逐行');
    await page.locator('#mShowSource').click();
    const firstAuto = page.waitForResponse(response => response.url().includes('strategy=auto'));
    releaseAuto();
    await (await firstAuto).finished();
    assert.equal(await page.locator('#mLyricSource').textContent(), '网易云音乐 · 逐行');
    assert.equal(await page.evaluate(() => localStorage.getItem('cm.autoLyrics')), '0');

    await toggle.click();
    await page.getByText('QQ 音乐 · 逐字', { exact: true }).waitFor();
    assert.deepEqual(requests, [true, false, true]);
    assert.equal(await page.locator('#plLyric .lyr').first().textContent(), 'QQ 逐字');
    assert.equal(await page.locator('#plLyric .lyr > *').count(), 0);
    assert.equal(await page.evaluate(() => localStorage.getItem('cm.autoLyrics')), '1');
    await page.getByText('关闭', { exact: true }).click();
    await page.evaluate(() => {
      clock.posMs = 800;
      clock.playing = true;   // 逐字扫光由 rAF 循环驱动，只在播放态运行
      MiniTest.setUiPreset('soaringbird');
      MiniTest.notifyState();
    });
    const text = page.locator('#plLyric .lp-lyric.is-active .lp-lyric__text');
    await text.waitFor();
    await page.waitForFunction(() =>
      document.querySelector('#plLyric .lp-lyric.is-active .lp-lyric__text')?.style.maskImage.includes('gradient'));
    assert.equal(await text.evaluate(el => getComputedStyle(el).fontSize), '19px');
    const mask = () => text.evaluate(el => el.style.maskImage);
    const gap = await mask();
    await page.waitForTimeout(120);
    assert.equal(await mask(), gap, 'explicit pause between words must remain stationary');
    await page.evaluate(() => { clock.posMs = 3500; MiniTest.tick(); });
    await page.waitForFunction(old =>
      document.querySelector('#plLyric .lp-lyric.is-active .lp-lyric__text').style.maskImage !== old, gap);
    await page.evaluate(() => { clock.posMs = 6500; MiniTest.tick(); });
    await page.waitForFunction(() => {
      const el = document.querySelector('#plLyric .lp-lyric.is-active .lp-lyric__text');
      return el?.style.maskImage.split('linear-gradient').length > 2;
    });
    assert.equal(await text.textContent(), wrapped);
    await page.evaluate(() => { clock.posMs = 800; MiniTest.tick(); });
    await page.waitForFunction(old =>
      document.querySelector('#plLyric .lp-lyric.is-active .lp-lyric__text').style.maskImage === old, gap);
    assert.deepEqual(errors, []);
    console.log('PASS player lyrics: default QQ-first, line fallback, persisted toggle and stale request');
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
