// 统一请求封装：把原云开发调用替换为对 Spring Boot 后端的 REST 调用。
// 后端统一返回 { code, message, data }；code === 0 视为成功，这里直接吐出 data。
//
// 后端地址（部署相关，不要写死 localhost）：
//   - 使用同源相对路径 /api。
//       开发期由 vite.config.js 的 server.proxy 转发到本地后端；
//       生产期由 Nginx 同源反代（见 courseshare-backend/nginx.conf），浏览器始终同源，不会触发 CORS。
//   - 也可通过环境变量 VITE_API_BASE 统一覆盖（进阶用法）。

type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

const BASE_URL: string = (import.meta.env.VITE_API_BASE as string | undefined) || '/api'

export function getToken(): string {
  return String(uni.getStorageSync('token') || '')
}

export function setToken(token: string): void {
  if (token) uni.setStorageSync('token', token)
  else uni.removeStorageSync('token')
}

export function removeToken(): void {
  uni.removeStorageSync('token')
}

export interface UploadResult {
  url: string
  fileName: string
  size: number
}

interface ApiEnvelope<T> {
  code: number
  message?: string
  data: T
}

/**
 * 上传单个文件（H5）：fetch + FormData，自动带 Bearer token。
 */
export async function uploadFile(file: File | Blob, fileName?: string): Promise<UploadResult> {
  if (typeof FormData === 'undefined' || typeof fetch === 'undefined') {
    throw new Error('当前环境不支持文件上传')
  }
  const form = new FormData()
  const name = fileName || (file as File).name || 'file'
  form.append('file', file, name)
  const res = await fetch(BASE_URL + '/uploads', {
    method: 'POST',
    headers: { Authorization: 'Bearer ' + getToken() },
    body: form
  })
  if (res.status === 401) {
    removeToken()
    throw new Error('未登录或登录已过期，请重新登录')
  }
  if (res.status === 403) {
    throw new Error('登录状态无效，请退出后重新登录再上传')
  }
  let body: ApiEnvelope<UploadResult> | UploadResult | null = null
  try {
    body = (await res.json()) as ApiEnvelope<UploadResult> | UploadResult
  } catch (e) {
    body = null
  }
  if (!res.ok) {
    const message = body && 'message' in body ? body.message : ''
    throw new Error(message || '上传失败：' + res.status)
  }
  if (body && typeof body === 'object' && 'code' in body) {
    const envelope = body as ApiEnvelope<UploadResult>
    if (envelope.code === 0) return envelope.data
    throw new Error(envelope.message || '上传失败')
  }
  if (body) return body as UploadResult
  throw new Error('上传失败')
}

export interface RequestOptions {
  url: string
  method?: HttpMethod
  data?: unknown
  auth?: boolean
  raw?: boolean
  timeout?: number
}

export function request<T = unknown>({
  url,
  method = 'GET',
  data,
  auth = true,
  raw = false,
  timeout
}: RequestOptions): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    uni.request({
      url: BASE_URL + url,
      // uni-app 的 RequestOptions 类型漏了 PATCH，运行时是支持的
      method: method as any,
      data: data as any,
      // 出题这类长任务要显式给超时：uni.request 默认 60s，正好卡在生题耗时边缘
      ...(timeout ? { timeout } : {}),
      header: {
        'Content-Type': 'application/json',
        ...(auth ? { Authorization: 'Bearer ' + getToken() } : {})
      },
      success: (res) => {
        if (res.statusCode === 200) {
          const body = res.data as ApiEnvelope<T> | T
          if (raw) return resolve(body as T)
          // 业务信封
          if (body && typeof body === 'object' && 'code' in body) {
            const envelope = body as ApiEnvelope<T>
            if (envelope.code === 0) return resolve(envelope.data)
            return reject(new Error(envelope.message || '业务错误'))
          }
          // 非信封（个别接口直接返回数组/对象）
          return resolve(body as T)
        }
        if (res.statusCode === 401) {
          removeToken()
          reject(new Error('未登录或登录已过期'))
          return
        }
        reject(new Error('请求失败：' + res.statusCode))
      },
      fail: (err) => reject(err)
    })
  })
}

export default request
