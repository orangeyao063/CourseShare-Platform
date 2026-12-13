import { createRouter, createWebHashHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'

import Login from '../views/Login.vue'
import AdminLayout from '../views/admin/AdminLayout.vue'
import Materials from '../views/admin/Materials.vue'
import Reports from '../views/admin/Reports.vue'
import Feedback from '../views/admin/Feedback.vue'
import Users from '../views/admin/Users.vue'
import AdminAccounts from '../views/admin/AdminAccounts.vue'
import Notices from '../views/admin/Notices.vue'
import Quotes from '../views/admin/Quotes.vue'
import Colleges from '../views/admin/Colleges.vue'
import Courses from '../views/admin/Courses.vue'
import Stats from '../views/admin/Stats.vue'

const routes = [
  { path: '/login', name: 'login', component: Login },
  {
    path: '/admin',
    component: AdminLayout,
    meta: { requiresAuth: true },
    children: [
      { path: '', redirect: 'stats' },
      { path: 'materials', name: 'materials', component: Materials, meta: { title: '资料治理' } },
      { path: 'reports', name: 'reports', component: Reports, meta: { title: '举报处理' } },
      { path: 'feedback', name: 'feedback', component: Feedback, meta: { title: '意见反馈' } },
      { path: 'users', name: 'users', component: Users, meta: { title: '用户管理' } },
      { path: 'accounts', name: 'accounts', component: AdminAccounts, meta: { title: '管理员账号' } },
      { path: 'notices', name: 'notices', component: Notices, meta: { title: '公告管理' } },
      { path: 'quotes', name: 'quotes', component: Quotes, meta: { title: '语录设置' } },
      { path: 'colleges', name: 'colleges', component: Colleges, meta: { title: '学院管理' } },
      { path: 'courses', name: 'courses', component: Courses, meta: { title: '课程管理' } },
      { path: 'stats', name: 'stats', component: Stats, meta: { title: '数据统计' } }
    ]
  },
  { path: '/', redirect: '/admin/stats' },
  { path: '/:pathMatch(.*)*', redirect: '/admin/stats' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

// 独立管理员会话守卫：未登录进入登录页；已登录访问登录页则跳控制台。
router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.name === 'login' && auth.isAuthenticated) {
    return { name: 'stats' }
  }
  return true
})

export default router
