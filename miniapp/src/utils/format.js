// 数字和时间格式。时间一律按北京时间显示，不依赖手机时区。

function group(intStr) {
  return intStr.replace(/\B(?=(\d{3})+(?!\d))/g, ',')
}

function fixed(v, digits) {
  if (v === null || v === undefined || v === '') return '—'
  const n = Number(v)
  if (Number.isNaN(n)) return '—'
  const [i, d] = Math.abs(n).toFixed(digits).split('.')
  return (n < 0 ? '-' : '') + group(i) + (d ? '.' + d : '')
}

/** 金额：2 位小数，千分位 */
export const money = v => fixed(v, 2)
/** 吨数：3 位小数，千分位 */
export const ton = v => fixed(v, 3)

const pad = n => String(n).padStart(2, '0')

function beijing(v) {
  if (!v) return null
  // 兼容 iOS：把 "2026-12-14 08:51:00" 这类写法转成 ISO
  const d = new Date(typeof v === 'string' && !v.includes('T') ? v.replace(' ', 'T') + '+08:00' : v)
  if (Number.isNaN(d.getTime())) return null
  return new Date(d.getTime() + 8 * 3600 * 1000)
}

/** 2026-12-14 08:51 */
export function dt(v) {
  const d = beijing(v)
  if (!d) return ''
  return `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1)}-${pad(d.getUTCDate())} ${pad(d.getUTCHours())}:${pad(d.getUTCMinutes())}`
}

/** 12-14 08:51（列表里用，省掉年份） */
export function shortDt(v) {
  return dt(v).slice(5)
}

/** 今天（北京时间）yyyy-MM-dd */
export function today() {
  return dt(new Date().toISOString()).slice(0, 10)
}

export function monthStart() {
  return today().slice(0, 8) + '01'
}

/** 当前北京时间 HH:mm */
export function nowTime() {
  return dt(new Date().toISOString()).slice(11, 16)
}

export const STATUS_TONE = { ACTIVE: 'ok', CONFIRMED: 'ok', PENDING: 'warn', REJECTED: 'bad', TERMINATED: '', CANCELLED: '' }
export const RESULT = {
  PRICED: { text: '已计价', tone: 'ok' },
  REJECTED: { text: '拒收', tone: 'bad' },
  NEGOTIATION: { text: '待议价', tone: 'warn' },
}
