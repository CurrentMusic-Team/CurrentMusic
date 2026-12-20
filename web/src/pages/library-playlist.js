import { mdui } from '../md.js';
import { player } from '../player.js';
import { auth, settings } from '../api.js';
import { openQqLogin } from '../qq-login.js';
import { hasQqSession, isQqSong } from '../qqmusic.js';
import { addToPlaylist } from '../player-ui.js';
import { libraryCall, libraryLink, libraryTrack, playlistPath, trackRef, writePlaylist } from '../library-v2.js';
import { musicPlatform } from '../music-platform.js';
import { esc, renderSongList, skelDetail, toast, promptDialog, confirmDialog } from '../ui.js';

export async function render(el, [kind, id] = []) {
  el.innerHTML = skelDetail();
  const platform = musicPlatform();
  const route = location.hash;
  const guard = el.firstElementChild;
  const current = () => guard?.isConnected && route === location.hash;
  try {
    if (kind === 'alias') {
      const { resource } = await libraryCall('GET', 'aliases/' + id);
      if (current()) location.replace(libraryLink(resource.id));
      return;
    }
    const favorites = kind === 'favorites';
    const endpoint = favorites ? 'favorites' : kind === 'shared' ? 'shared/' + id : playlistPath(id);
    let version, resource;
    const songs = [];
    const fetchPage = async offset => {
      const page = await libraryCall('GET', endpoint, { platform, offset });
      if (version !== undefined && page.resource?.version !== version) throw new Error('歌单已变化，请刷新后重试');
      resource = page.resource || resource;
      version = resource?.version;
      songs.push(...(page.items || page.tracks).map(libraryTrack).filter(Boolean));
      return page.nextOffset;
    };
    let next = await fetchPage(0);
    if (!current()) return;
    const title = resource?.name || (favorites ? '我喜欢的音乐' : '歌单');
    const cover = resource?.artwork || songs[0]?.pic || '';
    const totalCount = resource?.trackCount ?? songs.length;
    const badge = resource?.source === 'aggregate' ? '<span class="cm-ncmbadge">流声歌单</span>' : '';
    const metaSub = resource?.trackCount != null || next === null ? `共 ${totalCount} 首` : `已加载 ${songs.length} 首`;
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
          ${resource?.source === 'aggregate' && resource.editable ? `<mdui-button id="libraryShare" variant="tonal"><span class="material-icons-outlined">share</span>${resource.shared ? '分享管理' : '开启分享'}</mdui-button>` : ''}
          ${resource?.shared && resource.editable ? '<mdui-button id="libraryCopy" variant="tonal"><span class="material-icons-outlined">link</span>复制链接</mdui-button>' : ''}
        </div>
      </div>
      <div id="librarySongs"></div>
      <div class="cm-sq-more" id="libraryMoreWrap" ${next === null ? 'hidden' : ''}><mdui-button id="libraryMore" variant="tonal">加载更多</mdui-button></div>`;
    const list = el.querySelector('#librarySongs');
    const refresh = () => render(el, [kind, id]);
    const play = i => {
      const token = auth.token, base = settings.base;
      const start = () => player.playList(songs, i);
      if (token && isQqSong(songs[i]) && !hasQqSession()) {
        openQqLogin(() => list.isConnected && route === location.hash && token === auth.token && base === settings.base, start);
      } else start();
    };
    const remove = resource?.editable ? i => confirmDialog({ title: '移除此曲目？', onOk: async () => {
      await writePlaylist(resource, 'remove', { tracks: [trackRef(songs[i])] });
      refresh();
    }}) : undefined;
    const paint = from => renderSongList(list, songs, { from, onPlay: play, onRemove: remove, deferStatus: true,
      showProvider: resource?.source === 'aggregate', onAddQq: i => addToPlaylist([songs[i]]),
      onLikeChange: favorites ? refresh : undefined });
    await paint(0);
    if (!list.isConnected) return;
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
        if (songs.length) play(0);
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
      const dialog = mdui.dialog({ headline: '编辑歌单', body: `<div class="cm-form">
        <mdui-text-field id="libraryName" label="名称" maxlength="60" value="${esc(resource.name)}"></mdui-text-field>
        <mdui-text-field id="libraryDesc" label="简介" maxlength="300" value="${esc(resource.description || '')}"></mdui-text-field></div>`, actions: [
          { text: '删除', onClick: () => confirmDialog({ title: '删除歌单？', onOk: async () => {
            await writePlaylist(resource, 'delete'); location.hash = '#/library';
          }}) },
          { text: '取消' },
          { text: '保存', onClick: async () => {
            try {
              await writePlaylist(resource, 'edit', { name: dialog.querySelector('#libraryName').value,
                description: dialog.querySelector('#libraryDesc').value });
              refresh();
            } catch (error) { toast(error.message); return false; }
          } },
        ] });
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
