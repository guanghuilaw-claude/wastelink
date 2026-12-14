<template>
  <view class="page has-bar">
    <view class="section-title">合同</view>
    <view class="group">
      <picker :range="contractNames" :value="contractIndex" :disabled="!!id" @change="e => (form.contractId = contracts[Number(e.detail.value)].id)">
        <view class="cell tap">
          <text class="cell-label">供货合同</text>
          <view class="picker-value" :class="{ placeholder: contractIndex < 0 }">{{ contractIndex < 0 ? '请选择' : contracts[contractIndex].name }}</view>
          <view v-if="!id" class="chevron" />
        </view>
      </picker>
    </view>

    <view class="section-title">磅单</view>
    <view class="group">
      <view class="cell"><text class="cell-label">磅单号</text><input v-model.trim="form.ticketNo" placeholder="必填" placeholder-class="input-placeholder" maxlength="60" /></view>
      <view class="cell"><text class="cell-label">车牌号</text><input v-model.trim="form.plateNo" placeholder="必填，如 浙A88888" placeholder-class="input-placeholder" maxlength="20" @blur="form.plateNo = form.plateNo.toUpperCase()" /></view>
      <view class="cell"><text class="cell-label">司机</text><input v-model.trim="form.driverName" placeholder="选填" placeholder-class="input-placeholder" maxlength="50" /></view>
      <view class="cell">
        <text class="cell-label">过磅时间</text>
        <view class="dates">
          <picker mode="date" :value="date" :end="today()" @change="e => (date = e.detail.value)"><view class="date">{{ date }}</view></picker>
          <picker mode="time" :value="time" @change="e => (time = e.detail.value)"><view class="date">{{ time }}</view></picker>
        </view>
      </view>
    </view>

    <view class="section-title">重量（吨）</view>
    <view class="group">
      <view class="cell"><text class="cell-label">毛重</text><input v-model="form.grossWeight" type="digit" placeholder="0.000" placeholder-class="input-placeholder" /></view>
      <view class="cell"><text class="cell-label">皮重</text><input v-model="form.tareWeight" type="digit" placeholder="0.000" placeholder-class="input-placeholder" /></view>
      <view class="cell"><text class="cell-label">净重</text><view class="cell-value net num" :class="{ bad: net !== null && net <= 0 }">{{ net === null ? '—' : ton(net) }}</view></view>
    </view>
    <view class="footnote">净重 = 毛重 − 皮重，保存时自动计算。</view>

    <view class="section-title">备注</view>
    <view class="group"><view class="cell"><textarea v-model="form.remark" placeholder="选填" placeholder-class="input-placeholder" maxlength="500" /></view></view>

    <view v-if="id" class="group danger-group">
      <view class="cell tap danger-text" @tap="remove">删除这张磅单</view>
    </view>

    <view class="bar">
      <button class="btn" hover-class="btn-hover" :disabled="busy" @tap="save">{{ busy ? '正在保存…' : '保存' }}</button>
    </view>
  </view>
</template>

<script setup>
import { ref, reactive, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { api } from '../../utils/api'
import { ton, today, nowTime, dt } from '../../utils/format'

const id = ref('')
const busy = ref(false)
const contracts = ref([])
const form = reactive({ contractId: null, ticketNo: '', plateNo: '', driverName: '', grossWeight: '', tareWeight: '', remark: '' })
const date = ref(today())
const time = ref(nowTime())

const contractNames = computed(() => contracts.value.map(c => `${c.name}（${c.sellerName}）`))
// 选中后只显示合同名，长名字不折行
const contractIndex = computed(() => contracts.value.findIndex(c => c.id === form.contractId))
const net = computed(() => {
  if (form.grossWeight === '' || form.tareWeight === '') return null
  const g = Number(form.grossWeight), t = Number(form.tareWeight)
  return Number.isNaN(g) || Number.isNaN(t) ? null : Math.round((g - t) * 1000) / 1000
})

onLoad(async q => {
  if (q.id) {
    id.value = q.id
    uni.setNavigationBarTitle({ title: '修改磅单' })
    const t = uni.getStorageSync('wl_ticket_edit') || {}
    Object.assign(form, {
      contractId: t.contractId, ticketNo: t.ticketNo, plateNo: t.plateNo, driverName: t.driverName || '',
      grossWeight: String(t.grossWeight), tareWeight: String(t.tareWeight), remark: t.remark || '',
    })
    const w = dt(t.weighedAt)
    date.value = w.slice(0, 10)
    time.value = w.slice(11, 16)
  }
  const res = await api('GET', '/api/contracts?status=ACTIVE&type=SUPPLY&size=100')
  contracts.value = res.items
  if (!id.value && res.items.length === 1) form.contractId = res.items[0].id
})

function check() {
  if (!form.contractId) return '请选择供货合同'
  if (!form.ticketNo) return '请填写磅单号'
  if (!form.plateNo) return '请填写车牌号'
  if (!(Number(form.grossWeight) > 0)) return '毛重必须大于 0'
  if (form.tareWeight === '' || Number(form.tareWeight) < 0) return '请填写皮重'
  if (net.value === null || net.value <= 0) return '毛重要大于皮重'
  return ''
}

async function save() {
  const err = check()
  if (err) return uni.showToast({ title: err, icon: 'none' })
  busy.value = true
  try {
    const body = { ...form, plateNo: form.plateNo.toUpperCase(), weighedAt: `${date.value}T${time.value}:00` }
    if (id.value) await api('PUT', '/api/tickets/' + id.value, body)
    else await api('POST', '/api/tickets', body)
    uni.showToast({ title: '已保存', icon: 'success' })
    setTimeout(() => uni.navigateBack(), 600)
  } catch (e) { /* 已提示 */ } finally {
    busy.value = false
  }
}

function remove() {
  uni.showModal({
    title: '删除这张磅单？',
    content: '删除后不能恢复。已进入结算单的磅单不能删除。',
    confirmText: '删除',
    confirmColor: '#d70015',
    success: async res => {
      if (!res.confirm) return
      try {
        await api('DELETE', '/api/tickets/' + id.value)
        uni.showToast({ title: '已删除', icon: 'success' })
        setTimeout(() => uni.navigateBack(), 600)
      } catch (e) { /* 已提示 */ }
    },
  })
}
</script>

<style>
.cell-label { width: 72px; flex: none; }
.net { color: var(--label); font-weight: 600; }
.net.bad { color: var(--bad); }
.dates { flex: 1; display: flex; justify-content: flex-end; gap: 8px; }
.date { background: var(--fill); border-radius: 7px; padding: 4px 10px; font-size: 15px; font-variant-numeric: tabular-nums; white-space: nowrap; }
.danger-group { margin-top: 24px; }
</style>
