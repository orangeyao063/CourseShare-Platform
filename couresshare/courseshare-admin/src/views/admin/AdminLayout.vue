<template>
  <div class="layout">
    <aside class="sidebar">
      <div class="side-brand">
        <div class="side-mark">管</div>
        <div class="side-name">课享后台</div>
      </div>
      <nav class="side-nav">
        <router-link
          v-for="item in nav"
          :key="item.name"
          :to="{ name: item.name }"
          class="side-item"
          active-class="active"
        >
          <Icon :name="item.icon" class="side-icon" />
          <span class="side-label">{{ item.label }}</span>
          <span v-if="item.badge !== undefined" class="side-badge">{{ item.badge }}</span>
        </router-link>
      </nav>
      <div class="side-foot">CourseShare · Admin</div>
    </aside>

    <div class="main">
      <header class="topbar">
        <div class="top-title">{{ currentTitle }}</div>
        <div class="top-right">
          <div class="top-admin">
            <span class="top-avatar">{{ username.charAt(0).toUpperCase() }}</span>
            <div class="top-admin-meta">
              <div class="top-admin-name">{{ username }}</div>
              <div class="top-admin-role">{{ roleText }}</div>
            </div>
          </div>
          <button class="btn btn-ghost btn-sm" @click="logout">退出</button>
        </div>
      </header>

      <main class="content">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '../../stores/auth'
import { useDataStore } from '../../stores/data'
import Icon from '../../components/Icon.vue'

const auth = useAuthStore()
const data = useDataStore()
const router = useRouter()
const route = useRoute()

const username = computed(() => auth.username || '管理员')
const roleText = computed(() => (auth.isSuper ? '超级管理员' : '管理员'))

// 图标统一走 components/Icon.vue 的单色线性图标（不再用 emoji：
// emoji 自带色彩与立体感，和「纯扁平 + 编辑部配色」冲突）。
const nav = computed(() => [
  { name: 'materials', label: '资料治理', icon: 'doc' },
  { name: 'reports', label: '举报处理', icon: 'flag', badge: data.pendingReports.length || undefined },
  { name: 'feedback', label: '意见反馈', icon: 'message', badge: data.newFeedbackCount || undefined },
  { name: 'users', label: '用户管理', icon: 'users' },
  { name: 'accounts', label: '管理员账号', icon: 'key' },
  { name: 'notices', label: '公告管理', icon: 'megaphone' },
  { name: 'quotes', label: '语录设置', icon: 'quote' },
  { name: 'colleges', label: '学院管理', icon: 'building' },
  { name: 'courses', label: '课程管理', icon: 'book' },
  { name: 'stats', label: '数据统计', icon: 'chart' }
])

const currentTitle = computed(() => route.meta?.title || '管理后台')

onMounted(async () => {
  // 刷新后内存里的管理员姓名/角色会丢，先用 listAdmins 找回自己那条
  await auth.hydrate()
  try {
    await Promise.all([data.loadFeedbacks(), data.loadReports()])
  } catch (e) {
    // 令牌失效（12h 过期）时 run() 已清会话，这里只需把人送回登录页
  }
})

// 会话失效（例如令牌过期）后立刻退出到登录页
watch(
  () => auth.isAuthenticated,
  (ok) => { if (!ok) router.replace({ name: 'login' }) }
)

function logout() {
  auth.logout()
  router.replace({ name: 'login' })
}
</script>

<style scoped>
.layout { display: flex; min-height: 100vh; }
.sidebar {
  width: var(--sidebar-w); flex-shrink: 0;
  background: var(--cs-surface);
  border-right: 1px solid var(--cs-border-subtle);
  box-shadow: 2px 0 16px rgba(23, 35, 29, 0.03);
  display: flex; flex-direction: column;
  padding: 24px 16px;
  position: sticky; top: 0; height: 100vh;
}
.side-brand { display: flex; align-items: center; gap: 12px; padding: 4px 8px 22px; border-bottom: 1px solid var(--cs-border-subtle); margin-bottom: 16px; }
.side-mark {
  width: 40px; height: 40px; border-radius: 12px;
  background: linear-gradient(135deg, var(--cs-surface) 0%, var(--cs-fill) 100%);
  border: 1px solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-xs);
  color: var(--cs-brand-text); display: flex; align-items: center; justify-content: center;
  font: 700 22px/1 "Songti SC", "STSong", "SimSun", serif;
}
.side-name { font-family: "Songti SC", "STSong", serif; font-size: 18px; font-weight: 700; color: var(--cs-brand-text); letter-spacing: 0.5px; }
.side-nav { display: flex; flex-direction: column; gap: 6px; flex: 1; }
.side-item {
  display: flex; align-items: center; gap: 12px;
  padding: 11px 14px; border-radius: 12px;
  color: var(--cs-label-2); text-decoration: none; font-size: 14px; font-weight: 500;
  transition: all .2s ease;
}
.side-item:hover { background: var(--cs-fill); color: var(--cs-label); transform: translateX(2px); }
.side-item.active {
  background: var(--cs-brand-fill-gradient);
  color: var(--cs-on-brand);
  font-weight: 600;
  box-shadow: var(--cs-shadow-brand);
}
.side-item.active:hover { transform: none; }
.side-icon { width: 20px; height: 20px; flex-shrink: 0; }
.side-label { flex: 1; }
.side-badge {
  min-width: 20px; height: 20px; padding: 0 6px; border-radius: var(--cs-radius-pill);
  background: var(--cs-accent); color: var(--cs-on-brand); font-size: 11px; font-weight: 700;
  display: flex; align-items: center; justify-content: center;
}
.side-item.active .side-badge { background: var(--cs-on-brand); color: var(--cs-brand-fill); }
.side-foot { padding: 14px 8px 0; font-size: 11px; color: var(--cs-label-2); letter-spacing: 1px; opacity: 0.8; border-top: 1px solid var(--cs-border-subtle); }

.main { flex: 1; display: flex; flex-direction: column; min-width: 0; }
.topbar {
  position: sticky; top: 0; z-index: 10;
  display: flex; align-items: center; justify-content: space-between;
  padding: 16px 28px; background: var(--cs-surface-blur);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  border-bottom: 1px solid var(--cs-border-subtle);
  box-shadow: 0 2px 12px rgba(23, 35, 29, 0.03);
}
.top-title { font-family: "Songti SC", "STSong", serif; font-size: 20px; font-weight: 700; color: var(--cs-brand-text); }
.top-right { display: flex; align-items: center; gap: 16px; }
.top-admin { display: flex; align-items: center; gap: 10px; }
.top-avatar {
  width: 36px; height: 36px; border-radius: 50%; background: var(--cs-brand-fill-gradient);
  color: var(--cs-on-brand); display: flex; align-items: center; justify-content: center;
  font-weight: 600; font-size: 15px; box-shadow: var(--cs-shadow-xs);
}
.top-admin-name { font-size: 14px; color: var(--cs-label); font-weight: 600; }
.top-admin-role { font-size: 12px; color: var(--cs-label-2); }
.content { padding: 28px 32px 56px; width: 100%; max-width: 1180px; margin: 0 auto; }

@media (max-width: 820px) {
  .sidebar { width: 72px; padding: 20px 8px; }
  .side-name, .side-label, .side-foot, .side-badge { display: none; }
  .side-item { justify-content: center; }
  .content { padding: 18px 16px 40px; }
}
</style>
