<template>
  <view class="page">
    <view class="group profile">
      <view class="cell">
        <view class="avatar">{{ (acc.displayName || '?').slice(0, 1) }}</view>
        <view class="cell-main">
          <view class="name">{{ acc.displayName }}</view>
          <view class="cell-sub">{{ acc.username }} · {{ acc.roleLabel }}</view>
        </view>
      </view>
    </view>

    <view class="section-title">企业</view>
    <view class="group">
      <view class="cell"><text class="cell-label">企业名称</text><view class="cell-value">{{ acc.tenantName }}</view></view>
      <view class="cell"><text class="cell-label">企业角色</text><view class="cell-value">{{ acc.tenantTypeLabel }}</view></view>
    </view>

    <!-- #ifdef MP-WEIXIN -->
    <view class="section-title">微信</view>
    <view class="group">
      <view class="cell"><text class="cell-label">微信登录</text><view class="cell-value">{{ acc.wxBound ? '已绑定当前账号' : '未绑定' }}</view></view>
      <view v-if="acc.wxBound" class="cell tap danger-text" @tap="unbind">解除微信绑定</view>
    </view>
    <view class="footnote">解除后，下次进入小程序需要重新输入账号密码。</view>
    <!-- #endif -->

    <view class="section-title" />
    <view class="group">
      <view class="cell tap danger-text" @tap="logout">退出登录</view>
    </view>
    <view class="footnote center">账号管理、新建合同、生成结算单等操作请在电脑上使用网页端。</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { api } from '../../utils/api'
import { account, saveAccount, clearLogin, token } from '../../utils/session'

const acc = ref(account() || {})

onShow(async () => {
  if (!token()) return
  try {
    acc.value = await api('GET', '/api/auth/me')
    saveAccount(acc.value)
  } catch (e) { /* 已提示 */ }
})

function unbind() {
  uni.showModal({
    title: '解除微信绑定？',
    content: '解除后不能用微信直接登录这个账号。',
    confirmText: '解除',
    confirmColor: '#d70015',
    success: async res => {
      if (!res.confirm) return
      try {
        await api('POST', '/api/auth/wx-unbind')
        clearLogin()
        uni.reLaunch({ url: '/pages/login/login' })
      } catch (e) { /* 已提示 */ }
    },
  })
}

function logout() {
  uni.showModal({
    title: '退出登录？',
    confirmText: '退出',
    confirmColor: '#d70015',
    success: res => {
      if (!res.confirm) return
      clearLogin()
      uni.reLaunch({ url: '/pages/login/login' })
    },
  })
}
</script>

<style>
.profile { margin-top: 12px; }
.avatar { width: 56px; height: 56px; border-radius: 50%; background: var(--accent-tint); color: var(--accent-text); font-size: 24px; font-weight: 600; display: flex; align-items: center; justify-content: center; flex: none; }
.name { font-size: 20px; font-weight: 600; }
.center { text-align: center; margin-top: 16px; }
</style>
