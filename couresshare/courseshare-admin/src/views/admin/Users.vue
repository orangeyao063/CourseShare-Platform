<template>
  <div>
    <div class="toolbar">
      <h2 class="panel-title">用户管理</h2>
      <span class="toolbar-count">共 {{ data.users.length }} 人 · 已封禁 {{ data.bannedUsers.length }}</span>
    </div>

    <div class="card search-card">
      <input
        v-model="keyword"
        class="field"
        type="text"
        placeholder="搜索姓名 / 学号 / 学院"
        @input="onSearch"
      />
    </div>

    <p v-if="error" class="form-error">{{ error }}</p>

    <div v-if="data.users.length === 0" class="empty-state">
      <div class="empty-mark"><Icon name="users" :size="28" /></div>
      <div>未找到用户</div>
    </div>

    <div v-for="u in data.users" :key="u.openid" class="card user-card list-card">
      <div class="card-avatar">{{ (u.name || '?').charAt(0) }}</div>
      <div class="card-body">
        <div class="card-title">
          {{ u.name }}
          <span v-if="u.banned" class="badge badge-down">已封禁</span>
          <span v-if="u.teacherCertified" class="badge badge-pin">教师</span>
          <span v-if="u.verifiedSchool" class="badge badge-ok">已认证学校</span>
        </div>
        <div class="card-meta">学号：{{ u.studentId || '—' }} · 学院：{{ u.college || '—' }} · 角色：{{ u.role }}</div>
        <div class="card-meta">openid：{{ u.openid }} · 注册：{{ formatDateTime(u.createdAt) }}</div>
        <div v-if="u.banned" class="card-meta">
          封禁原因：{{ u.bannedReason || '未记录' }} · {{ formatDateTime(u.bannedAt) }}
        </div>
        <div class="card-actions">
          <button v-if="!u.banned" class="btn btn-danger btn-sm" @click="openBan(u)">封禁</button>
          <button v-else class="btn btn-primary btn-sm" @click="unban(u)">解封</button>
        </div>
      </div>
    </div>

    <!-- 封禁弹窗：原因必填，服务端以 bannedReason 存档（≤200 字） -->
    <div v-if="banTarget" class="modal-mask" @click.self="banTarget = null">
      <div class="modal">
        <div class="modal-title">封禁用户</div>
        <p class="modal-hint">{{ banTarget.name }}（{{ banTarget.openid }}）</p>
        <p class="modal-hint">封禁原因将记录在该用户档案中，且该账号将无法登录（必填）。</p>
        <textarea
          v-model="banReason"
          class="field"
          maxlength="200"
          placeholder="如：多次上传违规资源"
        ></textarea>
        <p v-if="error" class="form-error">{{ error }}</p>
        <div class="modal-actions">
          <button class="btn btn-ghost" @click="banTarget = null">取消</button>
          <button class="btn btn-danger" :disabled="!banReason.trim()" @click="confirmBan">确认封禁</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { formatDateTime } from '../../utils/format'
import Icon from '../../components/Icon.vue'

const data = useDataStore()

const keyword = ref('')
const error = ref('')
const banTarget = ref(null)
const banReason = ref('')
let timer = null

onMounted(() => { data.loadUsers('') })

// 用户端的 listUsers(keyword) 是服务端过滤（姓名/学号/学院/openid），
// 这里同样把关键词交给服务层，本地不做二次筛选。
function onSearch() {
  clearTimeout(timer)
  timer = setTimeout(() => {
    data.loadUsers(keyword.value).catch((e) => { error.value = e.message })
  }, 220)
}

function openBan(u) {
  banTarget.value = u
  banReason.value = ''
  error.value = ''
}

async function confirmBan() {
  const target = banTarget.value
  if (!target || !banReason.value.trim()) return
  error.value = ''
  try {
    await data.banUser(target.openid, banReason.value.trim())
    banTarget.value = null
  } catch (e) {
    error.value = e.message
  }
}

async function unban(u) {
  error.value = ''
  try {
    await data.unbanUser(u.openid)
  } catch (e) {
    error.value = e.message
  }
}
</script>

<style scoped>
/* 页面标题栏沿用 global.css 的 .toolbar / .panel-title / .toolbar-count */
.search-card { margin-bottom: 14px; }
.user-card { margin-bottom: 14px; }
.modal-hint { color: var(--cs-label-2); font-size: 13px; margin: 0 0 12px; }
.form-error { color: var(--cs-danger); font-size: 13px; margin: 10px 0 0; }
</style>
