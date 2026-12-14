<template>
  <view class="login">
    <view class="top" :style="{ paddingTop: topInset + 'px' }">
      <image class="app-icon" src="/static/app-icon.png" />
      <view class="headline">伟链</view>
      <view class="wordmark">Waste<text class="wm-b">Link</text></view>
      <view class="lede">签合同、看磅单、对检测、做结算，<br />每一吨都清清楚楚。</view>
    </view>

    <view class="panel">
      <!-- 首次使用：把微信绑定到平台账号 -->
      <block v-if="mode === 'bind' || mode === 'password'">
        <view class="panel-title">{{ mode === 'bind' ? '绑定平台账号' : '账号登录' }}</view>
        <view class="panel-sub">{{ mode === 'bind' ? '首次使用，请输入企业分配给你的账号。绑定后下次用微信直接登录。' : '使用企业账号登录' }}</view>
        <view class="group">
          <view class="cell">
            <text class="cell-label">用户名</text>
            <input v-model.trim="username" placeholder="请输入" placeholder-class="input-placeholder" maxlength="50" />
          </view>
          <view class="cell">
            <text class="cell-label">密码</text>
            <input v-model="password" password placeholder="请输入" placeholder-class="input-placeholder" maxlength="64" @confirm="submitPassword" />
          </view>
        </view>
        <button class="btn mt" hover-class="btn-hover" :disabled="busy || !username || !password" @tap="submitPassword">
          {{ busy ? '请稍候…' : (mode === 'bind' ? '绑定并登录' : '登录') }}
        </button>
        <!-- #ifdef MP-WEIXIN -->
        <view class="link" @tap="mode = 'wechat'">返回微信登录</view>
        <!-- #endif -->
      </block>

      <block v-else>
        <button class="btn" hover-class="btn-hover" :disabled="busy" @tap="wechatLogin">
          {{ busy ? '正在登录…' : '微信一键登录' }}
        </button>
        <view class="link" @tap="mode = 'password'">使用账号密码登录</view>
      </block>
      <view class="foot">没有账号？请企业负责人在网页端为你开通</view>
    </view>

    <image class="scene" :src="scene" mode="aspectFill" />
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { api } from '../../utils/api'
import { saveLogin } from '../../utils/session'

const mode = ref('wechat') // wechat | bind | password
const username = ref('')
const password = ref('')
const busy = ref(false)
let bindTicket = ''

const theme = ref('light')
const scene = computed(() => `/static/city-forest-${theme.value}.png`)
const topInset = ref(64)

onLoad(() => {
  const info = uni.getSystemInfoSync()
  theme.value = info.theme === 'dark' ? 'dark' : 'light'
  topInset.value = (info.statusBarHeight || 20) + 44
  // #ifndef MP-WEIXIN
  mode.value = 'password'
  // #endif
  uni.onThemeChange && uni.onThemeChange(r => { theme.value = r.theme === 'dark' ? 'dark' : 'light' })
})

function done(login) {
  saveLogin(login)
  uni.switchTab({ url: '/pages/home/home' })
}

function wechatLogin() {
  busy.value = true
  uni.login({
    provider: 'weixin',
    success: async ({ code }) => {
      try {
        const r = await api('POST', '/api/auth/wx-login', { code })
        if (r.bound) return done(r.login)
        bindTicket = r.bindTicket
        mode.value = 'bind'
      } catch (e) { /* 已提示 */ } finally {
        busy.value = false
      }
    },
    fail: () => {
      busy.value = false
      uni.showToast({ title: '微信登录失败，请重试', icon: 'none' })
    },
  })
}

async function submitPassword() {
  if (busy.value || !username.value || !password.value) return
  busy.value = true
  try {
    const login = mode.value === 'bind'
      ? await api('POST', '/api/auth/wx-bind', { bindTicket, username: username.value, password: password.value })
      : await api('POST', '/api/auth/login', { username: username.value, password: password.value })
    if (!login.account.tenantId) {
      uni.showToast({ title: '平台管理员请使用网页端', icon: 'none' })
      return
    }
    done(login)
  } catch (e) { /* 已提示 */ } finally {
    busy.value = false
  }
}
</script>

<style>
.login { min-height: 100vh; position: relative; overflow: hidden; background: var(--bg); display: flex; flex-direction: column; }
.top { padding: 0 28px 24px; display: flex; flex-direction: column; align-items: center; text-align: center; }
.app-icon { width: 76px; height: 76px; margin-top: 24px; border-radius: 17px; box-shadow: 0 8px 24px -8px rgba(20, 90, 50, 0.5); }
.headline { font-size: 32px; font-weight: 700; line-height: 1.2; letter-spacing: 2px; margin-top: 20px; }
.wordmark { font-size: 15px; font-weight: 600; color: var(--label-2); letter-spacing: 0.3px; margin-top: 2px; }
.wm-b { color: var(--accent-text); }
.lede { font-size: 15px; color: var(--label-2); margin-top: 12px; line-height: 1.55; }
.panel { position: relative; z-index: 1; margin: 28px 16px 120px; margin-top: auto; padding: 20px 16px; border-radius: 20px;
  background: rgba(255, 255, 255, 0.78); backdrop-filter: blur(20px); -webkit-backdrop-filter: blur(20px);
  box-shadow: 0 20px 50px -16px rgba(20, 70, 45, 0.28), 0 0 0 0.5px rgba(0, 0, 0, 0.05); }
@media (prefers-color-scheme: dark) {
  .panel { background: rgba(28, 28, 30, 0.78); box-shadow: 0 20px 50px -16px rgba(0, 0, 0, 0.8), 0 0 0 0.5px rgba(255, 255, 255, 0.08); }
}
.panel .group { background: var(--bg); }
.panel-title { font-size: 20px; font-weight: 700; }
.panel-sub { font-size: 13px; color: var(--label-2); margin: 4px 0 14px; line-height: 1.5; }
.cell-label { width: 64px; }
.mt { margin-top: 16px; }
.link { text-align: center; color: var(--accent-text); font-size: 15px; padding: 14px 0 4px; }
.foot { font-size: 12px; color: var(--label-2); text-align: center; margin-top: 12px; line-height: 1.5; }
.scene { position: absolute; left: 0; right: 0; bottom: 0; width: 100%; height: 200px; z-index: 0; }
</style>
