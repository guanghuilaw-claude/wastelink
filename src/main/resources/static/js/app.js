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
  // 侧边栏分两组，不超过两级
  const menu = [
    ['业务', [
      ['overview', '概览'],
      ['contracts', '合同'],
      ['tickets', '地磅单'],
      ['reports', '检测报告'],
      ['settlements', '结算'],
      ['statements', '对账单'],
    ]],
    ['管理', [
      ...(isCarrier ? [['fleet', '车辆司机']] : []),
      ['stats', '统计报表'],
      ...(isManager ? [['users', '账号管理']] : []),
      ['profile', '企业资料'],
    ]],
  ];

  function renderShell() {
    const { esc } = WL;
    document.getElementById('who').innerHTML =
      `<b>${esc(acc.tenantName)}</b><span class="tag ok">${esc(acc.tenantTypeLabel)}</span><br>
       <span class="muted">${esc(acc.displayName)} · ${esc(acc.roleLabel)}</span>`;
    document.getElementById('nav').innerHTML = menu.map(([group, items]) =>
      `<div class="nav-group">${group}</div>` +
      items.map(([k, v]) => `<a href="#/${k}" data-k="${k}">${WL.icon(k)}<span>${v}</span></a>`).join('')).join('');
    const out = document.getElementById('logout');
    out.innerHTML = '退出登录';
    out.onclick = e => { e.preventDefault(); WL.logout(); };
  }

  function parseHash() {
    const h = location.hash.replace(/^#\/?/, '') || 'overview';
    const [path, query] = h.split('?');
    const parts = path.split('/');
    return { page: parts[0], id: parts[1], query: new URLSearchParams(query || '') };
  }

  async function route() {
    const r = parseHash();
    document.querySelectorAll('nav a').forEach(a => {
      const on = a.dataset.k === r.page;
      a.classList.toggle('on', on);
      if (on) a.setAttribute('aria-current', 'page'); else a.removeAttribute('aria-current');
    });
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

  const modal = WL.sheet;

  /** 危险或不可撤销的操作：先弹确认框，确认后执行 fn。 */
  async function confirmDo(title, message, confirmText, fn) {
    if (await WL.alert({ title, message, confirmText, destructive: true })) return fn();
  }

  function statusTag(status, label) {
    const cls = { ACTIVE: 'ok', CONFIRMED: 'ok', PENDING: 'warn', DISPUTED: 'bad', TERMINATED: '', CANCELLED: '', REJECTED: 'bad' }[status] || '';
    return `<span class="tag ${cls}">${WL.esc(label || status)}</span>`;
  }

  function resultTag(r) {
    return { PRICED: '<span class="tag ok">已计价</span>', REJECTED: '<span class="tag bad">拒收</span>',
             NEGOTIATION: '<span class="tag warn">待定价</span>' }[r] || r;
  }

  /** 加载当前企业可用的合同，供下拉选择 */
  async function contractOptions(filter = {}) {
    return WL.apiAll('/api/contracts?' + new URLSearchParams({ size: 100, ...filter }));
  }

  /** 绑定列表页的翻页条：页码记在地址的 p 参数里，其他筛选条件保留 */
  function bindPager(main, r) {
    WL.bindPager(main, n => {
      const q = new URLSearchParams(r.query);
      q.set('p', n);
      go('#/' + r.page + '?' + q);
    });
  }

  function options(items, valueKey, labelFn, selected) {
    return items.map(i => `<option value="${WL.esc(i[valueKey])}" ${String(i[valueKey]) === String(selected) ? 'selected' : ''}>${WL.esc(labelFn(i))}</option>`).join('');
  }

  window.addEventListener('hashchange', route);
  window.addEventListener('DOMContentLoaded', () => { if (acc) { renderShell(); route(); } });

  return { acc, T, isCarrier, isPlant, isManager, isOwner, pages, go, route, modal, confirmDo, statusTag, resultTag,
           tierEditor: WL.tierEditor, contractOptions, options, bindPager };
})();
