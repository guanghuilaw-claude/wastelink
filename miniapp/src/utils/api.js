// 请求封装：自动带令牌；出错时弹出后端返回的中文提示；令牌失效回到登录页
import { API_BASE } from './config'
import { token, clearLogin } from './session'

let relogging = false

function toLogin() {
  if (relogging) return
  relogging = true
  clearLogin()
  uni.showToast({ title: '登录已失效，请重新登录', icon: 'none' })
  setTimeout(() => {
    relogging = false
    uni.reLaunch({ url: '/pages/login/login' })
  }, 800)
}

function handle(statusCode, body, quiet) {
  if (statusCode === 401) {
    toLogin()
    throw new Error('未登录')
  }
  if (typeof body === 'string') {
    try { body = JSON.parse(body) } catch (e) { body = null }
  }
  if (statusCode < 200 || statusCode >= 300 || !body || body.code !== 0) {
    const msg = (body && body.message) || `请求失败（${statusCode}）`
    if (!quiet) uni.showToast({ title: msg, icon: 'none', duration: 3000 })
    throw new Error(msg)
  }
  return body.data
}

function networkError(quiet) {
  const msg = '网络不太好，请稍后再试'
  if (!quiet) uni.showToast({ title: msg, icon: 'none' })
  return new Error(msg)
}

/** 调用接口，返回 data 字段。opts.quiet 为 true 时出错不弹提示 */
export function api(method, url, data, opts = {}) {
  const header = { 'Content-Type': 'application/json' }
  const t = token()
  if (t) header.Authorization = 'Bearer ' + t
  return new Promise((resolve, reject) => {
    uni.request({
      url: API_BASE + url,
      method,
      data,
      header,
      success: res => {
        try { resolve(handle(res.statusCode, res.data, opts.quiet)) } catch (e) { reject(e) }
      },
      fail: () => reject(networkError(opts.quiet)),
    })
  })
}

/** 取出分页接口的全部记录：下拉选项、待办清单这些地方不能只看第一页 */
export async function apiAll(url) {
  const items = []
  for (let page = 0; ; page++) {
    const r = await api('GET', url + (url.includes('?') ? '&' : '?') + 'page=' + page)
    items.push(...r.items)
    if (!r.items.length || items.length >= r.total) return items
  }
}

/** 上传文件（检测报告照片），formData 只能是文本字段 */
export function upload(url, filePath, formData) {
  const header = {}
  const t = token()
  if (t) header.Authorization = 'Bearer ' + t
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: API_BASE + url,
      filePath,
      name: 'file',
      formData,
      header,
      success: res => {
        try { resolve(handle(res.statusCode, res.data)) } catch (e) { reject(e) }
      },
      fail: () => reject(networkError()),
    })
  })
}

/** 拼查询串，忽略空值 */
export function qs(params) {
  const parts = Object.entries(params)
    .filter(([, v]) => v !== undefined && v !== null && v !== '')
    .map(([k, v]) => `${k}=${encodeURIComponent(v)}`)
  return parts.length ? '?' + parts.join('&') : ''
}
