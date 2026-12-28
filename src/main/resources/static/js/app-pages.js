// 工作台各页面
(() => {
  const { api, esc, money, ton, dt, formData, toast, today, monthStart } = WL;
  const P = App.pages;

  // ================= 概览 =================
  P.overview = async main => {
    const reviewsReports = App.isPlant && App.isManager;
    const [o, contracts, settlements, todoR] = await Promise.all([
      api('GET', `/api/stats/overview?from=${monthStart()}&to=${today()}`),
      WL.apiAll('/api/contracts?status=PENDING&size=100'),
      WL.apiAll('/api/settlements?status=PENDING&size=100'),
      reviewsReports ? api('GET', '/api/quality-reports/pending') : [],
    ]);
    const todoC = contracts.filter(c => c.awaitingMyConfirmation);
    const todoS = settlements.filter(s => s.awaitingMyConfirmation);
    const metrics = [
      ['fleet', '过磅车次', o.ticketCount, '车'],
      ['tickets', '过磅净重', ton(o.netWeight), '吨'],
      ['statements', '未结算', o.unsettledTicketCount, '车'],
      ['settlements', '应收', money(o.receivable), '元'],
      ['settlements', '应付', money(o.payable), '元'],
    ];
    const links = [['contracts', '合同管理'], ['tickets', '地磅单'], ['reports', '检测报告'], ['settlements', '结算管理']];
    const task = (path, label, rows, table, all = path) => `
      <section class="wl-task">
        <header>${WL.icon(path)}待确认${label}<b>${rows.length}</b><a href="#/${all}">查看全部 ›</a></header>
        ${rows.length ? `<div class="wl-scroll">${table}</div>` :
          `<div class="wl-clear"><span>✓</span>暂无待确认的${label}</div>`}
      </section>`;
    // [卡片, 条数]：有待办的排前面
    const todos = [
      [task('contracts','合同',todoC, `<table>${todoC.map(c => `<tr class="click" data-h="#/contracts/${c.id}"><td>${esc(c.contractNo)}</td><td class="wrap">${esc(c.name)}</td><td class="wrap">${esc(c.sellerName)} → ${esc(c.buyerName)}</td></tr>`).join('')}</table>`), todoC.length],
      ...(reviewsReports ? [[task('reports','检测报告',todoR, `<table>${todoR.map(x => `<tr class="click" data-h="#/reports?contractId=${x.contractId}"><td>${esc(x.reportNo)}</td><td class="wrap">${esc(x.contractName)}</td><td>${esc(x.calorificValue)} 大卡 · 含水 ${esc(x.moisture)}%</td><td class="num">${x.ticketCount} 车</td></tr>`).join('')}</table>`,
        todoR.length ? 'reports?contractId=' + todoR[0].contractId : 'reports'), todoR.length]] : []),
      [task('settlements','结算单',todoS, `<table>${todoS.map(s => `<tr class="click" data-h="#/settlements/${s.id}"><td>${esc(s.settlementNo)}</td><td class="wrap">${esc(s.contractName)}</td><td>${s.periodStart} 至 ${s.periodEnd}</td><td class="num">${money(s.totalAmount)} 元</td></tr>`).join('')}</table>`), todoS.length],
    ];
    main.innerHTML = `
      <div class="wl-home">
        <header class="wl-title"><h2>工作台</h2><span>${today().replace('-', '年').replace('-', '月')}日　${new Date().toLocaleDateString('zh-CN', {weekday:'long'})}</span></header>
        <section class="wl-banner">
          <h2>你好，${esc(App.acc.displayName)}</h2>
          <p>${esc(App.acc.tenantName)}</p>
          <a href="#/stats">查看统计报表　→</a>
        </section>
        <div class="wl-title"><h3>本月概览</h3><span>${monthStart()} 至 ${today()}</span></div>
        <div class="wl-metrics">${metrics.map(([icon,label,value,unit]) => `
          <section><div>${WL.icon(icon)}${label}</div><strong>${value}</strong> ${unit}</section>`).join('')}</div>
        <h3>快捷入口</h3>
        <div class="wl-links">${links.map(([path,name]) => `
          <a href="#/${path}">${WL.icon(path)}${name}<span>↗</span></a>`).join('')}</div>
        <h3>我的待办</h3>
        <div class="wl-tasks">${[...todos].sort((a, b) => !a[1] - !b[1]).map(t => t[0]).join('')}
        </div>
      </div>`;
    bindRowLinks(main);
  };

  function bindRowLinks(root) {
    root.querySelectorAll('tr[data-h]').forEach(tr => tr.onclick = () => App.go(tr.dataset.h));
  }

  // ================= 合同 =================
  P.contracts = async (main, r) => {
    if (r.id === 'new') return contractNew(main);
    if (r.id) return contractDetail(main, r.id);
    const q = r.query;
    const page = await api('GET', '/api/contracts?' + new URLSearchParams({
      status: q.get('status') || '', type: q.get('type') || '', keyword: q.get('keyword') || '', size: 100, page: q.get('p') || 0 }));
    main.innerHTML = `
      <div class="page-head"><h2>合同</h2>${App.isManager ? '<a class="btn" href="#/contracts/new">新建合同</a>' : ''}</div>
      <form class="filters" id="flt">
        ${WL.segmented('seg', [['', '全部'], ['PENDING', '待确认'], ['ACTIVE', '生效中'], ['TERMINATED', '已终止']], q.get('status'))}
        <input type="hidden" name="status">
        <select name="type"><option value="">全部类型</option><option value="PURCHASE">收购合同</option><option value="SUPPLY">供货合同</option></select>
        <input name="keyword" placeholder="合同名称或编号">
        <button class="btn ghost">查询</button>
      </form>
      ${page.items.length ? `<div class="table-wrap"><table>
        <thead><tr><th>合同编号</th><th>名称</th><th>类型</th><th>卖方 → 买方</th><th>固废品类</th><th>有效期</th><th>状态</th></tr></thead>
        <tbody>${page.items.map(c => `<tr class="click" data-h="#/contracts/${c.id}">
          <td>${esc(c.contractNo)}</td><td class="wrap">${esc(c.name)}</td><td>${c.type === 'SUPPLY' ? '供货' : '收购'}</td>
          <td class="wrap">${esc(c.sellerName)} → ${esc(c.buyerName)}</td><td>${esc(c.wasteType)}</td>
          <td>${c.startDate} 至 ${c.endDate}</td>
          <td>${App.statusTag(c.status, c.statusLabel)} ${c.awaitingMyConfirmation ? '<span class="tag warn">待我确认</span>' : ''}</td></tr>`).join('')}
        </tbody></table></div>` : `<div class="card empty">没有符合条件的合同${App.isManager ? '<br><a href="#/contracts/new">新建一份合同</a>' : ''}</div>`}
      ${WL.pager(page)}`;
    const f = main.querySelector('#flt');
    WL.bindSegmented(main, 'seg', v => { f.status.value = v; f.requestSubmit(); });
    ['status', 'type', 'keyword'].forEach(k => f[k].value = q.get(k) || '');
    f.onsubmit = e => { e.preventDefault(); App.go('#/contracts?' + new URLSearchParams(formData(f))); };
    bindRowLinks(main);
    App.bindPager(main, r);
  };

  const COUNTERPARTY_TYPES = { SUPPLIER: ['SUPPLY_CHAIN', 'INCINERATOR'], SUPPLY_CHAIN: ['SUPPLIER', 'SUPPLY_CHAIN', 'INCINERATOR'], INCINERATOR: ['SUPPLY_CHAIN', 'SUPPLIER'] };

  const numOrNull = v => (v === '' || v == null ? null : +v);

  async function contractNew(main) {
    const types = COUNTERPARTY_TYPES[App.T];
    const lists = await Promise.all(types.map(t => api('GET', '/api/tenants/directory?type=' + t)));
    const parties = lists.flat().filter(p => p.id !== App.acc.tenantId);
    const tpl = await api('GET', '/api/pricing/default-template');
    main.innerHTML = `
      <div class="page-head"><h2>新建合同</h2><a href="#/contracts">返回列表</a></div>
      <form class="card" id="f">
        <div class="grid">
          <label><span>合同对方 *</span><select name="counterpartyTenantId" required><option value="">请选择</option>
            ${parties.map(p => `<option value="${p.id}" data-type="${p.type}">${esc(p.name)}（${esc(p.typeLabel)}）</option>`).join('')}</select></label>
          <label id="side" hidden><span>本企业是 *</span><select name="mySide" disabled required><option value="">请选择</option>
            <option value="BUYER">买料方（向对方买）</option><option value="SELLER">卖料方（卖给对方）</option></select></label>
          <label><span>合同名称 *</span><input name="name" required maxlength="200"></label>
          <label><span>固废品类 *</span><input name="wasteType" required maxlength="100" value="造纸污泥"></label>
          <label><span>开始日期 *</span><input type="date" name="startDate" required value="${today()}"></label>
          <label><span>结束日期 *</span><input type="date" name="endDate" required value="${today(365)}"></label>
          <label><span>合格单价（元/吨） *</span><input type="number" name="qualifiedPrice" min="0" step="0.01" required placeholder="未抽检车次按此计价"></label>
        </div>
        <label><span>备注</span><textarea name="remark" rows="2" maxlength="1000"></textarea></label>
        <h3 style="margin-top:8px">价格与含水率规则</h3>
        <p class="hint" id="tplHint"></p>
        <div id="tiers"></div>
        <p style="margin-top:16px"><button class="btn">提交，等待对方确认</button></p>
      </form>`;
    const f = main.querySelector('#f');
    let editor;
    const blankPrices = rules => ({ ...rules, tiers: rules.tiers.map(t => ({ ...t, unitPrice: null })) });
    function loadTpl() {
      const opt = f.counterpartyTenantId.selectedOptions[0];
      const t = opt && opt.dataset.type;
      const purchase = !!t && !App.isPlant && t !== 'INCINERATOR';
      // 两家都是供应链服务企业时，企业类型定不了买卖方向，要选
      const bothChain = App.T === 'SUPPLY_CHAIN' && t === 'SUPPLY_CHAIN';
      main.querySelector('#side').hidden = f.mySide.disabled = !bothChain;
      main.querySelector('#tplHint').textContent = purchase
        ? '收购价暂不设平台默认值，请与对方商定后填写各档单价。'
        : '已带入平台默认供货价，可按双方约定修改。';
      editor = App.tierEditor(purchase ? blankPrices(tpl) : tpl, true);
      const box = main.querySelector('#tiers');
      box.innerHTML = '';
      box.appendChild(editor.el);
    }
    f.counterpartyTenantId.onchange = loadTpl;
    loadTpl();
    f.onsubmit = async e => {
      e.preventDefault();
      const v = formData(f);
      const c = await api('POST', '/api/contracts', { ...v, counterpartyTenantId: +v.counterpartyTenantId,
        qualifiedPrice: numOrNull(v.qualifiedPrice), rules: editor.read() });
      toast('合同已提交，等待对方确认');
      App.go('#/contracts/' + c.id);
    };
  }

  async function contractDetail(main, id) {
    const c = await api('GET', '/api/contracts/' + id);
    const editable = c.status === 'PENDING' && App.isManager;
    const rules = { tiers: c.tiers, moistureThreshold: c.moistureThreshold, moistureDeductionRate: c.moistureDeductionRate,
                    moistureRejectThreshold: c.moistureRejectThreshold };
    main.innerHTML = `
      <div class="page-head"><h2>${esc(c.name)}</h2><a href="#/contracts">返回列表</a></div>
      <div class="card">
        <div class="row between"><div>${App.statusTag(c.status, c.statusLabel)} <span class="muted">${esc(c.contractNo)} · ${esc(c.typeLabel)}</span></div>
          <div>
            ${c.awaitingMyConfirmation && App.isManager ? '<button class="btn" id="confirm">确认合同</button>' : ''}
            ${c.status !== 'TERMINATED' && App.isOwner ? '<button class="btn danger" id="terminate">终止合同</button>' : ''}
          </div></div>
        <dl class="kv" style="margin-top:16px">
          <dt>卖方</dt><dd>${esc(c.seller.name)}（${esc(c.seller.typeLabel)}） ${c.seller.confirmed ? '<span class="tag ok">已确认</span>' : '<span class="tag warn">未确认</span>'}</dd>
          <dt>买方</dt><dd>${esc(c.buyer.name)}（${esc(c.buyer.typeLabel)}） ${c.buyer.confirmed ? '<span class="tag ok">已确认</span>' : '<span class="tag warn">未确认</span>'}</dd>
          <dt>固废品类</dt><dd>${esc(c.wasteType)}</dd>
          <dt>有效期</dt><dd>${c.startDate} 至 ${c.endDate}</dd>
          <dt>备注</dt><dd>${esc(c.remark) || '—'}</dd>
        </dl>
      </div>
      <form class="card" id="rulesForm"><h3>价格与含水率规则</h3>
        ${editable ? '<p class="hint">合同待确认期间双方都可以修改；修改后需要对方重新确认。</p>' : ''}
        <div id="tiers"></div>
        <p style="margin-top:12px">${editable
          ? `<label style="max-width:320px"><span>合格单价（元/吨） *</span><input type="number" name="qualifiedPrice" min="0" step="0.01" required value="${esc(c.qualifiedPrice ?? '')}" placeholder="未抽检车次按此计价"></label>`
          : `<span class="muted">合格单价：</span>${c.qualifiedPrice == null ? '未填写（早先签的合同，未抽检车次结算时人工定价）' : WL.money(c.qualifiedPrice) + ' 元/吨'}`}
          <span class="muted small" style="display:block">检测为抽检：没有检测报告（或报告被退回）的车次视为合格，按合格单价计价，不拒收、不扣含水率。</span></p>
        ${editable ? '<p style="margin-top:12px"><button class="btn">保存修改</button></p>' : ''}
      </form>
      ${App.T === 'SUPPLY_CHAIN' && c.mySide === 'SELLER' ? `<div class="card"><div class="row between"><h3>默认上游合同</h3>
        ${App.isManager && c.status !== 'TERMINATED' ? '<button class="btn sm ghost" id="upstream">设置</button>' : ''}</div>
        <p>${upstreamText(c.defaultUpstream)}</p>
        <p class="muted small">卖给${esc(c.buyer.name)}的料是向谁买的。设置后，新到的车次自动关联到这份收购合同；已有车次不变。对方看不到这项设置。</p>
      </div>` : ''}
      <div class="card"><div class="row between"><h3>车辆与司机</h3>
        ${App.isCarrier && c.status !== 'TERMINATED' ? '<button class="btn sm ghost" id="fleet">设置本企业车辆司机</button>' : ''}</div>
        <p><span class="muted">车辆：</span>${c.vehicles.map(v => esc(v.label)).join('、') || '—'}</p>
        <p><span class="muted">司机：</span>${c.drivers.map(d => esc(d.label)).join('、') || '—'}</p>
      </div>
      <div class="card"><div class="row between"><h3>本企业经办人</h3>
        ${App.isOwner ? '<button class="btn sm ghost" id="members">分配经办人</button>' : ''}</div>
        <p>${c.assignees.map(esc).join('、') || '<span class="muted">未分配</span>'}</p>
        <p class="muted small">负责人能看本企业全部合同；主管、操作员只能看到分配给自己的合同，以及合同下的磅单、检测报告和结算单。</p>
      </div>`;
    const editor = App.tierEditor(rules, editable);
    main.querySelector('#tiers').appendChild(editor.el);
    if (editable) {
      main.querySelector('#rulesForm').onsubmit = async e => {
        e.preventDefault();
        await api('PUT', '/api/contracts/' + id, { name: c.name, wasteType: c.wasteType, startDate: c.startDate,
          endDate: c.endDate, remark: c.remark, rules: editor.read(),
          qualifiedPrice: numOrNull(e.target.qualifiedPrice.value) });
        toast('已保存，等待对方确认');
        App.route();
      };
    }
    const btn = s => main.querySelector(s);
    if (btn('#confirm')) btn('#confirm').onclick = async () => {
      // 带上页面上看到的条款版本；对方改过则会被拒绝，刷新后重新核对
      try { await api('POST', `/api/contracts/${id}/confirm?termsVersion=${c.termsVersion}`); toast('已确认'); } catch { /* 已提示 */ }
      App.route();
    };
    if (btn('#terminate')) btn('#terminate').onclick = () => App.confirmDo('终止这份合同？', '终止后不能再录入新的地磅单，已有数据仍可查看和结算。', '终止合同', async () => {
      await api('POST', `/api/contracts/${id}/terminate`); toast('合同已终止'); App.route();
    });
    if (btn('#fleet')) btn('#fleet').onclick = () => fleetDialog(c);
    if (btn('#upstream')) btn('#upstream').onclick = () => upstreamDialog(c);
    if (btn('#members')) btn('#members').onclick = async () => {
      const ms = await api('GET', `/api/contracts/${id}/members`);
      App.modal('分配本企业经办人', ms.length
        ? `<div class="check-list">${ms.map(m => `<label><input type="checkbox" name="u" value="${m.userId}" ${m.assigned ? 'checked' : ''}> ${esc(m.displayName)}（${esc(m.username)} · ${esc(m.roleLabel)}）</label>`).join('')}</div>
           <p class="hint">勾选的主管、操作员可以看到并处理这份合同；取消勾选后立即看不到。</p>`
        : '<p class="muted">本企业还没有主管或操作员账号，可以在“账号管理”里添加。</p>',
        async form => {
          const userIds = [...form.querySelectorAll('input[name=u]:checked')].map(i => +i.value);
          await api('PUT', `/api/contracts/${id}/members`, { userIds });
          toast('已保存'); App.route();
        }, '保存');
    };
  }

  const upstreamText = u => !u ? '<span class="muted">未设置，车次需逐张关联</span>'
    : u.contractNo ? `${esc(u.contractNo)} ${esc(u.name)}（${esc(u.sellerName)}）${u.statusLabel === '生效中' ? '' : `<span class="muted"> · ${esc(u.statusLabel)}，不再自动关联</span>`}`
      : '已设置 <span class="muted">（该合同没有分配给你）</span>';

  // 本企业买料、生效中的收购合同
  const buying = list => list.filter(c => c.type === 'PURCHASE' && c.mySide === 'BUYER' && c.status === 'ACTIVE');
  const buyingLabel = c => c.contractNo + ' ' + c.name + '（' + c.sellerName + '）';

  async function upstreamDialog(c) {
    const list = buying(await App.contractOptions()).filter(x => x.sellerName !== c.buyer.name);
    App.modal('设置默认上游合同', `
      <label><span>收购合同</span><select name="contractId"><option value="">不设置</option>
        ${App.options(list, 'id', buyingLabel, c.defaultUpstream && c.defaultUpstream.contractId)}</select></label>
      <p class="hint">只影响之后新到的车次。过磅日期不在收购合同有效期内的不会自动关联。</p>`,
      async form => {
        const v = form.contractId.value;
        await api('PUT', `/api/contracts/${c.id}/default-upstream`, { contractId: v ? +v : null });
        toast('已保存'); App.route();
      });
  }

  async function fleetDialog(c) {
    const [vs, ds] = await Promise.all([api('GET', '/api/fleet/vehicles'), api('GET', '/api/fleet/drivers')]);
    const vSel = new Set(c.vehicles.map(v => v.id));
    const dSel = new Set(c.drivers.map(d => d.id));
    const box = (name, items, sel, label) => items.filter(i => i.enabled).map(i =>
      `<label><input type="checkbox" name="${name}" value="${i.id}" ${sel.has(i.id) ? 'checked' : ''}> ${esc(label(i))}</label>`).join('') || '<span class="muted">暂无，请先到“车辆司机”页面登记</span>';
    App.modal('设置本企业投入该合同的车辆和司机', `
      <p class="muted small">车辆</p><div class="check-list">${box('v', vs, vSel, v => v.plateNo)}</div>
      <p class="muted small" style="margin-top:16px">司机</p><div class="check-list">${box('d', ds, dSel, d => d.name + '（' + d.employmentTypeLabel + '）')}</div>`,
      async form => {
        const pick = n => [...form.querySelectorAll(`input[name=${n}]:checked`)].map(i => +i.value);
        await api('PUT', `/api/contracts/${c.id}/fleet`, { vehicleIds: pick('v'), driverIds: pick('d') });
        toast('已保存');
        App.route();
      });
  }

  // ================= 地磅单 =================
  P.tickets = async (main, r) => {
    const q = r.query;
    const contracts = await App.contractOptions();
    const supply = contracts.filter(c => c.type === 'SUPPLY');
    const params = { contractId: q.get('contractId') || '', from: q.get('from') || monthStart(), to: q.get('to') || today(),
                     plateNo: q.get('plateNo') || '', hasReport: q.get('hasReport') || '', size: 200, page: q.get('p') || 0 };
    const page = await api('GET', '/api/tickets?' + new URLSearchParams(params));
    const activeSupply = supply.filter(c => c.status === 'ACTIVE');
    main.innerHTML = `
      <div class="page-head"><h2>地磅单</h2>
        <div>${App.isPlant ? '<button class="btn ghost" id="import">CSV 导入</button><button class="btn" id="add">录入地磅单</button>' : ''}</div></div>
      <form class="filters" id="flt">
        <select name="contractId"><option value="">全部合同</option>${App.options(contracts, 'id', c => c.contractNo + ' ' + c.name, params.contractId)}</select>
        <input type="date" name="from" value="${params.from}"><input type="date" name="to" value="${params.to}">
        <input name="plateNo" placeholder="车牌号" value="${esc(params.plateNo)}">
        <select name="hasReport"><option value="">检测报告：全部</option><option value="true">已关联</option><option value="false">未关联</option></select>
        <button class="btn ghost">查询</button>
      </form>
      <p class="hint">共 ${page.total} 张，净重合计 ${ton(page.netWeight)} 吨</p>
      ${page.items.length ? `<div class="table-wrap"><table>
        <thead><tr><th>磅单号</th><th>合同</th><th>车牌</th><th>司机</th><th class="num">毛重</th><th class="num">皮重</th><th class="num">净重（吨）</th><th>过磅时间</th><th>热值 / 含水率</th><th></th></tr></thead>
        <tbody>${page.items.map(t => `<tr>
          <td>${esc(t.ticketNo)}</td>
          <td>${esc(t.contractNo)}${App.T === 'SUPPLY_CHAIN' && t.sourceContractId ? `<span class="muted small" style="display:block">上游 ${esc(t.sourceContractNo) || '已关联'}</span>` : ''}</td><td>${esc(t.plateNo)}</td><td>${esc(t.driverName)}</td>
          <td class="num">${ton(t.grossWeight)}</td><td class="num">${ton(t.tareWeight)}</td><td class="num"><b>${ton(t.netWeight)}</b></td>
          <td>${dt(t.weighedAt)}</td>
          <td>${t.qualityReportId ? `${esc(t.calorificValue)} 大卡 / ${esc(t.moisture)}%<br><span class="tag ${t.reportStatus === '已确认' ? 'ok' : 'warn'}">${esc(t.reportStatus)}</span>` : '<span class="muted small">未抽检</span>'}</td>
          <td>${App.isPlant ? `<button class="btn sm ghost" data-edit="${t.id}">修改</button><button class="btn sm danger" data-del="${t.id}">删除</button>` : ''}
              ${App.T === 'SUPPLY_CHAIN' && t.contractId ? `<button class="btn sm ghost" data-src="${t.id}">${t.sourceContractId ? '改上游' : '关联上游'}</button>` : ''}</td>
        </tr>`).join('')}</tbody></table></div>` : '<div class="card empty">没有符合条件的地磅单</div>'}
      ${WL.pager(page)}`;
    App.bindPager(main, r);
    const f = main.querySelector('#flt');
    f.hasReport.value = params.hasReport;
    f.onsubmit = e => { e.preventDefault(); App.go('#/tickets?' + new URLSearchParams(formData(f))); };
    const byId = Object.fromEntries(page.items.map(t => [t.id, t]));
    const on = (sel, fn) => main.querySelectorAll(sel).forEach(b => b.onclick = () => fn(b));
    if (App.isPlant) {
      main.querySelector('#add').onclick = () => ticketDialog(activeSupply);
      main.querySelector('#import').onclick = () => importDialog(activeSupply);
      on('[data-edit]', b => ticketDialog(activeSupply, byId[b.dataset.edit]));
      on('[data-del]', b => App.confirmDo('删除这张地磅单？', '删除后不能恢复。', '删除', async () => { await api('DELETE', '/api/tickets/' + b.dataset.del); toast('已删除'); App.route(); }));
    }
    if (App.T === 'SUPPLY_CHAIN') {
      const purchase = buying(contracts);
      on('[data-src]', b => {
        const t = byId[b.dataset.src];
        App.modal('关联上游合同（用于与上游结算）', `
          <p class="muted">磅单 ${esc(t.ticketNo)}，净重 ${ton(t.netWeight)} 吨</p>
          <label><span>收购合同</span><select name="sourceContractId"><option value="">不关联</option>
            ${App.options(purchase, 'id', buyingLabel, t.sourceContractId)}</select></label>
          ${t.sourceContractId && !purchase.some(c => c.id === t.sourceContractId) ? `<p class="hint">现在关联的是 ${esc(t.sourceContractNo) || '一份没有分配给你的合同'}，不在可选列表里；保存会改掉它。</p>` : ''}`,
          async form => {
            const v = form.sourceContractId.value;
            await api('PUT', `/api/tickets/${t.id}/source-contract`, { sourceContractId: v ? +v : null });
            toast('已保存'); App.route();
          });
      });
    }
  };

  function ticketDialog(contracts, t) {
    if (!contracts.length) { toast('没有生效中的供货合同', true); return; }
    const local = t ? dt(t.weighedAt).replace(' ', 'T').slice(0, 16) : new Date(Date.now() + 8 * 3600e3).toISOString().slice(0, 16);
    App.modal(t ? '修改地磅单' : '录入地磅单', `
      <div class="grid">
        <label><span>供货合同 *</span><select name="contractId" required>${App.options(contracts, 'id', c => c.contractNo + ' ' + c.name + '（' + c.sellerName + '）', t && t.contractId)}</select></label>
        <label><span>磅单号 *</span><input name="ticketNo" required value="${esc(t ? t.ticketNo : '')}"></label>
        <label><span>车牌号 *</span><input name="plateNo" required value="${esc(t ? t.plateNo : '')}"></label>
        <label><span>司机</span><input name="driverName" value="${esc(t ? t.driverName : '')}"></label>
        <label><span>毛重（吨）*</span><input type="number" step="0.001" min="0" name="grossWeight" required value="${t ? t.grossWeight : ''}"></label>
        <label><span>皮重（吨）*</span><input type="number" step="0.001" min="0" name="tareWeight" required value="${t ? t.tareWeight : ''}"></label>
        <label><span>过磅时间 *</span><input type="datetime-local" name="weighedAt" required value="${local}"></label>
      </div>
      <label><span>备注</span><input name="remark" value="${esc(t ? t.remark : '')}"></label>`,
      async form => {
        const v = formData(form);
        const body = { ...v, contractId: +v.contractId, weighedAt: v.weighedAt.length === 16 ? v.weighedAt + ':00' : v.weighedAt };
        await api(t ? 'PUT' : 'POST', t ? '/api/tickets/' + t.id : '/api/tickets', body);
        toast('已保存'); App.route();
      });
  }

  function importDialog(contracts) {
    if (!contracts.length) { toast('没有生效中的供货合同', true); return; }
    App.modal('CSV 导入地磅单', `
      <label><span>供货合同 *</span><select name="contractId" required>${App.options(contracts, 'id', c => c.contractNo + ' ' + c.name + '（' + c.sellerName + '）')}</select></label>
      <label><span>CSV 文件（UTF-8）*</span><input type="file" name="file" accept=".csv,text/csv" required></label>
      <p class="muted small">首行为表头，列依次为：磅单号,车牌号,司机,毛重(吨),皮重(吨),过磅时间,备注。<br>
      过磅时间格式如 2026-12-14 08:30。任一行有错误则整批不导入。
      <a href="#" id="tplDl">下载模板</a></p>
      <div id="errs"></div>`,
      async form => {
        const fd = new FormData();
        fd.append('file', form.file.files[0]);
        const res = await api('POST', '/api/tickets/import?contractId=' + form.contractId.value, fd);
        if (res.errors.length) {
          form.querySelector('#errs').innerHTML = `<div class="note bad"><b>没有导入，请修正以下问题：</b><ul>${res.errors.map(e => `<li>${e.line ? '第 ' + e.line + ' 行：' : ''}${esc(e.message)}</li>`).join('')}</ul></div>`;
          throw new Error('导入有错误');
        }
        toast(`已导入 ${res.imported} 张地磅单`); App.route();
      }, '导入');
    document.getElementById('tplDl').onclick = e => {
      e.preventDefault();
      const blob = new Blob(['﻿磅单号,车牌号,司机,毛重,皮重,过磅时间,备注\nBD-0001,浙A12345,张三,30.50,10.20,2026-12-14 08:30,\n'], { type: 'text/csv' });
      const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = '地磅单导入模板.csv'; a.click();
    };
  }
})();
