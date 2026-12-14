<template>
  <view class="page">
    <view class="seg">
      <view v-for="t in tabs" :key="t.v" class="seg-item" :class="{ on: status === t.v }" @tap="pick(t.v)">{{ t.t }}</view>
    </view>
    <view v-if="loaded && !items.length" class="empty"><view class="empty-title">没有结算单</view>结算单在网页端按期间生成</view>
    <view v-else class="group list">
      <view v-for="s in items" :key="s.id" class="cell tap" @tap="open(s.id)">
        <view class="cell-main">
          <view class="cell-title">{{ s.contractName }}</view>
          <view class="cell-sub">{{ s.sellerName }} → {{ s.buyerName }}</view>
          <view class="cell-sub">{{ s.periodStart }} 至 {{ s.periodEnd }}</view>
          <view class="tags">
            <text class="tag" :class="tone[s.status]">{{ s.statusLabel }}</text>
            <text v-if="s.awaitingMyConfirmation" class="tag warn">待我确认</text>
            <text v-if="s.negotiationCount" class="tag warn">{{ s.negotiationCount }} 车待议价</text>
          </view>
        </view>
        <view class="cell-right"><view class="amount num">{{ money(s.totalAmount) }}</view><view class="small muted">元</view></view>
        <view class="chevron" />
      </view>
    </view>
    <view v-if="items.length" class="loading-more">{{ more ? '上拉加载更多' : `共 ${total} 张` }}</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow, onPullDownRefresh, onReachBottom } from '@dcloudio/uni-app'
import { api, qs } from '../../utils/api'
import { money, STATUS_TONE as tone } from '../../utils/format'

const tabs = [{ v: '', t: '全部' }, { v: 'PENDING', t: '待确认' }, { v: 'CONFIRMED', t: '已确认' }, { v: 'CANCELLED', t: '已作废' }]
const status = ref('')
const items = ref([])
const total = ref(0)
const loaded = ref(false)
const more = ref(false)
let page = 0

async function load(reset) {
  if (reset) page = 0
  const r = await api('GET', '/api/settlements' + qs({ status: status.value, page, size: 20 }))
  items.value = reset ? r.items : items.value.concat(r.items)
  total.value = r.total
  more.value = items.value.length < r.total
  loaded.value = true
}
const reload = () => load(true).catch(() => {})
function pick(v) { status.value = v; reload() }
const open = id => uni.navigateTo({ url: '/pages/settlements/detail?id=' + id })

onShow(reload)
onPullDownRefresh(() => load(true).catch(() => {}).finally(() => uni.stopPullDownRefresh()))
onReachBottom(() => { if (more.value) { page++; load(false).catch(() => page--) } })
</script>

<style>
.list { margin-top: 8px; }
.tags { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 6px; }
.amount { font-size: 20px; font-weight: 600; }
</style>
