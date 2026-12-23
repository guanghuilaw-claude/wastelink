<template>
  <view class="page has-bar">
    <view class="photo" @tap="choose">
      <image v-if="photo" :src="photo" mode="aspectFit" class="photo-img" />
      <view v-else class="photo-empty">
        <view class="camera" />
        <view class="photo-text">拍摄或选择检测报告</view>
        <view class="small muted">请拍清楚热值、含水率和报告编号</view>
      </view>
    </view>
    <view v-if="photo" class="retake" @tap="choose">重新拍摄</view>

    <view class="section-title">报告信息</view>
    <view class="group">
      <picker :range="contractNames" :value="contractIndex" @change="onContract">
        <view class="cell tap">
          <text class="cell-label">供货合同</text>
          <view class="picker-value" :class="{ placeholder: contractIndex < 0 }">{{ contractIndex < 0 ? '请选择' : contractNames[contractIndex] }}</view>
          <view class="chevron" />
        </view>
      </picker>
      <view class="cell"><text class="cell-label">报告编号</text><input v-model.trim="form.reportNo" placeholder="必填" placeholder-class="input-placeholder" maxlength="60" /></view>
      <view class="cell"><text class="cell-label">检测机构</text><input v-model.trim="form.labName" placeholder="必填" placeholder-class="input-placeholder" maxlength="200" /></view>
      <view class="cell">
        <text class="cell-label">报告日期</text>
        <picker mode="date" :value="form.reportedOn" :end="today()" class="flex1" @change="e => (form.reportedOn = e.detail.value)"><view class="picker-value">{{ form.reportedOn }}</view></picker>
      </view>
    </view>

    <view class="section-title">检测结果</view>
    <view class="group">
      <view class="cell"><text class="cell-label">低位热值</text><input v-model="form.calorificValue" type="number" placeholder="请输入" placeholder-class="input-placeholder" /><text class="unit">大卡</text></view>
      <view class="cell"><text class="cell-label">含水率</text><input v-model="form.moisture" type="digit" placeholder="请输入" placeholder-class="input-placeholder" /><text class="unit">%</text></view>
    </view>

    <view class="section-title">对应的磅单（{{ picked.length }}/{{ tickets.length }}）</view>
    <view v-if="!form.contractId" class="group"><view class="empty small">先选择供货合同</view></view>
    <view v-else-if="!tickets.length" class="group"><view class="empty small">这份合同下没有待关联报告的磅单</view></view>
    <view v-else class="group">
      <view v-for="t in tickets" :key="t.id" class="cell tap" @tap="toggle(t.id)">
        <view class="check" :class="{ on: picked.includes(t.id) }" />
        <view class="cell-main">
          <view class="cell-title">{{ t.plateNo }} <text class="muted small">{{ t.ticketNo }}</text></view>
          <view class="cell-sub">{{ shortDt(t.weighedAt) }} · {{ ton(t.netWeight) }} 吨 <text v-if="t.unsampledSettlementNos.length" class="tag warn">已按未抽检结算</text></view>
        </view>
      </view>
    </view>

    <view class="section-title">备注</view>
    <view class="group"><view class="cell"><textarea v-model="form.remark" placeholder="选填" placeholder-class="input-placeholder" maxlength="500" /></view></view>
    <view class="footnote">{{ !r.isPlant ? '上传后由焚烧厂确认，确认后用于结算。' : r.isManager ? '主管和负责人上传的报告直接生效。' : '上传后由本厂主管或负责人确认，确认后用于结算。' }}</view>

    <view class="bar">
      <button class="btn" hover-class="btn-hover" :disabled="busy" @tap="submit">{{ busy ? '正在上传…' : '上传' }}</button>
    </view>
  </view>
</template>

<script setup>
import { ref, reactive, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { apiAll, api, upload } from '../../utils/api'
import { roles } from '../../utils/session'
import { today, shortDt, ton } from '../../utils/format'

const r = roles()
const photo = ref('')
const busy = ref(false)
const contracts = ref([])
const tickets = ref([])
const picked = ref([])
const form = reactive({ contractId: null, reportNo: '', labName: '', reportedOn: today(), calorificValue: '', moisture: '', remark: '' })

const contractNames = computed(() => contracts.value.map(c => c.name))
const contractIndex = computed(() => contracts.value.findIndex(c => c.id === form.contractId))

onLoad(async q => {
  const list = await apiAll('/api/contracts?status=ACTIVE&type=SUPPLY&size=100')
  contracts.value = list
  const keep = list.find(c => String(c.id) === String(q.contractId)) || (list.length === 1 ? list[0] : null)
  if (keep) setContract(keep.id)
})

function onContract(e) { setContract(contracts.value[Number(e.detail.value)].id) }

async function setContract(id) {
  form.contractId = id
  picked.value = []
  tickets.value = await apiAll(`/api/tickets?contractId=${id}&hasReport=false&size=100`)
}

function toggle(id) {
  const i = picked.value.indexOf(id)
  if (i >= 0) picked.value.splice(i, 1)
  else picked.value.push(id)
}

function choose() {
  uni.chooseImage({
    count: 1,
    sizeType: ['compressed'],
    sourceType: ['camera', 'album'],
    success: res => { photo.value = res.tempFilePaths[0] },
  })
}

function check() {
  if (!photo.value) return '请拍摄检测报告'
  if (!form.contractId) return '请选择供货合同'
  if (!form.reportNo) return '请填写报告编号'
  if (!form.labName) return '请填写检测机构'
  if (!(Number(form.calorificValue) >= 0) || form.calorificValue === '') return '请填写低位热值'
  const m = Number(form.moisture)
  if (form.moisture === '' || Number.isNaN(m) || m < 0 || m > 100) return '含水率应在 0 到 100 之间'
  return ''
}

// 选中的车次里有已按未抽检结算的：提示后由用户决定是否继续
function confirmSettled() {
  const hit = tickets.value.filter(t => picked.value.includes(t.id) && t.unsampledSettlementNos.length)
  if (!hit.length) return Promise.resolve(true)
  const sheets = [...new Set(hit.flatMap(t => t.unsampledSettlementNos))]
  return new Promise(resolve => uni.showModal({
    title: `${hit.length} 车已按未抽检结算`,
    content: `结算单 ${sheets.join('、')} 的金额不会因为补挂报告而改变。`,
    confirmText: '仍要上传',
    success: res => resolve(res.confirm),
    fail: () => resolve(false),
  }))
}

async function submit() {
  const err = check()
  if (err) return uni.showToast({ title: err, icon: 'none' })
  if (!await confirmSettled()) return
  busy.value = true
  try {
    const data = { ...form, calorificValue: Number(form.calorificValue), moisture: Number(form.moisture), ticketIds: picked.value }
    await upload('/api/quality-reports/mp', photo.value, { data: JSON.stringify(data) })
    uni.showToast({ title: '已上传', icon: 'success' })
    setTimeout(() => uni.navigateBack(), 700)
  } catch (e) { /* 已提示 */ } finally {
    busy.value = false
  }
}
</script>

<style>
.photo { margin-top: 8px; height: 200px; border-radius: 12px; background: var(--surface); display: flex; align-items: center; justify-content: center; overflow: hidden; }
.photo-img { width: 100%; height: 100%; }
.photo-empty { text-align: center; }
.photo-text { font-size: 17px; color: var(--accent-text); font-weight: 600; margin: 10px 0 4px; }
.camera { width: 44px; height: 32px; margin: 0 auto; border: 2px solid var(--accent-text); border-radius: 8px; position: relative; }
.camera::after { content: ""; position: absolute; width: 14px; height: 14px; border: 2px solid var(--accent-text); border-radius: 50%; left: 50%; top: 50%; transform: translate(-50%, -50%); }
.retake { text-align: center; color: var(--accent-text); font-size: 15px; padding: 10px 0 0; }
.cell-label { width: 72px; flex: none; }
.flex1 { flex: 1; }
.unit { color: var(--label-2); flex: none; }
.check { width: 22px; height: 22px; border-radius: 50%; border: 1.5px solid var(--label-3); flex: none; box-sizing: border-box; }
.check.on { background: var(--accent); border-color: var(--accent); position: relative; }
.check.on::after { content: ""; position: absolute; left: 7px; top: 3px; width: 5px; height: 10px; border: solid #fff; border-width: 0 2px 2px 0; transform: rotate(45deg); }
</style>
