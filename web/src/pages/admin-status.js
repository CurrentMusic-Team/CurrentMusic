import { api } from '../api.js';
import { confirmDialog, esc, toast } from '../ui.js';

const STATES = { investigating: '调查中', identified: '已定位', monitoring: '恢复观察', resolved: '已解决',
  scheduled: '计划维护', in_progress: '维护中', completed: '已完成', cancelled: '已取消' };
const IMPACTS = { notice: '通告', degraded: '服务降级', outage: '服务中断' };
const FILTERS = { all: '全部事件', draft: '草稿', published: '已发布', deleted: '回收站' };
const icon = name => `<span class="material-icons-outlined" aria-hidden="true">${name}</span>`;
const ACTIONS = { draft: '创建草稿', edit: '编辑资料', publish: '发布', update: '发布进展', delete: '删除', restore: '恢复' };
const TZ = 8 * 3600;
const datetime = new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai',
  year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
const format = timestamp => datetime.format(timestamp * 1000);
const fieldDate = timestamp => new Date((timestamp + TZ) * 1000).toISOString().slice(0, 16);
const parseDate = value => value ? Date.parse(value + ':00+08:00') / 1000 : null;
const status = event => event.deletedAt ? '已删除' : !event.publishedAt ? '草稿' : STATES[event.state];

export function adminStatusPane(root, can) {
  let filter = 'all', cursor, sequence = 0;
  root.innerHTML = `
    <div class="cm-admin-section-head">
      <div><h2>服务状态管理</h2><p>发布故障与计划维护，管理状态页和邮件通告。</p></div>
      <div class="cm-admin-actions"><a class="cm-admin-button" href="/status/" target="_blank" rel="noopener">${icon('open_in_new')}查看状态页</a>
        ${can('status.draft') ? `<button type="button" class="cm-admin-button primary" data-create>${icon('add')}新建事件</button>` : ''}</div>
    </div>
    <div class="cm-admin-toolbar"><label>发布状态 <select aria-label="发布状态">${Object.entries(FILTERS)
      .map(([key, label]) => `<option value="${key}">${label}</option>`).join('')}</select></label></div>
    <p class="cm-admin-message" data-list-status role="status"></p>
    <div class="cm-admin-records" data-list></div>
    <button type="button" class="cm-admin-button" data-more hidden>加载更早事件</button>
    <section class="cm-admin-editor" data-editor hidden></section>`;
  const list = root.querySelector('[data-list]');
  const editor = root.querySelector('[data-editor]');
  const message = root.querySelector('[data-list-status]');
  const moreButton = root.querySelector('[data-more]');
  const select = root.querySelector('select');
  select.onchange = () => { filter = select.value; load(); };
  moreButton.onclick = () => load(true);
  const create = root.querySelector('[data-create]');
  if (create) create.onclick = () => openForm();

  async function load(append = false) {
    const request = ++sequence;
    message.textContent = '正在读取事件…';
    moreButton.disabled = true;
    if (!append) cursor = null;
    try {
      const data = await api.adminStatusEvents(filter, cursor);
      if (request !== sequence) return;
      const rows = data.items.map(item => `
        <button type="button" class="cm-admin-record" data-event="${item.id}">
          <span class="cm-admin-event-identity">${icon(item.kind === 'maintenance' ? 'construction' : 'report_problem')}<span><strong>${esc(item.title)}</strong><small>${item.kind === 'maintenance' ? '计划维护' : '服务故障'} · ${format(item.startsAt)}${item.affected ? ' · ' + esc(item.affected) : ''}</small></span></span>
          <span class="cm-admin-tag">${esc(status(item))}</span>
        </button>`).join('');
      if (append) list.insertAdjacentHTML('beforeend', rows);
      else list.innerHTML = rows;
      cursor = data.nextBefore;
      moreButton.hidden = !cursor;
      message.textContent = list.childElementCount ? '' : '此筛选条件下没有事件。';
    } catch (error) {
      if (request === sequence) message.textContent = error.message;
    } finally {
      if (request === sequence) moreButton.disabled = false;
    }
  }

  function show(html, focus = true) {
    editor.innerHTML = html;
    editor.hidden = false;
    if (focus) editor.querySelector('h3')?.focus();
    editor.querySelector('[data-close]').onclick = () => {
      editor.hidden = true;
      editor.textContent = '';
      (list.querySelector('[aria-current="true"]') || create || select).focus();
    };
  }
  const header = title => `<div class="cm-admin-section-head"><h3 tabindex="-1">${esc(title)}</h3>
    <button type="button" class="cm-admin-button" data-close>收起</button></div>`;
  const apply = async (button, operation, display) => {
    button.disabled = true;
    const errorLabel = editor.querySelector('[data-form-error]');
    errorLabel.textContent = '';
    try {
      const item = await operation();
      await load();
      if (errorLabel.isConnected) display(item);
    } catch (error) {
      if (errorLabel.isConnected) errorLabel.textContent = error.message;
    } finally { button.disabled = false; }
  };
  const action = (item, method, route, values = {}) =>
    api.adminChangeStatusEvent(item.id, method, route, { revision: item.revision, ...values });

  list.onclick = async event => {
    const row = event.target.closest('[data-event]');
    if (!row) return;
    list.querySelector('[aria-current]')?.removeAttribute('aria-current');
    row.setAttribute('aria-current', 'true');
    row.disabled = true;
    try {
      const item = await api.adminStatusEvent(row.dataset.event);
      if (row.getAttribute('aria-current') === 'true' && root.isConnected) openDetails(item);
    } catch (error) { toast(error.message); }
    finally { row.disabled = false; }
  };

  function openDetails(item) {
    const draft = !item.publishedAt;
    const editable = can(draft ? 'status.draft' : 'status.publish');
    show(`${header(item.title)}
      <p class="cm-admin-message">${esc(status(item))} · ${IMPACTS[item.impact]} · ${format(item.startsAt)}
        ${item.plannedEnd ? '至 ' + format(item.plannedEnd) : ''}${item.affected ? ' · ' + esc(item.affected) : ''}</p>
      <p class="cm-admin-pre">${esc(item.description)}</p>
      ${can('status.publish') && !item.deletedAt ? `<p class="cm-admin-mail-note">${icon('mail_outline')}
        发布事件和后续进展时，系统会通知已绑定邮箱的注册用户。</p>` : ''}
      <div class="cm-admin-actions">
        ${editable && !item.deletedAt ? '<button type="button" class="cm-admin-button" data-edit>编辑资料</button>' : ''}
        ${draft && can('status.publish') && !item.deletedAt ? '<button type="button" class="cm-admin-button primary" data-publish>发布到状态页</button>' : ''}
        ${editable ? `<button type="button" class="cm-admin-button ${item.deletedAt ? '' : 'danger'}" data-remove>${item.deletedAt ? '恢复事件' : '删除事件'}</button>` : ''}
      </div>
      ${!draft && !item.deletedAt && editable ? `<form data-progress class="cm-admin-form">
        <h4>发布进展</h4>
        <label>状态 <select name="state" aria-label="事件状态">${[item.state, ...item.nextStates].map(key => `<option value="${key}">${STATES[key]}</option>`).join('')}</select></label>
        <label>公开进展<textarea name="note" rows="3" maxlength="2000" required></textarea></label>
        <button type="submit" class="cm-admin-button primary">发布进展</button>
      </form>` : ''}
      <p data-form-error role="status" class="cm-admin-message"></p>
      ${item.updates.length ? `<h4>操作与进展</h4><ol class="cm-admin-history">${item.updates.map(log =>
        `<li><strong>${ACTIONS[log.action]} · ${STATES[log.state]}</strong><small>${format(log.at)} · 账号 ${log.actorId}</small>
          ${log.note ? `<p class="cm-admin-pre">${esc(log.note)}</p>` : ''}</li>`).join('')}</ol>` : ''}`);
    const edit = editor.querySelector('[data-edit]');
    if (edit) edit.onclick = () => openForm(item);
    const publish = editor.querySelector('[data-publish]');
    if (publish) publish.onclick = () => apply(publish, () => action(item, 'POST', 'publish'), openDetails);
    const remove = editor.querySelector('[data-remove]');
    if (remove) remove.onclick = () => confirmDialog({
      title: item.deletedAt ? '恢复此事件？' : '删除此事件？',
      body: item.deletedAt ? '恢复事件及其原来的发布状态。' : '事件将从状态页移除，可在回收站恢复。',
      onOk: () => apply(remove, () => action(item, item.deletedAt ? 'POST' : 'DELETE', item.deletedAt ? 'restore' : ''), openDetails),
    });
    const progress = editor.querySelector('[data-progress]');
    if (progress) progress.onsubmit = event => {
      event.preventDefault();
      apply(progress.querySelector('button'), () => action(item, 'POST', 'updates', {
        state: progress.elements.state.value, note: progress.elements.note.value,
      }), openDetails);
    };
  }

  function openForm(item) {
    show(`${header(item ? '编辑事件资料' : '新建事件草稿')}
      <form class="cm-admin-form">
        <label>事件标题<input name="title" maxlength="100" value="${esc(item?.title || '')}" required></label>
        <div class="cm-admin-form-pair">
          <label>事件类型<select name="kind" ${item ? 'disabled' : ''}><option value="incident">服务故障</option><option value="maintenance">计划维护</option></select></label>
          <label>影响程度<select name="impact">${Object.entries(IMPACTS).map(([key, label]) => `<option value="${key}">${label}</option>`).join('')}</select></label>
        </div>
        <label>受影响的服务<input name="affected" maxlength="160" value="${esc(item?.affected || '')}" placeholder="例如 Web 播放器、取链 API"></label>
        <div class="cm-admin-form-pair">
          <label>开始时间（北京时间）<input type="datetime-local" name="start" required value="${fieldDate(item?.startsAt || Date.now() / 1000)}"></label>
          <label data-end>预计结束时间（北京时间）<input type="datetime-local" name="end" value="${item?.plannedEnd ? fieldDate(item.plannedEnd) : ''}"></label>
        </div>
        <label>公开正文<textarea name="description" rows="5" maxlength="4000" required>${esc(item?.description || '')}</textarea></label>
        ${item?.publishedAt ? `<p class="cm-admin-mail-note">${icon('mail_outline')}保存通告更改后会发送更新邮件。</p>` : ''}
        <p data-form-error role="status" class="cm-admin-message"></p>
        <button type="submit" class="cm-admin-button primary">${item ? '保存修改' : '保存草稿'}</button>
      </form>`);
    const form = editor.querySelector('form');
    const { kind, impact, end } = form.elements;
    kind.value = item?.kind || 'incident';
    impact.value = item?.impact || 'degraded';
    const updateEnd = () => { end.required = kind.value === 'maintenance'; end.closest('label').hidden = !end.required; };
    kind.onchange = updateEnd;
    updateEnd();
    form.onsubmit = event => {
      event.preventDefault();
      const value = name => form.elements[name].value;
      const fields = { kind: kind.value, impact: impact.value, title: value('title'), description: value('description'),
        affected: value('affected'), startsAt: parseDate(value('start')), plannedEnd: end.required ? parseDate(end.value) : null };
      apply(form.querySelector('button'), () => item ? action(item, 'PUT', '', fields) : api.adminCreateStatusEvent(fields), openDetails);
    };
  }
  return { load };
}
