// Same environment variables as test-player-lyrics.cjs.
const { chromium } = require(process.env.CM_PLAYWRIGHT_MODULE || 'playwright');
const { fixture } = require('./test-mini-progress.cjs');
const assert = require('node:assert/strict');

(async () => {
  const browser = await chromium.launch({ ...(process.env.CM_CHROMIUM_EXECUTABLE
    ? { executablePath: process.env.CM_CHROMIUM_EXECUTABLE } : {}), args: ['--no-sandbox'] });
  try {
    const { page, context, errors } = await fixture(browser, 1280);
    // Material You dynamic roles: one cover seed drives both light and dark tonal palettes.
    const color = await page.evaluate(() => {
      MiniTest.applyColorScheme('#2e6b4f');
      const cs = getComputedStyle(document.documentElement);
      return { scheme: document.documentElement.dataset.colorScheme,
        primary: cs.getPropertyValue('--mdui-color-primary').trim(),
        light: cs.getPropertyValue('--cm-m3-primary-light').trim(),
        dark: cs.getPropertyValue('--cm-m3-primary-dark').trim(),
        on: cs.getPropertyValue('--mdui-color-on-primary').trim(),
        onLight: cs.getPropertyValue('--cm-m3-on-primary-light').trim() };
    });
    assert.equal(color.scheme, 'dynamic');
    assert.equal(color.primary, color.light);
    assert.notEqual(color.primary, color.dark);
    assert.notEqual(color.primary, '103, 80, 164');
    assert.equal(color.on, color.onLight);
    const darkColor = await page.evaluate(() => {
      document.documentElement.classList.add('mdui-theme-dark');
      const cs = getComputedStyle(document.documentElement);
      return { primary: cs.getPropertyValue('--mdui-color-primary').trim(),
        dark: cs.getPropertyValue('--cm-m3-primary-dark').trim() };
    });
    assert.equal(darkColor.primary, darkColor.dark);
    await page.evaluate(() => document.documentElement.classList.remove('mdui-theme-dark'));

    // Mock a bound NetEase account and a heart recommendation batch of 25 songs.
    await page.evaluate(() => MiniTest.auth.saveLogin('mock-heart-owner', { id: 1, username: 'heart-test' }));
    let heartCounts = [];
    await page.route('**/cm/ncmbind', route => route.fulfill({ json: { profile: { uid: 1 } } }));
    await page.route('**/cm/ncm/user/playlist*', route => route.fulfill({ json: {
      playlist: [{ id: 99, specialType: 5, subscribed: false }], more: false } }));
    await page.route('**/cm/ncm/playmode/intelligence/list*', route => {
      const url = new URL(route.request().url());
      heartCounts.push(Number(url.searchParams.get('count')));
      return route.fulfill({ json: { data: Array.from({ length: 25 }, (_, i) => ({ songInfo: {
        id: 1000 + i, name: '心动曲 ' + (i + 1), ar: [{ name: '歌手' }], al: { name: '专辑' }, dt: 180000,
      } })) } });
    });
    await page.evaluate(() => {
      const p = MiniTest.player;
      p.meta = { ncm_id: 1, name: '进度条测试', artists: 'CurrentMusic', duration: 240000 };
      p.queue = [p.meta]; p.index = 0; p.setHeartMode(false); p.setPlayMode('order');
      MiniTest.notifyState();
    });
    await page.locator('.cm-mini-inner').click();
    await page.waitForSelector('#plMode');
    assert.equal(await page.locator('#plHeart').count(), 0);
    const modes = [];
    for (let i = 0; i < 4; i++) {
      await page.locator('#plMode').click();
      modes.push(await page.evaluate(() => [MiniTest.player.playMode, MiniTest.player.heartMode]));
    }
    assert.deepEqual(modes.slice(0, 3), [['list', false], ['one', false], ['shuffle', false]]);
    await page.waitForFunction(() => MiniTest.player.heartMode && MiniTest.player.queue.length === 21);
    assert.deepEqual(modes[3], ['order', true]);
    assert(heartCounts.length >= 1 && heartCounts.every(n => n === 20), JSON.stringify(heartCounts));
    assert.equal(await page.locator('#plMode .pl-caption').textContent(), '心动');
    assert.equal(await page.locator('#plMode').getAttribute('aria-pressed'), 'true');
    await page.locator('#plMode').click();
    assert.deepEqual(await page.evaluate(() => [MiniTest.player.playMode, MiniTest.player.heartMode]), ['order', false]);

    // Long press toggles heart directly; a second click exits to order instead of cycling.
    await page.evaluate(() => MiniTest.player.setPlayMode('list'));
    const box = await page.locator('#plMode').boundingBox();
    await page.locator('#plMode').dispatchEvent('pointerdown', { pointerType: 'touch', button: 0, clientX: box.x + 4, clientY: box.y + 4 });
    await page.waitForTimeout(650);
    await page.locator('#plMode').dispatchEvent('pointerup', { pointerType: 'touch', button: 0, clientX: box.x + 4, clientY: box.y + 4 });
    await page.waitForFunction(() => MiniTest.player.heartMode);
    assert.equal(await page.evaluate(() => MiniTest.player.playMode), 'order');
    await page.locator('#plMode').click();
    assert.equal(await page.evaluate(() => MiniTest.player.heartMode), false);

    // Queue dialog at a phone viewport: fits the dialog body, panel is compact, current row centered.
    const queue = await page.evaluate(() => Array.from({ length: 35 }, (_, i) => ({
      ncm_id: 5000 + i, name: '队列歌曲 ' + (i + 1) + ' 一个比较长的标题用于测试截断',
      artists: '某位歌手 / 另一位歌手', pic: '', duration: 180000 })));
    await page.setViewportSize({ width: 390, height: 844 });
    await page.evaluate(q => { const p = MiniTest.player; p.queue = q; p.index = 17; p.meta = q[17]; MiniTest.notifyState(); }, queue);
    await page.waitForTimeout(100);
    await page.locator('#plQueue').click();
    await page.waitForSelector('mdui-dialog[open] .cm-queue');
    await page.waitForFunction(() => {
      const d = document.querySelector('mdui-dialog[open]'); const b = d?.shadowRoot?.querySelector('[part=body]'), c = d?.querySelector('.cm-queue-item.cur');
      if (!b || !c) return false; const br = b.getBoundingClientRect(), cr = c.getBoundingClientRect();
      return Math.abs((cr.top + cr.bottom) / 2 - (br.top + br.bottom) / 2) < 50;
    }).catch(() => {});
    const q = await page.evaluate(() => {
      const d = document.querySelector('mdui-dialog[open]');
      const panel = d.shadowRoot.querySelector('[part=panel]'), body = d.shadowRoot.querySelector('[part=body]');
      const list = d.querySelector('.cm-queue'), cur = list.querySelector('.cm-queue-item.cur');
      const br = body.getBoundingClientRect(), cr = cur.getBoundingClientRect(), pr = panel.getBoundingClientRect();
      return { glass: d.classList.contains('cm-glass-dialog'), bodyWidth: body.clientWidth,
        listWidth: list.getBoundingClientRect().width, panelHeight: pr.height, maxHeight: innerHeight * .8,
        panelWidth: pr.width, innerWidth, curTop: cr.top, curBottom: cr.bottom, bodyTop: br.top, bodyBottom: br.bottom,
        centerDelta: Math.abs((cr.top + cr.bottom) / 2 - (br.top + br.bottom) / 2),
        rowHeight: cr.height, overflow: list.scrollWidth > list.clientWidth + 1 };
    });
    assert.equal(q.glass, true);
    assert(q.listWidth <= q.bodyWidth + 1, JSON.stringify(q));
    assert.equal(q.overflow, false);
    assert(q.panelWidth <= q.innerWidth - 20 && q.panelHeight <= q.maxHeight + 2, JSON.stringify(q));
    assert(q.curTop >= q.bodyTop - 2 && q.curBottom <= q.bodyBottom + 2, JSON.stringify(q));
    assert(q.centerDelta <= q.rowHeight / 2 + 3, JSON.stringify(q));
    await page.evaluate(() => { const d = document.querySelector('mdui-dialog[open]'); if (d) d.open = false; });

    // Shared detail header/list: phone actions use a full row; wide rows never overflow.
    await page.evaluate(() => {
      document.getElementById('out').innerHTML = `<div class="cm-page">
        <div class="cm-detail-head"><div class="cm-detail-cover"></div><div>
          <h2>今天《水星记》爱不释耳｜私人雷达</h2><div class="cm-detail-sub">网易云 · 共 35 首</div>
          <div class="cm-detail-actions"><mdui-button variant="filled">播放全部</mdui-button><mdui-button variant="tonal">分享</mdui-button><mdui-button variant="tonal">收藏歌单</mdui-button><mdui-button variant="tonal">评论</mdui-button><mdui-button variant="tonal">保存排序</mdui-button></div>
        </div></div>
        <div class="cm-songs">${Array.from({ length: 6 }, (_, i) => `<div class="cm-song"><span class="cm-song-pic"></span><span class="cm-song-main"><span class="cm-song-name">很长很长的歌曲标题 ${i + 1} 用来检查移动端是否截断</span><span class="cm-song-sub"><span>某位歌手 · 一张很长的专辑名称</span><span class="cm-song-dur">4:23</span></span></span><span class="cm-song-like">♡</span></div>`).join('')}</div>
      </div>`;
    });
    const detail = await page.evaluate(() => {
      const actions = document.querySelector('.cm-detail-actions').getBoundingClientRect();
      const head = document.querySelector('.cm-detail-head').getBoundingClientRect();
      const songs = document.querySelector('.cm-songs'), row = songs.querySelector('.cm-song').getBoundingClientRect();
      return { actionsWidth: actions.width, headWidth: head.width, actionsHeight: actions.height,
        headHeight: head.height, cols: getComputedStyle(songs).gridTemplateColumns,
        rowWidth: row.width, listWidth: songs.getBoundingClientRect().width,
        scrollWidth: document.documentElement.scrollWidth, innerWidth };
    });
    assert(detail.actionsWidth >= detail.headWidth - 2, JSON.stringify(detail));
    assert(detail.actionsHeight <= 92 && detail.headHeight <= 250, JSON.stringify(detail));
    assert(detail.rowWidth <= detail.listWidth + 1);
    assert(detail.scrollWidth <= detail.innerWidth);
    assert(detail.cols === 'none' || detail.cols.split(' ').filter(Boolean).length === 1, JSON.stringify(detail));
    await page.setViewportSize({ width: 1280, height: 844 });
    await page.waitForTimeout(100);
    const wide = await page.evaluate(() => {
      const songs = document.querySelector('.cm-songs'), row = songs.querySelector('.cm-song');
      return { cols: getComputedStyle(songs).gridTemplateColumns, rowRight: row.getBoundingClientRect().right,
        listRight: songs.getBoundingClientRect().right, scrollWidth: document.documentElement.scrollWidth, innerWidth };
    });
    assert.equal(wide.cols.split(' ').filter(Boolean).length, 2, JSON.stringify(wide));
    assert(wide.rowRight <= wide.listRight + 1 && wide.scrollWidth <= wide.innerWidth, JSON.stringify(wide));
    assert.deepEqual(errors, []);
    await page.screenshot({ path: process.env.CM_POLISH_SHOT || '/tmp/cm-web-polish.png' });
    await context.close();
    console.log('PASS web polish: Monet roles, merged mode/heart, 20-song heart batch, centered compact queue glass and responsive detail layout');
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
