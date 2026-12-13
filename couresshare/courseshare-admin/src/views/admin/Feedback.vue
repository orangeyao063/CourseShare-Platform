<template>
  <div>
    <div class="toolbar">
      <h2 class="panel-title">意见反馈</h2>
      <span class="toolbar-count">待处理 {{ pendingCount }} 条</span>
    </div>

    <div class="filter-row">
      <button
        v-for="opt in statusOptions"
        :key="opt.value"
        class="filter-chip"
        :class="{ active: statusFilter === opt.value }"
        @click="statusFilter = opt.value"
      >
        {{ opt.label }}<span class="chip-count">{{ opt.count }}</span>
      </button>
    </div>

    <p v-if="error" class="form-error">{{ error }}</p>

    <div v-if="loading" class="empty-state"><div>正在加载反馈…</div></div>

    <div v-else-if="visible.length === 0" class="empty-state">
      <div class="empty-mark"><Icon name="message" :size="28" /></div>
      <div>{{ statusFilter === 'all' ? '还没有用户提交反馈' : '这个状态下没有反馈' }}</div>
    </div>

    <div v-for="f in visible" :key="f._id" class="card feedback-card list-card">
      <div class="card-avatar"><Icon name="message" :size="22" /></div>
      <div class="card-body">
        <div class="card-title">
          {{ f.type }}
          <span class="badge" :class="statusClass(f.status)">{{ statusText(f.status) }}</span>
        </div>
        <p class="feedback-content">{{ f.content }}</p>
        <div class="card-meta">提交人：{{ f.userName || f.userOpenid || '匿名用户' }}</div>
        <div v-if="f.contact" class="card-meta">联系方式：{{ f.contact }}</div>
        <div class="card-meta">时间：{{ formatDateTime(f.createdAt) }}</div>
        <div class="card-actions">
          <button
            v-if="f.status === 'new'"
            class="btn btn-primary btn-sm"
            :disabled="busyId === f._id"
            @click="mark(f, 'handled')"
          >标记已处理</button>
          <button
            v-else
            class="btn btn-sm"
            :disabled="busyId === f._id"
            @click="mark(f, 'new')"
          >恢复待处理</button>
          <button
            v-if="f.status !== 'ignored'"
            class="btn btn-ghost btn-sm"
            :disabled="busyId === f._id"
            @click="mark(f, 'ignored')"
          >不处理</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { formatDateTime } from '../../utils/format'
import Icon from '../../components/Icon.vue'

const data = useDataStore()

const error = ref('')
const loading = ref(true)
const busyId = ref('')
const statusFilter = ref('all')

onMounted(async () => {
  try {
    await data.loadFeedbacks()
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
})

const pendingCount = computed(() => data.feedbacks.filter((f) => f.status === 'new').length)

const statusOptions = computed(() => [
  { value: 'all', label: '全部', count: data.feedbacks.length },
  { value: 'new', label: '待处理', count: pendingCount.value },
  { value: 'done', label: '已处理', count: data.feedbacks.length - pendingCount.value }
])

const visible = computed(() => {
  if (statusFilter.value === 'new') return data.feedbacks.filter((f) => f.status === 'new')
  if (statusFilter.value === 'done') return data.feedbacks.filter((f) => f.status !== 'new')
  return data.feedbacks
})

function statusText(status) {
  if (status === 'handled') return '已处理'
  if (status === 'ignored') return '不处理'
  return '待处理'
}

function statusClass(status) {
  if (status === 'handled') return 'badge-ok'
  if (status === 'ignored') return ''
  return 'badge-pin'
}

async function mark(f, status) {
  if (busyId.value) return
  error.value = ''
  busyId.value = f._id
  try {
    await data.markFeedback(f._id, status)
  } catch (e) {
    error.value = e.message
  } finally {
    busyId.value = ''
  }
}
</script>

<style scoped>
/* 筛选胶囊与列表沿用 global.css 的 .card / .badge / .btn，不做二次描边（纯扁平） */
.filter-row { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 16px; }
.filter-chip {
  display: inline-flex; align-items: center; gap: 6px;
  min-height: 34px; padding: 0 14px; border: 0; border-radius: var(--cs-radius-pill);
  background: var(--cs-surface); color: var(--cs-label-2);
  font-size: 13px; font-weight: 500; cursor: pointer;
  transition: background .15s ease, color .15s ease;
}
.filter-chip:hover { background: var(--cs-fill); color: var(--cs-label); }
.filter-chip.active { background: var(--cs-brand-fill); color: var(--cs-on-brand); font-weight: 600; }
.chip-count { font-size: 12px; opacity: .72; }
.filter-chip.active .chip-count { opacity: .88; }
.feedback-card { margin-bottom: 14px; }
.feedback-content {
  margin: 8px 0 2px; color: var(--cs-label);
  font-size: 14px; line-height: 1.65;
  white-space: pre-wrap; word-break: break-word;
}
.form-error { color: var(--cs-danger); font-size: 13px; margin: 0 0 12px; }
</style>
