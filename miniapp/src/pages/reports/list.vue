<template>
  <view class="page" :class="{ 'has-bar': canUpload }">
    <view class="group top">
      <picker :range="contractNames" :value="contractIndex" @change="e => pick(contracts[Number(e.detail.value)].id)">
        <view class="cell tap">
          <text class="cell-label">供货合同</text>
          <view class="picker-value" :class="{ placeholder: contractIndex < 0 }">{{ contractIndex < 0 ? '请选择' : contractNames[contractIndex] }}</view>
          <view class="chevron" />
        </view>
      </picker>
    </view>

    <view v-if="loaded && !contracts.length" class="empty"><view class="empty-title">还没有供货合同</view>检测报告挂在供货合同下</view>
    <block v-else-if="contractId">
      <view class="section-title">{{ loaded ? `共 ${items.length} 份` : '' }}</view>
      <view v-if="loaded && !items.length" class="empty"><view class="empty-title">还没有检测报告</view>拍照上传第三方检测报告后，系统按报告的热值和含水率计价</view>
      <view v-else class="group">
        <view v-for="x in items" :key="x.id" class="cell tap" @tap="act(x)">
          <view class="cell-main">
            <view class="cell-title">{{ x.calorificValue }} 大卡 · 含水 {{ x.moisture }}%</view>
            <view class="cell-sub">{{ x.reportNo }} · {{ x.labName }} · {{ x.reportedOn }}</view>
            <view class="cell-sub">磅单：{{ x.ticketNos.length ? x.ticketNos.join('、') : '未关联' }}</view>
            <view v-if="x.settledUnsampled.length" class="cell-sub"><text class="tag warn">有车次已按未抽检结算</text> 结算金额未按本报告计算</view>
          </view>
          <text class="tag" :class="tone[x.status]">{{ x.statusLabel }}</text>
          <view class="chevron" />
        </view>
      </view>
      <view v-if="r.isPlant && items.some(x => x.status === 'PENDING')" class="footnote">{{ r.isManager ? '待确认的报告确认后才用于结算。点报告可以确认或退回。' : '待确认的报告由本厂主管或负责人确认后才用于结算。' }}</view>
    </block>

    <view v-if="canUpload" class="bar">
      <button class="btn" hover-class="btn-hover" @tap="upload">拍照上传检测报告</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { apiAll, api } from '../../utils/api'
import { API_BASE } from '../../utils/config'
import { roles, token } from '../../utils/session'
import { STATUS_TONE as tone } from '../../utils/format'

const r = roles()
const contracts = ref([])
const contractId = ref(null)
const items = ref([])
const loaded = ref(false)
const canUpload = computed(() => contracts.value.length > 0)
const contractNames = computed(() => contracts.value.map(c => c.name))
const contractIndex = computed(() => contracts.value.findIndex(c => c.id === contractId.value))
let wanted = null

async function load() {
  if (!contracts.value.length) {
    contracts.value = await apiAll('/api/contracts?type=SUPPLY&size=100')
    const keep = contracts.value.find(c => String(c.id) === String(wanted)) || contracts.value[0]
    contractId.value = keep ? keep.id : null
  }
  items.value = contractId.value ? await api('GET', '/api/quality-reports?contractId=' + contractId.value) : []
  loaded.value = true
}
function pick(id) { contractId.value = id; load().catch(() => {}) }

onLoad(q => { wanted = q.contractId })
onShow(() => load().catch(() => {}))
onPullDownRefresh(() => load().catch(() => {}).finally(() => uni.stopPullDownRefresh()))

function upload() {
  uni.navigateTo({ url: '/pages/reports/upload' + (contractId.value ? '?contractId=' + contractId.value : '') })
}

function act(x) {
  const list = []
  if (x.hasFile) list.push('查看报告照片')
  if (r.isPlant && r.isManager && x.status === 'PENDING') list.push('确认报告', '退回报告')
  if (!list.length) return
  uni.showActionSheet({
    itemList: list,
    success: ({ tapIndex }) => {
      const a = list[tapIndex]
      if (a === '查看报告照片') view(x)
      if (a === '确认报告') review(x, true, '')
      if (a === '退回报告') {
        uni.showModal({
          title: '退回报告', editable: true, placeholderText: '请填写退回原因', confirmText: '退回', confirmColor: '#d70015',
          success: res => {
            if (!res.confirm) return
            if (!res.content || !res.content.trim()) return uni.showToast({ title: '请填写退回原因', icon: 'none' })
            review(x, false, res.content.trim())
          },
        })
      }
    },
  })
}

async function review(x, approve, remark) {
  try {
    await api('POST', `/api/quality-reports/${x.id}/review`, { approve, remark, revision: x.revision })
    uni.showToast({ title: approve ? '已确认' : '已退回', icon: 'success' })
    load().catch(() => {})
  } catch (e) {
    // 已提示；关联的磅单有变化时重新加载
    load().catch(() => {})
  }
}

// 报告文件需要带令牌下载，再用系统预览
function view(x) {
  uni.showLoading({ title: '正在打开' })
  uni.downloadFile({
    url: `${API_BASE}/api/quality-reports/${x.id}/file`,
    header: { Authorization: 'Bearer ' + token() },
    success: res => {
      uni.hideLoading()
      if (res.statusCode !== 200) return uni.showToast({ title: '文件打不开', icon: 'none' })
      if (/\.pdf$/i.test(x.fileName || '')) uni.openDocument({ filePath: res.tempFilePath, fileType: 'pdf' })
      else uni.previewImage({ urls: [res.tempFilePath] })
    },
    fail: () => { uni.hideLoading(); uni.showToast({ title: '网络不太好，请稍后再试', icon: 'none' }) },
  })
}
</script>

<style>
.top { margin-top: 8px; }
.cell-label { width: 72px; flex: none; }
</style>
