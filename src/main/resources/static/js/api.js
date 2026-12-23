// 请求封装：自动带 token，统一处理错误
const WL = (() => {
  const TOKEN = 'wl_token', ACCOUNT = 'wl_account';

  function token() { return localStorage.getItem(TOKEN); }
  function account() { try { return JSON.parse(localStorage.getItem(ACCOUNT)); } catch { return null; } }
  function saveLogin(data) {
    localStorage.setItem(TOKEN, data.token);
    localStorage.setItem(ACCOUNT, JSON.stringify(data.account));
  }
  function logout() {
    localStorage.removeItem(TOKEN);
    localStorage.removeItem(ACCOUNT);
    location.href = '/';
  }

  async function api(method, url, body, opts = {}) {
    const headers = {};
    const t = token();
    if (t) headers.Authorization = 'Bearer ' + t;
    let payload;
    if (body instanceof FormData) payload = body;
    else if (body !== undefined && body !== null) {
      headers['Content-Type'] = 'application/json';
      payload = JSON.stringify(body);
    }
    const res = await fetch(url, { method, headers, body: payload });
    if (res.status === 401 && !opts.noRedirect) {
      toast('登录已失效，请重新登录', true);
      setTimeout(logout, 800);
      throw new Error('未登录');
    }
    let json = null;
    try { json = await res.json(); } catch { /* 非 JSON 响应 */ }
    if (!res.ok || !json || json.code !== 0) {
      const msg = (json && json.message) || ('请求失败（' + res.status + '）');
      toast(msg, true);
      throw new Error(msg);
    }
    return json.data;
  }

  /** 取出分页接口的全部记录：下拉选项、待办清单这些地方不能只看第一页 */
  async function apiAll(url) {
    const items = [];
    for (let page = 0; ; page++) {
      const r = await api('GET', url + (url.includes('?') ? '&' : '?') + 'page=' + page);
      items.push(...r.items);
      if (!r.items.length || items.length >= r.total) return items;
    }
  }

  /** 下载需要登录的文件（如 PDF）：带 token 取回后另存 */
  async function download(url, filename) {
    const res = await fetch(url, { headers: { Authorization: 'Bearer ' + token() } });
    if (!res.ok) {
      let msg = '下载失败（' + res.status + '）';
      try { msg = (await res.json()).message || msg; } catch { /* 非 JSON */ }
      toast(msg, true);
      throw new Error(msg);
    }
    const blob = await res.blob();
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(a.href), 10000);
  }

  let toastTimer;
  function toast(msg, isErr) {
    let el = document.getElementById('toast');
    if (!el) { el = document.createElement('div'); el.id = 'toast'; document.body.appendChild(el); }
    el.textContent = msg;
    el.className = isErr ? 'err' : '';
    el.style.display = 'block';
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { el.style.display = 'none'; }, isErr ? 4000 : 2000);
  }

  function esc(v) {
    if (v === null || v === undefined) return '';
    return String(v).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  }
  function money(v) { return v === null || v === undefined ? '—' : Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }); }
  function ton(v) { return v === null || v === undefined ? '—' : Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 3, maximumFractionDigits: 3 }); }
  // yyyy-MM-dd HH:mm（北京时间），月、日补零：修改磅单时要原样填进时间输入框
  function dt(v) { return v ? new Date(new Date(v).getTime() + 8 * 3600e3).toISOString().slice(0, 16).replace('T', ' ') : ''; }
  function formData(form) {
    const o = {};
    new FormData(form).forEach((v, k) => { o[k] = typeof v === 'string' ? v.trim() : v; });
    return o;
  }
  function today(offsetDays = 0) {
    const d = new Date(Date.now() + 8 * 3600e3 + offsetDays * 86400e3);
    return d.toISOString().slice(0, 10);
  }
  function monthStart() { return today().slice(0, 8) + '01'; }

  function landingFor(acc) { return acc && acc.role === 'PLATFORM_ADMIN' ? '/admin.html' : '/app.html'; }

  return { api, apiAll, download, token, account, saveLogin, logout, toast, esc, money, ton, dt, formData, today, monthStart, landingFor };
})();
