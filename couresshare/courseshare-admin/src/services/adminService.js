// 管理端服务层 —— 纯 axios 调 Spring Boot 后端（src/services/restAdminService.js），
// 不再回退本地 mock：管理端只认真实数据库数据。页面只认这一层，切换后端不用改任何页面代码。
//
// 管理员身份为「独立账号 + 密码」（不绑微信）。登录成功后本地只保存两条信息：
//   - adminId：账号 ID
//   - token  ：绑定该 adminId 的令牌（api.js 拦截器自动附加到 Authorization 头）

import { dispatch as dispatchRest } from './restAdminService'
import { LS } from '../mock/seed'

export const ADMIN_TOKEN_KEY = LS.adminToken // 'courseshare:admin-token'
export const ADMIN_ID_KEY = LS.adminId       // 'courseshare:admin-id'

function readSessionValue(key) {
  try {
    return localStorage.getItem(key) || ''
  } catch (error) {
    throw new Error('管理员会话读取失败')
  }
}

export function getToken() {
  return readSessionValue(ADMIN_TOKEN_KEY)
}

export function getAdminId() {
  return readSessionValue(ADMIN_ID_KEY)
}

// 本地是否持有完整的管理员会话（adminId 与令牌缺一不可）。仅为粗判，真实鉴权始终由服务端完成。
export function isAdminSession() {
  return Boolean(getAdminId() && getToken())
}

export async function logout() {
  try {
    localStorage.removeItem(ADMIN_TOKEN_KEY)
    localStorage.removeItem(ADMIN_ID_KEY)
  } catch (error) {
    throw new Error('管理员退出失败')
  }
}

// 把 REST 返回的信封拍平，对页面统一成 { ok, ...data } 形状。
// 两种返回形状对页面完全一致。
function flatten(result) {
  if (result && result.data && typeof result.data === 'object') {
    const { data, ...rest } = result
    return { ...rest, ...data }
  }
  return result
}

// ───────────────────────────── 调用约定 ─────────────────────────────

// 主数据源：直接打后端，失败即抛错（不再回退本地 mock，保证只显示真实数据）。
async function invoke(action, data) {
  return flatten(await dispatchRest(action, data))
}

// 公开动作与受保护动作统一走 invoke——令牌已由 api.js 拦截器自动附加，无需手动打包。
const callAction = (action, data = {}) => invoke(action, data)
const callPublicAction = (action, data = {}) => invoke(action, data)

// ───────────────────────────── 会话 ─────────────────────────────

export async function login({ username, password } = {}) {
  const account = String(username || '').trim()
  if (!account || typeof password !== 'string' || !password) {
    throw new Error('请输入管理员账号与密码')
  }
  const result = await callPublicAction('login', { username: account, password })
  if (!result.token || !result.admin || !result.admin.adminId) {
    throw new Error('管理员身份校验失败')
  }
  try {
    localStorage.setItem(ADMIN_TOKEN_KEY, result.token)
    localStorage.setItem(ADMIN_ID_KEY, result.admin.adminId)
  } catch (error) {
    throw new Error('管理员会话写入失败')
  }
  return { admin: result.admin }
}

// ───────────────────────────── 课程 / 学院（客户端直读） ─────────────────────────────

// 课程 / 学院直接走 REST（不再读本地快照）。
export async function loadCourses() {
  return flatten(await dispatchRest('loadCourses'))
}

export async function loadColleges() {
  return flatten(await dispatchRest('loadColleges'))
}

// ───────────────────────────── 27 个受保护动作 + 2 个公开动作 ─────────────────────────────

// 1) 资料内容管理
export const listMaterials = () => callAction('listMaterials')
export const removeMaterial = (materialId, reason) => callAction('removeMaterial', { materialId, reason })
export const restoreMaterial = (materialId) => callAction('restoreMaterial', { materialId })
export const deleteMaterial = (materialId) => callAction('deleteMaterial', { materialId })
export const getMaterialFileUrl = (materialId) => callAction('getMaterialFileUrl', { materialId })

// 3) 公告 / 系统通知
export const publishNotice = ({ title, content, pinned }) => callAction('publishNotice', { title, content, pinned })
export const listNotices = () => callAction('listNotices')
export const deleteNotice = (noticeId) => callAction('deleteNotice', { noticeId })

// 4) 用户与数据统计
export const stats = () => callAction('stats')

// 5) 管理员账号管理
export const listAdmins = () => callAction('listAdmins')
export const addAdmin = ({ username, password, role }) => callAction('addAdmin', { username, password, role })
export const removeAdmin = (targetAdminId) => callAction('removeAdmin', { targetAdminId })
export const changeAdminPassword = (oldPassword, newPassword) => callAction('changeAdminPassword', { oldPassword, newPassword })

// 6) 用户管理
export const listUsers = (keyword) => callAction('listUsers', { keyword })
export const banUser = (targetOpenid, reason) => callAction('banUser', { targetOpenid, reason })
export const unbanUser = (targetOpenid) => callAction('unbanUser', { targetOpenid })

// 7) 举报处理（removed 会联动资料下架）
export const listReports = () => callAction('listReports')
export const resolveReport = (reportId, resolveAction, note) => callAction('resolveReport', { reportId, resolveAction, note })

// 8) 意见反馈（用户端提交，管理端查看与标记）
export const listFeedbacks = () => callAction('listFeedbacks')
export const markFeedback = (feedbackId, status) => callAction('markFeedback', { feedbackId, status })

// 9) 课程与学院目录管理
export const createCourse = (course) => callAction('createCourse', { course })
export const updateCourse = (course) => callAction('updateCourse', { course })
export const deleteCourse = (courseId) => callAction('deleteCourse', { courseId })
export const replaceCourses = (courses) => callAction('replaceCourses', { courses })
export const replaceColleges = (colleges) => callAction('replaceColleges', { colleges })

// 9) 首页语录：公开读取与受保护管理严格分离
export const getQuoteRotation = () => callPublicAction('getQuoteRotation')
export const listQuotes = () => callAction('listQuotes')
export const getQuoteSettings = () => callAction('getQuoteSettings')
export const createQuote = ({ createRequestId, text, attribution, enabled }) =>
  callAction('createQuote', { createRequestId, text, attribution, enabled })
export const updateQuote = ({ quoteId, text, attribution }) =>
  callAction('updateQuote', { quoteId, text, attribution })
export const setQuoteEnabled = (quoteId, enabled) => callAction('setQuoteEnabled', { quoteId, enabled })
export const deleteQuote = (quoteId) => callAction('deleteQuote', { quoteId })
export const reorderQuotes = (quoteIds) => callAction('reorderQuotes', { quoteIds })
export const updateQuoteSettings = ({ enabled, intervalSeconds }) =>
  callAction('updateQuoteSettings', { enabled, intervalSeconds })

export default {
  getToken,
  getAdminId,
  isAdminSession,
  logout,
  login,
  loadCourses,
  loadColleges,
  listMaterials,
  removeMaterial,
  restoreMaterial,
  deleteMaterial,
  getMaterialFileUrl,
  publishNotice,
  listNotices,
  deleteNotice,
  stats,
  listAdmins,
  addAdmin,
  removeAdmin,
  changeAdminPassword,
  listUsers,
  banUser,
  unbanUser,
  listReports,
  resolveReport,
  listFeedbacks,
  markFeedback,
  createCourse,
  updateCourse,
  deleteCourse,
  replaceCourses,
  replaceColleges,
  getQuoteRotation,
  listQuotes,
  getQuoteSettings,
  createQuote,
  updateQuote,
  setQuoteEnabled,
  deleteQuote,
  reorderQuotes,
  updateQuoteSettings
}
