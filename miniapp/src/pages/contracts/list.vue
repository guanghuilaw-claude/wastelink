<template>
  <view class="page">
    <view class="hd"><view class="hd-title">合同</view></view>
    <view class="search">
      <input v-model.trim="keyword" placeholder="搜索合同名称或编号" placeholder-class="input-placeholder" confirm-type="search" @confirm="reload" />
    </view>
    <view class="seg">
      <view v-for="t in tabs" :key="t.v" class="seg-item" :class="{ on: status === t.v }" @tap="pick(t.v)">{{ t.t }}</view>
    </view>

    <view v-if="loaded && !items.length" class="empty"><view class="empty-title">没有合同</view>合同在网页端新建，对方确认后生效</view>
    <view v-else class="group list">
      <view v-for="c in items" :key="c.id" class="cell tap has-lg" @tap="open(c.id)">
        <view class="tile lg" :class="c.type === 'SUPPLY' ? 'indigo' : 'teal'"><image src="/static/glyph/doc.png" /></view>
        <view class="cell-main">
          <view class="cell-title strong">{{ c.name }}</view>
          <view class="cell-sub">{{ c.sellerName }} → {{ c.buyerName }}</view>
          <view class="cell-sub num">{{ c.typeLabel }} · {{ c.startDate }} 至 {{ c.endDate }}</view>
        </view>
        <view class="tags">
          <text v-if="c.awaitingMyConfirmation" class="tag warn">待我确认</text>
          <text v-else class="st" :class="tone[c.status]">{{ c.statusLabel }}</text>
        </view>
        <view class="chevron" />
      </view>
    </view>
    <view v-if="items.length" class="loading-more">{{ more ? '上拉加载更多' : `共 ${total} 份` }}</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow, onPullDownRefresh, onReachBottom, onPageScroll } from '@dcloudio/uni-app'
import { largeTitle } from '../../utils/title'
import { api, qs } from '../../utils/api'
import { STATUS_TONE as tone } from '../../utils/format'

const tabs = [{ v: '', t: '全部' }, { v: 'PENDING', t: '待确认' }, { v: 'ACTIVE', t: '生效中' }, { v: 'TERMINATED', t: '已终止' }]
const status = ref('')
const keyword = ref('')
const items = ref([])
const total = ref(0)
const loaded = ref(false)
const more = ref(false)
let page = 0

async function load(reset) {
  if (reset) page = 0
  const r = await api('GET', '/api/contracts' + qs({ status: status.value, keyword: keyword.value, page, size: 20 }))
  items.value = reset ? r.items : items.value.concat(r.items)
  total.value = r.total
  more.value = items.value.length < r.total
  loaded.value = true
}
const reload = () => load(true).catch(() => {})
function pick(v) { status.value = v; reload() }
const open = id => uni.navigateTo({ url: '/pages/contracts/detail?id=' + id })

onShow(reload)
onPullDownRefresh(() => load(true).catch(() => {}).finally(() => uni.stopPullDownRefresh()))
onReachBottom(() => { if (more.value) { page++; load(false).catch(() => page--) } })
onPageScroll(e => largeTitle(e, 'contracts', '合同'))
</script>

<style>
.list { margin-top: 8px; }
.tags { display: flex; flex-direction: column; align-items: flex-end; gap: 4px; flex: none; align-self: flex-start; margin-top: 2px; }
.tags .st { margin-top: 0; }
</style>
