import { api } from '../api.js';
import { esc } from '../ui.js';

const ROLE = { user: '普通用户', admin: '管理员', super: '超级管理员', owner: '站长' };
const display = value => value == null ? '角色默认' : value === true ? '允许' : value === false ? '限制' : (ROLE[value] || value);
const date = new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });

export function adminAccessPane(root) {
  let search = '', offset = 0, sequence = 0, selection = 0;
  const limit = 20;
  root.innerHTML = `
    <div class="cm-admin-section-head"><div><h2>账号权限</h2><p>为管理员配置管理操作，为账号配置功能访问。设置在下一次请求生效。</p></div></div>
    <div class="cm-admin-policy">
      <div>
        <form class="cm-admin-toolbar"><input aria-label="搜索目标账号" name="query" placeholder="昵称、用户名、邮箱或手机号"><button type="submit" class="cm-admin-button">搜索</button></form>
        <p data-status role="status" class="cm-admin-message"></p><div class="cm-admin-records" data-accounts></div>
        <div data-pager class="cm-admin-actions"></div>
      </div>
      <section class="cm-admin-editor policy" aria-label="权限详情" data-policy><p class="cm-admin-message">选择一个账号查看权限。</p></section>
    </div>`;
  const message = root.querySelector('[data-status]');
  const list = root.querySelector('[data-accounts]');
  const pager = root.querySelector('[data-pager]');
  const pane = root.querySelector('[data-policy]');
  const form = root.querySelector('form');
  form.onsubmit = event => {
    event.preventDefault();
    search = form.elements.query.value.trim();
    offset = 0;
    load();
  };

  async function load() {
    const request = ++sequence;
    message.textContent = '正在搜索账号…';
    try {
      const data = await api.adminUsers(search, offset, limit);
      if (request !== sequence) return;
      list.innerHTML = data.users.map(user => {
        const role = user.is_owner ? 'owner' : user.is_super ? 'super' : user.is_admin ? 'admin' : 'user';
        return `<button type="button" class="cm-admin-record" data-user="${user.id}" ${user.is_owner || user.is_super ? 'disabled' : ''}>
          <span><strong>${esc(user.nickname || user.username)}</strong><small>@${esc(user.username)} · #${user.id}</small></span>
          <span class="cm-admin-tag">${ROLE[role]}</span>
        </button>`;
      }).join('');
      message.textContent = data.users.length ? '' : '没有匹配的账号。';
      pager.innerHTML = `${offset > 0 ? '<button type="button" class="cm-admin-button" data-page="-1">上一页</button>' : ''}
        ${offset + limit < data.total ? '<button type="button" class="cm-admin-button" data-page="1">下一页</button>' : ''}`;
    } catch (error) { if (request === sequence) message.textContent = error.message; }
  }
  pager.onclick = event => {
    const button = event.target.closest('[data-page]');
    if (button) { offset = Math.max(0, offset + Number(button.dataset.page) * limit); load(); }
  };
  list.onclick = event => {
    const row = event.target.closest('[data-user]');
    if (row && !row.disabled) {
      list.querySelector('[aria-current]')?.removeAttribute('aria-current');
      row.setAttribute('aria-current', 'true');
      open(row.dataset.user);
    }
  };
  async function open(id) {
    const request = ++selection;
    pane.innerHTML = '<p class="cm-admin-message" role="status">正在读取权限…</p>';
    try {
      const data = await api.adminAccountPermissions(id);
      if (request === selection) { render(data); pane.querySelector("h3").focus(); }
    } catch (error) {
      if (request === selection) pane.querySelector('p').textContent = error.message;
    }
  }

  function render(data) {
    const groups = new Map();
    for (const item of data.permissions) {
      if (!groups.has(item.group)) groups.set(item.group, []);
      groups.get(item.group).push(item);
    }
    const labels = new Map(data.permissions.map(item => [item.key, item.label]));
    pane.innerHTML = `
      <div class="cm-admin-section-head">
        <div><h3 tabindex="-1">${esc(data.user.nickname || data.user.username)}</h3><p>@${esc(data.user.username)} · ${ROLE[data.user.role]}</p></div>
        <button type="button" class="cm-admin-button" data-reload>重新加载</button>
      </div>
      <form class="cm-admin-form">
        ${Array.from(groups, ([group, items]) => `<fieldset class="cm-admin-permissions"><legend>${esc(group)}</legend>
          ${items.map(item => `<label><span>${esc(item.label)}</span>
            <select name="${item.key}">
              <option value="" ${item.override == null ? 'selected' : ''}>默认（${display(item.default)}）</option>
              <option value="yes" ${item.override === true ? 'selected' : ''}>允许</option>
              <option value="no" ${item.override === false ? 'selected' : ''}>限制</option>
            </select></label>`).join('')}</fieldset>`).join('')}
        <div class="cm-admin-actions"><button type="submit" class="cm-admin-button primary" disabled>保存权限</button><p class="cm-admin-message" role="status"></p></div>
      </form>
      <details><summary>最近权限变更</summary>
        ${data.history.length ? `<ol class="cm-admin-history">${data.history.map(log => `<li><small>${date.format(log.at * 1000)} · 账号 ${log.actorId}</small>
          ${Object.entries(log.changes).map(([key, change]) => `<div>${esc(labels.get(key) || (key === 'role' ? '账号角色' : key))} · ${esc(display(change.from))} → ${esc(display(change.to))}</div>`).join('')}
        </li>`).join('')}</ol>` : '<p class="cm-admin-message">暂无变更记录。</p>'}
      </details>`;
    pane.querySelector('[data-reload]').onclick = () => open(data.user.id);
    const changeForm = pane.querySelector('form');
    const save = changeForm.querySelector('button');
    const result = changeForm.querySelector('[role="status"]');
    const delta = () => {
      const changes = {};
      for (const item of data.permissions) {
        const value = changeForm.elements[item.key].value;
        const next = value ? value === 'yes' : null;
        if (next !== item.override) changes[item.key] = next;
      }
      return changes;
    };
    let saving = false;
    changeForm.onchange = () => { save.disabled = saving || !Object.keys(delta()).length; };
    changeForm.onsubmit = async event => {
      event.preventDefault();
      if (saving) return;
      const overrides = delta();
      if (!Object.keys(overrides).length) return;
      saving = save.disabled = true;
      result.textContent = '正在保存…';
      try {
        const response = await api.adminSetAccountPermissions(data.user.id, { revision: data.revision, overrides });
        if (changeForm.isConnected) {
          render(response);
          pane.querySelector('form [role="status"]').textContent = '权限已保存。';
        }
      } catch (error) {
        result.textContent = error.message;
      } finally { saving = false; save.disabled = false; }
    };
  }
  return { load, open };
}
