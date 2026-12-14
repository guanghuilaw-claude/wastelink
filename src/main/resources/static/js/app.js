// 工作台外壳：登录检查、按企业角色生成菜单、hash 路由、通用组件
const App = (() => {
  const acc = WL.account();
  if (!WL.token() || !acc) { location.href = '/'; }
  if (acc && acc.role === 'PLATFORM_ADMIN') { location.href = '/admin.html'; }

  const T = acc ? acc.tenantType : null;
  const isCarrier = T === 'SUPPLIER' || T === 'SUPPLY_CHAIN';
  const isPlant = T === 'INCINERATOR';
  const isManager = acc && (acc.role === 'OWNER' || acc.role === 'SUPERVISOR');
  const isOwner = acc && acc.role === 'OWNER';

  const pages = {};
  const menu = [
    ['overview', '概览'],
    ['contracts', '合同'],
    ['tickets', '地磅单'],
    ['reports', '检测报告'],
    ['settlements', '结算'],
    ...(isCarrier ? [['fleet', '车辆司机']] : []),
    ['stats', '统计报表'],
    ...(isManager ? [['users', '账号管理']] : []),
    ['profile', '企业资料'],
  ];

  function renderShell() {
    const { esc } = WL;
    document.getElementById('who').innerHTML =
      `<b>${esc(acc.tenantName)}</b><br><span class="tag ok">${esc(acc.tenantTypeLabel)}</span>
       <span class="muted">${esc(acc.displayName)} · ${esc(acc.roleLabel)}</span>`;
    document.getElementById('nav').innerHTML = menu.map(([k, v]) => `<a href="#/${k}" data-k="${k}">${v}</a>`).join('');
    document.getElementById('logout').onclick = e => { e.preventDefault(); WL.logout(); };
  }

  function parseHash() {
    const h = location.hash.replace(/^#\/?/, '') || 'overview';
    const [path, query] = h.split('?');
    const parts = path.split('/');
    return { page: parts[0], id: parts[1], query: new URLSearchParams(query || '') };
  }

  async function route() {
    const r = parseHash();
    document.querySelectorAll('nav a').forEach(a => a.classList.toggle('on', a.dataset.k === r.page));
    const main = document.getElementById('main');
    const fn = pages[r.page];
    if (!fn) { main.innerHTML = '<div class="empty">页面不存在</div>'; return; }
    main.innerHTML = '<div class="empty">加载中…</div>';
    try { await fn(main, r); } catch (e) { if (main.innerHTML.includes('加载中')) main.innerHTML = '<div class="empty">加载失败</div>'; }
  }

  function go(hash) {
    if (location.hash === hash) route(); else location.hash = hash;
  }

  // ---------- 通用组件 ----------

  /** 弹窗表单。onSubmit 返回 true 或 Promise 成功后关闭。 */
  function modal(title, bodyHtml, onSubmit, submitText = '保存') {
    const bg = document.createElement('div');
    bg.className = 'modal-bg';
    bg.innerHTML = `<form class="modal"><h3>${WL.esc(title)}</h3>${bodyHtml}
      <div class="actions"><button type="button" class="btn ghost" data-close>取消</button>
      <button class="btn" type="submit">${WL.esc(submitText)}</button></div></form>`;
    document.body.appendChild(bg);
    const form = bg.querySelector('form');
    const close = () => bg.remove();
    bg.querySelector('[data-close]').onclick = close;
    bg.addEventListener('mousedown', e => { if (e.target === bg) close(); });
    form.addEventListener('submit', async e => {
      e.preventDefault();
      const btn = form.querySelector('button[type=submit]');
      btn.disabled = true;
      try { await onSubmit(form); close(); } catch { btn.disabled = false; }
    });
    return form;
  }

  function confirmDo(msg, fn) {
    if (window.confirm(msg)) return fn();
  }

  function statusTag(status, label) {
    const cls = { ACTIVE: 'ok', CONFIRMED: 'ok', PENDING: 'warn', TERMINATED: '', CANCELLED: '', REJECTED: 'bad' }[status] || '';
    return `<span class="tag ${cls}">${WL.esc(label || status)}</span>`;
  }

  function resultTag(r) {
    return { PRICED: '<span class="tag ok">已计价</span>', REJECTED: '<span class="tag bad">拒收</span>',
             NEGOTIATION: '<span class="tag warn">待议价</span>' }[r] || r;
  }

  /** 加载当前企业可用的合同，供下拉选择 */
  async function contractOptions(filter = {}) {
    const qs = new URLSearchParams({ size: 100, ...filter });
    const page = await WL.api('GET', '/api/contracts?' + qs);
    return page.items;
  }

  function options(items, valueKey, labelFn, selected) {
    return items.map(i => `<option value="${WL.esc(i[valueKey])}" ${String(i[valueKey]) === String(selected) ? 'selected' : ''}>${WL.esc(labelFn(i))}</option>`).join('');
  }

  window.addEventListener('hashchange', route);
  window.addEventListener('DOMContentLoaded', () => { if (acc) { renderShell(); route(); } });

  return { acc, T, isCarrier, isPlant, isManager, isOwner, pages, go, route, modal, confirmDo, statusTag, resultTag,
           tierEditor: WL.tierEditor, contractOptions, options };
})();
