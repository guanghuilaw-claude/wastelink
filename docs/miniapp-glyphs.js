// 设置页风格的彩色方块里用的白色线条图标，以及应用图标
const { chromium } = require('playwright');
const OUT = '/home/user/wastelink/miniapp/src/static/';
const G = {
  truck: '<path d="M2.5 16.5V7.5h11v9"/><path d="M13.5 10.5h4l3.5 3.5v2.5h-7.5"/><circle cx="7" cy="17" r="1.8"/><circle cx="17" cy="17" r="1.8"/>',
  flask: '<path d="M9 3.5h6M10 3.5v5.5L5 18.6A1.6 1.6 0 0 0 6.4 21h11.2a1.6 1.6 0 0 0 1.4-2.4L14 9V3.5"/><path d="M7.5 15h9"/>',
  doc: '<path d="M7 3.5h7l4 4v13H7a1.5 1.5 0 0 1-1.5-1.5V5A1.5 1.5 0 0 1 7 3.5z"/><path d="M14 3.5v4h4M9 12h6M9 15.5h6"/>',
  card: '<rect x="3.5" y="5.5" width="17" height="13" rx="2"/><path d="M3.5 10h17M7.5 14.5h4"/>',
  camera: '<path d="M4 8h3l2-3h6l2 3h3v11H4z"/><circle cx="12" cy="13" r="3.5"/>',
  building: '<path d="M4.5 20.5v-15l8-2v17M12.5 8.5l7 2v10M3 20.5h18M7.5 8h2M7.5 11.5h2M7.5 15h2M15.5 13h1.5M15.5 16.5h1.5"/>',
  chat: '<path d="M9.5 4C5.4 4 2 6.8 2 10.3c0 2 1.1 3.7 2.8 4.9l-.6 2.3 2.7-1.4c.8.2 1.7.4 2.6.4"/><path d="M15.5 9c3.6 0 6.5 2.4 6.5 5.4 0 1.7-.9 3.2-2.4 4.2l.5 1.9-2.3-1.2c-.7.2-1.5.3-2.3.3-3.6 0-6.5-2.4-6.5-5.3S11.9 9 15.5 9z"/>',
  check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
};
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 90, height: 90 } });
  for (const [k, d] of Object.entries(G)) {
    await p.setContent(`<html><body style="margin:0;background:transparent"><svg width="90" height="90" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">${d}</svg></body></html>`);
    await p.screenshot({ path: OUT + 'glyph/' + k + '.png', omitBackground: true, clip: { x: 0, y: 0, width: 90, height: 90 } });
  }
  // 应用图标：绿色圆角方块 + 叶子
  const q = await b.newPage({ viewport: { width: 216, height: 216 } });
  await q.setContent(`<html><body style="margin:0;background:transparent"><svg width="216" height="216" viewBox="0 0 72 72"><defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#239a5d"/><stop offset="1" stop-color="#157040"/></linearGradient></defs><rect width="72" height="72" rx="16" fill="url(#g)"/><path d="M20 50c5-18 17-26 33-27-1 15-11 27-31 28" fill="#fff"/><path d="M21 51l15-15" stroke="#1a7f4b" stroke-width="3" stroke-linecap="round"/></svg></body></html>`);
  await q.screenshot({ path: OUT + 'app-icon.png', omitBackground: true, clip: { x: 0, y: 0, width: 216, height: 216 } });
  await b.close();
})();
