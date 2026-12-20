'use strict';

const $ = id => document.getElementById(id);
const DAY = 86400;
const STATES = { investigating: '调查中', identified: '已定位', monitoring: '恢复观察', resolved: '已解决',
  scheduled: '计划维护', in_progress: '维护中', completed: '已完成', cancelled: '已取消' };
const IMPACTS = { notice: '通告', degraded: '服务降级', outage: '服务中断' };
const closedStates = new Set(['resolved', 'completed', 'cancelled']);
const CN_OFFSET = 8 * 3600;
const labels = { up: '正常', warn: '有失败探测', down: '全部探测失败', unknown: '暂无记录' };
const clock = new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', month: 'numeric',
  day: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
const dayKey = epoch => new Date((epoch + CN_OFFSET) * 1000).toISOString().slice(0, 10);
const dayStart = key => Date.parse(key + 'T00:00:00+08:00') / 1000;
const dateLabel = key => key.replace(/^(\d{4})-(\d{2})-(\d{2})$/, '$1 年 $2 月 $3 日');

const themePreference = matchMedia('(prefers-color-scheme: dark)');
let theme;
try { theme = localStorage.getItem('cm.status.theme'); } catch {}
function applyTheme() {
  const dark = theme ? theme === 'dark' : themePreference.matches;
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
  $('theme').setAttribute('aria-pressed', String(dark));
  $('theme').querySelector('.icon').textContent = dark ? 'light_mode' : 'dark_mode';
}
$('theme').onclick = () => {
  theme = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
  try { localStorage.setItem('cm.status.theme', theme); } catch {}
  applyTheme();
};
themePreference.addEventListener?.('change', applyTheme);
applyTheme();

let data, picked, month, showHistory = false, timer;
const expanded = new Set();
const newEl = (tag, className, value) => {
  const el = document.createElement(tag);
  if (className) el.className = className;
  if (value != null) el.textContent = value;
  return el;
};
const icon = name => {
  const mark = newEl('span', 'icon', name);
  mark.setAttribute('aria-hidden', 'true');
  return mark;
};
function paint(el, label) { if (el.textContent !== label) el.textContent = label; }
const STATE_ICON = { up: 'check_circle_outline', warn: 'warning_amber', down: 'error_outline', unknown: 'help_outline' };
const GROUP_ICON = { '公网入口': 'language', 'CDN 镜像': 'public', '后端进程': 'dns',
  '内部依赖': 'hub', '外部依赖': 'cloud_queue', '证书与域名': 'verified_user' };
const stateFor = ([count, ok] = []) => !count ? 'unknown' : ok === count ? 'up' : ok ? 'warn' : 'down';

function currentState(service) {
  if (!service.checkedAt || Date.now() / 1000 - service.checkedAt > 4500) return 'unknown';
  return service.up ? 'up' : 'down';
}

function renderSummary(problem = false) {
  const probes = data?.services || [];
  const states = probes.map(currentState);
  const failed = states.filter(state => state === 'down').length;
  const unknown = states.filter(state => state === 'unknown').length;
  const lastProbe = Math.max(0, ...probes.map(service => service.checkedAt || 0));
  const stale = problem || Date.now() / 1000 - lastProbe > 180;
  const active = manualNotices().filter(event => event.startsAt <= Date.now() / 1000
    && !closedStates.has(event.state) && (event.impact !== 'notice' || event.state === 'in_progress')
    && (event.kind === 'incident' || event.state === 'in_progress'));
  const state = !stale && states.length && failed === states.length ? 'down'
    : active.length || (!stale && failed) ? 'warn'
      : stale || !states.length || unknown === states.length ? 'unknown' : unknown ? 'warn' : 'up';
  const title = { up: '所有服务运行正常', warn: '部分服务出现异常', down: '服务暂不可用', unknown: '暂无法确认实时状态' };
  $('summary').dataset.state = state;
  paint($('summary').querySelector('.summary-mark .icon'), STATE_ICON[state]);
  paint($('summary-title'), state === 'warn' && active.length
    ? (active.some(event => event.kind === 'incident') ? '已发布服务异常通告' : '服务正在维护') : title[state]);
  paint($('summary-detail'), active.length ? `${active.length} 项正在处理 · 详情见服务通告`
    : state === 'unknown' ? '监控数据暂不可用或已过期'
      : failed || unknown ? `${failed} 项异常 · ${unknown} 项等待探测 · 共 ${states.length} 项`
        : `${states.length} 项监控通过最近一次探测`);
  if (data?.updatedAt) {
    $('last-updated').dateTime = new Date(data.updatedAt * 1000).toISOString();
    $('last-updated').textContent = '更新于 ' + clock.format(data.updatedAt * 1000);
  }
}

const serviceRows = new Map();
let layoutKey;
function buildServices() {
  serviceRows.clear();
  const groups = new Map(), fragment = document.createDocumentFragment();
  const order = Object.keys(GROUP_ICON);
  const rank = group => order.includes(group) ? order.indexOf(group) : order.length;
  const services = [...data.services].sort((a, b) => rank(a.group) - rank(b.group));
  for (const service of services) {
    if (!groups.has(service.group)) {
      const section = newEl('div', 'group');
      const heading = newEl('h3', '');
      heading.append(icon(GROUP_ICON[service.group] || 'widgets'), document.createTextNode(service.group));
      groups.set(service.group, section);
      section.append(heading);
      fragment.append(section);
    }
    const row = newEl('div', 'service'), head = newEl('div', 'service-head');
    const badge = newEl('span', 'badge'), glyph = icon('help_outline'), label = newEl('span', '');
    badge.append(glyph, label);
    head.append(newEl('strong', '', service.name), badge);
    const timeline = newEl('div', 'timeline');
    timeline.setAttribute('aria-label', service.name + ' 每日可用率');
    const bars = [];
    for (let time = dayStart(data.from); time <= dayStart(data.to); time += DAY) {
      const day = dayKey(time);
      const button = newEl('button', 'unknown');
      button.type = 'button';
      button.tabIndex = -1;
      button.onclick = () => pick(day, true);
      timeline.append(button);
      bars.push({ day, button });
    }
    const details = newEl('div', 'timeline-labels'), stats = newEl('strong', '');
    details.append(newEl('span', '', data.from.slice(5)), stats, newEl('span', '', data.to.slice(5)));
    row.append(head, timeline, details);
    groups.get(service.group).append(row);
    serviceRows.set(service.key, { badge, glyph, label, stats, bars });
  }
  if (!groups.size) fragment.append(newEl('p', '', '暂无服务探测记录'));
  $('services').replaceChildren(fragment);
  $('services').setAttribute('aria-busy', 'false');
}

function renderServices() {
  const key = JSON.stringify([data.from, data.to, ...data.services.map(service => [service.key, service.group, service.name])]);
  if (layoutKey !== key) {
    layoutKey = key;
    buildServices();
  }
  for (const service of data.services) {
    const { badge, glyph, label, stats, bars } = serviceRows.get(service.key);
    const state = currentState(service);
    if (badge.dataset.state !== state) badge.dataset.state = state;
    paint(glyph, STATE_ICON[state]);
    paint(label, state === 'down' ? '探测失败' : labels[state]);
    let checks = 0, successes = 0;
    for (const { day, button } of bars) {
      const [total = 0, ok = 0] = service.days[day] || [];
      const barState = stateFor([total, ok]);
      if (button.className !== barState) button.className = barState;
      const description = `${day} · ${total ? (100 * ok / total).toFixed(2) + '%' : '暂无记录'}`;
      if (description !== button.title) {
        button.title = description;
        button.setAttribute('aria-label', description);
      }
      checks += total;
      successes += ok;
    }
    paint(stats, checks ? `${(100 * successes / checks).toFixed(2)}% 可用 · ${checks.toLocaleString('zh-CN')} 次探测` : '暂无探测');
  }
}

function manualNotices() { return data?.manualEvents || []; }

function noticeElement(item, anchor) {
  const notice = newEl('details', 'panel notice');
  if (anchor) notice.id = 'event-' + item.id;
  const summary = newEl('summary', '');
  const kind = item.kind === 'maintenance' ? '维护' : '故障';
  summary.append(newEl('strong', '', item.title), newEl('span', 'notice-badge', STATES[item.state] || kind));
  const range = clock.format(item.startsAt * 1000) + (item.plannedEnd
    ? ' 至 ' + clock.format(item.plannedEnd * 1000) : '');
  const meta = newEl('p', 'notice-meta', [kind, IMPACTS[item.impact], item.affected, range].filter(Boolean).join(' · '));
  summary.prepend(icon(item.kind === 'maintenance' ? 'construction' : 'report_problem'));
  summary.append(icon('expand_more'));
  const content = newEl('div', 'notice-content');
  content.append(meta, newEl('p', 'notice-copy', item.description));
  notice.append(summary, content);
  if (item.updates?.some(update => update.note)) {
    const updates = newEl('ol', 'notice-timeline');
    for (const update of item.updates) {
      if (!update.note) continue;
      const row = newEl('li', '');
      row.append(newEl('strong', '', STATES[update.state]),
        newEl('time', '', clock.format(update.at * 1000)), newEl('p', 'notice-copy', update.note));
      updates.append(row);
    }
    content.append(updates);
  }
  if (anchor) {
    notice.open = expanded.has(item.id) || location.hash === '#event-' + item.id;
    notice.ontoggle = () => { if (notice.open) expanded.add(item.id); else expanded.delete(item.id); };
  }
  return notice;
}

let noticesKey;
function renderNotices() {
  // Show active incidents and coming maintenance ahead of probe history.
  const recent = Date.now() / 1000 - DAY;
  const events = manualNotices().filter(item => !closedStates.has(item.state) || item.updatedAt >= recent
    || location.hash === '#event-' + item.id);
  const key = JSON.stringify([data.manualEventsStale, location.hash, events]);
  if (key === noticesKey) return;
  noticesKey = key;
  const focusedId = document.activeElement?.closest('#notice-list details')?.id;
  const fragment = document.createDocumentFragment();
  if (data.manualEventsStale) fragment.append(newEl('p', 'notice-meta', '通告更新暂不可用，显示上次发布的记录。'));
  for (const item of events) fragment.append(noticeElement(item, true));
  $('notice-list').replaceChildren(fragment);
  $('service-notices').hidden = !events.length && !data.manualEventsStale;
  if (focusedId) $(focusedId)?.querySelector('summary').focus({ preventScroll: true });
}

function manualOverlap(key) {
  const start = dayStart(key);
  return manualNotices().filter(item => {
    const end = item.closedAt || (item.state === 'scheduled' ? item.plannedEnd : Infinity);
    return item.startsAt < start + DAY && Math.max(item.startsAt, end) >= start;
  });
}
function overlapping(key) {
  const start = dayStart(key);
  return data.incidents.filter(item => item.startedAt < start + DAY && (item.endedAt ?? Infinity) >= start);
}
function lastCalendarDay() {
  return manualNotices().reduce((last, item) => {
    if (closedStates.has(item.state)) return last;
    return [dayKey(item.plannedEnd || item.startsAt), last].sort()[1];
  }, data.to);
}
function monthOffset(delta) {
  const date = new Date(month + '-01T00:00:00Z');
  date.setUTCMonth(date.getUTCMonth() + delta);
  return date.toISOString().slice(0, 7);
}
function renderCalendar() {
  const start = dayStart(month + '-01');
  const weekday = (new Date((start + CN_OFFSET) * 1000).getUTCDay() + 6) % 7;
  $('calendar-month').textContent = month.replace('-', ' 年 ') + ' 月';
  $('prev').disabled = month <= data.from.slice(0, 7);
  const last = lastCalendarDay();
  $('next').disabled = month >= last.slice(0, 7);
  const cells = document.createDocumentFragment();
  for (let i = 0; i < 42; i++) {
    const key = dayKey(start + (i - weekday) * DAY);
    const marked = key >= data.from && key <= last && (overlapping(key).length > 0 || manualOverlap(key).length > 0);
    const btn = newEl('button', marked ? 'has-event' : '', String(Number(key.slice(-2))));
    btn.type = 'button';
    btn.disabled = !key.startsWith(month) || key < data.from || key > last;
    btn.dataset.day = key;
    btn.setAttribute('aria-label', dateLabel(key) + (marked ? '，有事件' : ''));
    btn.setAttribute('aria-pressed', String(key === picked && !showHistory));
    btn.onclick = () => pick(key, true);
    cells.append(btn);
  }
  $('calendar-days').replaceChildren(cells);
}
function renderEvents() {
  $('event-date').textContent = showHistory ? '近 30 天事件' : dateLabel(picked);
  $('history-label').textContent = showHistory ? '返回所选日期' : '查看近 30 天事件';
  $('history').setAttribute('aria-pressed', String(showHistory));
  const items = showHistory ? data.incidents : overlapping(picked);
  const notices = showHistory ? manualNotices() : manualOverlap(picked);
  const names = new Map(data.services.map(service => [service.key, service.name]));
  const list = document.createDocumentFragment();
  for (const notice of notices) list.append(noticeElement(notice, false));
  for (const item of items) {
    const row = newEl('div', 'event');
    const details = newEl('div', '');
    details.append(newEl('b', '', names.get(item.key)), newEl('time', '', clock.format(item.startedAt * 1000) + ' – '
      + (item.endedAt ? clock.format(item.endedAt * 1000) + ' 恢复' : '仍在监测')));
    row.dataset.resolved = String(Boolean(item.endedAt));
    row.append(icon(item.endedAt ? 'check_circle_outline' : 'warning_amber'), details);
    list.append(row);
  }
  if (!items.length && !notices.length) {
    const recorded = showHistory ? data.services.some(service => Object.keys(service.days).length)
      : data.services.some(service => service.days[picked]);
    list.append(newEl('p', '', recorded ? '没有记录到服务事件。' : '这段时间暂无监控记录。'));
  }
  $('events').replaceChildren(list);
}
function pick(key, focus) {
  picked = key;
  month = key.slice(0, 7);
  showHistory = false;
  renderCalendar();
  renderEvents();
  if (focus) $('calendar-days').querySelector(`[data-day="${key}"]`)?.focus();
}
$('prev').onclick = () => { month = monthOffset(-1); renderCalendar(); };
$('next').onclick = () => { month = monthOffset(1); renderCalendar(); };
$('history').onclick = () => {
  if (!data) return;
  showHistory = !showHistory;
  renderCalendar();
  renderEvents();
};

let eventsKey, followedHash;
function followNoticeLink() {
  const hash = location.hash;
  if (!/^#event-\d+$/.test(hash) || followedHash === hash) return;
  const target = $(hash.slice(1));
  if (!target) return;
  followedHash = hash;
  target.open = true;
  target.scrollIntoView();
}
window.addEventListener('hashchange', () => {
  if (!data) return;
  followedHash = '';
  renderNotices();
  followNoticeLink();
});

async function refresh() {
  clearTimeout(timer);
  try {
    const response = await fetch('./status.json', { cache: 'no-store' });
    if (!response.ok) throw new Error('HTTP ' + response.status);
    const next = await response.json();
    const focusDay = document.activeElement?.dataset.day;
    const followToday = !picked || picked === data?.to;
    data = next;
    if (followToday || picked < data.from) {
      if (!month || month === picked?.slice(0, 7)) month = data.to.slice(0, 7);
      picked = data.to;
    }
    renderSummary();
    renderNotices();
    renderServices();
    const key = JSON.stringify([data.from, data.to, data.incidents, data.manualEvents]);
    if (key !== eventsKey) {
      eventsKey = key;
      const lastMonth = lastCalendarDay().slice(0, 7);
      if (month > lastMonth) month = lastMonth;
      if (picked > lastCalendarDay()) picked = data.to;
      renderCalendar();
      renderEvents();
      if (focusDay) $('calendar-days').querySelector(`[data-day="${focusDay}"]`)?.focus({ preventScroll: true });
    }
    if (!focusDay) followNoticeLink();
  } catch {
    renderSummary(true);
    if (!data) {
      $('services').setAttribute('aria-busy', 'false');
      $('services').replaceChildren(newEl('p', '', '暂时无法读取监控记录，即将自动重试。'));
    }
  } finally {
    timer = setTimeout(refresh, 30000);
  }
}
refresh();
