// 管理端数据 store —— 视图层唯一的取数入口。
//
// 它只做两件事：
//   1) 调 services/adminService.js 里同名的动作；
//   2) 把结果缓存成响应式状态，供页面渲染。
// adminService 统一走 axios → Spring Boot 后端；后端不可达（网络错误 / 接口未部署）
// 时自动回退到本地 mock 兜底，保证管理端总能打开。本层只做缓存，不做业务加工。

import { defineStore } from 'pinia'
import { useAuthStore } from './auth'
import * as adminApi from '../services/adminService'
import { DEFAULT_COLLEGES } from '../mock/seed'

export const useDataStore = defineStore('data', {
  state: () => ({
    loaded: false,
    // 资料
    materials: [],
    materialTotal: 0,
    // 举报
    reports: [],
    // 意见反馈（用户端提交）
    feedbacks: [],
    // 用户
    users: [],
    // 管理员
    admins: [],
    // 公告
    notices: [],
    // 语录
    quotes: [],
    quoteSettings: { initialized: false, enabled: false, intervalSeconds: 12, anchorAt: '', version: 0, updatedAt: '' },
    // 课程（客户端直读全局快照，与用户端一致）
    courses: [],
    // 学院（快照非空用快照，否则用默认清单）
    collegeNames: [],
    collegeCustomized: false,
    // 统计
    stats: { users: { total: 0, banned: 0, teachers: 0, pendingTeachers: 0 }, materials: { total: 0, takenDown: 0 }, generatedAt: '' }
  }),

  getters: {
    bannedUsers: (s) => s.users.filter((u) => u.banned),
    approvedMaterials: (s) => s.materials.filter((m) => m.status === 'approved'),
    takenDownMaterials: (s) => s.materials.filter((m) => m.status === 'takenDown'),
    pendingReports: (s) => s.reports.filter((r) => r.status === 'pending'),
    newFeedbackCount: (s) => s.feedbacks.filter((f) => f.status === 'new').length,
    enabledQuotes: (s) => s.quotes.filter((q) => q.enabled && !q.deleted).sort((a, b) => a.sortOrder - b.sortOrder),
    activeNotices: (s) => s.notices.filter((n) => n.active).length
  },

  actions: {
    // 统一错误处理：令牌失效时清会话，其余原样抛给页面展示
    async run(fn) {
      try {
        return await fn()
      } catch (error) {
        const auth = useAuthStore()
        auth.handleAuthError(error)
        throw error
      }
    },

    clearCaches() {
      Object.assign(this.$state, {
        loaded: false,
        materials: [], materialTotal: 0, reports: [], feedbacks: [],
        users: [], admins: [], notices: [], quotes: [],
        quoteSettings: { initialized: false, enabled: false, intervalSeconds: 12, anchorAt: '', version: 0, updatedAt: '' },
        courses: [], collegeNames: [], collegeCustomized: false,
        stats: { users: { total: 0, banned: 0, teachers: 0, pendingTeachers: 0 }, materials: { total: 0, takenDown: 0 }, generatedAt: '' }
      })
    },

    // 清空前端内存缓存（不再有本地 mock 可重置）
    resetAll() {
      this.clearCaches()
    },

    // 管理端统一走 axios → Spring Boot 后端（纯真实数据，无本地 mock 兜底）。

    // ── 课程 / 学院：直接读后端（兜底读本地快照） ──
    async loadCourses() {
      const { list } = await this.run(() => adminApi.loadCourses())
      this.courses = (list || []).filter((c) => c && c.status !== 'merged' && c.status !== 'deleted')
      return this.courses
    },

    async loadColleges() {
      const { list } = await this.run(() => adminApi.loadColleges())
      const names = Array.isArray(list) ? list.filter(Boolean) : []
      // 后端返回非空清单则用之；为空则回退默认清单（与用户端同语义）
      this.collegeCustomized = names.length > 0
      this.collegeNames = names.length > 0 ? names : DEFAULT_COLLEGES.slice()
      return this.collegeNames
    },

    // ── 1) 资料治理 ──
    async loadMaterials() {
      const { list } = await this.run(() => adminApi.listMaterials())
      this.materials = list
      this.materialTotal = list.length
      await this.loadCourses()
      return list
    },
    async removeMaterial(materialId, reason) {
      await this.run(() => adminApi.removeMaterial(materialId, reason))
      await Promise.all([this.loadMaterials(), this.loadStats()])
    },
    async restoreMaterial(materialId) {
      await this.run(() => adminApi.restoreMaterial(materialId))
      await Promise.all([this.loadMaterials(), this.loadStats()])
    },
    async deleteMaterial(materialId) {
      await this.run(() => adminApi.deleteMaterial(materialId))
      await Promise.all([this.loadMaterials(), this.loadStats()])
    },
    // 管理员预览兜底：取资料文件临时访问链接
    getMaterialFileUrl(materialId) {
      return this.run(() => adminApi.getMaterialFileUrl(materialId))
    },

    // ── 3) 公告 ──
    // 用户端只开放「公开读」listNotices（仅 active，置顶优先、最多 20 条），
    // 没有「列出已删除公告」的动作，所以管理端看到的也是同一份清单——
    // 删除是软删除（active=false），删掉即从列表中消失，与用户端一致。
    async loadNotices() {
      const { list } = await this.run(() => adminApi.listNotices())
      this.notices = list
      return list
    },
    async publishNotice({ title, content, pinned }) {
      await this.run(() => adminApi.publishNotice({ title, content, pinned }))
      await this.loadNotices()
    },
    async deleteNotice(noticeId) {
      await this.run(() => adminApi.deleteNotice(noticeId))
      await this.loadNotices()
    },

    // ── 4) 统计 ──
    async loadStats() {
      const result = await this.run(() => adminApi.stats())
      this.stats = { users: result.users, materials: result.materials, generatedAt: result.generatedAt }
      return this.stats
    },

    // ── 5) 管理员账号 ──
    async loadAdmins() {
      const { list } = await this.run(() => adminApi.listAdmins())
      this.admins = list
      return list
    },
    async addAdmin({ username, password, role }) {
      await this.run(() => adminApi.addAdmin({ username, password, role }))
      await this.loadAdmins()
    },
    async removeAdmin(targetAdminId) {
      await this.run(() => adminApi.removeAdmin(targetAdminId))
      await this.loadAdmins()
    },
    async changeAdminPassword(oldPassword, newPassword) {
      await this.run(() => adminApi.changeAdminPassword(oldPassword, newPassword))
    },

    // ── 6) 用户管理 ──
    async loadUsers(keyword) {
      const { list } = await this.run(() => adminApi.listUsers(keyword))
      this.users = list
      return list
    },
    async banUser(targetOpenid, reason) {
      await this.run(() => adminApi.banUser(targetOpenid, reason))
      await Promise.all([this.loadUsers(), this.loadStats()])
    },
    async unbanUser(targetOpenid) {
      await this.run(() => adminApi.unbanUser(targetOpenid))
      await Promise.all([this.loadUsers(), this.loadStats()])
    },

    // ── 7) 举报处理 ──
    async loadReports() {
      const { list } = await this.run(() => adminApi.listReports())
      this.reports = list
      return list
    },
    async resolveReport(reportId, resolveAction, note) {
      await this.run(() => adminApi.resolveReport(reportId, resolveAction, note))
      await Promise.all([this.loadReports(), this.loadMaterials(), this.loadStats()])
    },

    // ── 8) 意见反馈（用户端「我的 → 意见反馈」提交，这里只读 + 标记状态） ──
    async loadFeedbacks() {
      const { list } = await this.run(() => adminApi.listFeedbacks())
      this.feedbacks = list
      return list
    },
    async markFeedback(feedbackId, status) {
      await this.run(() => adminApi.markFeedback(feedbackId, status))
      await this.loadFeedbacks()
    },

    // ── 9) 课程 / 学院目录 ──
    async createCourse(course) {
      await this.run(() => adminApi.createCourse(course))
      await this.loadCourses()
    },
    async updateCourse(course) {
      await this.run(() => adminApi.updateCourse(course))
      await this.loadCourses()
    },
    async deleteCourse(courseId) {
      await this.run(() => adminApi.deleteCourse(courseId))
      await Promise.all([this.loadCourses(), this.loadMaterials()])
    },
    async replaceCourses(courses) {
      await this.run(() => adminApi.replaceCourses(courses))
      await Promise.all([this.loadCourses(), this.loadMaterials()])
    },
    async replaceColleges(collegeNames) {
      await this.run(() => adminApi.replaceColleges(collegeNames))
      await this.loadColleges()
    },

    // ── 9) 语录 ──
    // 后端未部署语录相关接口（ENDPOINT_MISSING）时，不抛未捕获异常，
    // 而是保留当前已有数据，由页面正常渲染（空列表或默认设置）。
    async loadQuotes() {
      const [listResult, settingsResult] = await Promise.allSettled([
        this.run(() => adminApi.listQuotes()),
        this.run(() => adminApi.getQuoteSettings())
      ])
      const unwrap = (result) => {
        if (result.status === 'rejected') {
          if (result.reason && (result.reason.code === 'ENDPOINT_MISSING' || result.reason.code === 'NETWORK')) return null
          throw result.reason
        }
        return result.value
      }
      const listValue = unwrap(listResult)
      const settingsValue = unwrap(settingsResult)
      if (listValue) this.quotes = listValue.list
      if (settingsValue) this.quoteSettings = settingsValue.settings
      return this.quotes
    },
    async loadQuoteRotation() {
      return this.run(() => adminApi.getQuoteRotation())
    },
    async createQuote({ createRequestId, text, attribution, enabled }) {
      const result = await this.run(() => adminApi.createQuote({ createRequestId, text, attribution, enabled }))
      await this.loadQuotes()
      return result
    },
    async updateQuote({ quoteId, text, attribution }) {
      await this.run(() => adminApi.updateQuote({ quoteId, text, attribution }))
      await this.loadQuotes()
    },
    async setQuoteEnabled(quoteId, enabled) {
      await this.run(() => adminApi.setQuoteEnabled(quoteId, enabled))
      await this.loadQuotes()
    },
    async deleteQuote(quoteId) {
      await this.run(() => adminApi.deleteQuote(quoteId))
      await this.loadQuotes()
    },
    async reorderQuotes(quoteIds) {
      await this.run(() => adminApi.reorderQuotes(quoteIds))
      await this.loadQuotes()
    },
    async updateQuoteSettings({ enabled, intervalSeconds }) {
      await this.run(() => adminApi.updateQuoteSettings({ enabled, intervalSeconds }))
      await this.loadQuotes()
    }
  }
})
