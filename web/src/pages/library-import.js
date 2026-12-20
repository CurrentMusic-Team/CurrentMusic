import { auth, settings } from '../api.js';
import { libraryCall, libraryLink, trackProviderLabels } from '../library-v2.js';
import { musicPlatform } from '../music-platform.js';
import { openQqLogin } from '../qq-login.js';
import { hasQqSession } from '../qqmusic.js';
import { esc, toast } from '../ui.js';

export function render(el) {
  if (!auth.token) {
    el.innerHTML = '<div class="cm-empty">请先<a href="#/user">登录 CurrentMusic</a>再导入歌单。</div>';
    return;
  }
  const token = auth.token, base = settings.base, route = location.hash;
  el.innerHTML = `<section class="cm-library-import">
    <div class="cm-sec-head"><h2>导入歌单</h2><a class="cm-sec-more" href="#/library/aggregate">流声歌单</a></div>
    <div class="cm-detail-actions" aria-label="导入方式">
      <mdui-button id="libraryImportAccount" variant="filled" aria-pressed="true">从账号选择</mdui-button>
      <mdui-button id="libraryImportLink" variant="tonal" aria-pressed="false">粘贴公开链接</mdui-button>
    </div>
    <div id="libraryImportAccountPanel" class="cm-form">
      <label>音乐平台 <select id="libraryImportProvider">${Object.entries(trackProviderLabels).map(([id, name]) =>
        `<option value="${id}">${name}</option>`).join('')}</select></label>
      <div class="cm-detail-actions"><mdui-button id="libraryImportConnect" variant="tonal" hidden>扫码登录 QQ 音乐</mdui-button>
        <a id="libraryImportBinding" class="cm-sec-more" href="#/user">管理平台绑定</a></div>
      <div id="libraryImportResults" class="cm-pl-pick"></div>
      <mdui-button id="libraryImportMore" variant="text" hidden>加载更多</mdui-button>
    </div>
    <form id="libraryImportLinkPanel" class="cm-form" hidden>
      <label>公开歌单链接 <input id="libraryImportUrl" type="url" required maxlength="2048" placeholder="https://…"></label>
      <p>支持网易云音乐、酷狗概念版和 QQ 音乐。短链接请先在浏览器打开，再粘贴展开后的地址。</p>
      <mdui-button id="libraryImportLinkConnect" variant="tonal" type="button" hidden>扫码登录 QQ 音乐</mdui-button>
      <button type="submit" class="cm-sec-more is-primary cm-import-submit">导入到流声歌单</button>
    </form>
    <p id="libraryImportStatus" role="status" aria-live="polite"></p>
  </section>`;
  const page = el.firstElementChild;
  const byId = id => page.querySelector('#libraryImport' + id);
  const account = byId('Account'), link = byId('Link');
  const accountPanel = byId('AccountPanel'), linkPanel = byId('LinkPanel');
  const provider = byId('Provider'), connect = byId('Connect'), binding = byId('Binding');
  const more = byId('More'), results = byId('Results'), status = byId('Status');
  const url = byId('Url'), linkConnect = byId('LinkConnect');
  const requestIds = new Map();
  const active = () => page.isConnected && token === auth.token && base === settings.base && route === location.hash;
  let cursor = null, generation = 0, importing = false;

  function setMode(mode) {
    const isAccount = mode === 'account';
    accountPanel.hidden = !isAccount;
    linkPanel.hidden = isAccount;
    account.setAttribute('aria-pressed', String(isAccount));
    link.setAttribute('aria-pressed', String(!isAccount));
    account.setAttribute('variant', isAccount ? 'filled' : 'tonal');
    link.setAttribute('variant', isAccount ? 'tonal' : 'filled');
    status.textContent = '';
    if (isAccount) loadSources();
    else generation++;
  }

  async function loadSources(offset = 0) {
    const attempt = ++generation;
    const platform = provider.value;
    const qq = platform === 'qqmusic';
    if (!offset) {
      results.replaceChildren();
      cursor = null;
    }
    more.hidden = true;
    connect.hidden = !qq;
    binding.hidden = qq;
    status.textContent = '正在读取平台歌单…';
    if (qq && !hasQqSession()) {
      status.textContent = '请扫码登录 QQ 音乐后选择账号中的歌单。';
      return;
    }
    try {
      const { items, nextOffset } = await libraryCall('GET', 'playlists/import/sources', {
        provider: platform, offset, withQqSession: qq,
      });
      if (!active() || attempt !== generation) return;
      results.insertAdjacentHTML('beforeend', items.map(item => `
        <button type="button" class="cm-pl-pick-item" data-source-id="${esc(item.sourceId)}">
          ${item.artwork ? `<img src="${esc(item.artwork)}" width="36" height="36" loading="lazy" alt="">` :
            '<span class="material-icons-outlined">queue_music</span>'}
          <span>${esc(item.name)}${item.trackCount === null ? '' : ` <small>${esc(item.trackCount)} 首</small>`}</span>
        </button>`).join(''));
      cursor = nextOffset;
      more.hidden = cursor === null;
      status.textContent = results.children.length ? '' : '此账号还没有可导入的歌单。';
    } catch (error) {
      if (!active() || attempt !== generation) return;
      status.textContent = error.message;
      if (offset) more.hidden = false;
    }
  }

  async function importCopy(field, value, button) {
    if (importing || !active()) return;
    importing = button.disabled = account.disabled = link.disabled = provider.disabled = more.disabled = true;
    status.textContent = '正在读取歌单曲目并创建副本…';
    try {
      const key = field + ':' + value;
      if (!requestIds.has(key)) {
        const bytes = crypto.getRandomValues(new Uint8Array(16));
        bytes[6] = (bytes[6] & 15) | 64;
        bytes[8] = (bytes[8] & 63) | 128;
        const hex = Array.from(bytes, n => n.toString(16).padStart(2, '0')).join('');
        requestIds.set(key, [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-'));
      }
      const qq = field === 'sourceId' ? value.startsWith('qqmusic:') : /(?:^|\.)y\.qq\.com$/.test(new URL(value).hostname);
      const { resource, skippedCount } = await libraryCall('POST', 'playlists/import', {
        body: { [field]: value, requestId: requestIds.get(key) }, withQqSession: qq,
      });
      if (active()) {
        toast(skippedCount ? `已导入流声歌单，${skippedCount} 首源平台屏蔽的歌曲已跳过` : '已导入流声歌单');
        location.hash = libraryLink(resource.id);
      }
    } catch (error) {
      if (!active()) return;
      status.textContent = error.message;
      linkConnect.hidden = !(field === 'url' && error.code === 'binding_required');
    } finally {
      importing = button.disabled = account.disabled = link.disabled = provider.disabled = more.disabled = false;
    }
  }

  provider.value = musicPlatform();
  account.onclick = () => { if (!importing && accountPanel.hidden) setMode('account'); };
  link.onclick = () => { if (!importing && linkPanel.hidden) setMode('link'); };
  provider.onchange = () => loadSources();
  connect.onclick = () => openQqLogin(active, () => loadSources());
  linkConnect.onclick = () => openQqLogin(active, () => {
    linkConnect.hidden = true;
    linkPanel.requestSubmit();
  });
  url.oninput = () => { linkConnect.hidden = true; };
  more.onclick = () => { if (cursor !== null) loadSources(cursor); };
  results.onclick = event => {
    const button = event.target.closest('button[data-source-id]');
    if (button) importCopy('sourceId', button.dataset.sourceId, button);
  };
  linkPanel.onsubmit = event => {
    event.preventDefault();
    importCopy('url', url.value.trim(), linkPanel.querySelector('button[type=submit]'));
  };
  loadSources();
}
