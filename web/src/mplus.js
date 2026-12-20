// New! M+ augments existing home/player views without owning requests or playback.
// Only observe view replacement/content insertion; time/lyric/style updates do not rescan.
import './mplus.css';
import { playerIcon } from './player-icons.js';

const active = () => document.documentElement.dataset.uiPreset === 'mplus';
let frame = 0;
let initialized = false;

function icon(name) {
  const span = document.createElement('span');
  span.className = 'material-icons-outlined';
  span.setAttribute('aria-hidden', 'true');
  span.textContent = name;
  return span;
}

function enhanceHome(out) {
  const intro = out.querySelector('.cm-home-intro, .cm-greet');
  const home = /^#\/home(?:[?]|$)/.test(location.hash) && !!intro;
  if (home) document.documentElement.setAttribute('data-mplus-home', '');
  else document.documentElement.removeAttribute('data-mplus-home');
  if (!home) return;
  if (!intro.querySelector('.mplus-welcome')) {
    const welcome = document.createElement('div');
    welcome.className = 'mplus-welcome';
    const heading = document.createElement('h1');
    heading.textContent = '让音乐，慢下来';
    const sub = document.createElement('p');
    sub.textContent = '今天，也有好音乐陪你';
    welcome.append(heading, sub);
    intro.insertBefore(welcome, intro.querySelector('.cm-home-finder'));
  }

  // Use real recommendations and their existing handlers, including the active platform.
  const playlist = out.querySelector('#recPlsGrid .cm-plcard');
  const song = out.querySelector('#dailyRow .cm-card');
  const source = playlist || song;
  const oldHero = out.querySelector('.mplus-hero');
  if (!source || !source.querySelector('img')) {
    oldHero?.remove();
    return;
  }
  const sourceImage = source.querySelector('img');
  const title = source.querySelector('.cm-plname, .cm-card-name')?.textContent || '每日推荐';
  const picture = sourceImage.getAttribute('src');
  const key = JSON.stringify([source.getAttribute('href'), picture, title]);
  if (oldHero?.dataset.source === key) return;
  const hero = document.createElement(playlist ? 'a' : 'button');
  hero.className = 'mplus-hero';
  hero.dataset.source = key;
  if (playlist) hero.href = playlist.getAttribute('href');
  else {
    hero.type = 'button';
    hero.onclick = () => (source.querySelector('[data-daily-song]') || source).click();
  }
  const image = document.createElement('img');
  image.src = picture;
  image.alt = '';
  image.onerror = () => { image.hidden = true; };
  const copy = document.createElement('span');
  copy.className = 'mplus-hero-copy';
  const eyebrow = document.createElement('small');
  eyebrow.textContent = playlist ? '精选歌单' : '每日推荐';
  const name = document.createElement('strong');
  name.textContent = title;
  const sub = document.createElement('span');
  sub.textContent = source.querySelector('.cm-card-sub, .cm-plsub')?.textContent || '留一点时间给自己';
  copy.append(eyebrow, name, sub);
  const action = document.createElement('span');
  action.className = 'mplus-hero-action';
  // Playlist hero opens the playlist; do not advertise immediate playback.
  action.append(icon(playlist ? 'arrow_forward' : 'play_arrow'), document.createTextNode(playlist ? '探索歌单' : '播放'));
  hero.append(image, copy, action);
  if (oldHero) oldHero.replaceWith(hero);
  else intro.after(hero);
}

function enhancePlayer() {
  const overlay = document.getElementById('playerOverlay');
  const controls = overlay?.querySelector('.pl-ctrl');
  if (!controls || controls.querySelector('.mplus-lyric-toggle')) return;
  const button = document.createElement('button');
  button.type = 'button';
  button.className = 'pl-btn mplus-lyric-toggle';
  button.setAttribute('aria-label', '切换封面与歌词');
  button.title = '切换封面与歌词';
  button.innerHTML = playerIcon('lyrics') + '<span class="pl-caption">歌词</span>';
  button.onclick = () => overlay.querySelector('#plCoverWrap')?.click();
  controls.appendChild(button);
}

export function syncMplus() {
  if (frame) cancelAnimationFrame(frame);
  frame = requestAnimationFrame(() => {
    frame = 0;
    const out = document.getElementById('out');
    if (!active()) {
      document.documentElement.removeAttribute('data-mplus-home');
      document.documentElement.removeAttribute('data-mplus-empty');
      document.querySelectorAll('.mplus-welcome, .mplus-hero, .mplus-lyric-toggle').forEach(el => el.remove());
      return;
    }
    if (document.querySelector('#mini .cm-mini-inner')) document.documentElement.removeAttribute('data-mplus-empty');
    else document.documentElement.setAttribute('data-mplus-empty', '');
    if (out) enhanceHome(out);
    enhancePlayer();
  });
}

export function initMplus() {
  if (initialized) return;
  initialized = true;
  const out = document.getElementById('out');
  const overlay = document.getElementById('playerOverlay');
  const mini = document.getElementById('mini');
  if (out) new MutationObserver(() => { if (active()) syncMplus(); })
    .observe(out, { childList: true, subtree: true });
  if (overlay) new MutationObserver(() => { if (active()) syncMplus(); })
    .observe(overlay, { childList: true });
  if (mini) new MutationObserver(() => { if (active()) syncMplus(); })
    .observe(mini, { childList: true });
  window.addEventListener('hashchange', syncMplus);
  syncMplus();
}
