<template>
  <view class="page" :class="{ 'has-bar': r.isPlant }">
    <view class="search">
      <input v-model.trim="plateNo" placeholder="搜索车牌号" placeholder-class="input-placeholder" confirm-type="search" @confirm="reload" />
    </view>
    <view class="group filters">
      <picker :range="contractNames" :value="contractIndex" @change="onContract">
        <view class="cell tap"><text class="cell-label">合同</text><view class="picker-value">{{ contractLabel }}</view><view class="chevron" /></view>
      </picker>
      <view class="cell">
        <text class="cell-label">日期</text>
        <view class="dates">
          <picker mode="date" :value="from" :end="to" @change="e => { from = e.detail.value; reload() }"><view class="date">{{ from }}</view></picker>
          <text class="muted">至</text>
          <picker mode="date" :value="to" :start="from" @change="e => { to = e.detail.value; reload() }"><view class="date">{{ to }}</view></picker>
        </view>
      </view>
    </view>

    <view class="section-title">{{ loaded ? `共 ${total} 张` : '' }}</view>
    <view v-if="loaded && !items.length" class="empty"><view class="empty-title">没有磅单</view>换个日期或合同试试</view>
    <view v-else class="group">
      <view v-for="t in items" :key="t.id" class="cell" :class="{ tap: r.isPlant }" @tap="edit(t)">
        <view class="cell-main">
          <view class="cell-title">{{ t.plateNo }}<text v-if="t.driverName" class="muted small driver">{{ t.driverName }}</text></view>
          <view class="cell-sub">{{ t.ticketNo }} · {{ shortDt(t.weighedAt) }}</view>
          <view class="quality">
            <block v-if="t.qualityReportId">
              <text class="small muted">{{ t.calorificValue }} 大卡 · 含水 {{ t.moisture }}%</text>
              <text class="tag" :class="t.reportStatus === '已确认' ? 'ok' : 'warn'">{{ t.reportStatus }}</text>
            </block>
            <text v-else class="tag">无检测报告</text>
          </view>
        </view>
        <view class="cell-right"><view class="weight num">{{ ton(t.netWeight) }}</view><view class="small muted">吨</view></view>
        <view v-if="r.isPlant" class="chevron" />
      </view>
    </view>
    <view v-if="more" class="loading-more">上拉加载更多</view>

    <view v-if="r.isPlant" class="bar">
      <button class="btn" hover-class="btn-hover" @tap="add">录入磅单</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow, onPullDownRefresh, onReachBottom } from '@dcloudio/uni-app'
import { api, qs } from '../../utils/api'
import { roles } from '../../utils/session'
import { ton, shortDt, today, monthStart } from '../../utils/format'

const r = ref(roles())
const plateNo = ref('')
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
    from.value = '2000-01-01'
  }
  try { if (!contracts.value.length) await loadContracts() } catch (e) { /* 已提示 */ }
  reload()
})
onPullDownRefresh(() => load(true).catch(() => {}).finally(() => uni.stopPullDownRefresh()))
onReachBottom(() => { if (more.value) { page++; load(false).catch(() => page--) } })
</script>

<style>
.filters { margin-top: 8px; }
.filters .cell-label { width: 48px; }
.dates { flex: 1; display: flex; align-items: center; justify-content: flex-end; gap: 8px; }
.date { background: var(--fill); border-radius: 7px; padding: 4px 10px; font-size: 15px; font-variant-numeric: tabular-nums; white-space: nowrap; }
.driver { margin-left: 8px; }
.quality { display: flex; align-items: center; gap: 8px; margin-top: 4px; }
.weight { font-size: 20px; font-weight: 600; }
</style>
