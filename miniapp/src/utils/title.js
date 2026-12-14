// 大标题页：页面里的大标题滚出视野后，把标题放回导航栏（与 iOS 大标题行为一致）
const shown = {}
export function largeTitle(e, key, title) {
  const want = e.scrollTop > 44
  if (shown[key] === want) return
  shown[key] = want
  uni.setNavigationBarTitle({ title: want ? title : '' })
}

const WEEK = ['日', '一', '二', '三', '四', '五', '六']
/** 12月14日 星期一（北京时间） */
export function todayLabel(iso) {
  const [y, m, d] = iso.split('-').map(Number)
  const w = new Date(Date.UTC(y, m - 1, d)).getUTCDay()
  return `${m}月${d}日 星期${WEEK[w]}`
}
