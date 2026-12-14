// 后端地址。
// 小程序：必须是在小程序后台登记过的 HTTPS 域名，构建前在 miniapp/.env.production.local 里写
//   VITE_API_BASE=https://你的域名
// H5（手机浏览器）：和后端同域部署时留空即可。
export const API_BASE = import.meta.env.VITE_API_BASE || ''
