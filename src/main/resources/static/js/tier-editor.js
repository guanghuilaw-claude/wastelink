// 价格档位编辑器（工作台与平台管理后台共用）
/** 价格档位编辑器。editable=false 时只读。返回 { el, read() } */
WL.tierEditor = function tierEditor(rules, editable) {
  const { esc } = WL;
  const wrap = document.createElement('div');
  const rows = (rules.tiers || []).map(t => ({ ...t }));
  function draw() {
    wrap.innerHTML = `
      <div class="table-wrap"><table class="tiers">
        <thead><tr><th>低位热值下限（大卡，含）</th><th>上限（不含）</th><th>单价（元/吨）</th><th>拒收</th>${editable ? '<th></th>' : ''}</tr></thead>
        <tbody>${rows.map((t, i) => editable ? `
          <tr data-i="${i}">
            <td><input type="number" min="0" data-f="minCalorific" value="${esc(t.minCalorific)}" required></td>
            <td><input type="number" min="0" data-f="maxCalorific" value="${esc(t.maxCalorific ?? '')}" placeholder="不设上限"></td>
            <td><input type="number" min="0" step="0.01" data-f="unitPrice" value="${esc(t.unitPrice ?? '')}" placeholder="${t.rejected ? '—' : '双方议定'}" ${t.rejected ? 'disabled' : ''}></td>
            <td><input type="checkbox" data-f="rejected" ${t.rejected ? 'checked' : ''} style="width:auto"></td>
            <td><button type="button" class="btn sm danger" data-del="${i}">删除</button></td>
          </tr>` : `
          <tr><td>${esc(t.minCalorific)}</td><td>${t.maxCalorific == null ? '不设上限' : esc(t.maxCalorific)}</td>
            <td>${t.rejected ? '—' : (t.unitPrice == null ? '<span class="tag warn">双方议定</span>' : WL.money(t.unitPrice))}</td>
            <td>${t.rejected ? '<span class="tag bad">拒收</span>' : ''}</td></tr>`).join('')}
        </tbody></table></div>
      ${editable ? '<p><button type="button" class="btn sm ghost" data-add>增加档位</button> <span class="muted small">分界值归高一档；最后一档不设上限；单价留空 = 双方议定</span></p>' : ''}
      <div class="grid" style="margin-top:12px">
        ${field('moistureThreshold', '含水率超过（%）降价', rules.moistureThreshold)}
        ${field('moistureDeductionRate', '降价比例（%）', rules.moistureDeductionRate == null ? '' : +(rules.moistureDeductionRate * 100).toFixed(2))}
        ${field('moistureRejectThreshold', '含水率超过（%）拒收', rules.moistureRejectThreshold)}
      </div>`;
    if (!editable) return;
    wrap.querySelectorAll('[data-del]').forEach(b => b.onclick = () => { sync(); rows.splice(+b.dataset.del, 1); draw(); });
    wrap.querySelector('[data-add]').onclick = () => {
      sync();
      const last = rows[rows.length - 1];
      rows.push({ minCalorific: last ? (last.maxCalorific ?? last.minCalorific + 500) : 0, maxCalorific: null, unitPrice: null, rejected: false });
      draw();
    };
    wrap.querySelectorAll('[data-f=rejected]').forEach(cb => cb.onchange = () => {
      const price = cb.closest('tr').querySelector('[data-f=unitPrice]');
      price.disabled = cb.checked;
      if (cb.checked) price.value = '';
    });
  }
  function field(name, label, v) {
    return editable
      ? `<label><span>${label}</span><input type="number" step="0.01" min="0" name="${name}" value="${esc(v ?? '')}" required></label>`
      : `<div><span class="muted small">${label}</span><div>${esc(v)}</div></div>`;
  }
  function sync() {
    wrap.querySelectorAll('tbody tr[data-i]').forEach(tr => {
      const t = rows[+tr.dataset.i];
      const val = f => tr.querySelector(`[data-f=${f}]`);
      t.minCalorific = val('minCalorific').value === '' ? null : +val('minCalorific').value;
      t.maxCalorific = val('maxCalorific').value === '' ? null : +val('maxCalorific').value;
      t.rejected = val('rejected').checked;
      t.unitPrice = t.rejected || val('unitPrice').value === '' ? null : +val('unitPrice').value;
    });
  }
  draw();
  return {
    el: wrap,
    read() {
      sync();
      const g = n => wrap.querySelector(`[name=${n}]`).value;
      return { tiers: rows, moistureThreshold: +g('moistureThreshold'),
               moistureDeductionRate: +(+g('moistureDeductionRate') / 100).toFixed(4),
               moistureRejectThreshold: +g('moistureRejectThreshold') };
    }
  };
};
