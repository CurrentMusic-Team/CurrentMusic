// Same Playwright variables as test-mini-progress.cjs.
// CM_HEADFUL=1 also checks actual tab visibility; disable Playwright's focus emulation in that test driver.
const { chromium } = require(process.env.CM_PLAYWRIGHT_MODULE || 'playwright');
const { fixture, base } = require('./test-mini-progress.cjs');
const assert = require('node:assert/strict');
const sampleRate = 48000, seconds = 30, pcm = Buffer.alloc(44 + sampleRate * seconds * 2);
pcm.write('RIFF'); pcm.writeUInt32LE(pcm.length - 8, 4); pcm.write('WAVEfmt ', 8);
pcm.writeUInt32LE(16, 16); pcm.writeUInt16LE(1, 20); pcm.writeUInt16LE(1, 22);
pcm.writeUInt32LE(sampleRate, 24); pcm.writeUInt32LE(sampleRate * 2, 28); pcm.writeUInt16LE(2, 32);
pcm.writeUInt16LE(16, 34); pcm.write('data', 36); pcm.writeUInt32LE(pcm.length - 44, 40);
for (let i = 0; i < sampleRate * seconds; i++) pcm.writeInt16LE(Math.round(32767 *
  (.18 * Math.sin(2 * Math.PI * 440 * i / sampleRate) + .07 * Math.sin(2 * Math.PI * 7000 * i / sampleRate))), 44 + i * 2);

(async () => {
  const browser = await chromium.launch({ headless: !process.env.CM_HEADFUL,
    ...(process.env.CM_CHROMIUM_EXECUTABLE ? { executablePath: process.env.CM_CHROMIUM_EXECUTABLE } : {}), args: ['--no-sandbox'] });
  try {
    const { page, context, errors } = await fixture(browser, 390, { initScript: () => {
      window.contexts = []; window.glowDraws = 0;
      localStorage.setItem('cm.eq', JSON.stringify({ preset: 'pop', gains: [3, 1, 0, -1, 2] }));
      const AC = window.AudioContext;
      window.AudioContext = function(...args) {
        const ctx = new AC(...args), original = ctx.createAnalyser.bind(ctx);
        ctx.createAnalyser = () => { const analyser = original(); ctx.testAnalyser = analyser; return analyser; };
        contexts.push(ctx); return ctx;
      };
      // Capture the origin and unit of the first paint in each populated frame.
      const scale = CanvasRenderingContext2D.prototype.scale;
      CanvasRenderingContext2D.prototype.scale = function(x, y) {
        if (this.canvas.id === 'plGlow' && window.glowFrame !== glowDraws) {
          const { e, f } = this.getTransform();
          window.glowFrame = glowDraws;
          window.glowArea = [e / this.canvas.width, f / this.canvas.height, x / this.canvas.width];
        }
        return scale.call(this, x, y);
      };
      const clear = CanvasRenderingContext2D.prototype.clearRect;
      CanvasRenderingContext2D.prototype.clearRect = function(...args) {
        if (this.canvas.id === 'plGlow') glowDraws++;
        return clear.apply(this, args);
      };
    } });
    await page.route('**/tone.wav', route => {
      const match = /bytes=(\d+)-(\d*)/.exec(route.request().headers().range || '');
      const start = match ? Number(match[1]) : 0, end = match && match[2] ? Math.min(Number(match[2]), pcm.length - 1) : pcm.length - 1;
      return route.fulfill({ status: match ? 206 : 200, body: pcm.subarray(start, end + 1), contentType: 'audio/wav',
        headers: { 'accept-ranges': 'bytes', ...(match ? { 'content-range': `bytes ${start}-${end}/${pcm.length}` } : {}) } });
    });
    await page.route('**/cm/ncm/comments/page?*', route => route.fulfill({ json: {
      total: 20, more: false, meUid: 0, comments: Array.from({ length: 20 }, (_, i) => ({ id: String(i + 1), userId: i + 1, nickname: 'Fixture', content: '评论动画回归', liked: 0 }))
    } }));
    await page.evaluate(src => {
      const p = MiniTest.player; MiniTest.setClockSource(null); p.seek = originalSeek; p.bufferPct = originalBuffer;
      p.urlInfo = { level: 'lossless', sr: 48000, url: src }; MiniTest.settings.quality = 'lossless';
      p.audio.crossOrigin = 'anonymous'; p.audio.volume = .35; p.audio.src = src;
    }, base + 'tone.wav');
    await page.waitForFunction(() => MiniTest.player.audio.readyState >= 1);
    await page.locator('#play').click();
    await page.waitForFunction(() => __cmPlayer.wave.ready && MiniTest.player.audio.currentTime > .2);
    await page.locator('.cm-mini-inner').click(); await page.locator('#plGlow').waitFor({ state: 'visible' });
    await page.waitForFunction(() => glowDraws > 2);
    assert.equal(await page.locator('.pl-waveform').count(), 0);
    assert.equal(await page.locator('.pl-ctrl .pl-caption').count(), 6);
    assert(await page.evaluate(() => {
      const canvas = document.getElementById('plGlow');
      return canvas.getContext('2d').getImageData(canvas.width / 2, canvas.height / 2, 1, 1).data[3] > 0;
    }), 'real PCM should light the center');
    const mobile = page.viewportSize();
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.waitForFunction(() => {
      const panel = document.getElementById('plLyric').getBoundingClientRect();
      const canvas = document.getElementById('plGlow').getBoundingClientRect();
      const [x, y, unit] = window.glowArea;
      return x > .6 && Math.abs(x * canvas.width + canvas.left - panel.left - panel.width / 2) < 2 &&
        Math.abs(y * canvas.height + canvas.top - panel.top - panel.height / 2) < 2 &&
        Math.abs(unit * canvas.width - Math.min(panel.width, panel.height)) < 2;
    });
    await page.setViewportSize(mobile);
    await page.waitForFunction(() => Math.abs(window.glowArea[0] - .5) < .001 && window.glowArea[2] === 1);
    await page.locator('#plCoverWrap').click();
    await page.waitForSelector('.pl-body.view-lyric');
    assert(await page.locator('#plGlow').isVisible(), 'the glow must remain on the mobile lyric page');
    await page.locator('#plLyric').click({ position: { x: 3, y: 3 } });
    await page.evaluate(async () => {
      window.initialMedia = MiniTest.player.audio; window.initialEq = __cmEqNodes; window.initialUrl = initialMedia.src;
      window.rms = async () => {
        const analyser = contexts.find(c => c.testAnalyser)?.testAnalyser, samples = new Float32Array(analyser.fftSize);
        let value = 0;
        for (let i = 0; i < 8; i++) { analyser.getFloatTimeDomainData(samples); value += Math.sqrt(samples.reduce((s, v) => s + v * v, 0) / samples.length); await new Promise(r => setTimeout(r, 20)); }
        return value / 8;
      };
      window.beforeRms = await rms();
    });
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await page.waitForTimeout(150);
    const reduced = await page.evaluate(() => glowDraws);
    await page.waitForTimeout(150);
    assert.equal(await page.evaluate(() => glowDraws), reduced);
    await page.emulateMedia({ reducedMotion: 'no-preference' });
    await page.waitForFunction(count => glowDraws > count, reduced);
    await page.locator('#plComments').click(); await page.locator('#commentOverlay').waitFor({ state: 'visible' });
    await page.waitForTimeout(320);
    const coveredDraws = await page.evaluate(() => glowDraws);
    await page.waitForTimeout(350); assert.equal(await page.evaluate(() => glowDraws), coveredDraws, 'covered glow must stop drawing during comments');
    await page.locator('#cmtClose').click(); await page.locator('#commentOverlay').waitFor({ state: 'detached' });
    await page.waitForFunction(count => glowDraws > count, coveredDraws);
    assert(await page.evaluate(() => initialMedia === MiniTest.player.audio && initialEq === __cmEqNodes));
    if (process.env.CM_HEADFUL) {
      const backgroundStart = await page.evaluate(() => MiniTest.player.audio.currentTime);
      const other = await context.newPage(); await other.goto('about:blank'); await other.bringToFront();
      await page.waitForFunction(() => document.hidden, null, { polling: 100 });
      await page.waitForFunction(start => MiniTest.player.audio.currentTime > start + 1, backgroundStart, { polling: 200 });
      assert(await page.evaluate(() => !MiniTest.player.audio.paused && MiniTest.player.audio === initialMedia && __cmEqNodes === initialEq));
      await page.bringToFront(); await other.close();
      await page.waitForFunction(() => !document.hidden);
    }
    const unchanged = await page.evaluate(async () => ({ sameMedia: initialMedia === MiniTest.player.audio, sameEq: initialEq === __cmEqNodes,
      sameUrl: initialUrl === MiniTest.player.audio.src, volume: MiniTest.player.audio.volume, level: MiniTest.player.urlInfo.level,
      quality: MiniTest.settings.quality, rmsRatio: await rms() / beforeRms }));
    assert(unchanged.sameMedia && unchanged.sameEq && unchanged.sameUrl);
    assert.equal(unchanged.volume, .35); assert.equal(unchanged.level, 'lossless'); assert.equal(unchanged.quality, 'lossless');
    assert(Math.abs(unchanged.rmsRatio - 1) < .05, JSON.stringify(unchanged));
    for (const preset of ['cmx', 'frost', 'glass', 'md3']) {
      await page.evaluate(() => {
        localStorage.setItem('cm.volume', '0');
        MiniTest.setUiPreset('soaringbird');
      });
      assert.equal(await page.evaluate(() => MiniTest.player.audio.volume), 0);
      await page.evaluate(key => MiniTest.setUiPreset(key), preset);
      assert.deepEqual(await page.evaluate(() => ({
        volume: MiniTest.player.audio.volume,
        sameMedia: MiniTest.player.audio === initialMedia,
        playing: !MiniTest.player.audio.paused,
        saved: localStorage.getItem('cm.volume'),
      })), { volume: .35, sameMedia: true, playing: true, saved: '0' });
    }
    // AudioContext can be rendering the previous volume for a few quanta.
    await page.waitForFunction(async () => Math.abs(await rms() / beforeRms - 1) < .05,
      null, { polling: 100, timeout: 3000 });
    const glowAlpha = () => page.evaluate(() => {
      const canvas = document.getElementById('plGlow');
      if (!canvas?.width) return 0;
      return canvas.getContext('2d').getImageData(canvas.width >> 1, canvas.height >> 1, 1, 1).data[3];
    });
    const playingAlpha = await glowAlpha();
    assert(playingAlpha > 8, `playing glow must be visible (${playingAlpha})`);
    const playingDraws = await page.evaluate(() => glowDraws);
    await page.evaluate(() => MiniTest.player.pause());
    await page.waitForFunction(() => MiniTest.player.audio.paused);
    await page.waitForTimeout(120);
    const releaseAlpha = await glowAlpha();
    assert(releaseAlpha > 0 && releaseAlpha < playingAlpha,
      `pause must keep the glow while it releases (${playingAlpha} -> ${releaseAlpha})`);
    assert((await page.evaluate(() => glowDraws)) > playingDraws + 2, 'pause must keep the release frames alive');
    await page.waitForTimeout(250);
    assert((await glowAlpha()) <= releaseAlpha, 'paused glow must keep fading');
    await page.waitForFunction(() => {
      const canvas = document.getElementById('plGlow');
      return !canvas || canvas.getContext('2d').getImageData(canvas.width >> 1, canvas.height >> 1, 1, 1).data[3] === 0;
    }, null, { timeout: 5000 });
    let settledDraws = null;
    for (let attempt = 0; attempt < 30 && settledDraws == null; attempt++) {
      const first = await page.evaluate(() => glowDraws);
      await page.waitForTimeout(150);
      if (await page.evaluate(() => glowDraws) === first) settledDraws = first;
    }
    assert.notEqual(settledDraws, null, 'glow loop must stop after settling');
    await page.waitForTimeout(250);
    assert.equal(await page.evaluate(() => glowDraws), settledDraws, 'settled glow must stop drawing');
    await page.evaluate(() => MiniTest.player.play());
    await page.waitForFunction(() => {
      const canvas = document.getElementById('plGlow');
      return canvas && canvas.getContext('2d').getImageData(canvas.width >> 1, canvas.height >> 1, 1, 1).data[3] > 0;
    }, null, { timeout: 5000 });
    assert((await page.evaluate(() => glowDraws)) > settledDraws, 'resume must restart the glow');
    await page.evaluate(() => MiniTest.player.pause());
    assert.deepEqual(errors, []);
    console.log('PASS real PCM: stable source/quality/volume/EQ/RMS, reactive glow, paused release and resume, reduced motion and covered animations' + (process.env.CM_HEADFUL ? ', actual background tab retains playback' : ''));
    await context.close();
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
