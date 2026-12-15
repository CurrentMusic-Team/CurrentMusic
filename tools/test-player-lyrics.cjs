// Same Playwright/Chromium environment variables as test-mini-progress.cjs.
const { chromium } = require(process.env.CM_PLAYWRIGHT_MODULE || 'playwright');
const { fixture } = require('./test-mini-progress.cjs');
const assert = require('node:assert/strict');

(async () => {
  const browser = await chromium.launch({ ...(process.env.CM_CHROMIUM_EXECUTABLE
    ? { executablePath: process.env.CM_CHROMIUM_EXECUTABLE } : {}), args: ['--no-sandbox'] });
  try {
    const { page, context, errors } = await fixture(browser, 1280);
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
    await context.close();

    // 缺少逐字轴时，按 OpenCT 顺序到另一平台匹配通过正文复核的逐字歌词，
    // 同时保留当前歌词的译文，并让真实词轴立即可见。
    const cross = await fixture(browser, 1280, { initScript: () => {
      localStorage.setItem('cm.lyric.showSource', '1');
      sessionStorage.setItem('cm.playerView', 'lyric');
    } });
    const { page: crossPage, context: crossContext, errors: crossErrors } = cross;
    const lines = ['第一句歌词', '第二句歌词', '第三句歌词', '第四句歌词'];
    const primary = { source: 'ncm:lrc', wordLevel: false, lines: lines.map((txt, i) => ({
      t: i * 2000, txt, trans: '译' + i })) };
    const verbatim = { source: 'kugou:krc', wordLevel: true, lines: lines.map((txt, i) => ({
      t: i * 2000, txt,
      words: [{ start: i * 2000, end: i * 2000 + 500, text: txt.slice(0, 2) },
        { start: i * 2000 + 500, end: i * 2000 + 1500, text: txt.slice(2) }],
    })) };
    const kugouId = 'a'.repeat(32) + '-1';
    let searches = 0, lyrics = 0;
    await crossPage.route(url => url.pathname === '/cm/ncm/lyric', route => route.fulfill({ json: primary }));
    await crossPage.route(url => url.pathname.startsWith('/cm/kugou/v1/'), route => {
      const operation = new URL(route.request().url()).pathname.split('/').pop();
      if (operation === 'catalog.search') {
        searches++;
        return route.fulfill({ json: { items: [{ id: kugouId, kind: 'song', name: '星月测试', artists: '测试歌手',
          durationMs: 120000, artwork: '', videoId: '' }] } });
      }
      if (operation === 'track.lyrics') {
        lyrics++;
        return route.fulfill({ json: verbatim });
      }
      return route.fulfill({ json: {} });
    });
    await crossPage.evaluate(() => {
      const p = MiniTest.player;
      p.meta = { ...p.meta, ncm_id: 42, name: '星月测试', artists: '测试歌手', duration: 120000 };
      MiniTest.notifyState();
    });
    await crossPage.locator('.cm-mini-inner').click();
    await crossPage.waitForFunction(() => document.querySelector('#plLyricSource')?.textContent ===
      '跨源补全 · 酷狗概念版 · 逐字');
    assert.equal(searches, 1);
    assert.equal(lyrics, 1);
    await crossPage.evaluate(() => { clock.posMs = 800; clock.playing = true; MiniTest.notifyState(); });
    await crossPage.waitForFunction(() => document.querySelector('#plLyric .pl-lyric-line.cur .lyr')?.textContent === '第一句歌词');
    const crossLine = crossPage.locator('#plLyric .pl-lyric-line.cur .lyr');
    assert.equal(await crossLine.textContent(), '第一句歌词');
    await crossPage.waitForFunction(() => document.querySelector('#plLyric .pl-lyric-line.cur .lyr')
      ?.style.maskImage.includes('linear-gradient'));
    assert.equal(await crossPage.locator('#plLyric .pl-lyric-line.cur .pl-lyric-trans').textContent(), '译0');
    assert.deepEqual(crossErrors, []);
    await crossContext.close();
    console.log('PASS player lyrics: default QQ-first, line fallback, persisted toggle, stale request and cross-source verbatim match');
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
