import { mdui } from '../md.js';
import { player } from '../player.js';
import { auth, settings } from '../api.js';
import { openQqLogin } from '../qq-login.js';
import { hasQqSession, isQqSong, qqCapabilities, qqRequest, qqSongs } from '../qqmusic.js';
import { addToPlaylist } from '../player-ui.js';
import {
  allLibraryItems, canPlayOnWeb, libraryCall, libraryLink, libraryPreferences,
  libraryTrack, playlistPath, syncAggregateFavorites, trackPayload, trackProviderLabels,
  trackProviderOrder, trackRef, writePlaylist,
} from '../library-v2.js';
import { musicPlatform } from '../music-platform.js';
import { esc, renderSongList, skelDetail, toast, promptDialog, confirmDialog } from '../ui.js';

function providerFilterChips(counts, selected) {
  const entries = Object.entries(counts || {}).filter(([, n]) => n > 0);
  if (!entries.length) return '';
  const total = entries.reduce((sum, [, n]) => sum + n, 0);
  const ordered = [
    ...trackProviderOrder.filter(p => (counts[p] || 0) > 0),
    ...entries.map(([p]) => p).filter(p => !trackProviderOrder.includes(p)),
  ];
  return `<div class="cm-pl-filters" id="libraryProviderFilters" role="tablist" aria-label="按平台筛选">
    <button type="button" class="cm-pl-filter-chip ${!selected ? 'is-active' : ''}" data-provider="" role="tab" aria-selected="${!selected}">全部 ${total}首</button>
    ${ordered.map(p => `<button type="button" class="cm-pl-filter-chip ${selected === p ? 'is-active' : ''}" data-provider="${esc(p)}" role="tab" aria-selected="${selected === p}">${esc(trackProviderLabels[p] || p)} ${counts[p]}首</button>`).join('')}
  </div>`;
}

async function backfillConnectedFavorites() {
  if (!auth.token) return 0;
  let totalAdded = 0;
  try {
    const { providers } = await libraryPreferences();
    if (providers?.netease?.binding === 'bound') {
      const items = await allLibraryItems('favorites', { platform: 'netease', source: 'native' }).catch(() => []);
      if (items.length) totalAdded += await syncAggregateFavorites('netease', items, { origin: 'server' }).catch(() => 0);
    }
    if (providers?.kugou?.binding === 'bound') {
      const items = await allLibraryItems('favorites', { platform: 'kugou', source: 'native' }).catch(() => []);
      if (items.length) totalAdded += await syncAggregateFavorites('kugou', items, { origin: 'server' }).catch(() => 0);
    }
  } catch { /* ignore background backfill errors */ }
  if (hasQqSession()) {
    try {
      const qqItems = [];
      let offset = 0;
      for (let i = 0; i < 10; i++) {
        const res = await qqRequest('/native/user/liked-songs', { withSession: true, query: { limit: 50, offset } });
        const data = res?.data || {};
        const batch = qqSongs(data.songs || []);
        qqItems.push(...batch.map(trackPayload));
        if (!data.more || !batch.length) break;
        offset += batch.length;
      }
      if (qqItems.length) totalAdded += await syncAggregateFavorites('qqmusic', qqItems, { origin: 'server' }).catch(() => 0);
    } catch { /* ignore QQ backfill errors */ }
  }
  return totalAdded;
}

export async function render(el, [kind, id] = [], opts = {}) {
  el.innerHTML = skelDetail();
  const platform = musicPlatform();
  const route = location.hash;
  const guard = el.firstElementChild;
  const current = () => guard?.isConnected && route === location.hash;
  const selectedProvider = opts.provider || '';
  try {
    if (kind === 'alias') {
      const { resource } = await libraryCall('GET', 'aliases/' + id);
      if (current()) location.replace(libraryLink(resource.id));
      return;
    }
    const favorites = kind === 'favorites';
    const endpoint = favorites ? 'favorites' : kind === 'shared' ? 'shared/' + id : playlistPath(id);
    let version, resource, providerCounts = {};
    const songs = [];
    const fetchPage = async offset => {
      const page = await libraryCall('GET', endpoint, {
        platform: favorites ? platform : undefined,
        source: favorites ? 'aggregate' : undefined,
        provider: selectedProvider || undefined,
        offset,
      });
      if (version !== undefined && page.resource?.version !== version) throw new Error('歌单已变化，请刷新后重试');
      resource = page.resource || resource;
      version = resource?.version;
      if (page.providerCounts) providerCounts = page.providerCounts;
      songs.push(...(page.items || page.tracks).map(libraryTrack).filter(Boolean));
      return page.nextOffset;
    };
    let next = await fetchPage(0);
    if (!current()) return;
    const isAggregate = resource?.source === 'aggregate' || favorites;
    const title = resource?.name || (favorites ? '流声聚合歌单' : '歌单');
    const cover = resource?.artwork || songs[0]?.pic || '';
    const totalCount = resource?.trackCount ?? songs.length;
    const badge = isAggregate ? '<span class="cm-ncmbadge">流声聚合</span>' : '';
    const metaSub = selectedProvider
      ? `已筛选 ${trackProviderLabels[selectedProvider] || selectedProvider} · 共 ${providerCounts[selectedProvider] ?? songs.length} 首`
      : resource?.trackCount != null || next === null ? `共 ${totalCount} 首` : `已加载 ${songs.length} 首`;
    el.innerHTML = `
      <div class="cm-detail-head cm-detail-grid">
        <div class="cm-detail-cover">${cover ? `<img src="${esc(cover)}" alt="" onerror="this.remove()">` : ''}<span class="material-icons-outlined">${favorites ? 'favorite' : 'queue_music'}</span></div>
        <div class="cm-detail-info">
          <h2>${esc(title)} ${badge}</h2>
          <div class="cm-detail-sub">${esc(metaSub)}</div>
          ${resource?.description ? `<div class="cm-detail-sub cm-detail-desc">${esc(resource.description)}</div>` : ''}
        </div>
        <div class="cm-detail-actions">
          <mdui-button id="libraryPlay" variant="filled"><span class="material-icons-outlined">play_arrow</span>播放全部</mdui-button>
          ${resource?.editable ? '<mdui-button id="libraryEdit" variant="tonal"><span class="material-icons-outlined">edit</span>编辑</mdui-button><mdui-button id="libraryReorder" variant="tonal"><span class="material-icons-outlined">swap_vert</span>排序</mdui-button>' : ''}
          ${isAggregate && resource?.editable ? `<mdui-button id="libraryShare" variant="tonal"><span class="material-icons-outlined">share</span>${resource.shared ? '分享管理' : '开启分享'}</mdui-button>` : ''}
          ${resource?.shared && resource?.editable ? '<mdui-button id="libraryCopy" variant="tonal"><span class="material-icons-outlined">link</span>复制链接</mdui-button>' : ''}
        </div>
      </div>
      ${isAggregate ? providerFilterChips(providerCounts, selectedProvider) : ''}
      <div id="librarySongs"></div>
      <div class="cm-sq-more" id="libraryMoreWrap" ${next === null ? 'hidden' : ''}><mdui-button id="libraryMore" variant="tonal">加载更多</mdui-button></div>`;
    const list = el.querySelector('#librarySongs');
    const refresh = (nextOpts = opts) => render(el, [kind, id], nextOpts);
    el.querySelectorAll('#libraryProviderFilters [data-provider]').forEach(btn => {
      btn.onclick = () => {
        const nextProvider = btn.dataset.provider || '';
        if (nextProvider !== selectedProvider) refresh({ provider: nextProvider });
      };
    });
    const play = async i => {
      const target = songs[i];
      if (!target) return;
      if (!canPlayOnWeb(target)) {
        toast(`该歌曲为平台直连曲目（${trackProviderLabels[target.provider] || '直连平台'}），流声引擎暂不支持，请在 CurrentMusicX 中播放`);
        return;
      }
      const token = auth.token, base = settings.base;
      const start = () => {
        const playable = songs.filter(canPlayOnWeb);
        const idx = playable.indexOf(target);
        if (idx >= 0) player.playList(playable, idx);
        else player.playSong(target);
      };
      if (token && isQqSong(target) && !hasQqSession()) {
        const caps = await qqCapabilities().catch(() => null);
        if (!list.isConnected || route !== location.hash || token !== auth.token || base !== settings.base) return;
        if (caps?.playback) start();
        else openQqLogin(() => list.isConnected && route === location.hash && token === auth.token && base === settings.base, start);
      } else start();
    };
    const remove = resource?.editable ? i => confirmDialog({ title: '移除此曲目？', onOk: async () => {
      await writePlaylist(resource, 'remove', { tracks: [trackRef(songs[i])] });
      refresh();
    }}) : undefined;
    const paint = from => renderSongList(list, songs, { from, onPlay: play, onRemove: remove, deferStatus: true,
      showProvider: isAggregate, onAddQq: i => addToPlaylist([songs[i]]),
      onLikeChange: favorites ? refresh : undefined });
    await paint(0);
    if (!list.isConnected) return;
    if (favorites && !opts.skipBackfill && !selectedProvider) {
      backfillConnectedFavorites().then(added => {
        if (added > 0 && list.isConnected && route === location.hash) {
          toast(`已自动同步 ${added} 首全平台我喜欢歌曲`);
          refresh({ skipBackfill: true, provider: selectedProvider });
        }
      }).catch(() => {});
    }
    const all = el.querySelector('#libraryPlay');
    const more = el.querySelector('#libraryMore');
    const moreWrap = el.querySelector('#libraryMoreWrap');
    all.onclick = async () => {
      if (more.disabled) return;
      all.disabled = more.disabled = true;
      const from = songs.length;
      try {
        while (next !== null) next = await fetchPage(next);
        if (!list.isConnected) return;
        if (songs.length > from) await paint(from);
        moreWrap.hidden = next === null;
        const playable = songs.filter(canPlayOnWeb);
        if (!playable.length) {
          toast('当前列表曲目均为平台直连，流声引擎暂不支持，请在 CurrentMusicX 中播放');
        } else {
          const firstIdx = songs.indexOf(playable[0]);
          play(firstIdx >= 0 ? firstIdx : 0);
        }
      } catch (error) { toast(error.message); }
      finally { all.disabled = more.disabled = false; }
    };
    more.onclick = async () => {
      more.disabled = true;
      try {
        const from = songs.length;
        next = await fetchPage(next);
        if (list.isConnected) await paint(from);
        moreWrap.hidden = next === null;
      } catch (error) { toast(error.message); }
      finally { more.disabled = false; }
    };
    el.querySelector('#libraryEdit')?.addEventListener('click', () => {
      const actions = [];
      if (resource.deletable !== false) {
        actions.push({ text: '删除', onClick: () => confirmDialog({ title: '删除歌单？', onOk: async () => {
          await writePlaylist(resource, 'delete'); location.hash = '#/library';
        }}) });
      }
      actions.push(
        { text: '取消' },
        { text: '保存', onClick: async () => {
          try {
            await writePlaylist(resource, 'edit', { name: dialog.querySelector('#libraryName').value,
              description: dialog.querySelector('#libraryDesc').value });
            refresh();
          } catch (error) { toast(error.message); return false; }
        } },
      );
      const dialog = mdui.dialog({ headline: '编辑歌单', body: `<div class="cm-form">
        <mdui-text-field id="libraryName" label="名称" maxlength="60" value="${esc(resource.name)}"></mdui-text-field>
        <mdui-text-field id="libraryDesc" label="简介" maxlength="300" value="${esc(resource.description || '')}"></mdui-text-field></div>`, actions });
    });
    el.querySelector('#libraryReorder')?.addEventListener('click', async () => {
      if (more.disabled) return;
      more.disabled = true;
      try {
        while (next !== null) next = await fetchPage(next);
        if (!list.isConnected) return;
        const { openPlaylistOrder } = await import('../library-order.js');
        openPlaylistOrder(resource, songs, refresh);
      } catch (error) { toast(error.message); }
      finally { more.disabled = false; }
    });
    el.querySelector('#libraryShare')?.addEventListener('click', () => confirmDialog({
      title: resource.shared ? '关闭此歌单的公开分享？' : '公开分享此歌单？',
      body: resource.shared ? '可以先复制已启用的分享链接。' : '持有链接的人都可以查看歌曲列表。',
      onOk: async () => {
        const shared = !resource.shared;
        await writePlaylist(resource, 'edit', { shared });
        if (shared) await copyLink(resource);
        refresh();
      },
    }));
    el.querySelector('#libraryCopy')?.addEventListener('click', () => copyLink(resource));
  } catch (error) { if (current()) el.innerHTML = `<div class="cm-empty">${esc(error.message)}</div>`; }
}

async function copyLink(resource) {
  const url = new URL(location.href);
  url.hash = '#/library/shared/' + resource.id.split(':')[1];
  try { await navigator.clipboard.writeText(url.href); toast('已复制歌单链接'); }
  catch { promptDialog({ title: '歌单链接', label: '链接', value: url.href, onOk: () => {} }); }
}
