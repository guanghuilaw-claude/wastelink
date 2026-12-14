<template>
  <view v-if="s" class="page" :class="{ 'has-bar': canConfirm }">
    <view class="hero">
      <view class="small muted">结算金额</view>
      <view class="figure num">{{ money(s.totalAmount) }}<text class="figure-u">元</text></view>
      <view class="hero-tags">
        <text class="tag" :class="tone[s.status]">{{ s.statusLabel }}</text>
        <text v-if="s.negotiationCount" class="tag warn">{{ s.negotiationCount }} 车待议价</text>
      </view>
    </view>

    <view class="group">
      <view class="cell"><text class="cell-label">合同</text><view class="cell-value">{{ s.contractName }}</view></view>
      <view class="cell"><text class="cell-label">卖方</text><view class="cell-value">{{ s.sellerName }}</view><text class="tag" :class="s.sellerConfirmed ? 'ok' : 'warn'">{{ s.sellerConfirmed ? '已确认' : '待确认' }}</text></view>
      <view class="cell"><text class="cell-label">买方</text><view class="cell-value">{{ s.buyerName }}</view><text class="tag" :class="s.buyerConfirmed ? 'ok' : 'warn'">{{ s.buyerConfirmed ? '已确认' : '待确认' }}</text></view>
      <view class="cell"><text class="cell-label">期间</text><view class="cell-value num nowrap">{{ s.periodStart }} 至 {{ s.periodEnd }}</view></view>
      <view class="cell"><text class="cell-label">净重 / 计价</text><view class="cell-value num">{{ ton(s.totalNetWeight) }} / {{ ton(s.settledWeight) }} 吨</view></view>
      <view class="cell"><text class="cell-label">结算单号</text><view class="cell-value num">{{ s.settlementNo }}</view></view>
    </view>

    <view class="section-title">明细（{{ s.items.length }} 车）</view>
    <view class="group">
      <view v-for="i in s.items" :key="i.id" class="cell item">
        <view class="cell-main">
          <view class="cell-title">{{ i.plateNo }}</view>
          <view class="cell-sub">{{ i.ticketNo }} · {{ shortDt(i.weighedAt) }}</view>
          <view class="cell-sub">{{ ton(i.netWeight) }} 吨 · {{ i.calorificValue }} 大卡 · 含水 {{ i.moisture }}%</view>
          <view class="cell-sub">
            {{ i.tierLabel || '—' }} 档 · {{ i.unitPrice === null || i.unitPrice === undefined ? '单价待议' : money(i.unitPrice) + ' 元/吨' }}<text v-if="Number(i.deductionRate)">（已降 {{ Math.round(i.deductionRate * 100) }}%）</text>
          </view>
          <view v-if="i.note" class="cell-sub">{{ i.note }}</view>
        </view>
        <view class="cell-right">
          <view class="strong num">{{ money(i.amount) }}</view>
          <text class="tag" :class="RESULT[i.result].tone">{{ RESULT[i.result].text }}</text>
        </view>
      </view>
    </view>
    <view v-if="s.negotiationCount" class="footnote">有 {{ s.negotiationCount }} 车落在“双方议定”档，请在网页端填写议定价后再确认。</view>
    <view v-else-if="s.awaitingMyConfirmation && !r.isManager" class="footnote">这张结算单等待你方确认，需要负责人或主管账号操作。</view>

    <view v-if="canConfirm" class="bar">
      <button class="btn" hover-class="btn-hover" :disabled="busy" @tap="confirm">确认结算单</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { api } from '../../utils/api'
import { roles } from '../../utils/session'
import { money, ton, shortDt, STATUS_TONE as tone, RESULT } from '../../utils/format'

const s = ref(null)
const r = roles()
const busy = ref(false)
let id
const canConfirm = computed(() => s.value && s.value.awaitingMyConfirmation && r.isManager && !s.value.negotiationCount)

onLoad(q => { id = q.id; load().catch(() => {}) })
async function load() { s.value = await api('GET', '/api/settlements/' + id) }

function confirm() {
  uni.showModal({
    title: '确认这张结算单？',
    content: `金额 ${money(s.value.totalAmount)} 元。双方都确认后结算单生效，不能再修改。`,
    confirmText: '确认',
    confirmColor: '#1a7f4b',
    success: async res => {
      if (!res.confirm) return
      busy.value = true
      try {
        s.value = await api('POST', `/api/settlements/${id}/confirm`)
        uni.showToast({ title: '已确认', icon: 'success' })
      } catch (e) { /* 已提示 */ } finally { busy.value = false }
    },
  })
}
</script>

<style>
.hero { text-align: center; padding: 20px 0 18px; }
.figure { font-size: 40px; font-weight: 700; letter-spacing: -1px; margin-top: 4px; }
.figure-u { font-size: 17px; font-weight: 400; color: var(--label-2); margin-left: 4px; }
.hero-tags { display: flex; justify-content: center; gap: 6px; margin-top: 8px; }
.cell-label { flex: none; }
.item .cell-right { display: flex; flex-direction: column; align-items: flex-end; gap: 6px; }
</style>
