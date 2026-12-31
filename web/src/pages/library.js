import { api, auth, settings } from '../api.js';
import { openKugouAccount } from '../kugou-account.js';
import { allLibraryItems, libraryCall, libraryLink, libraryPreferences, trackProviderLabels } from '../library-v2.js';
import { musicPlatform } from '../music-platform.js';
import { openQqLogin } from '../qq-login.js';
import { hasQqSession, qqRequest } from '../qqmusic.js';
import { esc, promptDialog, skelGrid, toast } from '../ui.js';

const QQ_ID = /^[a-zA-Z0-9]{1,64}$/;

function renderPlaylistCards(items) {
  return items.filter(playlist => !playlist.liked || playlist.isFavorites).map(playlist => `
    <a class="cm-plcard" href="${playlist.isFavorites ? '#/library/favorites' : libraryLink(esc(playlist.id))}">
      <div class="cm-plcover">${playlist.artwork ? `<img src="${esc(playlist.artwork)}" loading="lazy" alt="" onerror="this.remove()">` : ''}<span class="material-icons-outlined">${playlist.isFavorites ? 'favorite' : 'queue_music'}</span>${playlist.isFavorites ? '<span class="cm-ncmbadge">全平台</span>' : ''}</div>
      <div class="cm-plname">${esc(playlist.name)}</div><div class="cm-plsub">${playlist.trackCount} 首</div>
    </a>`).join('');
}

function qqPlaylistCards(items) {
  return items.map(item => {
    const id = String(item?.id || item?.tid || item?.dissid || '');
    if (!QQ_ID.test(id)) return '';
    const name = item.name || item.title || item.dissname || '未命名';
    const artwork = item.pic || item.cover || item.logo || item.picUrl || '';
    const count = Number(item.trackCount ?? item.songnum ?? item.songNum ?? item.total_song_num);
    return `<a class="cm-plcard" href="#/qqmusic/playlist/${encodeURIComponent(id)}">
      <div class="cm-plcover">${artwork ? `<img src="${esc(artwork)}" loading="lazy" alt="" onerror="this.remove()">` : ''}<span class="material-icons-outlined">queue_music</span></div>
      <div class="cm-plname">${esc(name)}</div>${Number.isFinite(count) && count >= 0 ? `<div class="cm-plsub">${count} 首</div>` : ''}
    </a>`;
  }).join('');
}

export async function render(el, [kind] = []) {
  const aggregate = kind === 'aggregate';
  const platform = musicPlatform();
  if (!auth.token) {
    el.innerHTML = `<div class="cm-login-tip page"><span class="material-icons-outlined">library_music</span>
      <div>登录后即可创建歌单和收藏歌曲</div><mdui-button variant="filled" href="#/user">去登录</mdui-button></div>`;
    return;
  }
  el.innerHTML = skelGrid(6);
  const guard = el.firstElementChild;
  const route = location.hash;
  const token = auth.token, base = settings.base;
  const current = () => guard?.isConnected && musicPlatform() === platform && location.hash === route
    && token === auth.token && base === settings.base;
  try {
    if (aggregate) {
      const result = await allLibraryItems('playlists', { platform: 'netease', source: 'aggregate' }).catch(error => error);
      if (!current()) return;
      const cards = Array.isArray(result) ? renderPlaylistCards(result)
        : `<div class="cm-empty small">${esc(result.message)}</div>`;
      el.innerHTML = `
        <div class="cm-sec-head">
          <h2>流声歌单</h2>
          <div class="cm-sec-actions">
            <a href="#/library" class="cm-sec-more"><span class="material-icons-outlined">arrow_back</span>我的歌单</a>
            <a href="#/library/import" class="cm-sec-more"><span class="material-icons-outlined">download</span>导入歌单</a>
            <a href="#/plaza" class="cm-sec-more"><span class="material-icons-outlined">explore</span>歌单广场</a>
            <button type="button" class="cm-sec-more is-primary" id="newAggPl"><span class="material-icons-outlined">add</span>新建</button>
          </div>
        </div>
        <div class="cm-plgrid" id="plGrid">${cards || '<div class="cm-empty small">还没有歌单</div>'}</div>`;
      el.querySelector('#newAggPl')?.addEventListener('click', () => promptDialog({ title: '新建流声聚合歌单', label: '歌单名称', onOk: async name => {
        await libraryCall('POST', 'playlists', { platform: 'netease', source: 'aggregate', body: { name } });
        toast('歌单已创建');
        render(el, [kind]);
      }}));
      return;
    }

    const showNative = platform !== 'bilibili';
    const isQq = platform === 'qqmusic';
    const isManaged = platform === 'netease' || platform === 'kugou';
    const [{ providers }, aggResult, snapshots] = await Promise.all([
      libraryPreferences().catch(() => ({ providers: {} })),
      allLibraryItems('playlists', { platform: 'netease', source: 'aggregate' }).catch(error => error),
      platform === 'netease' ? api.myPlaylists().then(data => data.playlists.filter(row => row.source === 'ncm')).catch(() => []) : [],
    ]);
    let nativeResult = null, qqData = null, qqOffset = 0, qqMore = false;
    const nativeInfo = isManaged ? (providers?.[platform] || {}) : {};
    if (isManaged && nativeInfo.binding === 'bound') {
      nativeResult = await allLibraryItems('playlists', { platform, source: 'native' }).catch(error => error);
    } else if (isQq && hasQqSession()) {
      try {
        const response = await qqRequest('/native/user/playlist', { requireLogin: true, query: { limit: 50, offset: 0 } });
        const data = response?.data || {};
        qqData = data.playlists || data.playlist || data.list || [];
        qqOffset = qqData.length;
        qqMore = !!data.more;
      } catch (error) {
        nativeResult = error;
      }
    }
    if (!current()) return;

    let nativeHTML = '';
    if (showNative) {
      const label = trackProviderLabels[platform] || platform;
      const canCreateNative = isManaged && nativeInfo.binding === 'bound' && nativeInfo.writable;
      let bodyHTML = '';
      if (isQq) {
        if (!hasQqSession()) {
          bodyHTML = `<div class="cm-empty small">扫码登录 QQ 音乐后可查看 QQ App 歌单
            <mdui-button type="button" variant="tonal" id="bindQqNative">扫码登录 QQ 音乐</mdui-button></div>`;
        } else if (nativeResult instanceof Error) {
          bodyHTML = `<div class="cm-empty small">${esc(nativeResult.message)}
            <mdui-button type="button" variant="tonal" id="bindQqNative">重新扫码</mdui-button></div>`;
        } else {
          bodyHTML = `<div class="cm-plgrid" id="nativePlGrid">${qqPlaylistCards(qqData || []) || '<div class="cm-empty small">还没有 QQ 音乐歌单</div>'}</div>
            ${qqMore ? '<div class="cm-sq-more"><mdui-button type="button" variant="text" id="qqNativeMore">加载更多</mdui-button></div>' : ''}`;
        }
      } else if (nativeInfo.binding !== 'bound') {
        const actionHTML = platform === 'kugou'
          ? (nativeInfo.binding === 'unavailable' ? '此服务暂未开启酷狗个人账号'
            : '<mdui-button type="button" variant="tonal" id="bindKugouNative">立即绑定</mdui-button>')
          : '<a href="#/user" class="cm-sec-more">管理绑定</a>';
        bodyHTML = `<div class="cm-empty small">${nativeInfo.binding === 'expired' ? `${esc(label)}绑定已失效` : `绑定${esc(label)}后可查看 App 歌单`} ${actionHTML}</div>`;
      } else if (Array.isArray(nativeResult)) {
        const cards = renderPlaylistCards(nativeResult);
        bodyHTML = `<div class="cm-plgrid" id="nativePlGrid">${cards || '<div class="cm-empty small">还没有歌单</div>'}</div>
          ${!nativeInfo.writable ? `<p class="cm-empty small">当前可以浏览${esc(label)} App 歌单，可在下方流声聚合歌单中进行编辑。</p>` : ''}`;
      } else {
        bodyHTML = `<div class="cm-empty small">${esc(nativeResult?.message || '歌单加载失败')} <a href="#/user">管理绑定</a></div>`;
      }
      nativeHTML = `<section class="cm-sec">
        <div class="cm-sec-head">
          <h2>${esc(label)} App 歌单</h2>
          <div class="cm-sec-actions">
            ${canCreateNative ? '<button type="button" class="cm-sec-more is-primary" id="newNativePl"><span class="material-icons-outlined">add</span>新建</button>' : ''}
          </div>
        </div>
        ${bodyHTML}
      </section>`;
    }

    const aggCards = Array.isArray(aggResult) ? renderPlaylistCards(aggResult)
      : `<div class="cm-empty small">${esc(aggResult.message)}</div>`;

    el.innerHTML = `
      <div class="cm-quickrow cm-library-quick">
        <a class="cm-quick" href="#/library/favorites"><span class="material-icons-outlined">favorite</span><b>流声聚合歌单</b><i>全平台我喜欢自动聚合</i></a>
        <a class="cm-quick" href="#/library/aggregate"><span class="material-icons-outlined">library_music</span><b>流声歌单</b><i>跨平台聚合歌单</i></a>
      </div>
      ${nativeHTML}
      <section class="cm-sec">
        <div class="cm-sec-head">
          <h2>流声聚合歌单</h2>
          <div class="cm-sec-actions">
            <a href="#/library/import" class="cm-sec-more"><span class="material-icons-outlined">download</span>导入歌单</a>
            <a href="#/plaza" class="cm-sec-more"><span class="material-icons-outlined">explore</span>歌单广场</a>
            <button type="button" class="cm-sec-more is-primary" id="newAggPl"><span class="material-icons-outlined">add</span>新建</button>
          </div>
        </div>
        <div class="cm-plgrid" id="plGrid">${aggCards || '<div class="cm-empty small">还没有歌单</div>'}</div>
      </section>
      ${snapshots.length ? `<details class="cm-library-snapshots"><summary>网易云旧同步快照</summary><div class="cm-setting-list">${snapshots.map(p => `
        <div class="cm-setting"><a class="cm-library-snap-link" href="#/pl/${esc(p.id)}">${esc(p.name)}</a>
          <button type="button" class="cm-sec-more" data-import="${esc(p.id)}">复制到聚合歌单</button></div>`).join('')}</div></details>` : ''}`;

    el.querySelector('#bindQqNative')?.addEventListener('click', () => {
      openQqLogin(current, () => render(el, [kind]));
    });
    el.querySelector('#bindKugouNative')?.addEventListener('click', () => {
      openKugouAccount(() => render(el, [kind]));
    });
    el.querySelector('#qqNativeMore')?.addEventListener('click', async ev => {
      const btn = ev.currentTarget;
      btn.disabled = true;
      try {
        const response = await qqRequest('/native/user/playlist', { requireLogin: true, query: { limit: 50, offset: qqOffset } });
        if (!current()) return;
        const data = response?.data || {};
        const moreItems = data.playlists || data.playlist || data.list || [];
        qqOffset += moreItems.length;
        el.querySelector('#nativePlGrid')?.insertAdjacentHTML('beforeend', qqPlaylistCards(moreItems));
        if (!data.more || !moreItems.length) btn.parentElement.remove();
      } catch (error) {
        if (current()) toast(error.message);
      } finally {
        btn.disabled = false;
      }
    });
    el.querySelector('#newNativePl')?.addEventListener('click', () => promptDialog({
      title: `新建${trackProviderLabels[platform]} App 歌单`, label: '歌单名称', onOk: async name => {
        await libraryCall('POST', 'playlists', { platform, source: 'native', body: { name } });
        toast('歌单已创建');
        render(el, [kind]);
      },
    }));
    el.querySelector('#newAggPl')?.addEventListener('click', () => promptDialog({
      title: '新建流声聚合歌单', label: '歌单名称', onOk: async name => {
        await libraryCall('POST', 'playlists', { platform: 'netease', source: 'aggregate', body: { name } });
        toast('歌单已创建');
        render(el, [kind]);
      },
    }));
    el.querySelectorAll('[data-import]').forEach(button => button.onclick = async () => {
      button.disabled = true;
      try {
        const { resource } = await libraryCall('POST', 'playlists/import', { body: { snapshotId: button.dataset.import } });
        location.hash = libraryLink(resource.id);
      } catch (error) { toast(error.message); button.disabled = false; }
    });
  } catch (error) {
    if (current()) el.innerHTML = `<div class="cm-empty">${esc(error.message)}</div>`;
  }
}
