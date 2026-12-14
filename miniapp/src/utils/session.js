// 登录状态：令牌和账号信息存在本地
const TOKEN = 'wl_token'
const ACCOUNT = 'wl_account'

export function token() {
  return uni.getStorageSync(TOKEN) || ''
}

export function account() {
  return uni.getStorageSync(ACCOUNT) || null
}

export function saveLogin(data) {
  uni.setStorageSync(TOKEN, data.token)
  uni.setStorageSync(ACCOUNT, data.account)
}

export function saveAccount(acc) {
  uni.setStorageSync(ACCOUNT, acc)
}

export function clearLogin() {
  uni.removeStorageSync(TOKEN)
  uni.removeStorageSync(ACCOUNT)
}

/** 企业类型与账号角色，用来决定显示哪些操作（后端同样会校验） */
export function roles() {
  const a = account() || {}
  return {
    isPlant: a.tenantType === 'INCINERATOR',
    isChain: a.tenantType === 'SUPPLY_CHAIN',
    isSupplier: a.tenantType === 'SUPPLIER',
    isManager: a.role === 'OWNER' || a.role === 'SUPERVISOR',
    isOwner: a.role === 'OWNER',
  }
}
