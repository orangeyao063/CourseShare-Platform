// 统一 REST 接口层（对接同一个 Spring Boot 后端 / 数据库，与 admin 管理端共用）。
// 后端地址集中在 api/request.ts（按平台自动选择，不写死）。
// 返回结构已由 request.ts 拆信封，这里每个函数直接返回 data。
import request from './request'

interface TokenResponse {
  token?: string
}

/* ---------------- 鉴权 ---------------- */
export function adminLogin(username: string, password: string): Promise<string | undefined> {
  return request<TokenResponse | null>({
    url: '/auth/admin/login',
    method: 'POST',
    data: { username, password },
    auth: false
  }).then((d) => (d ? d.token : undefined))
}

// 账号密码登录 / 注册（H5 网页端）。返回令牌后由调用方再拉 /users/me。
export function login(username: string, password: string): Promise<string | undefined> {
  return request<TokenResponse | null>({
    url: '/auth/login',
    method: 'POST',
    data: { username, password },
    auth: false
  }).then((d) => (d ? d.token : undefined))
}

export function register(username: string, password: string, name: string): Promise<string | undefined> {
  return request<TokenResponse | null>({
    url: '/auth/register',
    method: 'POST',
    data: { username, password, name },
    auth: false
  }).then((d) => (d ? d.token : undefined))
}

/* ---------------- 用户 ---------------- */
export function getUserMe(): Promise<unknown> {
  return request({ url: '/users/me' })
}

export function patchUser(body: Record<string, unknown>): Promise<unknown> {
  return request({ url: '/users/me', method: 'PATCH', data: body })
}

/* ---------------- 课程 ---------------- */
export function listCourses(page = 0, size = 20): Promise<unknown> {
  return request({ url: `/courses?page=${page}&size=${size}` })
}

export function getCourse(id: string): Promise<unknown> {
  return request({ url: `/courses/${encodeURIComponent(id)}` })
}

export function createCourse(course: Record<string, unknown>): Promise<unknown> {
  return request({ url: '/courses', method: 'POST', data: course })
}

export function updateCourse(id: string, course: Record<string, unknown>): Promise<unknown> {
  return request({ url: `/courses/${encodeURIComponent(id)}`, method: 'PUT', data: course })
}

export function deleteCourse(id: string): Promise<unknown> {
  return request({ url: `/courses/${encodeURIComponent(id)}`, method: 'DELETE' })
}

/* ---------------- 资料 ---------------- */
export function listMaterials(courseId: string): Promise<unknown> {
  return request({ url: `/materials?courseId=${encodeURIComponent(courseId)}` })
}

export function getMaterial(id: string): Promise<unknown> {
  return request({ url: `/materials/${encodeURIComponent(id)}` })
}

export function createMaterial(material: Record<string, unknown>): Promise<unknown> {
  return request({ url: '/materials', method: 'POST', data: material })
}

export function deleteMaterial(id: string): Promise<unknown> {
  return request({ url: `/materials/${encodeURIComponent(id)}`, method: 'DELETE' })
}

/** 下载计数上报：资料 downloads +1、课程 downloads +1，并写入 download_logs。 */
export function recordMaterialDownload(id: string): Promise<unknown> {
  return request({ url: `/materials/${encodeURIComponent(id)}/download`, method: 'POST' })
}

export function listMyUploads(): Promise<unknown> {
  return request({ url: '/materials/mine' })
}

export function retryMaterialIndex(id: string): Promise<unknown> {
  return request({ url: '/materials/' + encodeURIComponent(id) + '/index/retry', method: 'POST' })
}

/* ---------------- 意见反馈 ---------------- */
export function submitFeedback(feedback: Record<string, unknown>): Promise<unknown> {
  return request({ url: '/feedback', method: 'POST', data: feedback })
}

/* ---------------- 讨论 ---------------- */
export function listDiscussions(courseId: string): Promise<unknown> {
  return request({ url: `/discussions?courseId=${encodeURIComponent(courseId)}` })
}

export function getDiscussion(id: string): Promise<unknown> {
  return request({ url: `/discussions/${encodeURIComponent(id)}` })
}

export function createDiscussion(discussion: Record<string, unknown>): Promise<unknown> {
  return request({ url: '/discussions', method: 'POST', data: discussion })
}

export function listReplies(postId: string): Promise<unknown> {
  return request({ url: `/discussions/${encodeURIComponent(postId)}/replies` })
}

export function createReply(reply: Record<string, unknown>): Promise<unknown> {
  return request({ url: '/discussions/replies', method: 'POST', data: reply })
}

/* ---------------- 公告 / 语录（公开） ---------------- */
export function listNotices(): Promise<unknown> {
  return request({ url: '/notices', auth: false })
}

export function getNotice(id: string): Promise<unknown> {
  return request({ url: `/notices/${id}`, auth: false })
}

export function getQuoteRotation(): Promise<unknown> {
  return request({ url: '/quotes/rotation', auth: false })
}

/* ---------------- 学院（公开） ---------------- */
export function listColleges(): Promise<unknown> {
  return request({ url: '/colleges', auth: false })
}

/* ---------------- 举报 ---------------- */
export function submitReport(report: Record<string, unknown>): Promise<unknown> {
  return request({ url: '/reports', method: 'POST', data: report })
}

export function listPendingReports(): Promise<unknown> {
  return request({ url: '/reports/pending' })
}

/* ---------------- 以下接口后端暂未提供，页面会优雅降级为空态 ---------------- */
const NOT_IMPLEMENTED = (): Promise<never> => Promise.reject(new Error('后端暂未提供该接口'))

export const favoritesApi = {
  list: NOT_IMPLEMENTED,
  add: NOT_IMPLEMENTED,
  remove: NOT_IMPLEMENTED
}

export const examsApi = {
  list: NOT_IMPLEMENTED,
  create: NOT_IMPLEMENTED,
  remove: NOT_IMPLEMENTED
}

export const uploadApi = {
  // 资料上传：后端暂无文件上传接口，先预留
  upload: NOT_IMPLEMENTED
}

export const schoolApi = {
  importSchedule: NOT_IMPLEMENTED,
  oauthUrl: NOT_IMPLEMENTED
}

export const teacherApi = {
  submitCertification: NOT_IMPLEMENTED,
  status: NOT_IMPLEMENTED
}
