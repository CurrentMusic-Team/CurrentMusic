// CM_PLAYWRIGHT_MODULE=/path/to/playwright CM_CHROMIUM_EXECUTABLE=/path/to/chrome node tools/test-ncm-collections.cjs
const { chromium } = require(process.env.CM_PLAYWRIGHT_MODULE || 'playwright');
const { buildSync } = require('../web/node_modules/esbuild');
const assert = require('node:assert/strict'), path = require('node:path');
const root = path.resolve(__dirname, '..'), base = 'https://music.20110208.xyz';
const assets = buildSync({ stdin: { resolveDir: root, contents: `
  import './web/src/polyfill.js';
  import './web/node_modules/mdui/mdui.css';
  import './web/src/app.css';
  export { api, auth } from './web/src/api.js';
  export { bindNcmCollectionButton } from './web/src/ncm-collection.js';
  export { render as album } from './web/src/pages/album.js';
  export { render as artist } from './web/src/pages/artist.js';
  export { render as playlist } from './web/src/pages/playlist.js';
  export { render as mv } from './web/src/pages/mv.js';
  export { toggleLikeDefault, openLikeMenu, ensureNcmLiked, resetNcmLiked } from './web/src/ui.js';
` }, bundle: true, format: 'iife', globalName: 'CollectionTest', write: false,
  outfile: 'collection-fixture.js', loader: { '.png': 'dataurl', '.svg': 'text', '.woff2': 'file' },
  logLevel: 'silent' }).outputFiles;

(async () => {
  const browser = await chromium.launch({ ...(process.env.CM_CHROMIUM_EXECUTABLE
    ? { executablePath: process.env.CM_CHROMIUM_EXECUTABLE } : {}), args: ['--no-sandbox'] });
  try {
    for (const width of [390, 1280]) {
      const page = await browser.newPage({ viewport: { width, height: 860 }, reducedMotion: 'reduce' });
      const errors = [], writes = [], selected = new Map();
      page.on('pageerror', error => errors.push(error.stack));
      let failWrite = false, failSongRead = false, songOn = false, releaseRead, readStarted;
      let holdRead = null, signalRead = null;
      await page.route('**/*', async route => {
        const request = route.request(), url = new URL(request.url());
        const asset = assets.find(file => path.basename(file.path) === url.pathname.split('/').pop());
        if (asset) return route.fulfill({ body: Buffer.from(asset.contents), contentType:
          asset.path.endsWith('.css') ? 'text/css' : asset.path.endsWith('.woff2') ? 'font/woff2' : 'text/javascript' });
        if (url.pathname === '/') return route.fulfill({ contentType: 'text/html', body:
          '<link rel="stylesheet" href="collection-fixture.css"><div id="out"></div><div id="mini"></div><div id="bottomNav"></div><div id="playerOverlay" hidden></div><div id="sheets"></div><script src="collection-fixture.js"></script>' });
        if (url.pathname === '/cm/ncmbind/collection') {
          const type = url.searchParams.get('type');
          if (request.method() === 'GET') {
            const snapshot = request.headers().authorization === 'Bearer other-fixture' ? false : selected.get(type) ?? true;
            if (holdRead) { const pending = holdRead; holdRead = null; signalRead(); await pending; }
            return route.fulfill({ json: { collected: snapshot } });
          }
          const body = request.postDataJSON();
          assert.equal(body.confirm, 1); assert.equal(typeof body.collected, 'boolean');
          writes.push({ path: url.pathname, body });
          if (failWrite) { failWrite = false; return route.fulfill({ json: { code: 500 } }); }
          selected.set(body.type, body.collected);
          return route.fulfill({ json: { collected: body.collected } });
        }
        if (url.pathname === '/cm/library/v2/preferences') return route.fulfill({ json: {
          providers: { netease: { source: 'native', binding: 'bound' } },
        } });
        if (url.pathname === '/cm/library/v2/favorites/status') {
          if (failSongRead) return route.fulfill({ status: 502, json: { error: '红心状态暂不可用' } });
          return route.fulfill({ json: { selected: songOn ? [{ provider: 'netease', id: '7' }] : [] } });
        }
        if (url.pathname === '/cm/library/v2/favorites') {
          const body = request.postDataJSON(); writes.push({ path: url.pathname, body }); songOn = body.selected;
          return route.fulfill({ json: { selected: songOn } });
        }
        if (url.pathname === '/cm/ncmbind/likelist') return route.fulfill({ status: 502, json: { error: '红心读取失败' } });
        if (url.pathname === '/cm/ncmbind/like/7') throw new Error('unknown heart state must not mutate');
        if (url.pathname === '/cm/ncm/album/sub') {
          assert.equal(request.method(), 'POST');
          assert.equal(request.postDataJSON().confirm, 1);
          writes.push({ path: url.pathname });
          return route.fulfill({ json: { code: 200 } });
        }
        if (url.pathname === '/cm/ncm/album' || url.pathname === '/cm/ncm/artist' || url.pathname === '/cm/ncm/playlist') {
          return route.fulfill({ json: { id: 7, name: 'Fixture', songs: [], albums: [], total: 0 } });
        }
        if (url.pathname === '/cm/ncm/mv/detail') return route.fulfill({ json: { subed: false, data: { id: 7, name: 'Fixture' } } });
        return route.fulfill({ json: { code: 200, isSub: false, subscribed: false, followed: false } });
      });
      await page.goto(base);
      await page.evaluate(() => CollectionTest.auth.saveLogin('collection-fixture', { username: 'fixture' }));
      for (const [type, selector, params] of [
        ['album', '#alSub', ['7']], ['artist', '#followBtn', ['7']],
        ['playlist', '#plSub', ['ncmpl', '7']], ['mv', '#mvSub', ['7']],
      ]) {
        readStarted = new Promise(resolve => { signalRead = resolve; });
        holdRead = new Promise(resolve => { releaseRead = resolve; });
        await page.evaluate(({ type, params }) => CollectionTest[type](document.querySelector('#out'), params), { type, params });
        await readStarted;
        const button = page.locator(selector), count = writes.length;
        await button.evaluate(el => el.click());
        assert.equal(writes.length, count, 'initial state must finish before toggling');
        releaseRead();
        await button.getAttribute('aria-pressed').then(async () => {
          await page.waitForFunction(sel => document.querySelector(sel).getAttribute('aria-pressed') === 'true', selector);
        });
        failWrite = true;
        await button.click();
        await page.waitForFunction(sel => !document.querySelector(sel).loading, selector);
        assert.equal(await button.getAttribute('aria-pressed'), 'true', 'business failure cannot flip state');
        await button.evaluate(el => { el.click(); el.click(); });
        await page.waitForFunction(sel => document.querySelector(sel).getAttribute('aria-pressed') === 'false', selector);
        assert.equal(writes.length, count + 2, 'duplicate clicks share one mutation');
        await button.click();
        await page.waitForFunction(sel => document.querySelector(sel).getAttribute('aria-pressed') === 'true', selector);
      }
      await page.evaluate(() => CollectionTest.api.ncm('/album/sub', { id: 7, t: 1, confirm: 1 }));
      assert.equal(writes.at(-1).path, '/cm/ncm/album/sub');
      const beforeSong = writes.length;
      await page.evaluate(async () => {
        const song = { ncm_id: 7 };
        await Promise.all([CollectionTest.toggleLikeDefault(song), CollectionTest.toggleLikeDefault(song)]);
      });
      assert.equal(writes.length, beforeSong + 1); assert.equal(songOn, true);
      failSongRead = true;
      await page.evaluate(() => CollectionTest.toggleLikeDefault({ ncm_id: 7 }));
      assert.equal(writes.length, beforeSong + 1, 'unknown song state cannot mutate');
      await page.evaluate(() => CollectionTest.openLikeMenu({ ncm_id: 7 }));
      await page.locator('#lkNcm').click();
      await page.getByText('红心读取失败', { exact: true }).waitFor();
      assert.equal(writes.length, beforeSong + 1);
      await page.keyboard.press('Escape');

      readStarted = new Promise(resolve => { signalRead = resolve; });
      holdRead = new Promise(resolve => { releaseRead = resolve; });
      await page.evaluate(() => {
        document.querySelector('#out').innerHTML = '<mdui-button id="accountSub"></mdui-button>';
        CollectionTest.bindNcmCollectionButton(document.querySelector('#accountSub'), { type: 'album', id: '7' });
      });
      await readStarted;
      await page.evaluate(() => {
        CollectionTest.auth.saveLogin('other-fixture', { username: 'other' });
        document.querySelector('#accountSub').click();
      });
      await page.waitForFunction(() => !document.querySelector('#accountSub').loading);
      releaseRead();
      await page.waitForTimeout(50);
      assert.equal(await page.locator('#accountSub').getAttribute('aria-pressed'), 'false', 'old account response must be ignored');
      assert.deepEqual(errors, []);
      await page.close();
    }
    console.log('PASS: mobile/desktop album, artist, playlist and MV toggles; load/write races, business failures, duplicate clicks, account isolation, JSON POST and both song-heart entry points');
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
