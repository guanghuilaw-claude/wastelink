// 通用界面组件：弹窗（sheet）、确认框（alert）、输入框、分段控件、线性图标。工作台和平台管理共用。
(() => {
  const esc = WL.esc;

  // 线性图标，统一 24 网格、1.6 描边，颜色随 currentColor / CSS 控制
  const ICONS = {
    overview: '<rect x="3.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="3.5" y="13.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="13.5" width="7" height="7" rx="1.5"/>',
    contracts: '<path d="M7 3.5h7l4 4v13H7a1.5 1.5 0 0 1-1.5-1.5V5A1.5 1.5 0 0 1 7 3.5z"/><path d="M14 3.5v4h4M9 12h6M9 15.5h6"/>',
    tickets: '<path d="M4 18.5h16"/><path d="M6 18.5v-4h12v4"/><path d="M8.5 14.5V9.5h7v5"/><path d="M12 9.5V6"/>',
    reports: '<path d="M9.5 3.5h5M10.5 3.5v6l-5 8.2A1.8 1.8 0 0 0 7 20.5h10a1.8 1.8 0 0 0 1.5-2.8l-5-8.2v-6"/><path d="M7.5 15h9"/>',
    settlements: '<rect x="3.5" y="5.5" width="17" height="13" rx="2"/><path d="M3.5 10h17M7.5 14.5h4"/>',
    fleet: '<path d="M2.5 15.5V7.5h11v8M13.5 10.5h4l3 3v2h-7"/><circle cx="7" cy="17" r="1.8"/><circle cx="17" cy="17" r="1.8"/>',
    stats: '<path d="M4 20V4M4 20h16"/><path d="M8 16v-4M12 16V8M16 16v-6"/>',
    users: '<circle cx="9" cy="8.5" r="3.5"/><path d="M2.5 19.5c.8-3.3 3.4-5 6.5-5s5.7 1.7 6.5 5"/><path d="M15.5 5.2a3.5 3.5 0 0 1 0 6.6M18 14.8c1.8.7 3 2.3 3.5 4.7"/>',
    profile: '<path d="M4 20.5V7l8-3.5L20 7v13.5"/><path d="M9 20.5v-5h6v5M8.5 10h1M14.5 10h1"/>',
    review: '<path d="M9 3.5h6l1 2h2.5a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-13a1 1 0 0 1-1-1v-13a1 1 0 0 1 1-1H8z"/><path d="M8.5 13l2.5 2.5 4.5-5"/>',
    tenants: '<path d="M4 20.5V7l8-3.5L20 7v13.5"/><path d="M9 20.5v-5h6v5M8.5 10h1M14.5 10h1"/>',
    price: '<path d="M3.5 12.2V4.5a1 1 0 0 1 1-1h7.7l8.3 8.3a1.5 1.5 0 0 1 0 2.1l-6.6 6.6a1.5 1.5 0 0 1-2.1 0z"/><circle cx="8" cy="8" r="1.5"/>',
    ai: '<path d="M12 3.5l1.9 4.6 4.6 1.9-4.6 1.9L12 16.5l-1.9-4.6L5.5 10l4.6-1.9z"/><path d="M18.5 15.5l.8 1.9 1.9.8-1.9.8-.8 1.9-.8-1.9-1.9-.8 1.9-.8z"/>',
    statements: '<path d="M6.5 3.5h11a1 1 0 0 1 1 1v16l-2.5-1.5-2.5 1.5-2.5-1.5-2.5 1.5-2.5-1.5V4.5a1 1 0 0 1 1-1z"/><path d="M9 8.5h6M9 12h6M9 15.5h3"/>',
    logout: '<path d="M14 4.5H6.5a1.5 1.5 0 0 0-1.5 1.5v12a1.5 1.5 0 0 0 1.5 1.5H14M10 12h10M17 8.5l3.5 3.5-3.5 3.5"/>',
  };
  WL.icon = name => `<svg viewBox="0 0 24 24" aria-hidden="true">${ICONS[name] || ''}</svg>`;

  function mount(html, cls) {
    const bg = document.createElement('div');
    bg.className = 'modal-bg';
    bg.innerHTML = html;
    document.body.appendChild(bg);
    const box = bg.firstElementChild;
    box.classList.add(...cls.split(' '));
    box.setAttribute('role', cls.includes('alert') ? 'alertdialog' : 'dialog');
    box.setAttribute('aria-modal', 'true');
    const prevFocus = document.activeElement;
    let closed = false;
    const close = () => {
      if (closed) return;
      closed = true;
      document.removeEventListener('keydown', onKey);
      bg.remove();
      if (prevFocus && prevFocus.focus) prevFocus.focus();
    };
    // 多层弹窗时 Esc 只关最上面一层
    const onKey = e => {
      if (e.key === 'Escape' && bg === [...document.querySelectorAll('.modal-bg')].pop()) {
        e.preventDefault();
        bg.dispatchEvent(new Event('cancel'));
      }
    };
    document.addEventListener('keydown', onKey);
    bg.addEventListener('mousedown', e => { if (e.target === bg) bg.dispatchEvent(new Event('cancel')); });
    return { bg, box, close };
  }

  /** 弹窗表单：取消在左、主操作在右；Esc 或点空白处关闭。onSubmit 抛错时保持打开。 */
  WL.sheet = function (title, bodyHtml, onSubmit, submitText = '保存') {
    const { bg, box, close } = mount(`<form><h3>${esc(title)}</h3>${bodyHtml}
      <div class="actions"><button type="button" class="btn ghost" data-close>取消</button>
      <button class="btn" type="submit">${esc(submitText)}</button></div></form>`, 'modal');
    bg.addEventListener('cancel', close);
    box.querySelector('[data-close]').onclick = close;
    box.addEventListener('submit', async e => {
      e.preventDefault();
      const btn = box.querySelector('button[type=submit]');
      btn.disabled = true;
      try { await onSubmit(box); close(); } catch { btn.disabled = false; }
    });
    const first = box.querySelector('input:not([type=hidden]):not(:disabled), select, textarea');
    (first || box.querySelector('button[type=submit]')).focus();
    return box;
  };

  /** 确认框。destructive 时确认按钮为红色，默认焦点在“取消”上。返回 Promise<boolean>。 */
  WL.alert = function ({ title, message = '', confirmText = '确定', cancelText = '取消', destructive = false }) {
    return new Promise(resolve => {
      const { bg, box, close } = mount(`<div><h3>${esc(title)}</h3>${message ? `<p>${esc(message)}</p>` : ''}
        <div class="actions"><button type="button" class="btn ghost" data-no>${esc(cancelText)}</button>
        <button type="button" class="btn ${destructive ? 'danger solid' : ''}" data-yes>${esc(confirmText)}</button></div></div>`, 'modal alert');
      const done = v => { close(); resolve(v); };
      bg.addEventListener('cancel', () => done(false));
      box.querySelector('[data-no]').onclick = () => done(false);
      box.querySelector('[data-yes]').onclick = () => done(true);
      box.querySelector(destructive ? '[data-no]' : '[data-yes]').focus();
    });
  };

  /** 单行输入框，返回输入内容；取消返回 null。 */
  WL.ask = function (title, label, { required = false, confirmText = '确定' } = {}) {
    return new Promise(resolve => {
      let value = null;
      const box = WL.sheet(title, `<label><span>${esc(label)}</span><textarea name="v" rows="3" ${required ? 'required' : ''}></textarea></label>`,
        async form => { value = form.v.value.trim(); }, confirmText);
      box.classList.add('narrow');
      box.style.maxWidth = '440px';
      const obs = new MutationObserver(() => { if (!document.body.contains(box)) { obs.disconnect(); resolve(value); } });
      obs.observe(document.body, { childList: true });
    });
  };

  /** 分段控件。items: [[value, label], ...]。返回 HTML，配合 WL.bindSegmented 绑定。 */
  WL.segmented = function (id, items, current) {
    return `<div class="segmented" role="group" id="${esc(id)}">${items.map(([v, l]) =>
      `<button type="button" data-v="${esc(v)}" aria-pressed="${String(v) === String(current ?? '')}">${esc(l)}</button>`).join('')}</div>`;
  };
  WL.bindSegmented = function (root, id, onChange) {
    root.querySelectorAll(`#${id} button`).forEach(b => b.onclick = () => onChange(b.dataset.v));
  };

  /** 翻页条。page 是分页接口返回的 {total, page, size}；只有一页时不显示。 */
  WL.pager = function (page) {
    const pages = Math.max(1, Math.ceil(page.total / page.size));
    if (pages === 1 && page.page === 0) return '';
    const prev = Math.min(page.page - 1, pages - 1);
    return `<nav class="pager" aria-label="翻页">
      <button type="button" class="btn sm ghost" data-page="${prev}" ${page.page <= 0 ? 'disabled' : ''}>上一页</button>
      <span>第 ${page.page + 1} / ${pages} 页 · 共 ${page.total} 条</span>
      <button type="button" class="btn sm ghost" data-page="${page.page + 1}" ${page.page + 1 >= pages ? 'disabled' : ''}>下一页</button></nav>`;
  };
  WL.bindPager = function (root, onPage) {
    root.querySelectorAll('.pager [data-page]').forEach(b => b.onclick = () => onPage(+b.dataset.page));
  };
})();
