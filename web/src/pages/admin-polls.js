import { api } from '../api.js';
import { confirmDialog, esc, toast } from '../ui.js';

const STATUS_LABELS = { draft: '草稿', active: '进行中', closed: '已结束', archived: '已归档' };
const DECISION_LABELS = { pending: '待定', adopted: '正式采用', removed: '已下线', iterating: '继续迭代' };
const CHANNEL_LABELS = { ci: 'CI 版', stable: '正式版', all: '全渠道' };
const VOTE_LABELS = { like: '点赞', dislike: '点踩' };
const RECORD_LABELS = { vote: '首次投票', change: '修改投票', withdraw: '撤回投票' };
const ADMIN_ACTIONS = { create: '创建投票', edit: '编辑资料', status: '状态变更', decision: '采纳结论' };
const PAGE = 20;
const TZ = 8 * 3600;
const datetime = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
});
const fmt = ts => ts ? datetime.format(ts * 1000) : '—';
const fieldDate = ts => ts ? new Date((ts + TZ) * 1000).toISOString().slice(0, 16) : '';
const parseDate = val => val ? Math.floor(Date.parse(val + ':00+08:00') / 1000) : null;
const pct = rate => rate == null ? '—' : (rate * 100).toFixed(1) + '%';
const icon = name => `<span class="material-icons-outlined" aria-hidden="true">${name}</span>`;
const actorName = row => row.nickname || row.username || ('账号 ' + (row.userId ?? row.actorId ?? '—'));

const ratioBar = counts => {
  const like = counts?.like || 0;
  const dislike = counts?.dislike || 0;
  const total = like + dislike;
  const width = total ? (like / total * 100).toFixed(1) : '0';
  return `<div class="cm-poll-ratio" aria-label="赞踩比例 ${like} 赞 / ${dislike} 踩">
    <div class="cm-poll-ratio-track"><i style="width:${width}%"></i></div>
    <small>${like} 赞 · ${dislike} 踩 · 好评率 ${pct(counts?.approvalRate)}</small>
  </div>`;
};

export function adminPollsPane(root, can) {
  let filterStatus = 'all';
  let filterDecision = 'all';
  let filterChannel = 'all';
  let filterQuery = '';
  let offset = 0;
  let listSeq = 0;
  let currentPoll = null;
  let detailTab = 'votes';
  let voteFilter = 'all';
  let voteOffset = 0;
  let recordFilter = 'all';
  let recordCursor = null;

  root.innerHTML = `
    <div class="cm-admin-section-head">
      <div>
        <h2>CurrentMusicX 功能投票</h2>
        <p>管理面向 CI 版本的轻打扰点赞/点踩投票、采纳结论及完整历史记录（永久留存，不物理删除）。</p>
      </div>
      <div class="cm-admin-actions">
        <button type="button" class="cm-admin-button" data-global-records>${icon('history')}全部投票流水</button>
        ${can('x_polls.write') ? `<button type="button" class="cm-admin-button primary" data-create>${icon('add')}新建功能投票</button>` : ''}
      </div>
    </div>
    <div class="cm-poll-summary" data-summary></div>
    <div class="cm-admin-toolbar">
      <select aria-label="投票状态" data-filter-status>
        <option value="all">全部状态</option>
        ${Object.entries(STATUS_LABELS).map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}
      </select>
      <select aria-label="采纳结论" data-filter-decision>
        <option value="all">全部结论</option>
        ${Object.entries(DECISION_LABELS).map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}
      </select>
      <select aria-label="目标渠道" data-filter-channel>
        <option value="all">全部渠道</option>
        ${Object.entries(CHANNEL_LABELS).map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}
      </select>
      <input type="search" placeholder="搜索标题 / featureKey / 简介" aria-label="搜索投票" data-filter-q>
      <button type="button" class="cm-admin-button" data-search>筛选</button>
    </div>
    <p class="cm-admin-message" data-list-status role="status"></p>
    <div class="cm-admin-records" data-list></div>
    <div class="cm-admin-actions" data-pager hidden>
      <button type="button" class="cm-admin-button" data-prev>上一页</button>
      <span class="cm-admin-message" data-page-info></span>
      <button type="button" class="cm-admin-button" data-next>下一页</button>
    </div>
    <section class="cm-admin-editor" data-editor hidden></section>`;

  const summaryEl = root.querySelector('[data-summary]');
  const listEl = root.querySelector('[data-list]');
  const listStatus = root.querySelector('[data-list-status]');
  const pagerEl = root.querySelector('[data-pager]');
  const pageInfoEl = root.querySelector('[data-page-info]');
  const prevBtn = root.querySelector('[data-prev]');
  const nextBtn = root.querySelector('[data-next]');
  const editorEl = root.querySelector('[data-editor]');
  const statusSel = root.querySelector('[data-filter-status]');
  const decisionSel = root.querySelector('[data-filter-decision]');
  const channelSel = root.querySelector('[data-filter-channel]');
  const queryInput = root.querySelector('[data-filter-q]');
  const searchBtn = root.querySelector('[data-search]');
  const createBtn = root.querySelector('[data-create]');
  const globalRecordsBtn = root.querySelector('[data-global-records]');

  const applyFilters = () => {
    filterStatus = statusSel.value;
    filterDecision = decisionSel.value;
    filterChannel = channelSel.value;
    filterQuery = queryInput.value.trim();
    offset = 0;
    load();
  };
  statusSel.onchange = applyFilters;
  decisionSel.onchange = applyFilters;
  channelSel.onchange = applyFilters;
  searchBtn.onclick = applyFilters;
  queryInput.onkeydown = e => { if (e.key === 'Enter') applyFilters(); };
  prevBtn.onclick = () => { offset = Math.max(0, offset - PAGE); load(); };
  nextBtn.onclick = () => { offset += PAGE; load(); };
  if (createBtn) createBtn.onclick = () => openForm(null);
  globalRecordsBtn.onclick = () => openGlobalRecords();

  const showEditor = (html, focus = true) => {
    editorEl.innerHTML = html;
    editorEl.hidden = false;
    if (focus) editorEl.querySelector('h3')?.focus();
    const closeBtn = editorEl.querySelector('[data-close]');
    if (closeBtn) closeBtn.onclick = () => {
      editorEl.hidden = true;
      editorEl.textContent = '';
      currentPoll = null;
      listEl.querySelector('[aria-current="true"]')?.removeAttribute('aria-current');
      (createBtn || searchBtn).focus();
    };
  };

  const editorHead = title => `<div class="cm-admin-section-head">
    <h3 tabindex="-1">${esc(title)}</h3>
    <button type="button" class="cm-admin-button" data-close>收起</button>
  </div>`;

  function renderSummary(s) {
    if (!s) { summaryEl.innerHTML = ''; return; }
    const cards = [
      ['总投票数', s.totalPolls],
      ['进行中', s.activePolls],
      ['已采用', s.adoptedPolls],
      ['已下线', s.removedPolls],
      ['有效票总数', s.totalVotes],
    ];
    summaryEl.innerHTML = cards.map(([label, val]) =>
      `<div class="cm-poll-stat"><strong>${esc(String(val ?? 0))}</strong><span>${label}</span></div>`).join('');
  }

  async function load() {
    const seq = ++listSeq;
    listStatus.textContent = '正在读取投票列表…';
    try {
      const data = await api.adminXPolls({
        status: filterStatus,
        decision: filterDecision,
        channel: filterChannel,
        q: filterQuery,
        limit: PAGE,
        offset,
      });
      if (seq !== listSeq || !root.isConnected) return;
      renderSummary(data.summary);
      if (!data.items.length) {
        listEl.innerHTML = '';
        listStatus.textContent = '当前筛选条件下没有功能投票。';
        pagerEl.hidden = true;
        return;
      }
      listStatus.textContent = '';
      listEl.innerHTML = data.items.map(item => `
        <button type="button" class="cm-admin-record cm-poll-row" data-poll="${item.id}"${currentPoll?.id === item.id ? ' aria-current="true"' : ''}>
          <div class="cm-poll-row-main">
            <strong>${item.pinned ? '[置顶] ' : ''}${esc(item.title)}</strong>
            <small>${CHANNEL_LABELS[item.channel] || esc(item.channel)}${item.minVersion ? ' ≥ ' + esc(item.minVersion) : ''}${item.featureKey ? ' · ' + esc(item.featureKey) : ''} · 流水 ${item.recordCount} 条</small>
            ${ratioBar(item.counts)}
          </div>
          <div class="cm-poll-row-tags">
            <span class="cm-admin-tag">${STATUS_LABELS[item.status] || esc(item.status)}</span>
            <span class="cm-admin-tag cm-poll-decision-${esc(item.decision)}">${DECISION_LABELS[item.decision] || esc(item.decision)}</span>
          </div>
        </button>`).join('');
      const totalPages = Math.max(1, Math.ceil(data.total / PAGE));
      const currentPage = Math.floor(offset / PAGE) + 1;
      pagerEl.hidden = data.total <= PAGE;
      pageInfoEl.textContent = `第 ${currentPage} / ${totalPages} 页（共 ${data.total} 项）`;
      prevBtn.disabled = offset <= 0;
      nextBtn.disabled = offset + PAGE >= data.total;
    } catch (error) {
      if (seq === listSeq && root.isConnected) listStatus.textContent = error.message;
    }
  }

  listEl.onclick = async event => {
    const row = event.target.closest('[data-poll]');
    if (!row) return;
    listEl.querySelector('[aria-current="true"]')?.removeAttribute('aria-current');
    row.setAttribute('aria-current', 'true');
    row.disabled = true;
    try {
      const detail = await api.adminXPoll(row.dataset.poll);
      if (root.isConnected && row.getAttribute('aria-current') === 'true') {
        detailTab = 'votes';
        voteFilter = 'all';
        voteOffset = 0;
        recordFilter = 'all';
        recordCursor = null;
        openDetail(detail);
      }
    } catch (error) {
      toast(error.message);
    } finally {
      row.disabled = false;
    }
  };

  function openForm(item) {
    const isEdit = Boolean(item);
    showEditor(`${editorHead(isEdit ? '编辑功能投票' : '新建功能投票')}
      <form class="cm-admin-form" data-poll-form>
        <label>投票标题<input name="title" maxlength="80" value="${esc(item?.title || '')}" required placeholder="例如：新版歌词悬浮窗"></label>
        <div class="cm-admin-form-pair">
          <label>功能标识 featureKey（可选）<input name="featureKey" maxlength="64" value="${esc(item?.featureKey || '')}" placeholder="例如：ci.lyric_island"></label>
          <label>目标渠道<select name="channel">
            ${Object.entries(CHANNEL_LABELS).map(([k, v]) => `<option value="${k}"${(item?.channel || 'ci') === k ? ' selected' : ''}>${v}</option>`).join('')}
          </select></label>
        </div>
        <div class="cm-admin-form-pair">
          <label>最低生效版本 minVersion（可选）<input name="minVersion" maxlength="64" value="${esc(item?.minVersion || '')}" placeholder="例如：1.3.6-ci.323"></label>
          ${isEdit ? `<label>当前版本（乐观锁）<input value="r${item.revision}" disabled></label>`
            : `<label>初始状态<select name="status"><option value="active">立即开启</option><option value="draft">存为草稿</option></select></label>`}
        </div>
        <div class="cm-admin-form-pair">
          <label>开始时间（北京时间，留空立即）<input type="datetime-local" name="startsAt" value="${fieldDate(item?.startsAt)}"></label>
          <label>截止时间（北京时间，留空手动结束）<input type="datetime-local" name="endsAt" value="${fieldDate(item?.endsAt)}"></label>
        </div>
        <label>功能简介（弹窗展示，最多 600 字）<textarea name="summary" rows="2" maxlength="600">${esc(item?.summary || '')}</textarea></label>
        <label>详细说明（最多 4000 字）<textarea name="detail" rows="4" maxlength="4000">${esc(item?.detail || '')}</textarea></label>
        <label class="cm-poll-check"><input type="checkbox" name="pinned"${item?.pinned ? ' checked' : ''}> 置顶展示</label>
        <div class="cm-admin-actions">
          <button type="submit" class="cm-admin-button primary">${isEdit ? '保存修改' : '创建投票'}</button>
          <button type="button" class="cm-admin-button" data-cancel-form>取消</button>
        </div>
        <p class="cm-admin-message" data-form-error role="status"></p>
      </form>`);
    const form = editorEl.querySelector('[data-poll-form]');
    const errEl = editorEl.querySelector('[data-form-error]');
    editorEl.querySelector('[data-cancel-form]').onclick = () => {
      if (isEdit) openDetail(item);
      else editorEl.querySelector('[data-close]').click();
    };
    form.onsubmit = async event => {
      event.preventDefault();
      errEl.textContent = '';
      const submitBtn = form.querySelector('button[type="submit"]');
      submitBtn.disabled = true;
      const startsAt = parseDate(form.elements.startsAt.value) || 0;
      const endsAt = parseDate(form.elements.endsAt.value);
      const payload = {
        title: form.elements.title.value.trim(),
        featureKey: form.elements.featureKey.value.trim(),
        channel: form.elements.channel.value,
        minVersion: form.elements.minVersion.value.trim(),
        summary: form.elements.summary.value.trim(),
        detail: form.elements.detail.value.trim(),
        pinned: form.elements.pinned.checked,
        startsAt,
        endsAt,
      };
      try {
        const saved = isEdit
          ? await api.adminUpdateXPoll(item.id, { ...payload, revision: item.revision })
          : await api.adminCreateXPoll({ ...payload, status: form.elements.status.value });
        toast(isEdit ? '已保存修改' : '已创建投票');
        await load();
        if (root.isConnected) openDetail(saved);
      } catch (error) {
        if (errEl.isConnected) errEl.textContent = error.message;
      } finally {
        submitBtn.disabled = false;
      }
    };
  }

  function renderSubPanel(item) {
    const body = editorEl.querySelector('[data-sub-body]');
    if (!body) return;
    if (detailTab === 'logs') {
      const logs = item.adminLogs || [];
      body.innerHTML = logs.length
        ? `<ol class="cm-admin-history">${logs.map(l => `<li>
            <strong>${ADMIN_ACTIONS[l.action] || esc(l.action)} · ${STATUS_LABELS[l.status] || esc(l.status)} · ${DECISION_LABELS[l.decision] || esc(l.decision)}</strong>
            <small>${fmt(l.at)} · ${esc(l.actorNickname || l.actorUsername || ('账号 ' + l.actorId))}</small>
            ${l.note ? `<p class="cm-admin-pre">${esc(l.note)}</p>` : ''}
          </li>`).join('')}</ol>`
        : '<p class="cm-admin-message">暂无管理操作记录。</p>';
      return;
    }
    if (detailTab === 'votes') {
      body.innerHTML = `
        <div class="cm-admin-toolbar">
          <select aria-label="立场筛选" data-vote-filter>
            <option value="all"${voteFilter === 'all' ? ' selected' : ''}>全部立场</option>
            <option value="like"${voteFilter === 'like' ? ' selected' : ''}>仅点赞</option>
            <option value="dislike"${voteFilter === 'dislike' ? ' selected' : ''}>仅点踩</option>
          </select>
        </div>
        <div data-votes-list><p class="cm-admin-message">正在读取当前有效票…</p></div>`;
      body.querySelector('[data-vote-filter]').onchange = e => {
        voteFilter = e.target.value;
        voteOffset = 0;
        loadVotes(item.id, body.querySelector('[data-votes-list]'));
      };
      loadVotes(item.id, body.querySelector('[data-votes-list]'));
      return;
    }
    body.innerHTML = `
      <div class="cm-admin-toolbar">
        <select aria-label="操作筛选" data-record-filter>
          <option value="all"${recordFilter === 'all' ? ' selected' : ''}>全部操作</option>
          ${Object.entries(RECORD_LABELS).map(([k, v]) => `<option value="${k}"${recordFilter === k ? ' selected' : ''}>${v}</option>`).join('')}
        </select>
      </div>
      <div data-records-list><p class="cm-admin-message">正在读取历史投票流水…</p></div>
      <button type="button" class="cm-admin-button" data-records-more hidden>加载更早流水</button>`;
    const listBox = body.querySelector('[data-records-list]');
    const moreBtn = body.querySelector('[data-records-more]');
    body.querySelector('[data-record-filter]').onchange = e => {
      recordFilter = e.target.value;
      recordCursor = null;
      loadPollRecords(item.id, listBox, moreBtn, false);
    };
    moreBtn.onclick = () => loadPollRecords(item.id, listBox, moreBtn, true);
    loadPollRecords(item.id, listBox, moreBtn, false);
  }

  async function loadVotes(pollId, box) {
    try {
      const data = await api.adminXPollVotes(pollId, { vote: voteFilter, limit: PAGE, offset: voteOffset });
      if (!box.isConnected) return;
      if (!data.items.length) {
        box.innerHTML = '<p class="cm-admin-message">暂无符合条件的当前有效票。</p>';
        return;
      }
      box.innerHTML = `<ol class="cm-admin-history">${data.items.map(v => `<li>
        <strong>${esc(actorName(v))}（@${esc(v.username)}） · ${VOTE_LABELS[v.vote] || esc(v.vote)}</strong>
        <small>${fmt(v.updatedAt)}${v.appVersion ? ' · 版本 ' + esc(v.appVersion) : ''}${v.channel ? ' · ' + esc(CHANNEL_LABELS[v.channel] || v.channel) : ''}</small>
        ${v.comment ? `<p class="cm-admin-pre">${esc(v.comment)}</p>` : ''}
      </li>`).join('')}</ol>
      ${data.total > PAGE ? `<div class="cm-admin-actions">
        <button type="button" class="cm-admin-button" data-vp-prev${voteOffset <= 0 ? ' disabled' : ''}>上一页</button>
        <span class="cm-admin-message">共 ${data.total} 票</span>
        <button type="button" class="cm-admin-button" data-vp-next${voteOffset + PAGE >= data.total ? ' disabled' : ''}>下一页</button>
      </div>` : ''}`;
      const p = box.querySelector('[data-vp-prev]');
      const n = box.querySelector('[data-vp-next]');
      if (p) p.onclick = () => { voteOffset = Math.max(0, voteOffset - PAGE); loadVotes(pollId, box); };
      if (n) n.onclick = () => { voteOffset += PAGE; loadVotes(pollId, box); };
    } catch (error) {
      if (box.isConnected) box.innerHTML = `<p class="cm-admin-message">${esc(error.message)}</p>`;
    }
  }

  const recordItemHTML = (r, showPollTitle = false) => `<li>
    <strong>${showPollTitle ? '[' + esc(r.pollTitle || ('#' + r.pollId)) + '] ' : ''}${esc(actorName(r))}（@${esc(r.username)}） · ${RECORD_LABELS[r.action] || esc(r.action)}</strong>
    <small>${fmt(r.createdAt)} · ${r.previousVote ? (VOTE_LABELS[r.previousVote] || r.previousVote) + ' → ' : ''}${r.vote ? (VOTE_LABELS[r.vote] || r.vote) : '已撤回'}${r.appVersion ? ' · 版本 ' + esc(r.appVersion) : ''}${r.channel ? ' · ' + esc(CHANNEL_LABELS[r.channel] || r.channel) : ''}</small>
    ${r.comment ? `<p class="cm-admin-pre">${esc(r.comment)}</p>` : ''}
  </li>`;

  async function loadPollRecords(pollId, box, moreBtn, append) {
    moreBtn.disabled = true;
    try {
      const data = await api.adminXPollRecords(pollId, {
        action: recordFilter,
        before: append ? recordCursor : undefined,
        limit: PAGE,
      });
      if (!box.isConnected) return;
      const html = data.items.map(r => recordItemHTML(r, false)).join('');
      if (append) {
        box.querySelector('ol')?.insertAdjacentHTML('beforeend', html);
      } else {
        box.innerHTML = data.items.length
          ? `<ol class="cm-admin-history">${html}</ol>`
          : '<p class="cm-admin-message">暂无历史投票流水。</p>';
      }
      recordCursor = data.nextBefore;
      moreBtn.hidden = !recordCursor;
    } catch (error) {
      if (box.isConnected) box.innerHTML = `<p class="cm-admin-message">${esc(error.message)}</p>`;
    } finally {
      moreBtn.disabled = false;
    }
  }

  function openDetail(item) {
    currentPoll = item;
    const writable = can('x_polls.write');
    const breakdown = item.versionBreakdown || [];
    showEditor(`${editorHead(item.title)}
      <p class="cm-admin-message">
        <span class="cm-admin-tag">${STATUS_LABELS[item.status] || esc(item.status)}</span>
        <span class="cm-admin-tag cm-poll-decision-${esc(item.decision)}">${DECISION_LABELS[item.decision] || esc(item.decision)}</span>
        · ${CHANNEL_LABELS[item.channel] || esc(item.channel)}${item.minVersion ? ' ≥ ' + esc(item.minVersion) : ''}
        ${item.featureKey ? ' · ' + esc(item.featureKey) : ''}
        · r${item.revision}
        · 流水 ${item.recordCount} 条
      </p>
      <p class="cm-admin-message">开始：${item.startsAt ? fmt(item.startsAt) : '立即'} · 截止：${item.endsAt ? fmt(item.endsAt) : '手动结束'}${item.decidedAt ? ' · 决策时间：' + fmt(item.decidedAt) : ''}</p>
      ${ratioBar(item.counts)}
      ${item.summary ? `<p class="cm-admin-pre"><strong>简介：</strong>${esc(item.summary)}</p>` : ''}
      ${item.detail ? `<p class="cm-admin-pre">${esc(item.detail)}</p>` : ''}
      ${item.decisionNote ? `<p class="cm-admin-pre"><strong>采纳说明：</strong>${esc(item.decisionNote)}</p>` : ''}
      ${breakdown.length ? `<div class="cm-poll-versions"><h4>按客户端版本分布</h4><div class="cm-poll-version-list">${breakdown.map(b =>
        `<span class="cm-admin-tag">${esc(b.appVersion)}：${b.like} 赞 / ${b.dislike} 踩</span>`).join('')}</div></div>` : ''}
      ${writable ? `<div class="cm-admin-actions" style="margin-top:10px">
        <button type="button" class="cm-admin-button" data-edit>编辑资料</button>
        ${item.status !== 'active' ? '<button type="button" class="cm-admin-button primary" data-status="active">开启投票</button>' : ''}
        ${item.status === 'active' ? '<button type="button" class="cm-admin-button" data-status="closed">结束投票</button>' : ''}
        ${item.status !== 'archived' ? '<button type="button" class="cm-admin-button" data-status="archived">归档</button>' : ''}
      </div>
      <form class="cm-admin-form" data-decision-form>
        <h4>记录采纳结论</h4>
        <div class="cm-admin-form-pair">
          <label>结论<select name="decision">
            ${Object.entries(DECISION_LABELS).map(([k, v]) => `<option value="${k}"${item.decision === k ? ' selected' : ''}>${v}</option>`).join('')}
          </select></label>
          <label class="cm-poll-check" style="align-self:end;padding-bottom:8px"><input type="checkbox" name="closePoll"${item.status === 'active' ? ' checked' : ''}> 同时结束投票</label>
        </div>
        <label>结论说明（最多 1000 字）<textarea name="decisionNote" rows="2" maxlength="1000">${esc(item.decisionNote || '')}</textarea></label>
        <button type="submit" class="cm-admin-button primary">保存采纳结论</button>
      </form>` : ''}
      <p class="cm-admin-message" data-detail-error role="status"></p>
      <div class="cm-poll-subtabs" role="tablist">
        <button type="button" class="cm-admin-button${detailTab === 'votes' ? ' primary' : ''}" data-subtab="votes">当前有效票（${item.counts.total}）</button>
        <button type="button" class="cm-admin-button${detailTab === 'records' ? ' primary' : ''}" data-subtab="records">每次投票流水（${item.recordCount}）</button>
        <button type="button" class="cm-admin-button${detailTab === 'logs' ? ' primary' : ''}" data-subtab="logs">管理操作记录</button>
      </div>
      <div data-sub-body></div>`);

    const errEl = editorEl.querySelector('[data-detail-error]');
    const editBtn = editorEl.querySelector('[data-edit]');
    if (editBtn) editBtn.onclick = () => openForm(item);

    editorEl.querySelectorAll('[data-status]').forEach(btn => {
      btn.onclick = () => {
        const nextStatus = btn.dataset.status;
        confirmDialog({
          title: `将投票状态改为「${STATUS_LABELS[nextStatus]}」？`,
          body: nextStatus === 'archived'
            ? '归档后不再对客户端列表展示，但全部票数、流水和审计记录永久保留。'
            : `确认将「${item.title}」切换为「${STATUS_LABELS[nextStatus]}」？`,
          onOk: async () => {
            btn.disabled = true;
            errEl.textContent = '';
            try {
              const updated = await api.adminSetXPollStatus(item.id, { revision: item.revision, status: nextStatus });
              toast('状态已更新');
              await load();
              if (root.isConnected) openDetail(updated);
            } catch (error) {
              if (errEl.isConnected) errEl.textContent = error.message;
            } finally {
              btn.disabled = false;
            }
          },
        });
      };
    });

    const decisionForm = editorEl.querySelector('[data-decision-form]');
    if (decisionForm) {
      decisionForm.onsubmit = async event => {
        event.preventDefault();
        errEl.textContent = '';
        const submitBtn = decisionForm.querySelector('button[type="submit"]');
        submitBtn.disabled = true;
        try {
          const updated = await api.adminSetXPollDecision(item.id, {
            revision: item.revision,
            decision: decisionForm.elements.decision.value,
            decisionNote: decisionForm.elements.decisionNote.value.trim(),
            closePoll: decisionForm.elements.closePoll.checked,
          });
          toast('采纳结论已保存');
          await load();
          if (root.isConnected) openDetail(updated);
        } catch (error) {
          if (errEl.isConnected) errEl.textContent = error.message;
        } finally {
          submitBtn.disabled = false;
        }
      };
    }

    editorEl.querySelectorAll('[data-subtab]').forEach(btn => {
      btn.onclick = () => {
        detailTab = btn.dataset.subtab;
        editorEl.querySelectorAll('[data-subtab]').forEach(b => b.classList.toggle('primary', b === btn));
        renderSubPanel(item);
      };
    });
    renderSubPanel(item);
  }

  function openGlobalRecords() {
    currentPoll = null;
    listEl.querySelector('[aria-current="true"]')?.removeAttribute('aria-current');
    let gAction = 'all';
    let gCursor = null;
    showEditor(`${editorHead('全部投票流水时间线')}
      <div class="cm-admin-toolbar">
        <select aria-label="流水类型" data-global-action>
          <option value="all">全部操作</option>
          ${Object.entries(RECORD_LABELS).map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}
        </select>
      </div>
      <div data-global-list><p class="cm-admin-message">正在读取全部投票流水…</p></div>
      <button type="button" class="cm-admin-button" data-global-more hidden>加载更早流水</button>`);
    const box = editorEl.querySelector('[data-global-list]');
    const moreBtn = editorEl.querySelector('[data-global-more]');
    const loadMore = async append => {
      moreBtn.disabled = true;
      try {
        const data = await api.adminAllXPollRecords({
          action: gAction,
          before: append ? gCursor : undefined,
          limit: PAGE,
        });
        if (!box.isConnected) return;
        const html = data.items.map(r => recordItemHTML(r, true)).join('');
        if (append) {
          box.querySelector('ol')?.insertAdjacentHTML('beforeend', html);
        } else {
          box.innerHTML = data.items.length
            ? `<ol class="cm-admin-history">${html}</ol>`
            : '<p class="cm-admin-message">暂无投票流水。</p>';
        }
        gCursor = data.nextBefore;
        moreBtn.hidden = !gCursor;
      } catch (error) {
        if (box.isConnected) box.innerHTML = `<p class="cm-admin-message">${esc(error.message)}</p>`;
      } finally {
        moreBtn.disabled = false;
      }
    };
    editorEl.querySelector('[data-global-action]').onchange = e => {
      gAction = e.target.value;
      gCursor = null;
      loadMore(false);
    };
    moreBtn.onclick = () => loadMore(true);
    loadMore(false);
  }

  return { load };
}
