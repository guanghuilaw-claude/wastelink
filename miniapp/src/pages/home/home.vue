<template>
  <view class="page">
    <view class="hd">
      <view class="hd-eyebrow">{{ dateLabel }}</view>
      <view class="hd-title">你好，{{ acc.displayName }}</view>
      <view class="hd-sub">{{ acc.tenantName }} · {{ acc.roleLabel }}</view>
    </view>

    <!-- 需要我处理的事放最上面 -->
    <view v-if="todoCount" class="todo">
      <view class="todo-hd">
        <view class="todo-badge">{{ todoCount }}</view>
        <view class="todo-t">等你确认</view>
      </view>
      <view class="group">
        <view v-for="c in todoC" :key="'c' + c.id" class="cell tap has-lg" @tap="go('/pages/contracts/detail?id=' + c.id)">
          <view class="tile lg indigo"><image src="/static/glyph/doc.png" /></view>
          <view class="cell-main">
            <view class="cell-title">{{ c.name }}</view>
            <view class="cell-sub">合同 · {{ c.sellerName }}</view>
          </view>
          <view class="chevron" />
        </view>
        <view v-for="x in todoR" :key="'r' + x.id" class="cell tap has-lg" @tap="go('/pages/reports/list?contractId=' + x.contractId)">
          <view class="tile lg teal"><image src="/static/glyph/flask.png" /></view>
          <view class="cell-main">
            <view class="cell-title">{{ x.contractName }}</view>
            <view class="cell-sub num">检测报告 · {{ x.calorificValue }} 大卡 · 含水 {{ x.moisture }}%</view>
          </view>
          <view class="chevron" />
        </view>
        <view v-for="s in todoS" :key="'s' + s.id" class="cell tap has-lg" @tap="go('/pages/settlements/detail?id=' + s.id)">
          <view class="tile lg brand"><image src="/static/glyph/card.png" /></view>
          <view class="cell-main">
            <view class="cell-title">{{ s.contractName }}</view>
            <view class="cell-sub num">结算 · {{ s.periodStart.slice(5) }} 至 {{ s.periodEnd.slice(5) }}</view>
          </view>
          <view class="cell-right"><text class="amt">{{ money(s.totalAmount) }}</text></view>
          <view class="chevron" />
        </view>
      </view>
      <view v-if="!r.isManager" class="footnote">确认合同和结算单需要负责人或主管账号。</view>
    </view>

    <view class="sect">
      <view class="sect-t">本月</view>
      <view class="sect-r num">{{ range }}</view>
    </view>
    <view class="metrics">
      <view class="metric">
        <view class="metric-k k-green"><view class="dot" />过磅净重</view>
        <view class="metric-v">{{ ton(o.netWeight) }}<text class="metric-u">吨</text></view>
      </view>
      <view class="metric">
        <view class="metric-k k-blue"><view class="dot" />过磅车次</view>
        <view class="metric-v">{{ o.ticketCount ?? '—' }}<text class="metric-u">车</text></view>
      </view>
      <view class="metric">
        <view class="metric-k k-orange"><view class="dot" />未结算</view>
        <view class="metric-v">{{ o.unsettledTicketCount ?? '—' }}<text class="metric-u">车</text></view>
      </view>
      <view class="metric">
        <view class="metric-k k-indigo"><view class="dot" />{{ r.isPlant ? '应付' : '应收' }}</view>
        <view class="metric-v">{{ money(r.isPlant ? o.payable : o.receivable) }}<text class="metric-u">元</text></view>
      </view>
    </view>

    <view class="sect"><view class="sect-t">常用</view></view>
    <view class="group">
      <view v-if="r.isPlant" class="cell tap has-tile" @tap="go('/pages/tickets/form')">
        <view class="tile green"><image src="/static/glyph/truck.png" /></view>
        <view class="cell-main cell-title">录入磅单</view><view class="chevron" />
      </view>
      <view class="cell tap has-tile" @tap="go('/pages/reports/upload')">
        <view class="tile blue"><image src="/static/glyph/camera.png" /></view>
        <view class="cell-main cell-title">拍照上传检测报告</view><view class="chevron" />
      </view>
      <view class="cell tap has-tile" @tap="go('/pages/reports/list')">
        <view class="tile teal"><image src="/static/glyph/flask.png" /></view>
        <view class="cell-main cell-title">检测报告</view><view class="chevron" />
      </view>
    </view>

    <view v-if="loaded && !todoCount" class="done">
      <view class="done-ico"><image src="/static/glyph/check.png" /></view>
      <view class="done-t">没有待确认的事项</view>
      <view class="done-s">{{ reviewsReports ? '合同、结算单和检测报告' : '合同和结算单' }}需要你确认时会出现在这里</view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow, onPullDownRefresh, onPageScroll } from '@dcloudio/uni-app'
import { apiAll, api } from '../../utils/api'
import { account, roles, token } from '../../utils/session'
import { money, ton, today, monthStart } from '../../utils/format'
import { largeTitle, todayLabel } from '../../utils/title'

const acc = ref(account() || {})
const r = ref(roles())
const o = ref({})
const todoC = ref([])
const todoS = ref([])
const todoR = ref([])
const todoCount = computed(() => todoC.value.length + todoS.value.length + todoR.value.length)
const reviewsReports = computed(() => r.value.isPlant && r.value.isManager)
const loaded = ref(false)
const range = computed(() => `${monthStart().slice(5)} 至 ${today().slice(5)}`)
const dateLabel = computed(() => todayLabel(today()))

async function load() {
  if (!token()) return
  acc.value = account() || {}
  r.value = roles()
  const [ov, cs, ss, rs] = await Promise.all([
    api('GET', `/api/stats/overview?from=${monthStart()}&to=${today()}`),
    apiAll('/api/contracts?status=PENDING&size=100'),
    apiAll('/api/settlements?status=PENDING&size=100'),
    reviewsReports.value ? api('GET', '/api/quality-reports/pending') : [],
  ])
  o.value = ov
  todoC.value = cs.filter(c => c.awaitingMyConfirmation)
  todoS.value = ss.filter(s => s.awaitingMyConfirmation)
  todoR.value = rs
  loaded.value = true
  const n = todoCount.value
  if (n) uni.setTabBarBadge({ index: 0, text: String(n) })
  else uni.removeTabBarBadge({ index: 0 })
}

const go = url => uni.navigateTo({ url })

onShow(() => load().catch(() => {}))
onPullDownRefresh(() => load().catch(() => {}).finally(() => uni.stopPullDownRefresh()))
onPageScroll(e => largeTitle(e, 'home', '首页'))
</script>

<style>
.todo { margin-top: 6px; }
.todo-hd { display: flex; align-items: center; gap: 8px; margin: 0 4px 8px; }
.todo-badge { min-width: 22px; height: 22px; border-radius: 11px; background: var(--sys-orange); color: #fff; font-size: 13px; font-weight: 700; display: flex; align-items: center; justify-content: center; padding: 0 6px; box-sizing: border-box; }
.todo-t { font-size: 20px; font-weight: 700; letter-spacing: -0.3px; }
.done { display: flex; flex-direction: column; align-items: center; padding: 36px 24px 8px; text-align: center; }
.done-ico { width: 44px; height: 44px; border-radius: 22px; background: var(--accent); display: flex; align-items: center; justify-content: center; }
.done-ico image { width: 24px; height: 24px; }
.done-t { font-size: 17px; font-weight: 600; margin-top: 12px; }
.done-s { font-size: 13px; color: var(--label-2); margin-top: 4px; }
</style>
