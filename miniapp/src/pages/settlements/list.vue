<template>
  <view class="page">
    <view class="hd"><view class="hd-title">结算</view></view>
    <view class="seg">
      <view v-for="t in tabs" :key="t.v" class="seg-item" :class="{ on: status === t.v }" @tap="pick(t.v)">{{ t.t }}</view>
    </view>
    <view v-if="loaded && !items.length" class="empty"><view class="empty-title">没有结算单</view>结算单在网页端按期间生成</view>
    <view v-else class="list">
      <view v-for="s in items" :key="s.id" class="card tap sc" @tap="open(s.id)">
        <view class="sc-top">
          <view class="sc-name">{{ s.contractName }}</view>
          <text v-if="s.awaitingMyConfirmation" class="tag warn">待我确认</text>
          <text v-else class="tag" :class="tone[s.status]">{{ s.statusLabel }}</text>
        </view>
        <view class="sc-amt num">{{ money(s.totalAmount) }}<text class="metric-u">元</text></view>
        <view class="sc-foot">
          <text class="num">{{ s.periodStart }} 至 {{ s.periodEnd }}</text>
          <text v-if="s.negotiationCount" class="st warn">{{ s.negotiationCount }} 车待议价</text>
        </view>
        <view class="sc-parties">{{ s.sellerName }} → {{ s.buyerName }}</view>
      </view>
    </view>
    <view v-if="items.length" class="loading-more">{{ more ? '上拉加载更多' : `共 ${total} 张` }}</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow, onPullDownRefresh, onReachBottom, onPageScroll } from '@dcloudio/uni-app'
import { api, qs } from '../../utils/api'
import { money, STATUS_TONE as tone } from '../../utils/format'
import { largeTitle } from '../../utils/title'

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
onPageScroll(e => largeTitle(e, 'settlements', '结算'))
</script>

<style>
.list { display: flex; flex-direction: column; gap: 12px; margin-top: 12px; }
.sc-top { display: flex; align-items: center; gap: 10px; }
.sc-name { flex: 1; min-width: 0; font-size: 15px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.sc-amt { font-size: 28px; font-weight: 600; letter-spacing: -0.6px; margin-top: 10px; }
.sc-foot { display: flex; justify-content: space-between; align-items: baseline; font-size: 13px; color: var(--label-2); margin-top: 6px; }
.sc-foot .st { margin-top: 0; }
.sc-parties { font-size: 13px; color: var(--label-2); margin-top: 2px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.card.tap:active { background: var(--fill); }
</style>
