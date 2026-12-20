// CurrentMusicX 风格首页：1:1 复刻原生 Android 应用的简洁设计
import { api, auth, ncmSongs } from '../api.js';
import { esc, skelCards, toast } from '../ui.js';
import { player } from '../player.js';

const WEEKDAY = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六'];

/** CMX 风格的简洁日期显示：9月24日星期四 */
function simpleDateMarkup() {
  const d = new Date();
  const month = d.getMonth() + 1;
  const date = d.getDate();
  return `${month}月${date}日${WEEKDAY[d.getDay()]}`;
}

/** CMX 风格的简洁问候 */
function simpleGreetMarkup() {
  return `
    <div class="cm-cmx-greet">
      <div class="cm-cmx-date">${simpleDateMarkup()}</div>
      <div class="cm-cmx-title">今天想听点什么？</div>
    </div>`;
}

export async function render(el) {
  // 骨架屏
  el.innerHTML = `
    ${simpleGreetMarkup()}
    <section class="cm-cmx-sec">
      <div class="cm-cmx-sec-head">
        <h2>每日推荐</h2>
        <a class="cm-cmx-sec-more" href="#/square">播放全部</a>
      </div>
      ${skelCards(3)}
    </section>`;

  let daily = [];
  
  // 获取每日推荐数据
  try {
    const boot = await api.bootstrap().catch(() => null);
    if (boot && boot.daily) {
      daily = boot.daily.daily || [];
    } else {
      const d = await api.daily().catch(() => ({}));
      daily = d.daily || [];
    }
    
    // 如果已绑定网易云，尝试获取个人的每日推荐
    if (auth.token) {
      const bindStatus = await api.bindStatus().catch(() => null);
      if (bindStatus && bindStatus.bound) {
        const ncmDaily = await api.ncm('/recommend/songs').catch(() => null);
        if (ncmDaily && ncmDaily.data && ncmDaily.data.dailySongs) {
          const own = ncmSongs(ncmDaily.data.dailySongs);
          if (own.length) daily = own;
        }
      }
    }
  } catch (e) {
    console.error('Failed to load daily recommendations:', e);
  }

  // 渲染实际内容
  el.innerHTML = `
    ${simpleGreetMarkup()}
    
    <section class="cm-cmx-sec">
      <div class="cm-cmx-sec-head">
        <h2>每日推荐</h2>
        ${daily.length ? `<span class="cm-cmx-sec-more" id="playDaily">播放全部</span>` : ''}
      </div>
      ${daily.length ? `
        <div class="cm-cmx-cards" id="dailyRow">
          ${daily.slice(0, 3).map((s, i) => `
            <div class="cm-cmx-card" data-i="${i}">
              <img src="${esc(s.pic)}" loading="lazy" alt="${esc(s.name)}">
              <div class="cm-cmx-card-info">
                <div class="cm-cmx-card-name">${esc(s.name)}</div>
                <div class="cm-cmx-card-artists">${esc(s.artists)}</div>
              </div>
            </div>
          `).join('')}
        </div>
      ` : '<div class="cm-cmx-empty">今日推荐暂不可用</div>'}
    </section>
    
    ${!auth.token ? `
    <div class="cm-cmx-login-card">
      <div class="cm-cmx-login-text">登录 CurrentMusic 账号，同步点赞、收藏与歌单</div>
      <mdui-button variant="filled" href="#/user">去登录</mdui-button>
    </div>` : ''}
  `;

  // 绑定点击事件
  if (daily.length) {
    const dailyRow = el.querySelector('#dailyRow');
    if (dailyRow) {
      dailyRow.querySelectorAll('.cm-cmx-card').forEach(card => {
        card.onclick = () => {
          const i = parseInt(card.dataset.i);
          player.playList(daily, i);
        };
      });
    }

    const playDaily = el.querySelector('#playDaily');
    if (playDaily) {
      playDaily.onclick = () => player.playList(daily, 0);
    }
  }
}
