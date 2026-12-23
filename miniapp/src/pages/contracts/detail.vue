<template>
  <view v-if="c" class="page" :class="{ 'has-bar': canConfirm }">
    <view class="large-title">{{ c.name }}</view>
    <view class="subtitle"><text class="tag" :class="tone[c.status]">{{ c.statusLabel }}</text> <text class="small">{{ c.contractNo }}</text></view>

    <view class="section-title">双方</view>
    <view class="group">
      <view class="cell"><text class="cell-label">卖方</text><view class="cell-value">{{ c.seller.name }}</view><text class="tag" :class="c.seller.confirmed ? 'ok' : 'warn'">{{ c.seller.confirmed ? '已确认' : '待确认' }}</text></view>
      <view class="cell"><text class="cell-label">买方</text><view class="cell-value">{{ c.buyer.name }}</view><text class="tag" :class="c.buyer.confirmed ? 'ok' : 'warn'">{{ c.buyer.confirmed ? '已确认' : '待确认' }}</text></view>
    </view>

    <view class="section-title">合同信息</view>
    <view class="group">
      <view class="cell"><text class="cell-label">类型</text><view class="cell-value">{{ c.typeLabel }}</view></view>
      <view class="cell"><text class="cell-label">固废品类</text><view class="cell-value">{{ c.wasteType || '—' }}</view></view>
      <view class="cell"><text class="cell-label">有效期</text><view class="cell-value num nowrap">{{ c.startDate }} 至 {{ c.endDate }}</view></view>
      <view v-if="c.remark" class="cell"><text class="cell-label">备注</text><view class="cell-value">{{ c.remark }}</view></view>
    </view>

    <view class="section-title">价格（按低位热值，大卡）</view>
    <view class="group">
      <view v-for="(t, i) in c.tiers" :key="i" class="cell">
        <view class="cell-main num">{{ t.minCalorific }}{{ t.maxCalorific ? ' – ' + t.maxCalorific : ' 及以上' }}</view>
        <text v-if="t.rejected" class="tag bad">拒收</text>
        <text v-else-if="t.unitPrice === null || t.unitPrice === undefined" class="tag warn">双方议定</text>
        <view v-else class="num"><text class="strong">{{ money(t.unitPrice) }}</text><text class="small muted"> 元/吨</text></view>
      </view>
    </view>
    <view class="footnote">分界值归高一档。含水率超过 {{ c.moistureThreshold }}% 降价 {{ pct(c.moistureDeductionRate) }}%，超过 {{ c.moistureRejectThreshold }}% 拒收。未抽检车次视为合格，{{ c.qualifiedPrice == null ? '合同未填合格单价，结算时人工定价' : '按合格单价 ' + money(c.qualifiedPrice) + ' 元/吨计价' }}，不扣含水率。</view>

    <block v-if="c.vehicles.length || c.drivers.length">
      <view class="section-title">车辆与司机</view>
      <view class="group">
        <view v-for="v in c.vehicles" :key="'v' + v.id" class="cell"><text class="cell-label">车辆</text><view class="cell-value">{{ v.label }}</view></view>
        <view v-for="d in c.drivers" :key="'d' + d.id" class="cell"><text class="cell-label">司机</text><view class="cell-value">{{ d.label }}</view></view>
      </view>
    </block>

    <view class="section-title">本企业经办人</view>
    <view class="group">
      <view class="cell"><view class="cell-main cell-title">{{ c.assignees.length ? c.assignees.join('、') : '未分配' }}</view></view>
    </view>
    <view class="footnote">主管、操作员只能看到分配给自己的合同。负责人可在网页端合同详情里分配经办人。</view>

    <block v-if="c.type === 'SUPPLY'">
      <view class="section-title">相关</view>
      <view class="group">
        <view class="cell tap" @tap="toTickets"><view class="cell-main cell-title">本合同的磅单</view><view class="chevron" /></view>
        <view class="cell tap" @tap="go('/pages/reports/list?contractId=' + c.id)"><view class="cell-main cell-title">本合同的检测报告</view><view class="chevron" /></view>
      </view>
    </block>
    <view v-if="c.awaitingMyConfirmation && !r.isManager" class="footnote">这份合同等待你方确认，需要负责人或主管账号操作。</view>

    <view v-if="canConfirm" class="bar">
      <button class="btn" hover-class="btn-hover" :disabled="busy" @tap="confirm">确认合同</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { api } from '../../utils/api'
import { roles } from '../../utils/session'
import { money, STATUS_TONE as tone } from '../../utils/format'

const c = ref(null)
const r = roles()
const busy = ref(false)
let id
const canConfirm = computed(() => c.value && c.value.awaitingMyConfirmation && r.isManager)
const pct = v => Math.round(Number(v || 0) * 100)
const go = url => uni.navigateTo({ url })
// 磅单是标签页，不能带参数：先把筛选条件存起来再切过去
function toTickets() {
  uni.setStorageSync('wl_ticket_filter', { contractId: c.value.id, label: c.value.name })
  uni.switchTab({ url: '/pages/tickets/list' })
}

async function load() {
  c.value = await api('GET', '/api/contracts/' + id)
}

onLoad(q => { id = q.id; load().catch(() => {}) })

function confirm() {
  uni.showModal({
    title: '确认这份合同？',
    content: '确认后按合同价格结算。双方都确认后合同生效。',
    confirmText: '确认',
    confirmColor: '#1a7f4b',
    success: async res => {
      if (!res.confirm) return
      busy.value = true
      try {
        c.value = await api('POST', `/api/contracts/${id}/confirm?termsVersion=${c.value.termsVersion}`)
        uni.showToast({ title: '已确认', icon: 'success' })
      } catch (e) {
        // 已提示；对方改过条款时重新加载，让用户看到新内容
        await load().catch(() => {})
      } finally { busy.value = false }
    },
  })
}
</script>

<style>
.cell-label { color: var(--label); }
</style>
