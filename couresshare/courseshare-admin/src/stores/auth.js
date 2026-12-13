// 管理员会话 store —— 与用户端 services/adminService.js 的会话模型对齐。
//
// 本地只持有两条信息：adminId 与 token（键名与用户端一致：
// courseshare:admin-token / courseshare:admin-id）。真实鉴权始终由服务端完成，
// 这里不缓存密码、不缓存角色以外的凭据；角色通过 listAdmins 拉回来。

import { defineStore } from 'pinia'
import { useDataStore } from './data'
import * as adminApi from '../services/adminService'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    adminId: adminApi.getAdminId(),
    token: adminApi.getToken(),
    username: '',
    role: ''
  }),
  getters: {
    // 粗判：adminId 与令牌缺一不可（与用户端 isAdminSession 同语义）
    isAuthenticated: (st) => Boolean(st.adminId && st.token),
    // 后端 admins.role 只有 admin / super 两个合法值（AuthService 会拼成
    // ROLE_ADMIN / ROLE_SUPER，其它值一律没有管理端权限）；superadmin 兼容旧数据。
    isSuper: (st) => st.role === 'super' || st.role === 'superadmin'
  },
  actions: {
    async login(username, password) {
      const { admin } = await adminApi.login({ username, password })
      this.adminId = admin.adminId
      this.token = adminApi.getToken()
      this.username = admin.username
      this.role = admin.role
      return admin
    },

    logout() {
      adminApi.logout()
      this.adminId = ''
      this.token = ''
      this.username = ''
      this.role = ''
      useDataStore().clearCaches()
    },

    // 刷新后内存里的 username/role 会丢，用 listAdmins 找回自己那条（不额外存本地）。
    async hydrate() {
      if (!this.isAuthenticated || this.username) return
      try {
        const { list } = await adminApi.listAdmins()
        const me = list.find((a) => a.adminId === this.adminId)
        if (me) {
          this.username = me.username
          this.role = me.role
        }
      } catch (error) {
        // 令牌失效等错误交给调用方（request 包装层）统一处理
        this.handleAuthError(error)
      }
    },

    // 令牌失效（12h 过期 / 换账号）时清掉会话，让路由守卫把用户送回登录页
    handleAuthError(error) {
      const code = error && error.code
      if (code === 'AUTH_REQUIRED' || code === 'AUTH_INVALID') {
        this.logout()
        return true
      }
      return false
    }
  }
})
