import { mdui } from './md.js';
import { qqRequest, saveQqSession } from './qqmusic.js';

const CHANNELS = { qqmusic: 'QQ 音乐', qq: 'QQ', wechat: '微信' };
const authOptions = { requireLogin: true };

export function openQqLogin(active, success) {
  let qr, checkTimer = 0;
  let version = 0;
  const dialog = mdui.dialog({
    headline: '扫码登录 QQ 音乐',
    body: `<div class="cm-form"><label>扫码应用 <select id="qqLoginChannel" disabled></select></label>
      <mdui-button id="qqMakeCode" variant="tonal" disabled>生成二维码</mdui-button>
      <img id="qqLoginImage" width="220" height="220" alt="QQ 音乐登录二维码" hidden>
      <p id="qqLoginStatus" role="status">正在查询可用的扫码方式…</p></div>`,
    actions: [{ text: '取消' }],
  });
  const image = dialog.querySelector('#qqLoginImage');
  const status = dialog.querySelector('#qqLoginStatus');
  const channels = dialog.querySelector('#qqLoginChannel');
  const start = dialog.querySelector('#qqMakeCode');
  const working = generation => active() && dialog.open && generation === version;
  const post = (path, body) => qqRequest('/login/qr/' + path, { ...authOptions, withSession: false, body });
  const cancel = key => key && active() ? post('cancel', { key }).catch(() => {}) : Promise.resolve();

  async function verify(generation, key) {
    if (!working(generation)) return;
    try {
      const response = await post('check', { key });
      if (!working(generation)) return;
      if (response.code === 803) {
        saveQqSession(response.data?.session);
        qr = '';
        dialog.open = false;
        success();
      } else if (response.code === 800) {
        qr = '';
        image.hidden = true;
        status.textContent = '二维码已失效，请重新生成。';
        start.disabled = false;
      } else {
        status.textContent = response.code === 802 ? '已扫码，请在手机上确认。' : '等待扫码…';
        checkTimer = setTimeout(() => verify(generation, key), 1800);
      }
    } catch (error) {
      if (!working(generation)) return;
      status.textContent = error.message;
      start.disabled = false;
    }
  }

  start.onclick = async () => {
    if (!active() || start.disabled) return;
    const generation = ++version;
    clearTimeout(checkTimer);
    start.disabled = true;
    image.hidden = true;
    status.textContent = '正在获取二维码…';
    await cancel(qr);
    qr = '';
    try {
      if (!working(generation)) return;
      const response = await post('key', { channel: channels.value });
      const key = response.data?.unikey;
      if (typeof key !== 'string' || !/^[a-f0-9]{48}$/.test(key)) throw new Error('未取得有效的扫码标识');
      if (!working(generation)) { cancel(key); return; }
      qr = key;
      const code = await post('create', { key });
      if (!working(generation)) return;
      const url = code.data?.qrimg;
      if (typeof url !== 'string' || url.length > 262144 || !/^data:image\/(?:png|jpeg|gif|webp);base64,[A-Za-z0-9+/=]+$/.test(url)) {
        throw new Error('未取得有效的二维码图片');
      }
      image.src = url;
      image.hidden = false;
      status.textContent = '请使用所选应用扫码。';
      checkTimer = setTimeout(() => verify(generation, key), 1500);
    } catch (error) {
      if (!working(generation)) return;
      cancel(qr);
      qr = '';
      status.textContent = error.message;
      start.disabled = false;
    }
  };

  dialog.addEventListener('close', () => {
    version++;
    clearTimeout(checkTimer);
    cancel(qr);
  }, { once: true });
  qqRequest('/login/channels', { withSession: false }).then(response => {
    if (!working(0)) return;
    const allowed = (response.data?.channels || []).filter(key => Object.prototype.hasOwnProperty.call(CHANNELS, key));
    if (!allowed.length) { status.textContent = '服务器没有开放 QQ 音乐扫码通道。'; return; }
    channels.innerHTML = allowed.map(key => `<option value="${key}">${CHANNELS[key]}</option>`).join('');
    channels.disabled = start.disabled = false;
    status.textContent = '';
  }).catch(error => { if (working(0)) status.textContent = error.message; });
}
