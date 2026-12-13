<template>
  <div>
    <div class="toolbar">
      <h2 class="panel-title">举报处理</h2>
      <span class="toolbar-count">待处理 {{ data.reports.length }} 条</span>
    </div>

    <p v-if="error" class="form-error">{{ error }}</p>

    <div v-if="data.reports.length === 0" class="empty-state">
      <div class="empty-mark"><Icon name="flag" :size="28" /></div>
      <div>暂无待处理举报</div>
    </div>

    <div v-for="r in data.reports" :key="r._id" class="card report-card list-card">
      <div class="card-avatar"><Icon name="flag" :size="22" /></div>
      <div class="card-body">
        <div class="card-title">
          [{{ reportTargetTypeText(r.targetType) }}] {{ r.targetTitle || '未命名内容' }}
          <span class="badge badge-pin">{{ reportStatusText(r) }}</span>
        </div>
        <div class="card-meta">举报理由：{{ r.reason }}</div>
        <div class="card-meta">目标 ID：{{ r.targetId }} · 举报人：{{ r.reporterOpenid || '—' }}</div>
        <div class="card-meta">时间：{{ formatDateTime(r.createdAt) }}</div>
        <div class="card-actions">
          <button class="btn btn-warn btn-sm" @click="openResolve(r, 'removed')">下架并结案</button>
          <button class="btn btn-sm" @click="openResolve(r, 'dismissed')">驳回举报</button>
        </div>
      </div>
    </div>

    <!-- 处理弹窗：removed 会联动资料下架；note 同时作为下架原因入库 -->
    <div v-if="resolveTarget" class="modal-mask" @click.self="resolveTarget = null">
      <div class="modal">
        <div class="modal-title">{{ resolveAction === 'removed' ? '下架并结案' : '驳回举报' }}</div>
        <p class="modal-hint">{{ resolveTarget.targetTitle }}</p>
        <p class="modal-hint">
          {{ resolveAction === 'removed'
            ? '备注将同时作为资料下架原因记录（可不填，默认沿用举报理由）。'
            : '可填写驳回备注，最多 200 字。' }}
        </p>
        <textarea
          v-model="resolveNote"
          class="field"
          maxlength="200"
          :placeholder="resolveAction === 'removed' ? '如：确认含未授权答案，已下架' : '如：内容正常，举报不成立'"
        ></textarea>
        <p v-if="error" class="form-error">{{ error }}</p>
        <div class="modal-actions">
          <button class="btn btn-ghost" @click="resolveTarget = null">取消</button>
          <button
            class="btn"
            :class="resolveAction === 'removed' ? 'btn-warn' : 'btn-primary'"
            @click="confirmResolve"
          >
            {{ resolveAction === 'removed' ? '确认下架' : '确认驳回' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { formatDateTime, reportStatusText, reportTargetTypeText } from '../../utils/format'
import Icon from '../../components/Icon.vue'

const data = useDataStore()

const error = ref('')
const resolveTarget = ref(null)
const resolveAction = ref('removed')
const resolveNote = ref('')

onMounted(() => { data.loadReports() })

function openResolve(r, action) {
  resolveTarget.value = r
  resolveAction.value = action
  resolveNote.value = ''
  error.value = ''
}

async function confirmResolve() {
  const target = resolveTarget.value
  if (!target) return
  error.value = ''
  try {
    await data.resolveReport(target._id, resolveAction.value, resolveNote.value)
    resolveTarget.value = null
  } catch (e) {
    error.value = e.message
  }
}
</script>

<style scoped>
/* 页面标题栏与 .btn-warn 沿用 global.css，不再局部重复定义 */
.report-card { margin-bottom: 14px; }
.form-error { color: var(--cs-danger); font-size: 13px; margin: 0 0 12px; }
</style>
