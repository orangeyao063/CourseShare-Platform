// 管理端 REST 调用层：用 axios 直连 Spring Boot 后端，注入管理员 JWT、处理 401 回登录。
// 用法：在 services/*.js 中把 wx.cloud.callFunction / db.collection 调用改为本模块。
import axios from 'axios'
import { LS } from '../mock/seed'
import { BASE_URL } from '../config'

const http = axios.create({
  baseURL: BASE_URL,
  timeout: 15000
})

// 请求拦截：注入管理员 JWT（令牌键要与 services/adminService.js 写入的保持一致）
http.interceptors.request.use((cfg) => {
  const token = localStorage.getItem(LS.adminToken)
  if (token) cfg.headers.Authorization = 'Bearer ' + token
  return cfg
})

// 401 清会话回登录（两个键一起清，避免残留 adminId）
http.interceptors.response.use(
  (res) => res,
  (err) => {
    if (err.response && err.response.status === 401) {
      localStorage.removeItem(LS.adminToken)
      localStorage.removeItem(LS.adminId)
      if (location.hash !== '#/login') location.hash = '#/login'
    }
    return Promise.reject(err)
  }
)

export const api = {
  get: (url, params) => http.get(url, { params }).then((r) => r.data),
  post: (url, data) => http.post(url, data).then((r) => r.data),
  put: (url, data) => http.put(url, data).then((r) => r.data),
  delete: (url) => http.delete(url).then((r) => r.data),
  download: (url) => http.get(url, { responseType: 'blob' }).then((r) => r.data)
}

export default api
