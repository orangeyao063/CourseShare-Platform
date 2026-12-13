<template>
  <div>
    <div class="toolbar">
      <h2 class="panel-title">资料治理</h2>
      <span class="toolbar-count">共 {{ data.materials.length }} 份 · 已下架 {{ data.takenDownMaterials.length }}</span>
    </div>

    <div class="card search-card">
      <input
        v-model="keyword"
        class="field"
        type="text"
        placeholder="搜索标题 / 课程 / 上传者"
      />
      <div class="segmented" style="margin-top:12px">
        <button :class="{ active: filter === 'all' }" @click="filter = 'all'">全部</button>
        <button :class="{ active: filter === 'approved' }" @click="filter = 'approved'">已上架</button>
        <button :class="{ active: filter === 'takenDown' }" @click="filter = 'takenDown'">已下架</button>
      </div>
    </div>

    <p v-if="error" class="form-error">{{ error }}</p>

    <div v-if="filtered.length === 0" class="empty-state">
      <div class="empty-mark"><Icon name="doc" :size="28" /></div>
      <div>没有匹配的资料</div>
    </div>

    <div v-for="m in filtered" :key="m._id" class="card mat-card list-card">
      <div class="card-avatar">{{ m.category.charAt(0) }}</div>
      <div class="card-body">
        <div class="card-title">
          {{ m.title }}
          <span class="badge" :class="m.status === 'takenDown' ? 'badge-down' : 'badge-ok'">
            {{ m.status === 'takenDown' ? '已下架' : '已上架' }}
          </span>
          <span v-if="m.teacherRecommended" class="badge badge-pin">教师推荐</span>
        </div>
        <div class="card-meta">课程：{{ m.courseName || m.courseId }} · 分类：{{ m.category }}</div>
        <div class="card-meta">上传者：{{ m.uploaderName }}（{{ m.uploaderId }}）</div>
        <div class="card-meta">大小：{{ formatFileSize(m.fileSize, m.fileSizeBytes) }} · 下载：{{ m.downloads }} · 上传：{{ formatDateTime(m.createdAt) }}</div>
        <div v-if="m.status === 'takenDown'" class="card-meta">
          下架原因：{{ m.takenDownReason || '未记录' }} · {{ formatDateTime(m.takenDownAt) }}
        </div>
        <div class="card-actions">
          <button class="btn btn-sm" @click="view(m)">查看</button>
          <button v-if="m.status !== 'takenDown'" class="btn btn-warn btn-sm" @click="openTakeDown(m)">下架</button>
          <template v-else>
            <button class="btn btn-primary btn-sm" @click="restore(m)">恢复上架</button>
            <button class="btn btn-danger btn-sm" @click="del(m)">彻底删除</button>
          </template>
        </div>
      </div>
    </div>

    <!-- 下架原因弹窗（服务端以 takenDownReason 存档，≤200 字） -->
    <div v-if="takeDownTarget" class="modal-mask" @click.self="takeDownTarget = null">
      <div class="modal">
        <div class="modal-title">下架资料</div>
        <p class="modal-hint">{{ takeDownTarget.title }}</p>
        <p class="modal-hint">请填写下架原因（可选，最多 200 字），将记录在案供审计。</p>
        <textarea
          v-model="takeDownReason"
          class="field"
          maxlength="200"
          placeholder="如：疑似包含未经授权的考试答案"
        ></textarea>
        <p v-if="error" class="form-error">{{ error }}</p>
        <div class="modal-actions">
          <button class="btn btn-ghost" @click="takeDownTarget = null">取消</button>
          <button class="btn btn-warn" @click="confirmTakeDown">确认下架</button>
        </div>
      </div>
    </div>

    <!-- 查看弹窗 -->
    <div v-if="viewTarget" class="modal-mask" @click.self="viewTarget = null">
      <div class="modal">
        <div class="modal-title">{{ viewTarget.title }}</div>
        <div class="view-row"><span>课程</span>{{ viewTarget.courseName || viewTarget.courseId }}</div>
        <div class="view-row"><span>分类</span>{{ viewTarget.category }}</div>
        <div class="view-row"><span>上传者</span>{{ viewTarget.uploaderName }}（{{ viewTarget.uploaderId }}）</div>
        <div class="view-row"><span>文件名</span>{{ viewTarget.originalName }}</div>
        <div class="view-row"><span>大小</span>{{ formatFileSize(viewTarget.fileSize, viewTarget.fileSizeBytes) }}</div>
        <div class="view-row"><span>下载量</span>{{ viewTarget.downloads }}</div>
        <div class="view-row"><span>存储方式</span>{{ viewTarget.storageMode }}</div>
        <div class="view-row"><span>状态</span>{{ viewTarget.status === 'takenDown' ? '已下架' : '已上架' }}</div>
        <div class="view-row"><span>上传时间</span>{{ formatDateTime(viewTarget.createdAt) }}</div>
        <div v-if="viewTarget.intro" class="view-row"><span>简介</span>{{ viewTarget.intro }}</div>
        <p v-if="viewTarget.status === 'takenDown' && viewTarget.indexError" class="modal-hint">{{ viewTarget.indexError }}</p>
        <p v-if="error" class="form-error">{{ error }}</p>
        <div v-if="tempUrl" class="view-row view-row-url">
          <span>文件地址</span>
          <a :href="tempUrl" target="_blank" rel="noopener">{{ tempUrl }}</a>
        </div>
        <div class="modal-actions">
          <button v-if="viewTarget.status === 'takenDown'" class="btn btn-sm" :disabled="urlLoading" @click="downloadRemovedFile(viewTarget)">
            {{ urlLoading ? '下载中…' : '下载原文件' }}
          </button>
          <button v-else class="btn btn-sm" :disabled="urlLoading" @click="fetchTempUrl(viewTarget)">
            {{ urlLoading ? '获取中…' : '获取文件地址' }}
          </button>
          <button class="btn" @click="viewTarget = null">关闭</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { formatDateTime, formatFileSize } from '../../utils/format'
import Icon from '../../components/Icon.vue'
import { api } from '../../services/api'

const data = useDataStore()

const keyword = ref('')
const filter = ref('all')
const error = ref('')
const viewTarget = ref(null)
const takeDownTarget = ref(null)
const takeDownReason = ref('')
const tempUrl = ref('')
const urlLoading = ref(false)

onMounted(() => { data.loadMaterials() })

// 用户端的 listMaterials 返回全量资料（无服务端关键词），筛选在本地做
const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return data.materials.filter((m) => {
    const hit = !kw || [m.title, m.courseName, m.courseId, m.uploaderName, m.uploaderId, m._id]
      .join(' ').toLowerCase().includes(kw)
    const ok = filter.value === 'all' || m.status === filter.value
    return hit && ok
  })
})

function view(m) {
  viewTarget.value = m
  tempUrl.value = ''
  error.value = ''
}

function openTakeDown(m) {
  takeDownTarget.value = m
  takeDownReason.value = ''
  error.value = ''
}

async function confirmTakeDown() {
  const target = takeDownTarget.value
  if (!target) return
  error.value = ''
  try {
    await data.removeMaterial(target._id, takeDownReason.value)
    takeDownTarget.value = null
  } catch (e) {
    error.value = e.message
  }
}

async function restore(m) {
  error.value = ''
  try {
    await data.restoreMaterial(m._id)
  } catch (e) {
    error.value = e.message
  }
}

async function del(m) {
  if (!confirm('彻底删除后将同时清理该资料的收藏引用，且不可恢复。确定继续？')) return
  error.value = ''
  try {
    // 服务端约束：只有已下架的资料才能彻底删除
    await data.deleteMaterial(m._id)
  } catch (e) {
    error.value = e.message
  }
}

// 库里早期资料存的是 /uploads/xxx。管理端部署在站点根，
// /uploads 未被 Nginx 反代时会落到 SPA 兜底（看起来像“跳到管理端首页”）。
// 统一改走 /api/files/xxx：/api 在 dev 与生产都由 Nginx 反代到后端。
function normalizeFileUrl(url) {
  if (!url) return ''
  return String(url).replace(/^\/uploads\//, '/api/files/')
}

async function fetchTempUrl(m) {
  urlLoading.value = true
  error.value = ''
  try {
    const result = await data.getMaterialFileUrl(m._id)
    tempUrl.value = normalizeFileUrl(result.url)
  } catch (e) {
    error.value = e.message
  } finally {
    urlLoading.value = false
  }
}
async function downloadRemovedFile(material) {
  urlLoading.value = true
  error.value = ''
  try {
    const result = await data.getMaterialFileUrl(material._id)
    const url = normalizeFileUrl(result.url)
    if (!url.startsWith('/api/files/')) throw new Error('原文件不在本地上传目录')
    const file = await api.download(url.replace('/api/files/', '/admin/material-files/'))
    const objectUrl = URL.createObjectURL(file)
    const link = document.createElement('a')
    link.href = objectUrl
    link.download = material.originalName || '资料'
    link.click()
    setTimeout(() => URL.revokeObjectURL(objectUrl), 1000)
  } catch (e) {
    error.value = e.response?.status === 404 ? '原文件不存在' : e.message
  } finally {
    urlLoading.value = false
  }
}
</script>

<style scoped>
/* 页面标题栏与 .btn-warn 沿用 global.css，不再局部重复定义 */
.search-card { margin-bottom: 14px; }
.mat-card { margin-bottom: 14px; }
.form-error { color: var(--cs-danger); font-size: 13px; margin: 0 0 12px; }
.view-row {
  display: flex; gap: 12px; padding: 7px 0; font-size: 14px; color: var(--cs-body);
  border-bottom: 1px solid var(--cs-border);
}
.view-row span { width: 72px; color: var(--cs-label-2); flex-shrink: 0; }
.view-row-url { align-items: flex-start; }
.view-row-url a { color: var(--cs-brand-text); word-break: break-all; }
</style>
