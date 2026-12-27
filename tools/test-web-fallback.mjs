#!/usr/bin/env node
/** Exercise Web candidate selection and NetEase -> KuGou -> YouTube Music -> match fallback order. */
import assert from 'node:assert/strict';

function memoryStorage() {
  const store = new Map();
  return {
    getItem: key => (store.has(key) ? store.get(key) : null),
    setItem: (key, val) => store.set(String(key), String(val)),
    removeItem: key => store.delete(key),
    clear: () => store.clear(),
  };
}

globalThis.localStorage = memoryStorage();
globalThis.sessionStorage = memoryStorage();
globalThis.location = { protocol: 'https:', hostname: 'music.20110208.xyz', origin: 'https://music.20110208.xyz' };
globalThis.window = {
  dispatchEvent: () => true,
  addEventListener: () => {},
  removeEventListener: () => {},
};
globalThis.CustomEvent = class CustomEvent {
  constructor(type, init = {}) {
    this.type = type;
    this.detail = init.detail;
  }
};
globalThis.Audio = class Audio {
  canPlayType(mime) {
    return mime.includes('opus') ? 'probably' : '';
  }
};

const { pickYtmusicCandidate, resetYtmusicCapabilityCache } = await import('../web/src/ytmusic.js');
const { resetKugouCapabilityCache } = await import('../web/src/kugou.js');
const { resetQqCapabilityCache } = await import('../web/src/qqmusic.js');
const { pickMatchedNcmId, resolveSongUrl } = await import('../web/src/songurl.js');
const { importServerAudio } = await import('../web/src/server-audio-source.js');
const { network } = await import('../web/src/network.js');
const { saveQqSession } = await import('../web/src/qqmusic.js');

function testCandidateSelection() {
  const meta = { name: '对不起', artists: '周杰伦', duration: 226000 };
  // Rejects cover / wrong duration, picks Traditional Chinese official track.
  const picked = pickYtmusicCandidate([
    { id: 'badCover111', name: '對不起 (Cover)', artists: 'Someone', durationMs: 226000 },
    { id: 'badLive1111', name: '對不起 (Live)', artists: '周杰倫', durationMs: 226000 },
    { id: 'badDur11111', name: '對不起', artists: '周杰倫', durationMs: 310000 },
    { id: 'E3i72mHlhOM', name: '對不起', artists: '周杰倫', durationMs: 226000 },
  ], meta);
  assert.equal(picked?.id, 'E3i72mHlhOM');

  // Allows live version only when original title requests live.
  const livePicked = pickYtmusicCandidate([
    { id: 'liveOk11111', name: '晴天 (Live)', artists: '周杰伦', durationMs: 270000 },
  ], { name: '晴天 (Live)', artists: '周杰伦', duration: 270000 });
  assert.equal(livePicked?.id, 'liveOk11111');

  // Strict top-2 match handles script divergence with close duration.
  const scriptPicked = pickYtmusicCandidate([
    { id: 'dragon11111', name: '龍捲風', artists: '周杰倫', durationMs: 249000 },
  ], { name: '龙卷风', artists: '周杰伦', duration: 250000 });
  assert.equal(scriptPicked?.id, 'dragon11111');

  // Rejects completely unrelated result even with matching duration.
  const rejected = pickYtmusicCandidate([
    { id: 'other111111', name: 'Completely Different Song', artists: 'Other', durationMs: 250000 },
  ], { name: '稻香', artists: '周杰伦', duration: 223000 });
  assert.equal(rejected, null);

  // pickMatchedNcmId selects matching NetEase track for external platforms.
  assert.equal(pickMatchedNcmId([
    { ncm_id: 99, name: '晴天 (Remix)', artists: 'Other', duration: 269000 },
    { ncm_id: 186016, name: '晴天', artists: '周杰伦', duration: 269000 },
  ], { name: '晴天', artists: '周杰伦', duration: 269000 }), 186016);
}

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function resetCaches() {
  resetQqCapabilityCache();
  resetKugouCapabilityCache();
  resetYtmusicCapabilityCache();
}

async function testFallbackSequence() {
  const BASE = 'https://music.20110208.xyz/cm';
  const KG_ID_1 = 'a'.repeat(32) + '-1';
  const KG_ID_2 = 'b'.repeat(32) + '-2';
  localStorage.clear();
  sessionStorage.clear();
  localStorage.setItem('cm.base', BASE);
  localStorage.setItem('cm.token', 'cm_session_token_fixture');
  network.provider = 'currentmusic';

  const calls = [];
  let scenario = {};
  globalThis.fetch = async (url, init = {}) => {
    const u = new URL(url);
    const path = u.pathname + u.search;
    calls.push((init.method || 'GET') + ' ' + path);
    if (u.pathname === '/cm/qqmusic/capabilities') {
      return jsonResponse({ catalog: true, playback: scenario.qqPlayback ?? false, serverCookie: scenario.qqPlayback ?? false });
    }
    if (u.pathname === '/cm/kugou/capabilities') {
      return jsonResponse({ catalog: true, playback: scenario.kgPlayback ?? true });
    }
    if (u.pathname === '/cm/kugou/v1/catalog.search') {
      return jsonResponse({
        items: scenario.kgItems ?? [
          { id: KG_ID_1, name: '对不起', artists: '周杰伦', durationMs: 226000 },
          { id: KG_ID_2, name: '对不起', artists: '周杰伦', durationMs: 226500 },
        ],
      });
    }
    if (u.pathname === '/cm/kugou/v1/playback.resolve') {
      const body = init.body ? JSON.parse(init.body) : {};
      if (scenario.kgResolveFail || (scenario.kgFailIds && scenario.kgFailIds.includes(body.id))) {
        return jsonResponse({ error: '酷狗版权受限', code: 'playback_unavailable' }, 403);
      }
      return jsonResponse({
        url: 'https://music.20110208.xyz/cm/kugou/media/' + 'c'.repeat(32),
        quality: 'lossless',
        format: 'flac',
        bitrate: 960000,
      });
    }
    if (u.pathname === '/cm/ytmusic/capabilities') {
      return jsonResponse({ id: 'ytmusic', catalog: true, playback: scenario.ytPlayback ?? true });
    }
    if (u.pathname === '/cm/ytmusic/v1/catalog.search') {
      return jsonResponse({ items: scenario.ytItems ?? [{ id: 'E3i72mHlhOM', name: '對不起', artists: '周杰倫', durationMs: 226000 }] });
    }
    if (u.pathname === '/cm/ytmusic/v1/playback.resolve') {
      if (scenario.ytResolveFail) return jsonResponse({ error: 'busy', code: 'ytmusic_busy' }, 503);
      return jsonResponse({
        url: 'https://music.20110208.xyz/cm/ytmusic/media/' + 'a'.repeat(32),
        provider: 'ytmusic',
        id: 'E3i72mHlhOM',
        format: 'webm',
        codec: 'opus',
        bitrate: 140000,
        durationMs: 226000,
      });
    }
    if (u.pathname === '/cm/ncm/song/url') {
      const match = u.searchParams.get('match');
      if (match === '0') {
        if (scenario.officialOk) return jsonResponse({ url: 'https://cdn.example.test/official.flac', level: 'lossless', type: 'flac' });
        return jsonResponse({ error: '官方不可播', code: 'official_unavailable' }, 502);
      }
      if (match === 'only') {
        if (scenario.matchedOk) return jsonResponse({ url: 'https://cdn.example.test/matched.m4a', level: 'matched', type: 'm4a' });
        return jsonResponse({ error: '匹配失败', code: 'playback_match_failed' }, 502);
      }
    }
    if (u.pathname === '/cm/ncm/search') {
      return jsonResponse({ songs: [{ ncm_id: 186016, name: '对不起', artists: '周杰伦', duration: 226000 }] });
    }
    if (u.pathname === '/cm/qqmusic/song/url') {
      return jsonResponse({ error: 'QQ 无版权', code: 'qq_playback_unavailable' }, 422);
    }
    if (u.pathname === '/cm/audio-sources/currentmusic-engine/resolve') {
      const platform = u.searchParams.get('platform') || 'netease';
      if (platform === 'netease') {
        if (scenario.serverPrimaryOk) return jsonResponse({ url: 'https://cdn.example.test/server.flac', level: 'lossless', type: 'flac' });
        return jsonResponse({ error: '官方不可播', code: 'official_unavailable' }, 502);
      }
      if (platform === 'qqmusic') {
        if (scenario.serverQqFail) return jsonResponse({ error: 'QQ 未匹配', code: 'playback_match_failed' }, 502);
        const reqLevel = u.searchParams.get('level') || 'master';
        const resolvedQuality = reqLevel === 'auto' ? (u.searchParams.get('supportsDtsX') === '1' ? 'dtsx' : 'master') : reqLevel;
        return jsonResponse({
          url: 'https://music.20110208.xyz/cm/qqmusic/media/' + 'q'.repeat(32),
          level: u.searchParams.get('id') ? resolvedQuality : 'matched',
          quality: resolvedQuality,
          format: resolvedQuality === 'dtsx' ? 'mp4' : 'flac',
          provider: 'qqmusic',
          sourceId: u.searchParams.get('id') || '004UgE7o1Gvsui',
          ...(u.searchParams.get('id') ? {} : { matchSource: 'qqmusic', sourceTitle: '对不起' }),
        });
      }
      if (platform === 'kugou') {
        if (scenario.serverKgFail) return jsonResponse({ error: '酷狗未匹配', code: 'playback_match_failed' }, 502);
        return jsonResponse({
          url: 'https://music.20110208.xyz/cm/kugou/media/' + 'd'.repeat(32),
          level: 'matched',
          quality: 'lossless',
          format: 'flac',
          provider: 'kugou',
          matchSource: 'kugou',
        });
      }
      if (platform === 'ytmusic') {
        if (scenario.serverYtFail) return jsonResponse({ error: 'YT 未匹配', code: 'playback_match_failed' }, 502);
        return jsonResponse({
          url: 'https://music.20110208.xyz/cm/ytmusic/media/' + 'e'.repeat(32),
          level: 'matched',
          quality: 'high',
          format: 'webm',
          provider: 'ytmusic',
          matchSource: 'ytmusic',
        });
      }
    }
    if (u.pathname === '/cm/ncm/song/url/match' || u.pathname === '/cm/ncm/check/music') {
      return jsonResponse({ success: true });
    }
    throw new Error('Unexpected fetch: ' + path);
  };

  const ncmTrack = { ncm_id: 186010, name: '对不起', artists: '周杰伦', duration: 226000 };

  // 1. Official succeeds -> neither kugou, ytmusic nor match=only is called.
  resetCaches();
  calls.length = 0;
  scenario = { officialOk: true };
  let res = await resolveSongUrl(ncmTrack, 'auto');
  assert.equal(res.level, 'lossless');
  assert.deepEqual(calls, ['GET /cm/ncm/song/url?id=186010&level=auto&allowBilibili=1&supportsVivid=0&match=0&alts=1']);

  // 2. Official fails -> KuGou Concept succeeds when QQ playback disabled (no ytmusic, no match=only).
  resetCaches();
  calls.length = 0;
  const stages2 = [];
  scenario = { officialOk: false, qqPlayback: false, kgPlayback: true, ytPlayback: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto', undefined, { onFallback: s => stages2.push(s) });
  assert.equal(res.provider, 'kugou');
  assert.equal(res.level, 'kugou');
  assert.equal(res.fallback, true);
  assert.deepEqual(stages2, ['qqmusic', 'kugou']);
  assert.ok(calls.some(c => c.includes('/cm/kugou/v1/playback.resolve')));
  assert.ok(!calls.some(c => c.includes('/cm/ytmusic/')));
  assert.ok(!calls.some(c => c.includes('match=only')));

  // 2b. Official fails + QQ playback enabled -> QQ Music wins FIRST (skips KuGou/YT/match).
  resetCaches();
  calls.length = 0;
  const stages2b = [];
  scenario = { officialOk: false, qqPlayback: true, kgPlayback: true, ytPlayback: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto', undefined, { onFallback: s => stages2b.push(s) });
  assert.equal(res.provider, 'qqmusic');
  assert.equal(res.level, 'qqmusic');
  assert.equal(res.fallback, true);
  assert.deepEqual(stages2b, ['qqmusic']);
  assert.ok(calls.some(c => c.includes('platform=qqmusic')));
  assert.ok(!calls.some(c => c.includes('/cm/kugou/')));
  assert.ok(!calls.some(c => c.includes('/cm/ytmusic/')));
  assert.ok(!calls.some(c => c.includes('match=only')));

  // 3. Official fails + KuGou candidate #1 fails -> candidate #2 succeeds without ytmusic.
  resetCaches();
  calls.length = 0;
  scenario = { officialOk: false, kgPlayback: true, kgFailIds: [KG_ID_1], ytPlayback: true };
  res = await resolveSongUrl(ncmTrack, 'auto');
  assert.equal(res.provider, 'kugou');
  assert.equal(res.sourceId, KG_ID_2);
  assert.equal(calls.filter(c => c.includes('/cm/kugou/v1/playback.resolve')).length, 2);
  assert.ok(!calls.some(c => c.includes('/cm/ytmusic/')));

  // 4. Official fails + KuGou fails -> YT Music succeeds SECOND (no match=only).
  resetCaches();
  calls.length = 0;
  const stages4 = [];
  scenario = { officialOk: false, kgPlayback: true, kgResolveFail: true, ytPlayback: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto', undefined, { onFallback: s => stages4.push(s) });
  assert.equal(res.provider, 'ytmusic');
  assert.equal(res.level, 'ytmusic');
  assert.deepEqual(stages4, ['qqmusic', 'kugou', 'ytmusic']);
  assert.ok(calls.some(c => c.includes('/cm/kugou/v1/playback.resolve')));
  assert.ok(calls.some(c => c.includes('/cm/ytmusic/v1/playback.resolve')));
  assert.ok(!calls.some(c => c.includes('match=only')));

  // 5. Official fails + KuGou disabled + YT Music fails -> falls back to match=only (Scheme A).
  resetCaches();
  calls.length = 0;
  const stages5 = [];
  scenario = { officialOk: false, kgPlayback: false, ytPlayback: true, ytResolveFail: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto', undefined, { onFallback: s => stages5.push(s) });
  assert.equal(res.level, 'matched');
  assert.deepEqual(stages5, ['qqmusic', 'kugou', 'ytmusic', 'match']);
  assert.ok(calls.some(c => c.includes('/cm/ytmusic/v1/playback.resolve')));
  assert.ok(calls.some(c => c.includes('match=only')));

  // 6. skipKugou skips KuGou and goes straight to YT Music.
  resetCaches();
  calls.length = 0;
  scenario = { officialOk: false, kgPlayback: true, ytPlayback: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto', undefined, { skipKugou: true });
  assert.equal(res.provider, 'ytmusic');
  assert.ok(!calls.some(c => c.includes('/cm/kugou/')));
  assert.ok(calls.some(c => c.includes('/cm/ytmusic/v1/playback.resolve')));

  // 7. skipKugou + skipYtmusic goes straight to match=only.
  calls.length = 0;
  scenario = { officialOk: false, kgPlayback: true, ytPlayback: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto', undefined, { skipKugou: true, skipYtmusic: true });
  assert.equal(res.level, 'matched');
  assert.ok(!calls.some(c => c.includes('/cm/kugou/')));
  assert.ok(!calls.some(c => c.includes('/cm/ytmusic/')));

  // 8. noFallback throws immediately after official fails (for audio-effect fallback).
  calls.length = 0;
  scenario = { officialOk: false, kgPlayback: true, ytPlayback: true, matchedOk: true };
  await assert.rejects(() => resolveSongUrl(ncmTrack, 'sky', 'ste', { noFallback: true }));
  assert.deepEqual(calls, ['GET /cm/ncm/song/url?id=186010&level=sky&immerse=ste&match=0&alts=1']);

  // 9. Kugou track fails -> skips KuGou fallback, tries ytmusic first, then NetEase match=only.
  const kugouTrack = { ncm_id: 'kg:' + KG_ID_1, provider: 'kugou', kugou_id: KG_ID_1, name: '对不起', artists: '周杰伦', duration: 226000 };
  resetCaches();
  calls.length = 0;
  scenario = { kgResolveFail: true, ytPlayback: true, ytResolveFail: true, matchedOk: true };
  res = await resolveSongUrl(kugouTrack, 'auto');
  assert.equal(res.level, 'matched');
  assert.ok(calls.some(c => c.includes('/cm/kugou/v1/playback.resolve')));
  assert.ok(!calls.some(c => c.includes('/cm/kugou/v1/catalog.search')));
  assert.ok(calls.some(c => c.includes('/cm/ytmusic/v1/playback.resolve')));
  assert.ok(calls.some(c => c.includes('/cm/ncm/search')));
  assert.ok(calls.some(c => c.includes('/cm/ncm/song/url?id=186016&level=auto&match=only')));

  // 10. QQ track without QQ session keeps QR login prompt when server QQ playback is disabled.
  const qqTrack = { ncm_id: 'qq:001', provider: 'qqmusic', qq_mid: '001', name: '对不起', artists: '周杰伦', duration: 226000 };
  resetCaches();
  calls.length = 0;
  scenario = { qqPlayback: false };
  await assert.rejects(() => resolveSongUrl(qqTrack, 'auto'), /扫码登录/);
  assert.ok(calls.every(c => c.includes('/cm/qqmusic/capabilities')));

  // 10b. QQ track without QQ session plays directly via server-side Cookie injection when enabled.
  resetCaches();
  calls.length = 0;
  scenario = { qqPlayback: true };
  res = await resolveSongUrl(qqTrack, 'master');
  assert.equal(res.provider, 'qqmusic');
  assert.equal(res.quality, 'master');
  assert.ok(calls.some(c => c.includes('platform=qqmusic&id=001&level=master')));

  calls.length = 0;
  res = await resolveSongUrl(qqTrack, 'dtsx');
  assert.equal(res.provider, 'qqmusic');
  assert.equal(res.quality, 'dtsx');
  assert.ok(calls.some(c => c.includes('platform=qqmusic&id=001&level=dtsx')));

  calls.length = 0;
  res = await resolveSongUrl(qqTrack, 'auto');
  assert.equal(res.provider, 'qqmusic');
  assert.equal(res.quality, 'master');
  assert.ok(calls.some(c => c.includes('platform=qqmusic&id=001&level=auto') && !c.includes('supportsDtsX=')));

  // 11. QQ track WITH QQ session fails -> tries KuGou first before YT Music.
  saveQqSession('b'.repeat(64));
  resetCaches();
  calls.length = 0;
  scenario = { qqPlayback: false, kgPlayback: true, ytPlayback: true };
  res = await resolveSongUrl(qqTrack, 'auto');
  assert.equal(res.provider, 'kugou');
  assert.ok(calls.some(c => c.includes('/cm/qqmusic/song/url')));
  assert.ok(calls.some(c => c.includes('/cm/kugou/v1/playback.resolve')));
  assert.ok(!calls.some(c => c.includes('/cm/ytmusic/')));

  // 12. Imported server source: primary fails -> tries platform=qqmusic, then platform=kugou, then platform=ytmusic.
  const { auth } = await import('../web/src/api.js');
  auth.saveLogin('cm_session_token_fixture', { id: 1, username: 'fixture' });
  importServerAudio(
    { base: BASE, scope: auth.scope },
    { id: 'currentmusic-engine', name: '流声引擎', platforms: ['netease', 'qqmusic', 'kugou', 'ytmusic'] },
  );
  network.provider = 'server';

  calls.length = 0;
  scenario = { serverPrimaryOk: false, serverQqFail: false, serverKgFail: false, serverYtFail: false };
  res = await resolveSongUrl(ncmTrack, 'auto');
  assert.equal(res.provider, 'qqmusic');
  assert.equal(res.level, 'qqmusic');
  assert.equal(res.fallback, true);
  assert.ok(calls.some(c => c.includes('platform=qqmusic')));
  assert.ok(!calls.some(c => c.includes('platform=kugou')));
  assert.ok(!calls.some(c => c.includes('platform=ytmusic')));

  calls.length = 0;
  scenario = { serverPrimaryOk: false, serverQqFail: true, serverKgFail: false, serverYtFail: false };
  res = await resolveSongUrl(ncmTrack, 'auto');
  assert.equal(res.provider, 'kugou');
  assert.equal(res.level, 'kugou');
  assert.equal(res.fallback, true);
  assert.ok(calls.some(c => c.includes('platform=qqmusic')));
  assert.ok(calls.some(c => c.includes('platform=kugou')));
  assert.ok(!calls.some(c => c.includes('platform=ytmusic')));

  calls.length = 0;
  scenario = { serverPrimaryOk: false, serverQqFail: true, serverKgFail: true, serverYtFail: false };
  res = await resolveSongUrl(ncmTrack, 'auto');
  assert.equal(res.provider, 'ytmusic');
  assert.equal(res.level, 'ytmusic');
  assert.equal(res.fallback, true);
  assert.ok(calls.some(c => c.includes('platform=qqmusic')));
  assert.ok(calls.some(c => c.includes('platform=kugou')));
  assert.ok(calls.some(c => c.includes('platform=ytmusic')));
}

testCandidateSelection();
await testFallbackSequence();
console.log('Web fallback tests: OK');
