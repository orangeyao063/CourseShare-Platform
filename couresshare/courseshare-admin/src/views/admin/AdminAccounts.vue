<template>
  <div>
    <div class="toolbar">
      <h2 class="panel-title">管理员账号</h2>
      <div class="toolbar-actions">
        <button class="btn btn-primary btn-sm" @click="showAdd = true">+ 添加管理员</button>
        <button class="btn btn-sm" @click="showPwd = true">修改我的密码</button>
      </div>
    </div>

    <p v-if="error" class="form-error">{{ error }}</p>

    <div v-if="data.admins.length === 0" class="empty-state">
      <div class="empty-mark"><Icon name="key" :size="28" /></div>
      <div>暂无其他管理员账号</div>
    </div>

    <div v-for="a in data.admins" :key="a.adminId" class="card admin-card list-card">
      <div class="card-avatar">{{ (a.username || '?').charAt(0).toUpperCase() }}</div>
      <div class="admin-main card-body">
        <div class="card-title">
          {{ a.username }}
          <span class="badge" :class="isSuperRole(a.role) ? 'badge-pin' : 'badge-ok'">
            {{ isSuperRole(a.role) ? '超级管理员' : '管理员' }}
          </span>
          <span v-if="a.adminId === auth.adminId" class="badge badge-pin">当前</span>
        </div>
        <div class="card-meta">账号 ID：{{ a.adminId }}</div>
        <div class="card-meta">
          创建：{{ formatDateTime(a.createdAt) }} · 最近登录：{{ formatDateTime(a.lastLoginAt) }}
        </div>
      </div>
      <div class="card-actions admin-actions">
        <button v-if="a.adminId === auth.adminId" class="btn btn-sm" @click="showPwd = true">改密</button>
        <button
          v-else
          class="btn btn-danger btn-sm"
          :disabled="data.admins.length <= 1"
          @click="remove(a)"
        >删除</button>
      </div>
    </div>

    <!-- 添加管理员 -->
    <div v-if="showAdd" class="modal-mask" @click.self="showAdd = false">
      <div class="modal">
        <div class="modal-title">添加管理员</div>
        <input v-model="addForm.username" class="field" placeholder="账号（3-32 位字母/数字/_/-/.）" />
        <input v-model="addForm.password" class="field" type="password" placeholder="密码（至少 8 位）" style="margin-top:12px" />
        <div class="role-options" style="margin-top:12px">
          <button :class="{ active: addForm.role === 'admin' }" @click="addForm.role = 'admin'">管理员</button>
          <button :class="{ active: addForm.role === 'super' }" @click="addForm.role = 'super'">超级管理员</button>
        </div>
        <p v-if="addError" class="form-error">{{ addError }}</p>
        <div class="modal-actions">
          <button class="btn btn-ghost" @click="showAdd = false">取消</button>
          <button class="btn btn-primary" :disabled="adding" @click="add">{{ adding ? '添加中…' : '添加' }}</button>
        </div>
      </div>
    </div>

    <!-- 修改密码：只改当前登录账号，服务端校验原密码 -->
    <div v-if="showPwd" class="modal-mask" @click.self="showPwd = false">
      <div class="modal">
        <div class="modal-title">修改我的密码</div>
        <input v-model="pwdForm.oldPassword" class="field" type="password" placeholder="原密码" />
        <input v-model="pwdForm.newPassword" class="field" type="password" placeholder="新密码（至少 8 位）" style="margin-top:12px" />
        <p v-if="pwdError" class="form-error">{{ pwdError }}</p>
        <div class="modal-actions">
          <button class="btn btn-ghost" @click="showPwd = false">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="savePwd">{{ saving ? '保存中…' : '保存' }}</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { useAuthStore } from '../../stores/auth'
import { formatDateTime } from '../../utils/format'
import Icon from '../../components/Icon.vue'

const data = useDataStore()
const auth = useAuthStore()

const showAdd = ref(false)
const showPwd = ref(false)
const adding = ref(false)
const saving = ref(false)
const addError = ref('')
const pwdError = ref('')
const error = ref('')

const addForm = reactive({ username: '', password: '', role: 'admin' })
const pwdForm = reactive({ oldPassword: '', newPassword: '' })

// 后端只认 admin / super；superadmin 是旧数据的写法，这里一并兼容显示。
function isSuperRole(role) {
  return role === 'super' || role === 'superadmin'
}

onMounted(() => { data.loadAdmins() })

async function add() {
  addError.value = ''
  adding.value = true
  try {
    // 账号格式与密码长度由服务端统一校验（3-32 位 a-z0-9_.- / ≥8 位）
    await data.addAdmin({ ...addForm })
    showAdd.value = false
    addForm.username = ''; addForm.password = ''; addForm.role = 'admin'
  } catch (e) {
    addError.value = e.message
  } finally {
    adding.value = false
  }
}

async function savePwd() {
  pwdError.value = ''
  saving.value = true
  try {
    await data.changeAdminPassword(pwdForm.oldPassword, pwdForm.newPassword)
    showPwd.value = false
    pwdForm.oldPassword = ''; pwdForm.newPassword = ''
  } catch (e) {
    pwdError.value = e.message
  } finally {
    saving.value = false
  }
}

async function remove(a) {
  error.value = ''
  if (!confirm(`确定删除管理员「${a.username}」？`)) return
  try {
    await data.removeAdmin(a.adminId)
  } catch (e) {
    error.value = e.message
  }
}
</script>

<style scoped>
/* 页面标题栏沿用 global.css 的 .toolbar / .panel-title */
.toolbar-actions { display: flex; gap: 10px; }
.admin-card { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 14px; }
.admin-main { flex: 1; min-width: 0; }
.admin-actions { flex-shrink: 0; }
.role-options { display: flex; gap: 10px; }
.role-options button {
  flex: 1; height: 42px; border: 0; border-radius: var(--cs-radius);
  background: var(--cs-fill); color: var(--cs-label-2); font-size: 14px;
  transition: background .15s ease, color .15s ease;
}
.role-options button:hover { background: var(--cs-fill-hover); }
.role-options button.active { background: var(--cs-brand-fill); color: var(--cs-on-brand); font-weight: 600; }
.form-error { color: var(--cs-danger); font-size: 13px; margin: 10px 0 0; }
</style>
