<script>
import { token } from './utils/session'

export default {
  onLaunch() {
    // 未登录时进入登录页；已登录的进首页
    if (!token()) {
      uni.reLaunch({ url: '/pages/login/login' })
    }
  },
}
</script>

<style>
/* ===== 颜色：语义变量，随系统浅色/深色切换（与网页端一致） ===== */
page {
  --bg: #f2f2f7;
  --surface: #ffffff;
  --label: #1d1d1f;
  --label-2: #6e6e73;
  --label-3: #8e8e93;
  --separator: rgba(60, 60, 67, 0.18);
  --fill: rgba(120, 120, 128, 0.12);
  --accent: #1a7f4b;
  --accent-text: #1a7f4b;
  --accent-tint: #e3f2ea;
  --ok: #0f5e37; --ok-bg: #e3f2ea;
  --warn: #8a4b00; --warn-bg: #fff1dc;
  --bad: #b3261e; --bad-bg: #fde7e5;
  --danger: #d70015;
  --sys-green: #34c759; --sys-blue: #007aff; --sys-orange: #ff9500; --sys-indigo: #5856d6; --sys-teal: #30b0c7; --sys-gray: #8e8e93;
  --hero: #1a7f4b; --hero-2: #146a3e;
  background: var(--bg);
  color: var(--label);
  font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Helvetica Neue", "Source Han Sans SC", "Noto Sans CJK SC", "Microsoft YaHei", sans-serif;
  font-size: 17px;
  line-height: 1.4;
  font-variant-numeric: tabular-nums;
  -webkit-font-smoothing: antialiased;
}
@media (prefers-color-scheme: dark) {
  page {
    --bg: #000000;
    --surface: #1c1c1e;
    --label: #f5f5f7;
    --label-2: #a1a1a6;
    --label-3: #8e8e93;
    --separator: rgba(84, 84, 88, 0.6);
    --fill: rgba(118, 118, 128, 0.24);
    --accent-text: #4cd787;
    --accent-tint: #12301f;
    --ok: #4cd787; --ok-bg: #12301f;
    --warn: #ffb340; --warn-bg: #3a2a10;
    --bad: #ff7a70; --bad-bg: #3b1715;
    --danger: #ff453a;
    --sys-green: #30d158; --sys-blue: #0a84ff; --sys-orange: #ff9f0a; --sys-indigo: #5e5ce6; --sys-teal: #40c8e0; --sys-gray: #8e8e93;
    --hero: #17663e; --hero-2: #0f4d2e;
  }
}

/* ===== 版式 ===== */
.page { padding: 4px 16px calc(32px + env(safe-area-inset-bottom)); box-sizing: border-box; }
.page.has-bar { padding-bottom: calc(104px + env(safe-area-inset-bottom)); }
.large-title { font-size: 30px; font-weight: 700; letter-spacing: -0.5px; line-height: 1.2; margin: 12px 4px 4px; }
.subtitle { font-size: 15px; color: var(--label-2); margin: 0 4px 8px; }
.section-title { font-size: 13px; color: var(--label-2); margin: 24px 16px 7px; }
.footnote { font-size: 13px; color: var(--label-2); margin: 8px 16px 0; line-height: 1.5; }
.muted { color: var(--label-2); }
.small { font-size: 13px; }
.num { font-variant-numeric: tabular-nums; }
.strong { font-weight: 600; }

/* ===== 分组列表（iOS inset grouped） ===== */
.group { background: var(--surface); border-radius: 12px; overflow: hidden; }
.cell { position: relative; display: flex; align-items: center; min-height: 44px; padding: 11px 16px; box-sizing: border-box; gap: 12px; }
/* 分隔线画在每行顶部，组内第一行不画（行可能包在 picker 里） */
.cell::before { content: ""; position: absolute; top: 0; left: 16px; right: 0; height: 1px; background: var(--separator); transform: scaleY(0.5); transform-origin: 0 0; }
.group > .cell:first-child::before, .group > :first-child .cell::before { display: none; }
.cell-main { flex: 1; min-width: 0; }
.cell-title { font-size: 17px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.cell-sub { font-size: 13px; color: var(--label-2); margin-top: 2px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.cell-label { flex: none; color: var(--label); }
.cell-value { flex: 1; text-align: right; color: var(--label-2); min-width: 0; word-break: break-all; }
.cell-right { text-align: right; flex: none; }
.tap:active { background: var(--fill); }
.chevron { flex: none; width: 8px; height: 8px; border-top: 2px solid var(--label-3); border-right: 2px solid var(--label-3); transform: rotate(45deg); margin-left: 2px; opacity: 0.7; }
.cell input, .cell .picker-value { flex: 1; text-align: right; font-size: 17px; color: var(--label); min-width: 0; background: transparent; }
.cell .picker-value { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.uni-input-input { background: transparent; }
.nowrap { white-space: nowrap; }
.cell .picker-value.placeholder, .input-placeholder { color: var(--label-3); }
.cell textarea { flex: 1; font-size: 17px; height: 66px; width: 100%; }
.cell.danger-text { justify-content: center; color: var(--danger); }
.cell.accent-text { justify-content: center; color: var(--accent-text); }

/* ===== 标签（状态一律带文字，不只靠颜色） ===== */
.tag { display: inline-flex; align-items: center; gap: 4px; height: 22px; padding: 0 8px; border-radius: 11px; font-size: 12px; font-weight: 500; background: var(--fill); color: var(--label-2); white-space: nowrap; vertical-align: middle; }
.tag.ok { background: var(--ok-bg); color: var(--ok); }
.tag.warn { background: var(--warn-bg); color: var(--warn); }
.tag.bad { background: var(--bad-bg); color: var(--bad); }

/* ===== 按钮 ===== */
button { margin: 0; padding: 0; line-height: inherit; font-size: 17px; }
button::after { border: none; }
.btn { display: flex; align-items: center; justify-content: center; height: 50px; border-radius: 12px; background: var(--accent); color: #fff; font-size: 17px; font-weight: 600; width: 100%; }
.btn[disabled], uni-button.btn[disabled] { opacity: 0.4; color: #fff !important; background-color: var(--accent) !important; }
.btn.secondary { background: var(--fill); color: var(--accent-text); }
.btn.destructive { background: var(--fill); color: var(--danger); }
.btn-hover { opacity: 0.8; }
.btn-row { display: flex; gap: 12px; }
.btn-row .btn { flex: 1; }

/* 底部操作栏：主要操作放在拇指够得着的位置 */
/* --window-bottom：H5 底部标签栏高度；小程序里为 0 */
.bar { position: fixed; left: 0; right: 0; bottom: var(--window-bottom, 0px); padding: 12px 16px calc(12px + env(safe-area-inset-bottom)); background: var(--bg); box-shadow: 0 -0.5px 0 var(--separator); z-index: 10; }

/* ===== 分段控件 ===== */
.seg { display: flex; background: var(--fill); border-radius: 9px; padding: 2px; margin: 8px 0 4px; }
.seg-item { flex: 1; text-align: center; font-size: 13px; height: 28px; line-height: 28px; border-radius: 7px; color: var(--label); }
.seg-item.on { background: var(--surface); font-weight: 600; box-shadow: 0 3px 8px rgba(0, 0, 0, 0.12), 0 0 0 0.5px rgba(0, 0, 0, 0.04); }
@media (prefers-color-scheme: dark) { .seg-item.on { background: #636366; } }

/* ===== 数字卡片 ===== */
.stats { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.stat { background: var(--surface); border-radius: 12px; padding: 12px 14px; }
.stat-k { font-size: 13px; color: var(--label-2); }
.stat-v { font-size: 24px; font-weight: 600; letter-spacing: -0.3px; margin-top: 4px; }
.stat-u { font-size: 13px; font-weight: 400; color: var(--label-2); margin-left: 3px; }

/* ===== 空状态、加载 ===== */
.empty { text-align: center; padding: 40px 24px; color: var(--label-2); font-size: 15px; }
.empty-title { font-size: 17px; font-weight: 600; color: var(--label); margin-bottom: 4px; }
.loading-more { text-align: center; color: var(--label-2); font-size: 13px; padding: 16px 0; }

/* 搜索框 */
.search { display: flex; align-items: center; height: 36px; padding: 0 10px; border-radius: 10px; background: var(--fill); margin: 8px 0; }
.search input { flex: 1; font-size: 17px; background: transparent; }

/* ===== 大标题页头（标签页用；上滑后标题收进导航栏） ===== */
.hd { padding: 4px 4px 14px; }
.hd-eyebrow { font-size: 13px; font-weight: 600; color: var(--label-2); letter-spacing: 0.2px; }
.hd-title { font-size: 32px; font-weight: 700; letter-spacing: -0.6px; line-height: 1.2; margin-top: 2px; }
.hd-sub { font-size: 15px; color: var(--label-2); margin-top: 4px; }

/* 分组标题（钱包风格：左标题，右汇总） */
.sect { display: flex; align-items: baseline; justify-content: space-between; margin: 26px 4px 8px; }
.sect-t { font-size: 20px; font-weight: 700; letter-spacing: -0.3px; }
.sect-r { font-size: 13px; color: var(--label-2); }
.sect-link { font-size: 15px; color: var(--accent-text); }

/* 设置页风格的彩色图标方块 */
.tile { width: 30px; height: 30px; border-radius: 7px; flex: none; display: flex; align-items: center; justify-content: center; }
.tile image { width: 19px; height: 19px; }
.tile.lg { width: 40px; height: 40px; border-radius: 10px; }
.tile.lg image { width: 24px; height: 24px; }
.tile.green { background: var(--sys-green); } .tile.blue { background: var(--sys-blue); } .tile.orange { background: var(--sys-orange); }
.tile.indigo { background: var(--sys-indigo); } .tile.teal { background: var(--sys-teal); } .tile.gray { background: var(--sys-gray); }
.tile.brand { background: var(--accent); }
.tile.soft { background: var(--fill); color: var(--label); font-size: 16px; font-weight: 600; }
/* 有图标的行：分隔线从文字处开始 */
.cell.has-tile::before { left: 58px; }
.cell.has-lg::before { left: 68px; }

/* 卡片 */
.card { background: var(--surface); border-radius: 16px; padding: 14px 16px; }
.metrics { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.metric { background: var(--surface); border-radius: 16px; padding: 12px 14px 14px; }
.metric-k { display: flex; align-items: center; gap: 6px; font-size: 13px; font-weight: 600; }
.metric-k .dot { width: 8px; height: 8px; border-radius: 4px; }
.metric-v { font-size: 26px; font-weight: 600; letter-spacing: -0.5px; margin-top: 10px; font-variant-numeric: tabular-nums; white-space: nowrap; }
.metric-u { font-size: 13px; font-weight: 500; color: var(--label-2); margin-left: 3px; letter-spacing: 0; }
.k-green { color: var(--accent-text); } .k-green .dot { background: var(--accent-text); }
.k-blue { color: var(--sys-blue); } .k-blue .dot { background: var(--sys-blue); }
.k-orange { color: var(--warn); } .k-orange .dot { background: var(--sys-orange); }
.k-indigo { color: var(--sys-indigo); } .k-indigo .dot { background: var(--sys-indigo); }

/* 行尾状态文字（比胶囊标签更安静） */
.st { font-size: 12px; font-weight: 500; color: var(--label-3); margin-top: 3px; }
.st.ok { color: var(--ok); } .st.warn { color: var(--warn); } .st.bad { color: var(--bad); }
.amt { font-size: 17px; font-weight: 600; font-variant-numeric: tabular-nums; white-space: nowrap; }
.amt-u { font-size: 13px; font-weight: 400; color: var(--label-2); margin-left: 2px; }

/* 胶囊按钮（筛选） */
.pills { display: flex; gap: 8px; align-items: center; }
.pill { display: inline-flex; align-items: center; gap: 6px; height: 32px; padding: 0 12px; border-radius: 16px; background: var(--surface); font-size: 14px; color: var(--label); white-space: nowrap; max-width: 220px; }
.pill .pill-t { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pill .caret { width: 6px; height: 6px; border-right: 1.5px solid var(--label-2); border-bottom: 1.5px solid var(--label-2); transform: rotate(45deg); margin: -3px 0 0 2px; flex: none; }
</style>
