// Bound-account state must load before a toggle; late reads never undo a write.
import { api, auth } from './api.js';
import { esc, toast } from './ui.js';

export function bindNcmCollectionButton(button, { type, id, name = '', pic = '', onChanged,
  off = '收藏', on = '已收藏' }) {
  let collected = null, token = auth.token, busy = false, version = 0, needBind = false;
  const verb = type === 'artist' ? '关注' : '收藏';
  const paint = () => {
    const label = needBind ? `绑定网易云后可${verb}` : collected === null ? `读取${verb}状态` : collected ? on : off;
    button.innerHTML = `<span class="material-icons-outlined">${collected ? 'favorite' : 'favorite_border'}</span>${esc(label)}`;
    button.setAttribute('variant', collected ? 'filled' : 'tonal');
    button.setAttribute('aria-pressed', collected ? 'true' : 'false');
  };
  const load = async () => {
    token = auth.token;
    const current = ++version, requestToken = token;
    collected = null;
    needBind = !token;
    paint();
    if (!token) return;
    busy = true;
    button.loading = true;
    try {
      const result = await api.ncmCollection(type, id);
      if (current !== version || requestToken !== auth.token) return;
      if (typeof result?.collected !== 'boolean') throw new Error('未能读取网易云收藏状态，请重试');
      collected = result.collected;
      needBind = false;
      button.title = '';
      paint();
    } catch (error) {
      if (current !== version || requestToken !== auth.token) return;
      needBind = /绑定/.test(error.message);
      button.title = error.message;
      paint();
    } finally {
      if (current === version) { busy = false; button.loading = false; }
    }
  };
  button.onclick = async () => {
    if (token !== auth.token) { await load(); return; }
    if (busy) return;
    if (needBind) {
      toast(auth.token ? '请先绑定网易云账号' : '请先登录并绑定网易云账号');
      location.hash = '#/user';
      return;
    }
    if (collected === null) { await load(); return; }
    const wanted = !collected, requestToken = token, current = ++version;
    busy = true;
    button.loading = true;
    try {
      const result = await api.setNcmCollection(type, id, wanted, { name, pic });
      if (current !== version || requestToken !== auth.token) return;
      if (result?.collected !== wanted) throw new Error('网易云未确认收藏操作，请重试');
      collected = wanted;
      paint();
      toast(wanted ? `已在网易云${verb}` : `已取消网易云${verb}`);
      onChanged?.(wanted);
    } catch (error) {
      if (current === version && requestToken === auth.token) toast(error.message);
    } finally {
      if (current === version) { busy = false; button.loading = false; }
      if (requestToken !== auth.token) await load();
    }
  };
  const onAuthChange = () => { if (token !== auth.token) load(); };
  window.addEventListener('cm-authchange', onAuthChange);
  const observer = new MutationObserver(() => {
    if (!button.isConnected) {
      ++version;
      observer.disconnect();
      window.removeEventListener('cm-authchange', onAuthChange);
    }
  });
  observer.observe(document.body, { childList: true, subtree: true });
  const ready = load();
  return { ready, refresh: load };
}
