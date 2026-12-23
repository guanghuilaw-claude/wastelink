<template>
  <view v-if="s" class="page" :class="{ 'has-bar': canConfirm || canAnswer }">
    <!-- 结算卡：整页唯一一处品牌色大面积使用 -->
    <view class="hero">
      <view class="hero-top">
        <view class="hero-name">{{ s.contractName }}</view>
        <view class="hero-st">{{ s.statusLabel }}</view>
      </view>
      <view class="hero-k">结算金额（元）</view>
      <view class="hero-v num">{{ money(s.totalAmount) }}</view>
      <view class="hero-foot num">
        <view><view class="hero-fk">期间</view>{{ s.periodStart.slice(5) }} 至 {{ s.periodEnd.slice(5) }}</view>
        <view><view class="hero-fk">计价重量</view>{{ ton(s.settledWeight) }} 吨</view>
        <view><view class="hero-fk">车次</view>{{ s.items.length }}</view>
      </view>
    </view>

    <block v-if="s.changeRequest">
      <view class="sect"><view class="sect-t">修改申请</view></view>
      <view class="group">
        <view class="cell">
          <view class="cell-main">
            <view class="cell-title">{{ s.changeRequest.byMe ? '已申请修改，等待对方同意' : s.changeRequest.requestedBy + ' 申请修改' }}</view>
            <view class="cell-sub wrap">原因：{{ s.changeRequest.reason }}</view>
          </view>
        </view>
      </view>
      <view v-if="!s.changeRequest.byMe" class="footnote">同意后结算单回到待确认，原有的双方确认作废，改完后双方重新确认；不同意则保持已确认。</view>
    </block>

    <view class="sect"><view class="sect-t">双方确认</view></view>
    <view class="group">
      <view class="cell has-tile">
        <view class="tile" :class="s.sellerConfirmed ? 'green' : 'gray'"><image src="/static/glyph/check.png" /></view>
        <view class="cell-main"><view class="cell-title">{{ s.sellerName }}</view><view class="cell-sub">卖方</view></view>
        <text class="st" :class="s.sellerConfirmed ? 'ok' : 'warn'">{{ s.sellerConfirmed ? '已确认' : '待确认' }}</text>
      </view>
      <view class="cell has-tile">
        <view class="tile" :class="s.buyerConfirmed ? 'green' : 'gray'"><image src="/static/glyph/check.png" /></view>
        <view class="cell-main"><view class="cell-title">{{ s.buyerName }}</view><view class="cell-sub">买方</view></view>
        <text class="st" :class="s.buyerConfirmed ? 'ok' : 'warn'">{{ s.buyerConfirmed ? '已确认' : '待确认' }}</text>
      </view>
    </view>
    <view v-if="s.negotiationCount" class="footnote">有 {{ s.negotiationCount }} 车待定价（双方议定档，或合同未填合格单价的未抽检车次），请在网页端填写单价后再确认。</view>
    <view v-else-if="s.awaitingMyConfirmation && !r.isManager" class="footnote">这张结算单等待你方确认，需要负责人或主管账号操作。</view>

    <view class="sect">
      <view class="sect-t">明细</view>
      <view class="sect-r num">净重 {{ ton(s.totalNetWeight) }} 吨</view>
    </view>
    <view class="group">
      <view v-for="i in s.items" :key="i.id" class="cell item">
        <view class="cell-main">
          <view class="row1">
            <text class="plate">{{ i.plateNo }}</text>
            <text class="amt">{{ money(i.amount) }}</text>
          </view>
          <view class="cell-sub num">{{ shortDt(i.weighedAt) }} · {{ ton(i.netWeight) }} 吨{{ i.calorificValue == null ? ' · 未抽检' : ' · ' + i.calorificValue + ' 大卡 · 含水 ' + i.moisture + '%' }}</view>
          <view class="cell-sub num">
            {{ i.tierLabel === '未抽检' ? '未抽检 · 合格单价' : (i.tierLabel || '—') + ' 档' }} · {{ i.unitPrice === null || i.unitPrice === undefined ? '单价待定' : money(i.unitPrice) + ' 元/吨' }}
          </view>
          <view v-if="Number(i.deductionRate)" class="st warn">含水超标，单价已降 {{ Math.round(i.deductionRate * 100) }}%</view>
          <view v-if="i.result !== 'PRICED'" class="st" :class="RESULT[i.result].tone">{{ RESULT[i.result].text }}<text v-if="i.note">：{{ i.note }}</text></view>
        </view>
      </view>
    </view>

    <view class="sect"><view class="sect-t">信息</view></view>
    <view class="group">
      <view class="cell"><text class="cell-label">结算单号</text><view class="cell-value num">{{ s.settlementNo }}</view></view>
      <view class="cell"><text class="cell-label">期间</text><view class="cell-value num nowrap">{{ s.periodStart }} 至 {{ s.periodEnd }}</view></view>
    </view>

    <view class="sect"><view class="sect-t">操作记录</view></view>
    <view class="group">
      <view v-for="l in logs" :key="l.id" class="cell">
        <view class="cell-main">
          <view class="row1"><text class="cell-title">{{ l.actionLabel }}</text><text class="cell-sub num">{{ shortDt(l.createdAt) }}</text></view>
          <view class="cell-sub wrap">{{ l.tenantName }} · {{ l.operator }}</view>
          <view v-if="l.detail" class="cell-sub wrap">{{ l.detail }}</view>
          <view v-if="l.reason" class="cell-sub wrap">原因：{{ l.reason }}</view>
        </view>
      </view>
    </view>
    <view class="footnote">每一步操作都会记录，不能修改或删除。</view>

    <view v-if="canAnswer" class="bar two">
      <button class="btn secondary" hover-class="btn-hover" :disabled="busy" @tap="answer(false)">不同意</button>
      <button class="btn" hover-class="btn-hover" :disabled="busy" @tap="answer(true)">同意修改</button>
    </view>
    <view v-else-if="canConfirm" class="bar">
      <button class="btn" hover-class="btn-hover" :disabled="busy" @tap="confirm">确认结算单</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { api } from '../../utils/api'
import { roles } from '../../utils/session'
import { money, ton, shortDt, RESULT } from '../../utils/format'

const s = ref(null)
const r = roles()
const busy = ref(false)
let id
const logs = ref([])
const canConfirm = computed(() => s.value && s.value.awaitingMyConfirmation && r.isManager && !s.value.negotiationCount)
const canAnswer = computed(() => s.value && s.value.changeRequest && !s.value.changeRequest.byMe && r.isManager)

onLoad(q => { id = q.id; load().catch(() => {}) })
async function load() {
  const [a, b] = await Promise.all([api('GET', '/api/settlements/' + id), api('GET', `/api/settlements/${id}/logs`)])
  s.value = a
  logs.value = b
}

function answer(yes) {
  uni.showModal({
    title: yes ? '同意修改？' : '不同意修改？',
    content: yes ? '结算单回到待确认，原有的双方确认作废，改完后双方需重新确认。' : '结算单保持已确认。',
    confirmText: yes ? '同意' : '不同意',
    confirmColor: '#1a7f4b',
    success: async res => {
      if (!res.confirm) return
      busy.value = true
      try {
        await api('POST', `/api/settlements/${id}/change-request/${yes ? 'approve' : 'reject'}`, {})
        uni.showToast({ title: '已处理', icon: 'success' })
        await load()
      } catch (e) { /* 已提示 */ } finally { busy.value = false }
    },
  })
}

function confirm() {
  uni.showModal({
    title: '确认这张结算单？',
    content: `金额 ${money(s.value.totalAmount)} 元。双方都确认后结算单生效，之后如需修改须经双方同意。`,
    confirmText: '确认',
    confirmColor: '#1a7f4b',
    success: async res => {
      if (!res.confirm) return
      busy.value = true
      try {
        await api('POST', `/api/settlements/${id}/confirm?revision=${s.value.revision}`)
        uni.showToast({ title: '已确认', icon: 'success' })
        await load()
      } catch (e) {
        // 已提示；对方改过价时重新加载，让用户看到新金额
        await load().catch(() => {})
      } finally { busy.value = false }
    },
  })
}
</script>

<style>
.hero { margin-top: 8px; border-radius: 20px; padding: 18px 18px 16px; color: #fff; background: linear-gradient(160deg, var(--hero) 0%, var(--hero-2) 100%); box-shadow: 0 10px 28px -12px rgba(15, 80, 45, 0.55); }
.hero-top { display: flex; align-items: center; gap: 10px; }
.hero-name { flex: 1; min-width: 0; font-size: 15px; font-weight: 600; opacity: 0.92; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.hero-st { flex: none; font-size: 12px; font-weight: 600; padding: 3px 9px; border-radius: 10px; background: rgba(255, 255, 255, 0.2); }
.hero-k { font-size: 13px; opacity: 0.75; margin-top: 22px; }
.hero-v { font-size: 38px; font-weight: 700; letter-spacing: -1px; line-height: 1.15; margin-top: 2px; }
.hero-foot { display: flex; justify-content: space-between; margin-top: 20px; padding-top: 12px; border-top: 0.5px solid rgba(255, 255, 255, 0.25); font-size: 15px; font-weight: 600; }
.hero-fk { font-size: 12px; font-weight: 400; opacity: 0.75; margin-bottom: 2px; }
.row1 { display: flex; justify-content: space-between; align-items: baseline; gap: 12px; }
.plate { font-size: 17px; font-weight: 600; letter-spacing: 0.5px; }
.item .cell-sub { white-space: normal; }
.cell-label { flex: none; }
.wrap { white-space: normal; }
.bar.two { display: flex; gap: 12px; }
.bar.two .btn { flex: 1; }
</style>
