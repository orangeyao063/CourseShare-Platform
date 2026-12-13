// 管理端 REST 服务层 —— 用 axios 调 Spring Boot 后端（baseURL 见 ./api）。
//
// 这是管理端「唯一数据源」：所有动作直接打到 Spring Boot 后端；
// 不再有本地 mock 兜底，失败时由调用方（页面/store）统一提示真实错误。
//
// 关键约定（与 src/stores/data.js 的读取方式严格对齐）：
//   - 返回一律是「顶层字段」：{ ok: true, list } / { ok: true, users, materials, generatedAt } 等，
//     不是 { ok, data: {...} }。adminService.invoke 会把 mock 的 { ok, data } 也拍平成这个形状。
//   - 失败统一抛带 code 的 Error：
//       NETWORK          —— 网络不可达 / CORS / DNS（可兜底）
//       ENDPOINT_MISSING —— 后端 404，该接口还没部署（可兜底）
//       AUTH_INVALID     —— 登录凭证错误（不可兜底，直接提示）
//       AUTH_REQUIRED    —— 令牌失效（store 会清会话回登录）
//       INVALID_INPUT    —— 后端 400 校验失败（提示后端 message）
//       SERVER_ERROR     —— 后端 5xx（提示，不兜底）

import { api } from './api'
import { LS } from '../mock/seed'

// ───────────────────────────── 错误映射 ─────────────────────────────

function mapAxiosError(err) {
  if (err && err.response) {
    const status = err.response.status
    const body = err.response.data || {}
    const message = (body && body.message) || err.message || `请求失败（${status}）`
    const e = new Error(message)
    if (status === 401) e.code = 'AUTH_REQUIRED'
    else if (status === 403) {
      // 403 一般是「令牌没被认可 / 权限串不匹配」，后端不回 body，这里补一句人话
      e.code = 'FORBIDDEN'
      if (!body || !body.message) e.message = '当前令牌没有管理权限（403），请重新登录或检查后端 JWT 角色'
    }
    else if (status === 404) e.code = 'ENDPOINT_MISSING'
    else if (status === 400) e.code = 'INVALID_INPUT'
    else e.code = 'SERVER_ERROR'
    e.httpStatus = status
    return e
  }
  const e = new Error((err && err.message) || '网络不可达')
  e.code = 'NETWORK'
  return e
}

// 判断某个错误是否属于「换条链路还能跑」的类型（当前管理端已无 mock 兜底，保留给页面做分支判断）。
export function isFallbackable(error) {
  const code = error && error.code
  return code === 'NETWORK' || code === 'ENDPOINT_MISSING'
}

// ───────────────────────────── 响应解包 ─────────────────────────────

async function call(method, url, payload) {
  let body
  try {
    body = await api[method](url, payload)
  } catch (err) {
    throw mapAxiosError(err)
  }
  // api 已返回整个 ApiResponse 信封 { code, message, data }
  if (!body || body.code !== 0) {
    const e = new Error((body && body.message) || '请求失败')
    e.code = 'INVALID_INPUT'
    e.httpStatus = 200
    throw e
  }
  return body.data
}

const ok = (payload = {}) => ({ ok: true, ...payload })
const iso = (v) => (v == null ? '' : String(v))
const parseTags = (tags) => {
  if (Array.isArray(tags)) return tags
  if (typeof tags === 'string' && tags.trim()) {
    try { return JSON.parse(tags) } catch (_) { return [] }
  }
  return []
}

// ───────────────────────────── reshape 助手 ─────────────────────────────

function toSafeFeedback(f = {}) {
  return {
    _id: String(f.id != null ? f.id : ''),
    type: f.type || '建议',
    content: f.content || '',
    contact: f.contact || '',
    status: f.status || 'new',
    userName: f.userName || '',
    userOpenid: f.userOpenid || '',
    createdAt: iso(f.createdAt)
  }
}

function toSafeUser(u = {}) {
  return {
    openid: u.openid || '',
    name: u.name || '',
    studentId: u.studentId || '',
    college: u.college || '',
    role: u.role || 'student',
    banned: !!u.banned,
    bannedReason: u.bannedReason || '',
    bannedAt: iso(u.bannedAt),
    teacherCertified: !!u.teacherCertified,
    verifiedSchool: !!u.verifiedSchool,
    createdAt: iso(u.createdAt)
  }
}

function toSafeMaterial(m = {}, courseNameMap = {}) {
  const status = m.status === 'removed' ? 'takenDown' : 'approved'
  return {
    _id: m.id || '',
    title: m.title || '',
    status,
    category: '其他',
    courseId: m.courseId || '',
    courseName: courseNameMap[m.courseId] || m.courseId || '',
    uploaderName: m.uploaderName || '',
    uploaderId: m.uploaderOpenid || '',
    fileSize: m.fileSize || '',
    fileSizeBytes: m.fileSizeBytes || 0,
    downloads: m.downloads || 0,
    createdAt: iso(m.createdAt),
    takenDownReason: '',
    takenDownAt: '',
    teacherRecommended: !!m.recommended,
    originalName: m.fileName || '',
    indexError: m.indexError || '',
    storageMode: m.storageMode || '',
    intro: ''
  }
}

function toSafeReport(r = {}) {
  return {
    _id: r.id || '',
    targetType: r.targetType || '',
    targetTitle: r.targetTitle || '',
    targetId: r.targetId || '',
    reportType: r.reportType || '',
    reason: r.reason || '',
    status: r.status || 'pending',
    reporterOpenid: r.reporterOpenid || '',
    createdAt: iso(r.createdAt)
  }
}

function toSafeQuote(q = {}) {
  return {
    _id: q.id || '',
    text: q.text || '',
    attribution: q.attribution || '',
    enabled: !!q.enabled,
    sortOrder: q.sortOrder || 0
  }
}

function toSafeAdmin(a = {}) {
  return {
    adminId: String(a.id != null ? a.id : ''),
    username: a.username || '',
    role: a.role || 'admin',
    lastLoginAt: iso(a.lastLoginAt),
    createdAt: iso(a.createdAt)
  }
}

function toSafeCourse(c = {}) {
  return {
    _id: c.id || '',
    name: c.name || '',
    teacher: c.teacher || '',
    dept: c.dept || '',
    semester: c.semester || '',
    credits: c.credits || 0,
    tags: parseTags(c.tags),
    status: c.status || 'active',
    source: c.source || 'backend',
    claimStatus: c.claimStatus || 'unclaimed',
    coverLabel: c.coverLabel || '',
    description: c.description || '',
    materialCount: c.materialCount || 0
  }
}

function toSafeNotice(n = {}) {
  return {
    _id: n.id || '',
    title: n.title || '',
    content: n.content || '',
    pinned: !!n.pinned,
    active: n.active !== false,
    createdAt: iso(n.createdAt),
    createdBy: n.createdBy || ''
  }
}

function toQuoteSettings(s = {}) {
  return {
    initialized: true,
    enabled: !!s.enabled,
    intervalSeconds: s.intervalSeconds || 15,
    anchorAt: iso(s.anchorAt),
    version: s.version || 0,
    updatedAt: iso(s.updatedAt)
  }
}

// 用课程列表建 id→name 映射，给资料补 courseName
async function loadCourseNameMap() {
  try {
    const list = await call('get', '/courses?page=0&size=300')
    const map = {}
    ;(list || []).forEach((c) => { if (c && c.id) map[c.id] = c.name })
    return map
  } catch (_) {
    return {}
  }
}

// ───────────────────────────── 动作分发 ─────────────────────────────

export async function dispatch(action, data = {}) {
  switch (action) {
    // ── 登录（特殊：凭证错误不可兜底） ──
    case 'login': {
      let body
      try {
        body = await api.post('/auth/admin/login', {
          username: data.username,
          password: data.password
        })
      } catch (err) {
        const mapped = mapAxiosError(err)
        // 登录接口上的 403 是「账号或密码不对」（后端对凭证失败也回 403 且 body 为空），
        // 不能套用「没有管理权限」那句提示，否则会把人引去找 JWT 的锅。
        if (mapped.code === 'FORBIDDEN') {
          const e = new Error('账号或密码错误')
          e.code = 'AUTH_INVALID'
          e.httpStatus = mapped.httpStatus
          throw e
        }
        throw mapped
      }
      if (!body || body.code !== 0) {
        const e = new Error((body && body.message) || '账号或密码错误')
        e.code = 'AUTH_INVALID'
        throw e
      }
      const token = body.data && body.data.token
      if (!token) {
        const e = new Error('登录响应缺少令牌')
        e.code = 'AUTH_INVALID'
        throw e
      }
      // 关键：登录接口只返回 token，紧接着要请求受保护的 /admin/me，
      // 所以先把令牌落到本地，让 api.js 的请求拦截器自动附加 Authorization。
      try { localStorage.setItem(LS.adminToken, token) } catch (_) { /* 隐私模式等，忽略 */ }
      let me = null
      try {
        const meBody = await api.get('/admin/me')
        if (meBody && meBody.code === 0 && meBody.data) me = meBody.data
      } catch (err) {
        // 令牌没被后端认可（403/401）不能假装登录成功，否则路由守卫会把人踢回去
        try { localStorage.removeItem(LS.adminToken) } catch (_) { /* ignore */ }
        throw mapAxiosError(err)
      }
      if (!me || !me.id) {
        try { localStorage.removeItem(LS.adminToken) } catch (_) { /* ignore */ }
        const e = new Error('令牌已签发，但无法读取管理员资料（后端鉴权未生效）')
        e.code = 'AUTH_REQUIRED'
        throw e
      }
      return ok({ token, admin: { adminId: String(me.id), username: me.username || data.username, role: me.role || 'admin' } })
    }

    // ── 1) 资料治理 ──
    case 'listMaterials': {
      const [materials, courseMap] = await Promise.all([
        call('get', '/admin/materials'),
        loadCourseNameMap()
      ])
      return ok({ list: (materials || []).map((m) => toSafeMaterial(m, courseMap)) })
    }
    case 'removeMaterial': {
      await call('post', `/admin/materials/${encodeURIComponent(data.materialId)}/remove`, { reason: data.reason })
      return ok({})
    }
    case 'restoreMaterial': {
      await call('post', `/admin/materials/${encodeURIComponent(data.materialId)}/restore`)
      return ok({})
    }
    case 'deleteMaterial': {
      await call('delete', `/admin/materials/${encodeURIComponent(data.materialId)}`)
      return ok({})
    }
    case 'getMaterialFileUrl': {
      const d = await call('get', `/admin/materials/${encodeURIComponent(data.materialId)}/file-url`)
      return ok({ url: (d && d.url) || '' })
    }

    // ── 3) 公告 ──
    case 'publishNotice': {
      await call('post', '/notices', {
        title: data.title,
        content: data.content,
        pinned: !!data.pinned
      })
      return ok({})
    }
    case 'listNotices': {
      const list = await call('get', '/notices')
      return ok({ list: (list || []).map(toSafeNotice) })
    }
    case 'deleteNotice': {
      await call('delete', `/notices/${encodeURIComponent(data.noticeId)}`)
      return ok({})
    }

    // ── 4) 统计 ──
    case 'stats': {
      const d = await call('get', '/admin/stats')
      return ok({
        users: (d && d.users) || { total: 0, banned: 0, teachers: 0, pendingTeachers: 0 },
        materials: (d && d.materials) || { total: 0, takenDown: 0 },
        generatedAt: iso(d && d.generatedAt)
      })
    }

    // ── 5) 管理员账号 ──
    case 'listAdmins': {
      const list = await call('get', '/admin/admins')
      return ok({ list: (list || []).map(toSafeAdmin) })
    }
    case 'addAdmin': {
      await call('post', '/admin/admins', {
        username: data.username,
        password: data.password,
        role: data.role || 'admin'
      })
      return ok({})
    }
    case 'removeAdmin': {
      await call('delete', `/admin/admins/${encodeURIComponent(data.targetAdminId)}`)
      return ok({})
    }
    case 'changeAdminPassword': {
      await call('post', '/admin/me/password', {
        oldPassword: data.oldPassword,
        newPassword: data.newPassword
      })
      return ok({})
    }

    // ── 6) 用户管理 ──
    case 'listUsers': {
      const keyword = data.keyword ? `?keyword=${encodeURIComponent(data.keyword)}` : ''
      const list = await call('get', `/admin/users${keyword}`)
      return ok({ list: (list || []).map(toSafeUser) })
    }
    case 'banUser': {
      await call('post', `/admin/users/${encodeURIComponent(data.targetOpenid)}/ban`, { reason: data.reason })
      return ok({})
    }
    case 'unbanUser': {
      await call('post', `/admin/users/${encodeURIComponent(data.targetOpenid)}/unban`)
      return ok({})
    }

    // ── 7) 举报处理 ──
    case 'listReports': {
      const list = await call('get', '/admin/reports')
      return ok({ list: (list || []).map(toSafeReport) })
    }
    case 'resolveReport': {
      await call('post', `/admin/reports/${encodeURIComponent(data.reportId)}/resolve`, {
        resolveAction: data.resolveAction,
        note: data.note
      })
      return ok({})
    }

    // ── 8) 意见反馈 ──
    case 'listFeedbacks': {
      const list = await call('get', '/feedback')
      return ok({ list: (list || []).map(toSafeFeedback) })
    }
    case 'markFeedback': {
      await call('put', `/feedback/${encodeURIComponent(data.feedbackId)}/status`, { status: data.status })
      return ok({})
    }

    // ── 9) 课程 / 学院 ──
    case 'loadCourses': {
      const list = await call('get', '/courses?page=0&size=300')
      return ok({ list: (list || []).map(toSafeCourse) })
    }
    case 'loadColleges': {
      const list = await call('get', '/colleges')
      return ok({ list: (list || []).map((c) => (c && c.name) || '').filter(Boolean) })
    }
    case 'createCourse': {
      const c = data.course || {}
      // 后端 courses 表主键是字符串、无自增，必须由调用方生成。
      const id = c._id || c.id || `course-${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
      // 后端 LocalDateTime 不认时区，toISOString() 的 UTC 值会被当成本地时间（差 8 小时）。
      const now = new Date()
      const p = (n) => String(n).padStart(2, '0')
      const createdAt = `${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())}T${p(now.getHours())}:${p(now.getMinutes())}:${p(now.getSeconds())}`
      await call('post', '/courses', {
        id,
        name: c.name,
        teacher: c.teacher || '',
        dept: c.dept || '',
        semester: c.semester || '',
        credits: Number(c.credits) || 0,
        board: c.board || 'course',
        subject: c.subject || '',
        coverTheme: c.coverTheme || '',
        coverLabel: c.coverLabel || (c.name || '课').slice(0, 1),
        description: c.description || '',
        tags: JSON.stringify(c.tags || []),
        source: 'admin',
        status: 'active',
        claimStatus: 'unclaimed',
        createdAt
      })
      return ok({ id })
    }
    case 'updateCourse': {
      const c = data.course || {}
      const id = c._id || c.id
      await call('put', `/courses/${encodeURIComponent(id)}`, {
        name: c.name,
        teacher: c.teacher,
        dept: c.dept,
        semester: c.semester,
        credits: c.credits,
        description: c.description || ''
      })
      return ok({})
    }
    case 'deleteCourse': {
      await call('delete', `/courses/${encodeURIComponent(data.courseId)}`)
      return ok({})
    }
    case 'replaceCourses': {
      const courses = (data.courses || []).map((c) => ({
        id: c._id || c.id,
        name: c.name,
        teacher: c.teacher,
        dept: c.dept,
        semester: c.semester,
        credits: c.credits,
        description: c.description || '',
        tags: JSON.stringify(c.tags || []),
        source: c.source || 'user'
      }))
      await call('post', '/admin/courses/replace', { courses })
      return ok({})
    }
    case 'replaceColleges': {
      const names = Array.isArray(data.colleges) ? data.colleges : []
      await call('post', '/admin/colleges/replace', { names })
      return ok({})
    }

    // ── 9) 首页语录 ──
    case 'getQuoteRotation': {
      const [settingsBody, rotationBody] = await Promise.all([
        call('get', '/admin/quotes/settings'),
        call('get', '/quotes/rotation')
      ])
      const settings = settingsBody || {}
      const quotes = (rotationBody || []).map((q) => ({
        _id: q.id,
        text: q.text,
        attribution: q.attribution || ''
      }))
      return ok({
        enabled: !!settings.enabled,
        intervalSeconds: settings.intervalSeconds || 15,
        anchorAt: iso(settings.anchorAt),
        serverTime: new Date().toISOString(),
        quotes
      })
    }
    case 'listQuotes': {
      const [list, settings] = await Promise.all([
        call('get', '/quotes'),
        call('get', '/admin/quotes/settings')
      ])
      const safe = (list || []).filter((q) => !q.deleted)
      return ok({ list: safe.map(toSafeQuote), settings: toQuoteSettings(settings || {}) })
    }
    case 'getQuoteSettings': {
      const s = await call('get', '/admin/quotes/settings')
      return ok({ settings: toQuoteSettings(s || {}) })
    }
    case 'createQuote': {
      const d = await call('post', '/quotes', {
        text: data.text,
        attribution: data.attribution || '',
        enabled: data.enabled !== false,
        idempotencyKey: data.createRequestId || ''
      })
      return ok({ id: (d && d.id) || '' })
    }
    case 'updateQuote': {
      await call('put', `/quotes/${encodeURIComponent(data.quoteId)}`, {
        text: data.text,
        attribution: data.attribution || ''
      })
      return ok({})
    }
    case 'setQuoteEnabled': {
      await call('put', `/quotes/${encodeURIComponent(data.quoteId)}`, { enabled: !!data.enabled })
      return ok({})
    }
    case 'deleteQuote': {
      await call('delete', `/quotes/${encodeURIComponent(data.quoteId)}`)
      return ok({})
    }
    case 'reorderQuotes': {
      await call('post', '/admin/quotes/reorder', { quoteIds: data.quoteIds || [] })
      return ok({})
    }
    case 'updateQuoteSettings': {
      await call('put', '/admin/quotes/settings', {
        enabled: data.enabled,
        intervalSeconds: data.intervalSeconds
      })
      return ok({})
    }

    default: {
      const e = new Error(`未知操作：${action}`)
      e.code = 'ENDPOINT_MISSING'
      throw e
    }
  }
}
