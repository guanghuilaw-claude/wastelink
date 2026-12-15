<template>
  <view class="page" :class="{ 'has-bar': r.isPlant }">
    <view class="hd">
      <view class="hd-title">磅单</view>
    </view>

    <view class="search">
      <input v-model.trim="plateNo" placeholder="搜索车牌号" placeholder-class="input-placeholder" confirm-type="search" @confirm="reload" />
    </view>

    <view class="seg">
      <view v-for="p in periods" :key="p.v" class="seg-item" :class="{ on: period === p.v }" @tap="pickPeriod(p.v)">{{ p.t }}</view>
    </view>

    <view class="pills filters">
      <picker :range="contractNames" :value="contractIndex" @change="onContract">
        <view class="pill"><text class="pill-t">{{ contractLabel }}</text><view class="caret" /></view>
      </picker>
      <block v-if="period === 'custom'">
        <picker mode="date" :value="from" :end="to" @change="e => { from = e.detail.value; reload() }"><view class="pill num">{{ from }}</view></picker>
        <text class="muted small">至</text>
        <picker mode="date" :value="to" :start="from" @change="e => { to = e.detail.value; reload() }"><view class="pill num">{{ to }}</view></picker>
      </block>
    </view>

    <view v-if="loaded && !items.length" class="empty"><view class="empty-title">没有磅单</view>换个日期或合同试试</view>

    <!-- 按日期分组，组头显示当天车数和净重 -->
    <view v-for="d in days" :key="d.date">
      <view class="sect">
        <view class="sect-t">{{ d.label }}</view>
        <view class="sect-r num">{{ d.count }} 车 · {{ ton(d.net) }} 吨</view>
      </view>
      <view class="group">
        <view v-for="t in d.items" :key="t.id" class="cell has-lg" :class="{ tap: r.isPlant }" @tap="edit(t)">
          <view class="tile lg soft">{{ t.plateNo.slice(0, 1) }}</view>
          <view class="cell-main">
            <view class="cell-title plate">{{ t.plateNo }}</view>
            <view class="cell-sub num">{{ time(t.weighedAt) }}<text v-if="t.driverName"> · {{ t.driverName }}</text> · {{ t.ticketNo }}</view>
          </view>
          <view class="cell-right">
            <view><text class="amt">{{ ton(t.netWeight) }}</text><text class="amt-u">吨</text></view>
            <view class="st" :class="quality(t).tone">{{ quality(t).text }}</view>
          </view>
        </view>
      </view>
    </view>
    <view v-if="items.length" class="loading-more">{{ more ? '上拉加载更多' : `共 ${total} 张` }}</view>

    <view v-if="r.isPlant" class="bar">
      <button class="btn" hover-class="btn-hover" @tap="add">录入磅单</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow, onPullDownRefresh, onReachBottom, onPageScroll } from '@dcloudio/uni-app'
import { api, qs } from '../../utils/api'
import { roles } from '../../utils/session'
import { ton, dt, today, monthStart } from '../../utils/format'
import { largeTitle, todayLabel } from '../../utils/title'

const periods = [{ v: 'today', t: '今天' }, { v: 'week', t: '近 7 天' }, { v: 'month', t: '本月' }, { v: 'custom', t: '自定义' }]
const r = ref(roles())
const plateNo = ref('')
const period = ref('month')
const from = ref(monthStart())
const to = ref(today())
const contracts = ref([])
const contractId = ref('')
const items = ref([])
const total = ref(0)
const loaded = ref(false)
const more = ref(false)
let page = 0

const contractNames = computed(() => ['全部合同', ...contracts.value.map(c => c.name)])
const contractIndex = computed(() => Math.max(0, contracts.value.findIndex(c => c.id === contractId.value) + 1))
const contractLabel = computed(() => contractIndex.value ? contracts.value[contractIndex.value - 1].name : '全部合同')

function daysAgo(n) {
  const [y, m, d] = today().split('-').map(Number)
  return new Date(Date.UTC(y, m - 1, d - n)).toISOString().slice(0, 10)
}

const days = computed(() => {
  const t = today(), y = daysAgo(1), map = new Map()
  for (const it of items.value) {
    const date = dt(it.weighedAt).slice(0, 10)
    if (!map.has(date)) {
      const label = date === t ? '今天' : date === y ? '昨天' : todayLabel(date).replace('星期', '周')
      map.set(date, { date, label, items: [], count: 0, net: 0 })
    }
    const g = map.get(date)
    g.items.push(it); g.count++; g.net += Number(it.netWeight) || 0
  }
  return [...map.values()]
})

const time = v => dt(v).slice(11)

function quality(t) {
  if (!t.qualityReportId) return { text: '无检测报告 · 未抽检', tone: '' }
  return { text: `${t.calorificValue} 大卡 · 含水 ${t.moisture}%`, tone: t.reportStatus === '已确认' ? 'ok' : 'warn' }
}

async function loadContracts() {
  const res = await api('GET', '/api/contracts?size=100')
  contracts.value = res.items
}

async function load(reset) {
  if (reset) page = 0
  const res = await api('GET', '/api/tickets' + qs({ contractId: contractId.value, from: from.value, to: to.value, plateNo: plateNo.value, page, size: 20 }))
  items.value = reset ? res.items : items.value.concat(res.items)
  total.value = res.total
  more.value = items.value.length < res.total
  loaded.value = true
}
const reload = () => load(true).catch(() => {})

function pickPeriod(v) {
  period.value = v
  if (v === 'today') { from.value = today(); to.value = today() }
  if (v === 'week') { from.value = daysAgo(6); to.value = today() }
  if (v === 'month') { from.value = monthStart(); to.value = today() }
  reload()
}

function onContract(e) {
  const i = Number(e.detail.value)
  contractId.value = i ? contracts.value[i - 1].id : ''
  reload()
}

function add() { uni.navigateTo({ url: '/pages/tickets/form' }) }
function edit(t) {
  if (!r.value.isPlant) return
  uni.setStorageSync('wl_ticket_edit', t)
  uni.navigateTo({ url: '/pages/tickets/form?id=' + t.id })
}

onShow(async () => {
  r.value = roles()
  const f = uni.getStorageSync('wl_ticket_filter')
  if (f) {
    uni.removeStorageSync('wl_ticket_filter')
    contractId.value = f.contractId
    period.value = 'custom'
    from.value = '2000-01-01'
    to.value = today()
  }
  try { if (!contracts.value.length) await loadContracts() } catch (e) { /* 已提示 */ }
  reload()
})
onPullDownRefresh(() => load(true).catch(() => {}).finally(() => uni.stopPullDownRefresh()))
onReachBottom(() => { if (more.value) { page++; load(false).catch(() => page--) } })
onPageScroll(e => largeTitle(e, 'tickets', '磅单'))
</script>

<style>
.filters { margin-top: 10px; flex-wrap: wrap; }
.plate { font-weight: 600; letter-spacing: 0.5px; }
.cell-right { text-align: right; }
</style>
