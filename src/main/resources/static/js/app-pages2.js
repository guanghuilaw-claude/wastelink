// 工作台各页面（续）
(() => {
  const { api, esc, money, ton, dt, formData, toast, today, monthStart } = WL;
  const P = App.pages;
  const bindRowLinks = root => root.querySelectorAll('tr[data-h]').forEach(tr => tr.onclick = () => App.go(tr.dataset.h));

  // 人工定价后的明细备注（与 PricingEngine 一致），这类明细在待确认期间可以改价
  const MANUAL = ['议定价', '未抽检，人工定价'];

  // ================= 检测报告 =================
  P.reports = async (main, r) => {
    const supply = (await App.contractOptions({ type: 'SUPPLY' }));
    const cid = r.query.get('contractId') || (supply[0] && supply[0].id);
    if (!supply.length) {
      main.innerHTML = `<div class="page-head"><h2>检测报告</h2></div><div class="card empty">${App.T === 'SUPPLIER'
        ? '还没有与焚烧厂直签的供货合同；收购合同的检测结果可在地磅单页面查看' : '还没有供货合同'}</div>`;
      return;
    }
    const list = await api('GET', '/api/quality-reports?contractId=' + cid);
    const contract = supply.find(c => String(c.id) === String(cid));
    main.innerHTML = `
      <div class="page-head"><h2>第三方检测报告</h2>${contract.status !== 'PENDING' ? '<button class="btn" id="up">上传检测报告</button>' : ''}</div>
      <div class="filters"><select id="cid">${App.options(supply, 'id', c => c.contractNo + ' ' + c.name, cid)}</select></div>
      <p class="hint">低位热值和含水率以第三方检测报告为准。${!App.isPlant ? '上传后需焚烧厂主管或负责人确认才能用于结算。'
        : App.isManager ? '主管和负责人上传的报告直接生效；操作员和对方上传的需主管或负责人确认。' : '你上传的报告需本厂主管或负责人确认后才能用于结算。'}</p>
      ${list.length ? `<div class="table-wrap"><table>
        <thead><tr><th>报告编号</th><th>检测机构</th><th>报告日期</th><th class="num">低位热值（大卡）</th><th class="num">含水率（%）</th><th>关联磅单</th><th>状态</th><th></th></tr></thead>
        <tbody>${list.map(x => `<tr>
          <td>${esc(x.reportNo)}</td><td class="wrap">${esc(x.labName)}</td><td>${x.reportedOn}</td>
          <td class="num">${esc(x.calorificValue)}</td><td class="num">${esc(x.moisture)}</td>
          <td class="small wrap">${x.ticketNos.map(esc).join('、') || '—'}${settledNote(x.settledUnsampled)}</td>
          <td>${App.statusTag(x.status, x.statusLabel)}</td>
          <td>${x.hasFile ? `<button class="btn sm ghost" data-file="${x.id}">查看文件</button>` : ''}
              ${canApproveReport() || x.status !== 'CONFIRMED' ? `<button class="btn sm ghost" data-link="${x.id}">关联磅单</button>` : ''}
              ${canApproveReport() && x.status === 'PENDING' ? `<button class="btn sm" data-ok="${x.id}">确认</button><button class="btn sm danger" data-no="${x.id}">退回</button>` : ''}</td>
        </tr>`).join('')}</tbody></table></div>` : '<div class="card empty">该合同还没有检测报告</div>'}`;
    main.querySelector('#cid').onchange = e => App.go('#/reports?contractId=' + e.target.value);
    const on = (sel, fn) => main.querySelectorAll(sel).forEach(b => b.onclick = () => fn(b.dataset[Object.keys(b.dataset)[0]]));
    on('[data-ok]', id => review(id, true, list.find(x => String(x.id) === id).revision));
    on('[data-no]', id => review(id, false));
    on('[data-file]', openFile);
    on('[data-link]', id => linkDialog(cid, id));
    const up = main.querySelector('#up');
    if (up) up.onclick = () => uploadDialog(cid);
  };

  /** 检测报告只有焚烧厂的主管和负责人能确认（后端同样校验） */
  const canApproveReport = () => App.isPlant && App.isManager;

  function settledNote(list) {
    if (!list.length) return '';
    const tickets = [...new Set(list.map(x => x.ticketNo))], sheets = [...new Set(list.map(x => x.settlementNo))];
    return `<br><span class="tag warn">${tickets.length} 车已按未抽检结算</span><br><span class="muted">${esc(sheets.join('、'))} 的金额未按本报告计算</span>`;
  }

  async function review(id, approve, revision) {
    const remark = approve ? null : await WL.ask('退回检测报告', '退回原因（对方会看到）', { required: true, confirmText: '退回' });
    if (!approve && remark === null) return;
    // 带上页面上看到的版本；关联的磅单有变化则会被拒绝，刷新后重新核对
    try { await api('POST', `/api/quality-reports/${id}/review`, { approve, remark, revision }); toast(approve ? '已确认' : '已退回'); } catch { /* 已提示 */ }
    App.route();
  }

  async function openFile(id) {
    const res = await fetch(`/api/quality-reports/${id}/file`, { headers: { Authorization: 'Bearer ' + WL.token() } });
    if (!res.ok) { toast('文件打开失败', true); return; }
    window.open(URL.createObjectURL(await res.blob()), '_blank');
  }

  async function ticketsWithoutReport(contractId) {
    return WL.apiAll(`/api/tickets?contractId=${contractId}&hasReport=false&size=200&from=${today(-90)}&to=${today()}`);
  }

  function ticketChecks(tickets) {
    return tickets.length ? `<div class="check-list">
      ${tickets.map(t => `<label><input type="checkbox" name="t" value="${t.id}"> ${esc(t.ticketNo)} · ${esc(t.plateNo)} · ${ton(t.netWeight)} 吨 · ${dt(t.weighedAt)}${t.unsampledSettlementNos.length ? ' <span class="tag warn">已按未抽检结算</span>' : ''}</label>`).join('')}</div>`
      : '<p class="muted">近 90 天没有未关联报告的地磅单</p>';
  }
  const pickedTickets = form => [...form.querySelectorAll('input[name=t]:checked')].map(i => +i.value);

  /** 选中的车次里有已按未抽检结算的：提示后由用户决定是否继续。取消则抛出，让弹窗保持打开。 */
  async function confirmSettled(tickets, ids) {
    const hit = tickets.filter(t => ids.includes(t.id) && t.unsampledSettlementNos.length);
    if (!hit.length) return;
    const sheets = [...new Set(hit.flatMap(t => t.unsampledSettlementNos))];
    const ok = await WL.alert({ title: `${hit.length} 车已按未抽检结算`,
      message: `结算单 ${sheets.join('、')} 的金额不会因为补挂报告而改变。从未确认过的结算单可以作废后重新生成；确认过的需申请修改后改价。`,
      confirmText: '仍要关联' });
    if (!ok) throw new Error('已取消');
  }

  async function uploadDialog(contractId) {
    const tickets = await ticketsWithoutReport(contractId);
    App.modal('上传第三方检测报告', `
      <div class="grid">
        <label><span>报告编号 *</span><input name="reportNo" required></label>
        <label><span>检测机构 *</span><input name="labName" required></label>
        <label><span>采样日期</span><input type="date" name="sampledOn"></label>
        <label><span>报告日期 *</span><input type="date" name="reportedOn" required value="${today()}"></label>
        <label><span>低位热值（大卡）*</span><input type="number" min="0" name="calorificValue" required></label>
        <label><span>含水率（%）*</span><input type="number" min="0" max="100" step="0.01" name="moisture" required></label>
      </div>
      <label><span>报告文件（PDF/JPG/PNG）</span><input type="file" name="file" accept=".pdf,.jpg,.jpeg,.png"></label>
      <label><span>备注</span><input name="remark"></label>
      <p class="muted small">对应的地磅单</p>${ticketChecks(tickets)}`,
      async form => {
        const v = formData(form);
        const data = { reportNo: v.reportNo, labName: v.labName, sampledOn: v.sampledOn || null, reportedOn: v.reportedOn,
          calorificValue: +v.calorificValue, moisture: +v.moisture, remark: v.remark, contractId: +contractId,
          ticketIds: pickedTickets(form) };
        await confirmSettled(tickets, data.ticketIds);
        const fd = new FormData();
        fd.append('data', new Blob([JSON.stringify(data)], { type: 'application/json' }));
        if (form.file.files[0]) fd.append('file', form.file.files[0]);
        const saved = await api('POST', '/api/quality-reports', fd);
        toast(App.isPlant && saved.status === 'PENDING' ? '已上传，等主管或负责人确认' : '已上传'); App.route();
      }, '上传');
  }

  async function linkDialog(contractId, reportId) {
    const tickets = await ticketsWithoutReport(contractId);
    App.modal('关联地磅单', ticketChecks(tickets), async form => {
      const ticketIds = pickedTickets(form);
      await confirmSettled(tickets, ticketIds);
      await api('POST', `/api/quality-reports/${reportId}/tickets`, { ticketIds });
      toast('已关联'); App.route();
    });
  }

  // ================= 结算 =================
  P.settlements = async (main, r) => {
    if (r.id) return settlementDetail(main, r.id);
    const status = r.query.get('status') || '';
    const page = await api('GET', '/api/settlements?' + new URLSearchParams({ status, size: 100, page: r.query.get('p') || 0 }));
    main.innerHTML = `
      <div class="page-head"><h2>结算</h2>${App.isManager ? '<button class="btn" id="gen">生成结算单</button>' : ''}</div>
      <div class="filters">${WL.segmented('st', [['', '全部'], ['PENDING', '待确认'], ['CONFIRMED', '已确认'], ['CANCELLED', '已作废']], status)}</div>
      ${page.items.length ? `<div class="table-wrap"><table>
        <thead><tr><th>结算单号</th><th>合同</th><th>卖方 → 买方</th><th>结算期间</th><th class="num">净重（吨）</th><th class="num">金额（元）</th><th>状态</th></tr></thead>
        <tbody>${page.items.map(s => `<tr class="click" data-h="#/settlements/${s.id}">
          <td>${esc(s.settlementNo)}</td><td class="wrap">${esc(s.contractName)}</td><td class="wrap">${esc(s.sellerName)} → ${esc(s.buyerName)}</td>
          <td>${s.periodStart} 至 ${s.periodEnd}</td><td class="num">${ton(s.totalNetWeight)}</td><td class="num">${money(s.totalAmount)}</td>
          <td>${App.statusTag(s.status, s.statusLabel)} ${s.negotiationCount ? `<span class="tag warn">${s.negotiationCount} 条待定价</span>` : ''} ${s.awaitingMyConfirmation ? '<span class="tag warn">待我确认</span>' : ''} ${s.changeRequest ? `<span class="tag warn">${s.changeRequest.byMe ? '已申请修改' : '对方申请修改'}</span>` : ''}</td></tr>`).join('')}
        </tbody></table></div>` : '<div class="card empty">还没有结算单</div>'}
      ${WL.pager(page)}`;
    WL.bindSegmented(main, 'st', v => App.go('#/settlements?status=' + v));
    bindRowLinks(main);
    App.bindPager(main, r);
    const gen = main.querySelector('#gen');
    if (gen) gen.onclick = async () => {
      const cs = (await App.contractOptions()).filter(c => c.status !== 'PENDING');
      if (!cs.length) { toast('没有生效中的合同', true); return; }
      App.modal('生成结算单', `
        <label><span>合同 *</span><select name="contractId" required>${App.options(cs, 'id', c => c.contractNo + ' ' + c.name + '（' + c.sellerName + ' → ' + c.buyerName + '）')}</select></label>
        <div class="grid"><label><span>开始日期 *</span><input type="date" name="periodStart" required value="${monthStart()}"></label>
        <label><span>截止日期 *</span><input type="date" name="periodEnd" required value="${today()}"></label></div>
        <label><span>备注</span><input name="remark"></label>
        <p class="hint">按过磅日期取期间内尚未结算的地磅单。没有检测报告（或报告被退回）的视为合格，按合同合格单价计价、不扣含水率；报告待焚烧厂确认的暂不结算。</p>`,
        async form => {
          const v = formData(form);
          const s = await api('POST', '/api/settlements', { ...v, contractId: +v.contractId });
          if (s.skipped.length) sessionStorage.setItem('wl_skipped_' + s.id, JSON.stringify(s.skipped));
          toast('结算单已生成'); App.go('#/settlements/' + s.id);
        }, '生成');
    };
  };

  async function settlementDetail(main, id) {
    const [s, logs] = await Promise.all([api('GET', '/api/settlements/' + id), api('GET', `/api/settlements/${id}/logs`)]);
    const cr = s.changeRequest;
    const skipped = JSON.parse(sessionStorage.getItem('wl_skipped_' + id) || '[]');
    sessionStorage.removeItem('wl_skipped_' + id);
    const pending = s.status === 'PENDING' && App.isManager;
    main.innerHTML = `
      <div class="page-head"><h2>结算单 ${esc(s.settlementNo)}</h2><a href="#/settlements">返回列表</a></div>
      ${skipped.length ? `<div class="note"><b>${skipped.length} 张地磅单未纳入：</b>${skipped.map(k => esc(k.ticketNo) + '（' + esc(k.reason) + '）').join('、')}</div>` : ''}
      <div class="card">
        <div class="row between"><div>${App.statusTag(s.status, s.statusLabel)} <span class="muted">${esc(s.contractNo)} ${esc(s.contractName)}</span></div>
          <div>${pending && s.awaitingMyConfirmation ? `<button class="btn" id="ok" ${s.negotiationCount ? 'disabled title="还有待定价明细"' : ''}>确认结算单</button>` : ''}
               ${pending && !s.confirmedOnce ? '<button class="btn danger" id="cancel">作废</button>' : ''}
               ${s.status === 'CONFIRMED' && !cr && App.isManager ? '<button class="btn ghost" id="change">申请修改</button>' : ''}</div></div>
        ${cr ? `<div class="note" style="margin:16px 0 0">
            <b>${cr.byMe ? '已申请修改，等待对方同意' : esc(cr.requestedBy) + ' 申请修改这张已确认的结算单'}</b>
            <div>原因：${esc(cr.reason)}</div>
            ${!cr.byMe && App.isManager ? `<p style="margin:10px 0 0"><button class="btn sm" id="crYes">同意修改</button> <button class="btn sm ghost" id="crNo">不同意</button>
              <span class="small">同意后结算单回到待确认，双方需重新确认；不同意则保持已确认。</span></p>` : ''}</div>` : ''}
        ${pending && s.confirmedOnce ? '<div class="note" style="margin:16px 0 0">这张结算单确认过，已按双方同意回到待确认。改完单价后双方重新确认；确认过的结算单不能作废。</div>' : ''}
        <div class="grid" style="margin-top:16px">
          <div><span class="muted small">卖方</span><div>${esc(s.sellerName)} ${s.sellerConfirmed ? '<span class="tag ok">已确认</span>' : '<span class="tag warn">未确认</span>'}</div></div>
          <div><span class="muted small">买方</span><div>${esc(s.buyerName)} ${s.buyerConfirmed ? '<span class="tag ok">已确认</span>' : '<span class="tag warn">未确认</span>'}</div></div>
          <div><span class="muted small">结算期间</span><div>${s.periodStart} 至 ${s.periodEnd}</div></div>
          <div><span class="muted small">过磅净重 / 计价吨数</span><div>${ton(s.totalNetWeight)} / ${ton(s.settledWeight)} 吨</div></div>
          <div><span class="muted small">结算金额</span><div class="figure">${money(s.totalAmount)}<span class="muted small" style="font-weight:400"> 元</span></div></div>
        </div>
        ${s.remark ? `<p class="muted">备注：${esc(s.remark)}</p>` : ''}
      </div>
      <div class="table-wrap"><table>
        <thead><tr><th>磅单号</th><th>车牌</th><th>过磅时间</th><th class="num">净重（吨）</th><th class="num">热值</th><th class="num">含水率</th><th>档位</th><th class="num">基准价</th><th class="num">扣减</th><th class="num">单价</th><th class="num">金额（元）</th><th>结果</th></tr></thead>
        <tbody>${s.items.map(i => `<tr>
          <td>${esc(i.ticketNo)}</td><td>${esc(i.plateNo)}</td><td>${dt(i.weighedAt)}</td><td class="num">${ton(i.netWeight)}</td>
          <td class="num">${i.calorificValue ?? '—'}</td><td class="num">${i.moisture == null ? '—' : i.moisture + '%'}</td><td>${esc(i.tierLabel)}</td>
          <td class="num">${money(i.basePrice)}</td><td class="num">${Number(i.deductionRate) ? (i.deductionRate * 100).toFixed(0) + '%' : ''}</td>
          <td class="num">${money(i.unitPrice)}</td><td class="num"><b>${money(i.amount)}</b></td>
          <td class="wrap">${App.resultTag(i.result)} ${pending && i.result !== 'REJECTED' ? `<button class="btn sm ghost" data-price="${i.id}" data-rule="${i.result === 'PRICED' && !MANUAL.includes(i.note) ? 1 : ''}">${i.result === 'NEGOTIATION' ? '填写单价' : '改价'}</button>` : ''}
              ${i.note && i.note !== '议定价' ? `<div class="muted small">${esc(i.note)}</div>` : ''}</td></tr>`).join('')}
        </tbody></table></div>
      <div class="card"><h3>操作记录</h3>
        <p class="muted small">每一步操作都会记录，不能修改或删除。</p>
        <ol class="log">${logs.map(l => `<li><div class="row between"><b>${esc(l.actionLabel)}</b><span class="muted small">${dt(l.createdAt)}</span></div>
          <div class="muted small">${esc(l.tenantName)} · ${esc(l.operator)}</div>
          ${l.detail ? `<div>${esc(l.detail)}</div>` : ''}${l.reason ? `<div>原因：${esc(l.reason)}</div>` : ''}</li>`).join('')}</ol>
      </div>`;
    const q = sel => main.querySelector(sel);
    if (q('#change')) q('#change').onclick = async () => {
      const reason = await WL.ask('申请修改已确认的结算单', '修改原因（对方同意后结算单回到待确认）', { required: true, confirmText: '提交申请' });
      if (!reason) return;
      await api('POST', `/api/settlements/${id}/change-request`, { reason }); toast('已提交，等待对方同意'); App.route();
    };
    if (q('#crYes')) q('#crYes').onclick = () => App.confirmDo('同意修改？', '结算单回到待确认，原有的双方确认作废，改完后双方需重新确认。', '同意修改', async () => {
      await api('POST', `/api/settlements/${id}/change-request/approve`); toast('已同意，结算单回到待确认'); App.route();
    });
    if (q('#crNo')) q('#crNo').onclick = async () => {
      const reason = await WL.ask('不同意修改', '说明（选填）', { confirmText: '不同意' });
      if (reason === null) return;
      await api('POST', `/api/settlements/${id}/change-request/reject`, { reason }); toast('已回复，结算单保持已确认'); App.route();
    };
    if (q('#ok')) q('#ok').onclick = async () => {
      // 带上页面上看到的版本；对方改过价则会被拒绝，刷新后重新核对
      try { await api('POST', `/api/settlements/${id}/confirm?revision=${s.revision}`); toast('已确认'); } catch { /* 已提示 */ }
      App.route();
    };
    if (q('#cancel')) q('#cancel').onclick = () => App.confirmDo('作废这张结算单？', '作废后其中的地磅单可以重新结算。', '作废', async () => {
      await api('POST', `/api/settlements/${id}/cancel`); toast('已作废'); App.route();
    });
    main.querySelectorAll('[data-price]').forEach(b => b.onclick = () => App.modal(b.dataset.rule ? '改动按规则算出的单价' : '填写单价',
      `<label><span>基准单价（元/吨）。有检测报告的按含水率自动扣减，未抽检的不扣</span><input type="number" step="0.01" min="0" name="basePrice" required></label>
       <label><span>原因${b.dataset.rule ? ' *' : '（选填）'}</span><textarea name="reason" rows="2" maxlength="500" ${b.dataset.rule ? 'required' : ''}></textarea></label>
       ${b.dataset.rule ? '<p class="hint">该单价是按合同规则算出的，改动须写明原因，会记入操作记录。</p>' : ''}`,
      async form => {
        await api('PUT', `/api/settlements/${id}/items/${b.dataset.price}/price`, { basePrice: +form.basePrice.value, reason: form.reason.value.trim() });
        toast('已更新，等待对方确认'); App.route();
      }));
  }

  // ================= 对账单 =================
  P.statements = async (main, r) => {
    if (r.id) return statementDetail(main, r.id);
    const status = r.query.get('status') || '';
    const page = await api('GET', '/api/statements?' + new URLSearchParams({ status, size: 100, page: r.query.get('p') || 0 }));
    main.innerHTML = `
      <div class="page-head"><h2>对账单</h2>${App.isManager ? '<button class="btn" id="gen">生成对账单</button>' : ''}</div>
      <p class="hint">按合同和期间汇总过磅与结算结果，发给合同对方在线确认；对方确认后锁定，可导出 PDF。</p>
      <div class="filters">${WL.segmented('st', [['', '全部'], ['PENDING', '待确认'], ['CONFIRMED', '已确认'], ['DISPUTED', '有异议'], ['CANCELLED', '已撤回']], status)}</div>
      ${page.items.length ? `<div class="table-wrap"><table>
        <thead><tr><th>对账单号</th><th>合同</th><th>卖方 → 买方</th><th>对账期间</th><th class="num">车数</th><th class="num">净重（吨）</th><th class="num">已结算金额（元）</th><th>状态</th></tr></thead>
        <tbody>${page.items.map(s => `<tr class="click" data-h="#/statements/${s.id}">
          <td>${esc(s.statementNo)}</td><td class="wrap">${esc(s.contractName)}</td><td class="wrap">${esc(s.sellerName)} → ${esc(s.buyerName)}</td>
          <td class="nowrap">${s.periodStart} 至 ${s.periodEnd}</td><td class="num">${s.ticketCount}</td><td class="num">${ton(s.totalNetWeight)}</td><td class="num">${money(s.settledAmount)}</td>
          <td>${App.statusTag(s.status, s.statusLabel)} ${s.awaitingMyConfirmation ? '<span class="tag warn">待我确认</span>' : ''} ${s.unsettledCount ? `<span class="tag">${s.unsettledCount} 车未结算</span>` : ''}</td></tr>`).join('')}
        </tbody></table></div>` : '<div class="card empty">还没有对账单</div>'}
      ${WL.pager(page)}`;
    WL.bindSegmented(main, 'st', v => App.go('#/statements?status=' + v));
    bindRowLinks(main);
    App.bindPager(main, r);
    const gen = main.querySelector('#gen');
    if (gen) gen.onclick = async () => {
      const cs = (await App.contractOptions()).filter(c => c.status !== 'PENDING');
      if (!cs.length) { toast('没有生效中的合同', true); return; }
      App.modal('生成对账单', `
        <label><span>合同 *</span><select name="contractId" required>${App.options(cs, 'id', c => c.contractNo + ' ' + c.name + '（' + c.sellerName + ' → ' + c.buyerName + '）')}</select></label>
        <div class="grid"><label><span>开始日期 *</span><input type="date" name="periodStart" required value="${monthStart()}"></label>
        <label><span>截止日期 *</span><input type="date" name="periodEnd" required value="${today()}"></label></div>
        <label><span>备注</span><input name="remark" maxlength="500"></label>
        <p class="hint">按过磅日期取期间内这份合同的全部地磅单：在已确认结算单里的按结算金额列出，其余列为未结算、不计金额。生成后本方视为已确认，发给对方确认。</p>`,
        async form => {
          const v = formData(form);
          const s = await api('POST', '/api/statements', { ...v, contractId: +v.contractId });
          toast('对账单已生成，等待对方确认'); App.go('#/statements/' + s.id);
        }, '生成');
    };
  };

  async function statementDetail(main, id) {
    const [s, logs] = await Promise.all([api('GET', '/api/statements/' + id), api('GET', `/api/statements/${id}/logs`)]);
    const pending = s.status === 'PENDING' && App.isManager;
    const settled = s.lines.filter(l => l.settled);
    const unsettled = s.lines.filter(l => !l.settled);
    const confirmed = at => at ? `<span class="tag ok">已确认</span> <span class="muted small">${dt(at)}</span>` : '<span class="tag warn">未确认</span>';
    main.innerHTML = `
      <div class="page-head"><h2>对账单 ${esc(s.statementNo)}</h2><a href="#/statements">返回列表</a></div>
      <div class="card">
        <div class="row between"><div>${App.statusTag(s.status, s.statusLabel)} <span class="muted">${esc(s.contractNo)} ${esc(s.contractName)}</span></div>
          <div>${pending && s.awaitingMyConfirmation ? '<button class="btn" id="ok">确认无误</button> <button class="btn ghost" id="dispute">有异议</button>' : ''}
               ${pending && s.createdByMe ? '<button class="btn ghost" id="cancel">撤回</button>' : ''}
               <button class="btn ghost" id="pdf">导出 PDF</button></div></div>
        ${s.status === 'PENDING' && s.createdByMe ? '<div class="note" style="margin:16px 0 0">已发给对方，等待对方确认。</div>' : ''}
        ${s.status === 'CONFIRMED' ? '<div class="note" style="margin:16px 0 0">双方已确认，对账单已锁定，不能修改。</div>' : ''}
        ${s.disputeReason ? `<div class="note" style="margin:16px 0 0"><b>对方有异议：</b>${esc(s.disputeReason)}<div class="small">这张对账单不生效。改正后重新生成即可。</div></div>` : ''}
        <div class="grid" style="margin-top:16px">
          <div><span class="muted small">卖方</span><div>${esc(s.sellerName)}</div><div>${confirmed(s.sellerConfirmedAt)}</div></div>
          <div><span class="muted small">买方</span><div>${esc(s.buyerName)}</div><div>${confirmed(s.buyerConfirmedAt)}</div></div>
          <div><span class="muted small">对账期间</span><div>${s.periodStart} 至 ${s.periodEnd}</div></div>
          <div><span class="muted small">过磅</span><div>${s.ticketCount} 车 / ${ton(s.totalNetWeight)} 吨</div></div>
          <div><span class="muted small">已结算金额</span><div class="figure">${money(s.settledAmount)}<span class="muted small" style="font-weight:400"> 元</span></div>
            <div class="muted small">${s.settledCount} 车 / ${ton(s.settledWeight)} 吨</div></div>
          ${s.unsettledCount ? `<div><span class="muted small">未结算</span><div>${s.unsettledCount} 车 / ${ton(s.unsettledWeight)} 吨</div><div class="muted small">不计金额</div></div>` : ''}
        </div>
        ${s.remark ? `<p class="muted">备注：${esc(s.remark)}</p>` : ''}
      </div>
      ${settled.length ? `<h3 class="sec">已结算明细（${settled.length} 车）</h3><div class="table-wrap"><table>
        <thead><tr><th>过磅时间</th><th>磅单号</th><th>车牌</th><th class="num">净重（吨）</th><th>结算单</th><th>档位</th><th class="num">单价</th><th class="num">金额（元）</th></tr></thead>
        <tbody>${settled.map(l => `<tr><td class="nowrap">${dt(l.weighedAt)}</td><td>${esc(l.ticketNo)}</td><td>${esc(l.plateNo)}</td><td class="num">${ton(l.netWeight)}</td>
          <td>${esc(l.settlementNo)}</td><td>${esc(l.tierLabel)}</td><td class="num">${money(l.unitPrice)}</td><td class="num"><b>${money(l.amount)}</b></td></tr>`).join('')}
        </tbody></table></div>` : ''}
      ${unsettled.length ? `<h3 class="sec">未结算明细（${unsettled.length} 车）</h3><p class="hint">还没有进入已确认的结算单，不计金额。</p><div class="table-wrap"><table>
        <thead><tr><th>过磅时间</th><th>磅单号</th><th>车牌</th><th class="num">净重（吨）</th></tr></thead>
        <tbody>${unsettled.map(l => `<tr><td class="nowrap">${dt(l.weighedAt)}</td><td>${esc(l.ticketNo)}</td><td>${esc(l.plateNo)}</td><td class="num">${ton(l.netWeight)}</td></tr>`).join('')}
        </tbody></table></div>` : ''}
      <div class="card"><h3>操作记录</h3>
        <p class="muted small">每一步操作都会记录，不能修改或删除。</p>
        <ol class="log">${logs.map(l => `<li><div class="row between"><b>${esc(l.actionLabel)}</b><span class="muted small">${dt(l.createdAt)}</span></div>
          <div class="muted small">${esc(l.tenantName)} · ${esc(l.operator)}</div>
          ${l.detail ? `<div>${esc(l.detail)}</div>` : ''}${l.reason ? `<div>${l.action === 'DISPUTED' ? '异议' : '说明'}：${esc(l.reason)}</div>` : ''}</li>`).join('')}</ol>
      </div>`;
    const q = sel => main.querySelector(sel);
    q('#pdf').onclick = () => WL.download(`/api/statements/${id}/pdf`, `对账单-${s.statementNo}.pdf`);
    if (q('#ok')) q('#ok').onclick = async () => {
      if (!await WL.alert({ title: '确认对账单无误？', message: '确认后对账单锁定，双方都不能再修改。', confirmText: '确认无误' })) return;
      await api('POST', `/api/statements/${id}/confirm`); toast('已确认，对账单已锁定'); App.route();
    };
    if (q('#dispute')) q('#dispute').onclick = async () => {
      const reason = await WL.ask('对账单有异议', '请写明哪里不对，对方改正后会重新生成', { required: true, confirmText: '提交异议' });
      if (!reason) return;
      await api('POST', `/api/statements/${id}/dispute`, { reason }); toast('已提交异议'); App.route();
    };
    if (q('#cancel')) q('#cancel').onclick = () => App.confirmDo('撤回这张对账单？', '撤回后对方无法再确认，期间可以重新生成。', '撤回', async () => {
      await api('POST', `/api/statements/${id}/cancel`); toast('已撤回'); App.route();
    });
  }

  // ================= 车辆司机 =================
  P.fleet = async main => {
    const [vs, ds] = await Promise.all([api('GET', '/api/fleet/vehicles'), api('GET', '/api/fleet/drivers')]);
    main.innerHTML = `
      <div class="page-head"><h2>车辆司机</h2></div>
      <div class="card"><div class="row between"><h3>车辆（${vs.length}）</h3><button class="btn sm" id="addV">新增车辆</button></div>
        ${vs.length ? `<table><thead><tr><th>车牌号</th><th>车型</th><th class="num">核载（吨）</th><th>状态</th><th>备注</th><th></th></tr></thead><tbody>
        ${vs.map(v => `<tr><td>${esc(v.plateNo)}</td><td>${esc(v.vehicleType)}</td><td class="num">${esc(v.loadCapacityTon)}</td>
          <td>${v.enabled ? '<span class="tag ok">启用</span>' : '<span class="tag">停用</span>'}</td><td class="wrap">${esc(v.remark)}</td>
          <td><button class="btn sm ghost" data-v="${v.id}">修改</button></td></tr>`).join('')}</tbody></table>` : `<div class="fleet-empty">${WL.icon("fleet")}暂无车辆</div>`}
      </div>
      <div class="card"><div class="row between"><h3>司机（${ds.length}）</h3><button class="btn sm" id="addD">新增司机</button></div>
        <p class="hint">司机不需要平台账号，由本企业录入。</p>
        ${ds.length ? `<table><thead><tr><th>姓名</th><th>关系</th><th>电话</th><th>身份证号</th><th>驾驶证号</th><th>状态</th><th></th></tr></thead><tbody>
        ${ds.map(d => `<tr><td>${esc(d.name)}</td><td>${esc(d.employmentTypeLabel)}</td><td>${esc(d.phone)}</td><td>${esc(d.idCardNo)}</td><td>${esc(d.licenseNo)}</td>
          <td>${d.enabled ? '<span class="tag ok">启用</span>' : '<span class="tag">停用</span>'}</td>
          <td><button class="btn sm ghost" data-d="${d.id}">修改</button></td></tr>`).join('')}</tbody></table>` : `<div class="fleet-empty">${WL.icon("users")}暂无司机</div>`}
      </div>`;
    const vMap = Object.fromEntries(vs.map(v => [v.id, v]));
    const dMap = Object.fromEntries(ds.map(d => [d.id, d]));
    main.querySelector('#addV').onclick = () => vehicleDialog();
    main.querySelector('#addD').onclick = () => driverDialog();
    main.querySelectorAll('[data-v]').forEach(b => b.onclick = () => vehicleDialog(vMap[b.dataset.v]));
    main.querySelectorAll('[data-d]').forEach(b => b.onclick = () => driverDialog(dMap[b.dataset.d]));
  };

  const enabledBox = on => `<label class="row"><input type="checkbox" name="enabled" ${on === false ? '' : 'checked'}> 启用</label>`;

  function vehicleDialog(v) {
    App.modal(v ? '修改车辆' : '新增车辆', `<div class="grid">
      <label><span>车牌号 *</span><input name="plateNo" required value="${esc(v ? v.plateNo : '')}"></label>
      <label><span>车型</span><input name="vehicleType" value="${esc(v ? v.vehicleType : '')}"></label>
      <label><span>核载（吨）</span><input type="number" step="0.01" min="0" name="loadCapacityTon" value="${v && v.loadCapacityTon != null ? v.loadCapacityTon : ''}"></label></div>
      <label><span>备注</span><input name="remark" value="${esc(v ? v.remark : '')}"></label>${enabledBox(v && v.enabled)}`,
      async form => {
        const x = formData(form);
        await api(v ? 'PUT' : 'POST', v ? '/api/fleet/vehicles/' + v.id : '/api/fleet/vehicles',
          { ...x, loadCapacityTon: x.loadCapacityTon === '' ? null : +x.loadCapacityTon, enabled: form.enabled.checked });
        toast('已保存'); App.route();
      });
  }

  function driverDialog(d) {
    App.modal(d ? '修改司机' : '新增司机', `<div class="grid">
      <label><span>姓名 *</span><input name="name" required value="${esc(d ? d.name : '')}"></label>
      <label><span>雇佣 / 挂靠 *</span><select name="employmentType"><option value="EMPLOYED">雇佣</option><option value="AFFILIATED" ${d && d.employmentType === 'AFFILIATED' ? 'selected' : ''}>挂靠</option></select></label>
      <label><span>电话</span><input name="phone" value="${esc(d ? d.phone : '')}"></label>
      <label><span>身份证号</span><input name="idCardNo" value="${esc(d ? d.idCardNo : '')}"></label>
      <label><span>驾驶证号</span><input name="licenseNo" value="${esc(d ? d.licenseNo : '')}"></label></div>
      <label><span>备注</span><input name="remark" value="${esc(d ? d.remark : '')}"></label>${enabledBox(d && d.enabled)}`,
      async form => {
        await api(d ? 'PUT' : 'POST', d ? '/api/fleet/drivers/' + d.id : '/api/fleet/drivers', { ...formData(form), enabled: form.enabled.checked });
        toast('已保存'); App.route();
      });
  }

  // ================= 统计报表 =================
  P.stats = async (main, r) => {
    const from = r.query.get('from') || monthStart();
    const to = r.query.get('to') || today();
    const groupBy = r.query.get('groupBy') || 'COUNTERPARTY';
    const rows = await api('GET', '/api/stats/settlement?' + new URLSearchParams({ from, to, groupBy }));
    const keyName = { COUNTERPARTY: '对方企业', MONTH: '月份', TIER: '热值档位' }[groupBy];
    const sum = k => rows.reduce((s, x) => s + Number(x[k]), 0);
    main.innerHTML = `
      <div class="page-head"><h2>统计报表</h2></div>
      <form class="filters" id="flt">
        <select name="groupBy"><option value="COUNTERPARTY">按对方企业</option><option value="MONTH">按月份</option><option value="TIER">按热值档位</option></select>
        <input type="date" name="from" value="${from}"><input type="date" name="to" value="${to}">
        <button class="btn ghost">查询</button>
      </form>
      <p class="hint">口径：未作废结算单中的明细（含待确认），按过磅日期统计。</p>
      ${rows.length ? `<div class="table-wrap"><table>
        <thead><tr><th>${keyName}</th><th>方向</th><th class="num">车次</th><th class="num">净重（吨）</th><th class="num">计价吨数</th><th class="num">金额（元）</th></tr></thead>
        <tbody>${rows.map(x => `<tr><td>${esc(x.key)}</td><td>${esc(x.direction)}</td><td class="num">${x.ticketCount}</td>
          <td class="num">${ton(x.netWeight)}</td><td class="num">${ton(x.settledWeight)}</td><td class="num">${money(x.amount)}</td></tr>`).join('')}
          <tr><td><b>合计</b></td><td></td><td class="num"><b>${sum('ticketCount')}</b></td><td class="num"><b>${ton(sum('netWeight'))}</b></td>
          <td class="num"><b>${ton(sum('settledWeight'))}</b></td><td class="num"></td></tr>
        </tbody></table></div>` : '<div class="card empty">该期间没有结算数据</div>'}`;
    const f = main.querySelector('#flt');
    f.groupBy.value = groupBy;
    f.onsubmit = e => { e.preventDefault(); App.go('#/stats?' + new URLSearchParams(formData(f))); };
  };

  // ================= 账号管理 =================
  P.users = async main => {
    const users = await api('GET', '/api/users');
    const roles = [['OWNER', '负责人'], ['SUPERVISOR', '主管'], ['OPERATOR', '操作员']];
    main.innerHTML = `
      <div class="page-head"><h2>账号管理</h2>${App.isOwner ? '<button class="btn" id="add">新增账号</button>' : ''}</div>
      <p class="hint">负责人：全部权限，管理账号、终止合同。主管：签合同、确认合同和结算单。操作员：日常录入和查询。主管和操作员只能看到分配给自己的合同，在合同详情页“分配经办人”。</p>
      <div class="table-wrap"><table><thead><tr><th>用户名</th><th>姓名</th><th>角色</th><th>手机</th><th>状态</th><th>最近登录</th><th></th></tr></thead><tbody>
      ${users.map(u => `<tr><td>${esc(u.username)}</td><td>${esc(u.displayName)}</td><td>${esc(u.roleLabel)}</td><td>${esc(u.phone)}</td>
        <td>${u.enabled ? '<span class="tag ok">启用</span>' : '<span class="tag">停用</span>'}</td><td>${dt(u.lastLoginAt)}</td>
        <td>${App.isOwner ? `<button class="btn sm ghost" data-e="${u.id}">修改</button><button class="btn sm ghost" data-p="${u.id}">重置密码</button>` : ''}</td></tr>`).join('')}
      </tbody></table></div>`;
    if (!App.isOwner) return;
    const map = Object.fromEntries(users.map(u => [u.id, u]));
    const roleSel = sel => `<select name="role">${roles.map(([k, v]) => `<option value="${k}" ${k === sel ? 'selected' : ''}>${v}</option>`).join('')}</select>`;
    main.querySelector('#add').onclick = () => App.modal('新增账号', `<div class="grid">
      <label><span>用户名 *</span><input name="username" required pattern="[A-Za-z0-9_]{3,50}"></label>
      <label><span>姓名 *</span><input name="displayName" required></label>
      <label><span>初始密码 *</span><input name="password" type="password" required minlength="8"></label>
      <label><span>手机号</span><input name="phone"></label>
      <label><span>角色 *</span>${roleSel('OPERATOR')}</label></div>`,
      async form => { await api('POST', '/api/users', formData(form)); toast('已创建'); App.route(); });
    main.querySelectorAll('[data-e]').forEach(b => b.onclick = () => {
      const u = map[b.dataset.e];
      App.modal('修改账号 ' + u.username, `<div class="grid">
        <label><span>姓名 *</span><input name="displayName" required value="${esc(u.displayName)}"></label>
        <label><span>手机号</span><input name="phone" value="${esc(u.phone)}"></label>
        <label><span>角色</span>${roleSel(u.role)}</label></div>${enabledBox(u.enabled)}`,
        async form => { await api('PUT', '/api/users/' + u.id, { ...formData(form), enabled: form.enabled.checked }); toast('已保存'); App.route(); });
    });
    main.querySelectorAll('[data-p]').forEach(b => b.onclick = () => App.modal('重置密码',
      `<label><span>新密码（至少 8 位）</span><input name="password" type="password" required minlength="8"></label>`,
      async form => { await api('POST', `/api/users/${b.dataset.p}/reset-password`, formData(form)); toast('密码已重置'); }));
  };

  // ================= 企业资料 =================
  P.profile = async main => {
    const t = await api('GET', '/api/tenants/me');
    main.innerHTML = `
      <div class="page-head"><h2>企业资料</h2></div>
      <form class="card" id="f">
        <div class="grid">
          <label><span>企业名称</span><input name="name" required value="${esc(t.name)}" ${App.isOwner ? '' : 'disabled'}></label>
          <label><span>企业角色</span><input disabled value="${esc(t.typeLabel)}"></label>
          <label><span>统一社会信用代码</span><input disabled value="${esc(t.creditCode)}"></label>
          <label><span>联系人</span><input name="contactName" value="${esc(t.contactName)}" ${App.isOwner ? '' : 'disabled'}></label>
          <label><span>联系电话</span><input name="contactPhone" value="${esc(t.contactPhone)}" ${App.isOwner ? '' : 'disabled'}></label>
        </div>
        <label><span>地址</span><input name="address" value="${esc(t.address)}" ${App.isOwner ? '' : 'disabled'}></label>
        ${App.isOwner ? '<button class="btn">保存</button>' : ''}
      </form>
      <form class="card" id="pw"><h3>修改我的密码</h3>
        <div class="grid"><label><span>原密码</span><input type="password" name="oldPassword" required></label>
        <label><span>新密码（至少 8 位）</span><input type="password" name="newPassword" required minlength="8"></label></div>
        <button class="btn">修改密码</button>
      </form>`;
    main.querySelector('#f').onsubmit = async e => { e.preventDefault(); await api('PUT', '/api/tenants/me', formData(e.target)); toast('已保存'); };
    main.querySelector('#pw').onsubmit = async e => { e.preventDefault(); WL.saveLogin(await api('POST', '/api/auth/password', formData(e.target))); toast('密码已修改'); e.target.reset(); };
  };
})();
