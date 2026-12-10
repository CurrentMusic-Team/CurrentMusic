#!/usr/bin/env node
/** Exercise Web ytmusic candidate selection and cross-source playback fallback in Node. */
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
const { pickMatchedNcmId, resolveSongUrl } = await import('../web/src/songurl.js');
const { network } = await import('../web/src/network.js');

function testCandidateSelection() {
  const meta = { name: '对不起', artists: '周杰伦', duration: 226000 };
  const picked = pickYtmusicCandidate([
    { id: 'badCover111', name: '對不起 (Cover)', artists: 'Someone', durationMs: 226000 },
    { id: 'badLive1111', name: '對不起 (Live)', artists: '周杰倫', durationMs: 226000 },
    { id: 'badDur11111', name: '對不起', artists: '周杰倫', durationMs: 310000 },
    { id: 'E3i72mHlhOM', name: '對不起', artists: '周杰倫', durationMs: 226000 },
  ], meta);
  assert.equal(picked?.id, 'E3i72mHlhOM');

  const livePicked = pickYtmusicCandidate([
    { id: 'liveOk11111', name: '晴天 (Live)', artists: '周杰伦', durationMs: 270000 },
  ], { name: '晴天 (Live)', artists: '周杰伦', duration: 270000 });
  assert.equal(livePicked?.id, 'liveOk11111');

  const scriptPicked = pickYtmusicCandidate([
    { id: 'dragon11111', name: '龍捲風', artists: '周杰倫', durationMs: 249000 },
  ], { name: '龙卷风', artists: '周杰伦', duration: 250000 });
  assert.equal(scriptPicked?.id, 'dragon11111');

  const rejected = pickYtmusicCandidate([
    { id: 'other111111', name: 'Completely Different Song', artists: 'Other', durationMs: 250000 },
  ], { name: '稻香', artists: '周杰伦', duration: 223000 });
  assert.equal(rejected, null);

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

async function testFallbackSequence() {
  const BASE = 'https://music.20110208.xyz/cm';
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
    if (u.pathname === '/cm/kugou/v1/playback.resolve') {
      return jsonResponse({ error: '酷狗版权受限', code: 'playback_unavailable' }, 403);
    }
    if (u.pathname === '/cm/ncm/song/url/match' || u.pathname === '/cm/ncm/check/music') {
      return jsonResponse({ success: true });
    }
    throw new Error('Unexpected fetch: ' + path);
  };

  const ncmTrack = { ncm_id: 186010, name: '对不起', artists: '周杰伦', duration: 226000 };

  resetYtmusicCapabilityCache();
  calls.length = 0;
  scenario = { officialOk: true };
  let res = await resolveSongUrl(ncmTrack, 'auto');
  assert.equal(res.level, 'lossless');
  assert.deepEqual(calls, ['GET /cm/ncm/song/url?id=186010&level=auto&allowBilibili=1&match=0&alts=1']);

  resetYtmusicCapabilityCache();
  calls.length = 0;
  scenario = { officialOk: false, ytPlayback: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto');
  assert.equal(res.provider, 'ytmusic');
  assert.equal(res.level, 'ytmusic');
  assert.ok(calls.some(c => c.includes('/cm/ytmusic/v1/playback.resolve')));
  assert.ok(!calls.some(c => c.includes('match=only')));

  resetYtmusicCapabilityCache();
  calls.length = 0;
  scenario = { officialOk: false, ytPlayback: true, ytResolveFail: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto');
  assert.equal(res.level, 'matched');
  assert.ok(calls.some(c => c.includes('/cm/ytmusic/v1/playback.resolve')));
  assert.ok(calls.some(c => c.includes('match=only')));

  calls.length = 0;
  scenario = { officialOk: false, ytPlayback: true, matchedOk: true };
  res = await resolveSongUrl(ncmTrack, 'auto', undefined, { skipYtmusic: true });
  assert.equal(res.level, 'matched');
  assert.ok(!calls.some(c => c.includes('/cm/ytmusic/')));

  calls.length = 0;
  scenario = { officialOk: false, ytPlayback: true, matchedOk: true };
  await assert.rejects(() => resolveSongUrl(ncmTrack, 'sky', 'ste', { noFallback: true }));
  assert.deepEqual(calls, ['GET /cm/ncm/song/url?id=186010&level=sky&immerse=ste&match=0&alts=1']);

  const kugouTrack = { ncm_id: 'kg:' + 'a'.repeat(32) + '-1', provider: 'kugou', kugou_id: 'a'.repeat(32) + '-1', name: '对不起', artists: '周杰伦', duration: 226000 };
  resetYtmusicCapabilityCache();
  calls.length = 0;
  scenario = { ytPlayback: true, ytResolveFail: true, matchedOk: true };
  res = await resolveSongUrl(kugouTrack, 'auto');
  assert.equal(res.level, 'matched');
  assert.ok(calls.some(c => c.includes('/cm/kugou/v1/playback.resolve')));
  assert.ok(calls.some(c => c.includes('/cm/ytmusic/v1/playback.resolve')));
  assert.ok(calls.some(c => c.includes('/cm/ncm/search')));
  assert.ok(calls.some(c => c.includes('/cm/ncm/song/url?id=186016&level=auto&match=only')));
}

testCandidateSelection();
await testFallbackSequence();
console.log('Web fallback tests: OK');
