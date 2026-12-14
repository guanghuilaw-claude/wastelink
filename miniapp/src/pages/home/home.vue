<template>
  <view class="page">
    <view class="large-title">你好，{{ acc.displayName }}</view>
    <view class="subtitle">{{ acc.tenantName }} · {{ acc.roleLabel }}</view>

    <view class="section-title">本月 {{ range }}</view>
    <view class="stats">
      <view class="stat"><view class="stat-k">过磅车次</view><view class="stat-v">{{ o.ticketCount ?? '—' }}<text class="stat-u">车</text></view></view>
      <view class="stat"><view class="stat-k">过磅净重</view><view class="stat-v">{{ ton(o.netWeight) }}<text class="stat-u">吨</text></view></view>
      <view class="stat"><view class="stat-k">未结算</view><view class="stat-v">{{ o.unsettledTicketCount ?? '—' }}<text class="stat-u">车</text></view></view>
      <view class="stat" v-if="!r.isPlant"><view class="stat-k">应收</view><view class="stat-v">{{ money(o.receivable) }}<text class="stat-u">元</text></view></view>
      <view class="stat" v-if="!r.isSupplier"><view class="stat-k">应付</view><view class="stat-v">{{ money(o.payable) }}<text class="stat-u">元</text></view></view>
    </view>

    <view class="section-title">常用</view>
    <view class="group">
      <view v-if="r.isPlant" class="cell tap" @tap="go('/pages/tickets/form')">
        <view class="cell-main cell-title">录入磅单</view><view class="chevron" />
      </view>
      <view v-if="!r.isSupplier" class="cell tap" @tap="go('/pages/reports/upload')">
        <view class="cell-main cell-title">拍照上传检测报告</view><view class="chevron" />
      </view>
      <view class="cell tap" @tap="go('/pages/reports/list')">
        <view class="cell-main cell-title">检测报告</view><view class="chevron" />
      </view>
    </view>

    <view class="section-title">待我确认</view>
    <view v-if="loaded && !todoC.length && !todoS.length" class="group">
      <view class="empty"><view class="empty-title">都处理完了</view>没有需要你确认的合同和结算单</view>
    </view>
    <view v-else class="group">
      <view v-for="c in todoC" :key="'c' + c.id" class="cell tap" @tap="go('/pages/contracts/detail?id=' + c.id)">
        <view class="cell-main">
          <view class="cell-title">{{ c.name }}</view>
          <view class="cell-sub">合同 · {{ c.sellerName }} → {{ c.buyerName }}</view>
        </view>
        <text class="tag warn">待确认</text><view class="chevron" />
      </view>
      <view v-for="s in todoS" :key="'s' + s.id" class="cell tap" @tap="go('/pages/settlements/detail?id=' + s.id)">
        <view class="cell-main">
          <view class="cell-title">{{ s.contractName }}</view>
          <view class="cell-sub">结算 · {{ s.periodStart }} 至 {{ s.periodEnd }}</view>
        </view>
        <view class="cell-right"><view class="strong num">{{ money(s.totalAmount) }}</view><view class="small muted">元</view></view>
        <view class="chevron" />
      </view>
    </view>
    <view v-if="todoC.length || todoS.length" class="footnote">确认合同和结算单需要负责人或主管账号。</view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { api } from '../../utils/api'
import { account, roles, token } from '../../utils/session'
import { money, ton, today, monthStart } from '../../utils/format'

const acc = ref(account() || {})
const r = ref(roles())
const o = ref({})
const todoC = ref([])
const todoS = ref([])
const loaded = ref(false)
const range = computed(() => `${monthStart().slice(5)} 至 ${today().slice(5)}`)

async function load() {
  if (!token()) return
  acc.value = account() || {}
  r.value = roles()
  const [ov, cs, ss] = await Promise.all([
    api('GET', `/api/stats/overview?from=${monthStart()}&to=${today()}`),
    api('GET', '/api/contracts?status=PENDING&size=50'),
    api('GET', '/api/settlements?status=PENDING&size=50'),
  ])
  o.value = ov
  todoC.value = cs.items.filter(c => c.awaitingMyConfirmation)
  todoS.value = ss.items.filter(s => s.awaitingMyConfirmation)
  loaded.value = true
  const n = todoC.value.length + todoS.value.length
  if (n) uni.setTabBarBadge({ index: 0, text: String(n) })
  else uni.removeTabBarBadge({ index: 0 })
}

const go = url => uni.navigateTo({ url })

onShow(() => load().catch(() => {}))
onPullDownRefresh(() => load().catch(() => {}).finally(() => uni.stopPullDownRefresh()))
</script>
