// 管理端后端地址 —— 与用户端（courseshare-uniapp）共用同一个 Spring Boot 后端 / 数据库。
//
// 默认走「同源相对路径」/api：开发时由 vite.config.js 的 server.proxy 转发到
// http://localhost:8080，浏览器看到的始终是 localhost:5173/api，属于同源请求，
// 不会触发 CORS 预检（后端没有跨域配置，直连必然 Network Error）。
//
// 如需直连某个后端地址（例如临时连局域网里的机器），用环境变量覆盖：
//   .env.local  →  VITE_API_BASE=http://192.168.1.10:8080/api
export const BASE_URL = import.meta.env.VITE_API_BASE || '/api'
