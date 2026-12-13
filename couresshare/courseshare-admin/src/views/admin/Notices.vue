<template>
  <div>
    <div class="toolbar">
      <h2 class="panel-title">公告管理</h2>
      <span class="toolbar-count">生效中 {{ data.notices.length }} 条</span>
    </div>

    <div class="card notice-form">
      <input v-model="form.title" class="field" maxlength="60" placeholder="公告标题（≤60 字）" />
      <textarea
        v-model="form.content"
        class="field"
        maxlength="1000"
        placeholder="公告内容（≤1000 字）"
        style="margin-top:12px"
      ></textarea>
      <label class="checkbox">
        <input type="checkbox" v-model="form.pinned" /> 置顶公告
      </label>
      <p v-if="error" class="form-error">{{ error }}</p>
      <button class="btn btn-primary notice-submit" :disabled="publishing" @click="publish">
        {{ publishing ? '发布中…' : '发布公告' }}
      </button>
    </div>

    <div v-if="data.notices.length === 0" class="empty-state">
      <div class="empty-mark"><Icon name="megaphone" :size="28" /></div>
      <div>暂无公告</div>
    </div>

    <div v-for="n in data.notices" :key="n._id" class="card notice-card list-card">
      <div class="card-avatar"><Icon name="megaphone" :size="22" /></div>
      <div class="card-body">
        <div class="card-title">
          {{ n.title }}
          <span v-if="n.pinned" class="badge badge-pin">置顶</span>
        </div>
        <div class="card-meta">{{ n.content }}</div>
        <div class="card-meta">发布：{{ formatDateTime(n.createdAt) }} · 发布人：{{ n.createdBy }}</div>
        <div class="card-actions">
          <button class="btn btn-danger btn-sm" @click="del(n)">删除</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { formatDateTime } from '../../utils/format'
import Icon from '../../components/Icon.vue'

const data = useDataStore()
const form = reactive({ title: '', content: '', pinned: false })
const error = ref('')
const publishing = ref(false)

onMounted(() => { data.loadNotices() })

async function publish() {
  error.value = ''
  publishing.value = true
  try {
    // 标题必填、长度限制由服务端校验（≤60 / ≤1000）
    await data.publishNotice({ ...form })
    form.title = ''; form.content = ''; form.pinned = false
  } catch (e) {
    error.value = e.message
  } finally {
    publishing.value = false
  }
}

async function del(n) {
  error.value = ''
  if (!confirm(`确定删除公告「${n.title}」？删除后首页不再展示。`)) return
  try {
    // 软删除：服务端把 active 置 false，记录保留
    await data.deleteNotice(n._id)
  } catch (e) {
    error.value = e.message
  }
}
</script>

<style scoped>
/* 页面标题栏沿用 global.css 的 .toolbar / .panel-title / .toolbar-count */
.notice-form { display: flex; flex-direction: column; margin-bottom: 16px; }
.checkbox { display: flex; align-items: center; gap: 8px; color: var(--cs-body); font-size: 14px; margin: 4px 0; }
.notice-submit { align-self: flex-end; margin-top: 8px; }
.notice-card { margin-bottom: 14px; }
.form-error { color: var(--cs-danger); font-size: 13px; margin: 8px 0 0; }
</style>
