import { kugouRequest } from '../kugou.js';
import { qqSongs, qqV1Request } from '../qqmusic.js';
import { kugouDetailLink, kugouSongs, musicPlatform, qqDetailLink } from '../music-platform.js';
import { player } from '../player.js';
import { esc, skelGrid, renderSongList } from '../ui.js';

function platformConfig(platform) {
  const qq = platform === 'qqmusic';
  return {
    request: qq ? qqV1Request : kugouRequest,
    toSongs: qq ? qqSongs : kugouSongs,
    detailLink: qq ? qqDetailLink : kugouDetailLink,
    chartsHref: qq ? '#/qqmusic/charts' : '#/kugou/charts',
  };
}

function cards(items, kind, detailLink) {
  return items.map(item => `<a class="cm-plcard" href="${esc(detailLink(kind, item.id))}">
    <div class="cm-plcover">${item.artwork ? `<img src="${esc(item.artwork)}" loading="lazy" alt="">` : ''}
    <span class="material-icons-outlined">${kind === 'artist' ? 'person' : 'queue_music'}</span></div>
    <div class="cm-plname">${esc(item.name)}</div>${item.trackCount ? `<div class="cm-plsub">${item.trackCount} 首</div>` : ''}</a>`).join('');
}

export async function mountPlatformDiscover(el, platform = 'kugou') {
  const { request, toSongs, detailLink, chartsHref } = platformConfig(platform);
  const prefix = platform === 'qqmusic' ? 'qq' : 'kg';
  el.innerHTML = `<div class="cm-disc"><section class="cm-sec"><div class="cm-sec-head"><h2>推荐新歌</h2></div><div id="${prefix}DiscoverTracks">${skelGrid(3)}</div></section>
    <section class="cm-sec"><div class="cm-sec-head"><h2>推荐歌单</h2><a class="cm-sec-more" href="#/plaza">歌单广场</a></div><div class="cm-plgrid" id="${prefix}DiscoverPlaylists">${skelGrid(3)}</div></section>
    <section class="cm-sec"><div class="cm-sec-head"><h2>排行榜</h2><a class="cm-sec-more" href="${chartsHref}">查看全部</a></div><div class="cm-plgrid" id="${prefix}DiscoverCharts">${skelGrid(3)}</div></section>
    <section class="cm-sec"><div class="cm-sec-head"><h2>热门歌手</h2><a class="cm-sec-more" href="#/artists">歌手分类</a></div><div class="cm-plgrid" id="${prefix}DiscoverArtists">${skelGrid(3)}</div></section></div>`;
  const sections = [
    [`#${prefix}DiscoverTracks`, 'discover.new.songs', null], [`#${prefix}DiscoverPlaylists`, 'discover.playlists', 'playlist'],
    [`#${prefix}DiscoverCharts`, 'discover.charts', 'playlist'], [`#${prefix}DiscoverArtists`, 'discover.artists', 'artist'],
  ];
  await Promise.all(sections.map(async ([selector, operation, kind]) => {
    const node = el.querySelector(selector);
    try {
      const { items } = await request(operation, { limit: 9 });
      if (!node.isConnected || musicPlatform() !== platform) return;
      if (kind) node.innerHTML = cards(items.slice(0, 9), kind, detailLink);
      else {
        const songs = toSongs(items);
        await renderSongList(node, songs, { onPlay: i => player.playList(songs, i), deferStatus: true });
      }
      if (!items.length) node.textContent = '暂无内容';
    } catch (error) { if (node.isConnected) node.textContent = error.message; }
  }));
}

export async function mountKugouDiscover(el) {
  return mountPlatformDiscover(el, 'kugou');
}

export async function renderPlatformDirectory(el, kind, platform = 'kugou') {
  const { request, detailLink } = platformConfig(platform);
  const artist = kind === 'artist';
  el.innerHTML = `<div class="cm-sec-head"><h2>${artist ? '歌手分类' : '歌单广场'}</h2>
    <label>分类 <select id="kgCategory"><option value="">${artist ? '热门' : '全部'}</option></select></label></div>
    <div class="cm-plgrid" id="kgDirectory">${skelGrid(6)}</div><mdui-button id="kgMore" variant="text" hidden>加载更多</mdui-button>`;
  const grid = el.querySelector('#kgDirectory'), select = el.querySelector('#kgCategory'), more = el.querySelector('#kgMore');
  let cursor = 0, revision = 0;
  const load = async (reset = false) => {
    const reqId = ++revision;
    more.disabled = true;
    if (reset) cursor = 0;
    try {
      const answer = await request(artist ? 'discover.artists' : 'discover.playlist.directory',
        { [artist ? 'group' : 'category']: select.value, offset: cursor, limit: 36 });
      if (reqId !== revision || !grid.isConnected || musicPlatform() !== platform) return;
      if (artist && select.options.length === 1) (answer.groups || []).filter(group => group && group !== '热门' && group !== '全部').forEach(group => select.add(new Option(group, group)));
      const html = cards(answer.items, kind, detailLink);
      if (reset) grid.innerHTML = html || '<div class="cm-empty">此分类暂无内容</div>';
      else grid.insertAdjacentHTML('beforeend', html);
      cursor = answer.nextOffset;
      more.hidden = cursor == null;
    } catch (error) { if (reqId === revision && grid.isConnected) grid.textContent = error.message; }
    finally { if (reqId === revision) more.disabled = false; }
  };
  if (!artist) request('discover.playlist.categories', {}).then(({ items }) => {
    if (select.isConnected && musicPlatform() === platform) items.forEach(item => select.add(new Option(`${item.group} · ${item.name}`, item.id)));
  }).catch(() => {});
  more.onclick = () => load();
  select.onchange = () => load(true);
  return load(true);
}

export async function renderKugouDirectory(el, kind) {
  return renderPlatformDirectory(el, kind, 'kugou');
}
