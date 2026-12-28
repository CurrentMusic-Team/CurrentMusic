import { api, auth, settings } from '../api.js';
import { allLibraryItems, libraryCall, libraryLink, libraryPreferences, platformLabels } from '../library-v2.js';
import { musicPlatform } from '../music-platform.js';
import { esc, promptDialog, skelGrid, toast } from '../ui.js';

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
  const current = () => guard?.isConnected && musicPlatform() === platform && location.hash === route;
  const token = auth.token, base = settings.base;
  try {
    const [{ providers }, snapshots] = await Promise.all([
      aggregate ? { providers: {} } : libraryPreferences(),
      platform === 'netease' ? api.myPlaylists().then(data => data.playlists.filter(row => row.source === 'ncm')).catch(() => []) : [],
    ]);
    const selection = aggregate ? { source: 'aggregate', writable: true } : providers[platform];
    const sourceName = selection.source === 'native' ? platformLabels[platform] + ' App' : '流声聚合歌单';
    const result = await allLibraryItems('playlists', { platform, source: selection.source }).catch(error => error);
    if (!current() || token !== auth.token || base !== settings.base) return;
    const cards = Array.isArray(result) ? result.filter(playlist => !playlist.liked || playlist.isFavorites).map(playlist => `
      <a class="cm-plcard" href="${playlist.isFavorites ? '#/library/favorites' : libraryLink(esc(playlist.id))}">
        <div class="cm-plcover">${playlist.artwork ? `<img src="${esc(playlist.artwork)}" loading="lazy" alt="" onerror="this.remove()">` : ''}<span class="material-icons-outlined">${playlist.isFavorites ? 'favorite' : 'queue_music'}</span>${playlist.isFavorites ? '<span class="cm-ncmbadge">全平台</span>' : ''}</div>
        <div class="cm-plname">${esc(playlist.name)}</div><div class="cm-plsub">${playlist.trackCount} 首</div>
      </a>`).join('') : `<div class="cm-empty small">${esc(result.message)} <a href="#/user">管理绑定</a></div>`;
    el.innerHTML = `
      ${aggregate ? '' : `<div class="cm-quickrow cm-library-quick">
        <a class="cm-quick" href="#/library/favorites"><span class="material-icons-outlined">favorite</span><b>流声聚合歌单</b><i>全平台我喜欢自动聚合</i></a>
        <a class="cm-quick" href="#/library/aggregate"><span class="material-icons-outlined">library_music</span><b>流声歌单</b><i>跨平台聚合歌单</i></a>
      </div>`}
      <div class="cm-sec-head">
        <h2>${aggregate ? '流声歌单' : '我的歌单'}</h2>
        <div class="cm-sec-actions">
          ${aggregate
            ? '<a href="#/library" class="cm-sec-more"><span class="material-icons-outlined">arrow_back</span>我的歌单</a>'
            : `<a href="#/settings" class="cm-sec-more"><span class="material-icons-outlined">tune</span>${esc(sourceName)}</a>`}
          <a href="#/library/import" class="cm-sec-more"><span class="material-icons-outlined">download</span>导入歌单</a>
          <a href="#/plaza" class="cm-sec-more"><span class="material-icons-outlined">explore</span>歌单广场</a>
          ${selection.writable ? '<button type="button" class="cm-sec-more is-primary" id="newPl"><span class="material-icons-outlined">add</span>新建</button>' : ''}
        </div>
      </div>
      <div class="cm-plgrid" id="plGrid">${cards || '<div class="cm-empty small">还没有歌单</div>'}</div>
      ${!selection.writable && selection.binding === 'bound' ? '<p class="cm-empty small">当前可以浏览酷狗 App 歌单。可在设置中切换为流声聚合歌单进行编辑。</p>' : ''}
      ${snapshots.length ? `<details class="cm-library-snapshots"><summary>网易云旧同步快照</summary><div class="cm-setting-list">${snapshots.map(p => `
        <div class="cm-setting"><a class="cm-library-snap-link" href="#/pl/${esc(p.id)}">${esc(p.name)}</a>
          <button type="button" class="cm-sec-more" data-import="${esc(p.id)}">复制到聚合歌单</button></div>`).join('')}</div></details>` : ''}`;
    el.querySelector('#newPl')?.addEventListener('click', () => promptDialog({ title: '新建歌单', label: '歌单名称', onOk: async name => {
      await libraryCall('POST', 'playlists', { platform, source: selection.source, body: { name } });
      toast('歌单已创建');
      render(el, [kind]);
    }}));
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
