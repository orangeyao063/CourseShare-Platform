<template>
  <div class="quotes-layout">
    <!-- 左：设置 + 预览 -->
    <div class="quotes-left">
      <div class="card">
        <div class="q-head">
          <div>
            <div class="card-title">首页展示</div>
            <div class="card-meta">控制语录模块与自动轮换速度</div>
          </div>
          <label class="switch">
            <input type="checkbox" :checked="data.quoteSettings.enabled" @change="onToggleEnabled" />
            <span class="slider"></span>
          </label>
        </div>
        <div class="q-interval">
          <span>切换速度</span>
          <span class="q-interval-val">每 {{ intervalDraft }} 秒</span>
        </div>
        <input
          class="q-range"
          type="range"
          :min="LIMITS.quoteIntervalMin"
          :max="LIMITS.quoteIntervalMax"
          step="1"
          :value="intervalDraft"
          @input="intervalDraft = Number($event.target.value)"
        />
        <p v-if="settingsError" class="form-error">{{ settingsError }}</p>
        <button class="btn btn-primary q-save" :disabled="savingSettings" @click="saveSettings">
          {{ savingSettings ? '保存中…' : '保存展示设置' }}
        </button>
        <div class="card-meta q-version">
          设置版本 v{{ data.quoteSettings.version }} · 更新于 {{ formatDateTime(data.quoteSettings.updatedAt) }}
        </div>
      </div>

      <div class="card q-preview">
        <div class="q-section-label">首页预览</div>
        <div class="q-preview-card">
          <div class="q-preview-mark">“</div>
          <div class="q-preview-text">{{ previewText }}</div>
          <div v-if="previewAttribution" class="q-preview-source">— {{ previewAttribution }}</div>
          <div class="q-preview-dots">
            <span
              v-for="(q, i) in rotationQuotes"
              :key="q._id"
              class="q-dot"
              :class="{ active: i === previewIndex }"
            ></span>
          </div>
        </div>
        <div class="card-meta q-preview-hint">
          与首页同一套轮换算法：按 anchorAt + 间隔秒数计算当前这一条。
        </div>
      </div>
    </div>

    <!-- 右：编辑 + 列表 -->
    <div class="quotes-right">
      <div class="card q-editor">
        <div class="card-title">{{ editingId ? '编辑语录' : '添加语录' }}</div>
        <textarea
          v-model="form.text"
          class="field"
          :maxlength="LIMITS.quoteTextMax"
          placeholder="语录正文（最多 80 字）"
        ></textarea>
        <input
          v-model="form.attribution"
          class="field"
          :maxlength="LIMITS.quoteAttributionMax"
          placeholder="作者或出处（可选）"
          style="margin-top:12px"
        />
        <label v-if="!editingId" class="checkbox">
          <input type="checkbox" v-model="form.enabled" /> 添加后启用
        </label>
        <p v-if="editorError" class="form-error">{{ editorError }}</p>
        <div class="q-editor-actions">
          <button v-if="editingId" class="btn btn-ghost btn-sm" @click="resetForm">取消编辑</button>
          <button class="btn btn-primary btn-sm" :disabled="saving" @click="submit">
            {{ saving ? '保存中…' : (editingId ? '保存修改' : '添加语录') }}
          </button>
        </div>
      </div>

      <div class="q-section-label">语录列表 · {{ data.quotes.length }} 条</div>
      <p v-if="listError" class="form-error">{{ listError }}</p>
      <div v-if="data.quotes.length === 0" class="empty-state">
        <div class="empty-mark"><Icon name="quote" :size="28" /></div>
        <div>暂无语录，可从上方添加</div>
      </div>
      <div v-for="(q, i) in data.quotes" :key="q._id" class="card q-item list-card">
        <div class="card-avatar"><Icon name="quote" :size="22" /></div>
        <div class="q-item-copy card-body">
          <div class="q-item-text">{{ q.text }}</div>
          <div class="card-meta">
            {{ q.attribution || '未填写出处' }} · {{ q.enabled ? '已启用' : '已停用' }} · 排序 {{ q.sortOrder }}
          </div>
        </div>
        <div class="card-actions q-item-actions">
          <button class="btn btn-sm" @click="edit(q)">编辑</button>
          <button class="btn btn-sm" @click="toggle(q)">{{ q.enabled ? '停用' : '启用' }}</button>
          <button class="btn btn-sm" :disabled="i === 0" @click="move(i, -1)">上移</button>
          <button class="btn btn-sm" :disabled="i === data.quotes.length - 1" @click="move(i, 1)">下移</button>
          <button class="btn btn-danger btn-sm" @click="del(q)">删除</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { formatDateTime } from '../../utils/format'
import { LIMITS } from '../../mock/seed'
import Icon from '../../components/Icon.vue'

const data = useDataStore()

const intervalDraft = ref(12)
const settingsError = ref('')
const savingSettings = ref(false)

// 首页轮换：来自公开动作 getQuoteRotation（enabled + sortOrder 排序后的启用语录）
const rotation = ref({ enabled: false, intervalSeconds: 12, anchorAt: '', serverTime: '', quotes: [] })
const rotationQuotes = computed(() => rotation.value.quotes)
const previewIndex = ref(0)
const previewText = computed(() => rotationQuotes.value[previewIndex.value]?.text || '（暂无启用的语录）')
const previewAttribution = computed(() => rotationQuotes.value[previewIndex.value]?.attribution || '')

let tickTimer = null
let alignTimer = null
// 拉取时记录本机时间，用来把服务端时间换算成「此刻的服务端时间」
let fetchedAtLocal = 0

function computePreviewIndex() {
  const list = rotationQuotes.value
  if (!list.length) { previewIndex.value = 0; return }
  const interval = Math.max(1, Number(rotation.value.intervalSeconds) || 12) * 1000
  const anchor = Date.parse(rotation.value.anchorAt)
  const serverAtFetch = Date.parse(rotation.value.serverTime)
  if (!Number.isFinite(anchor) || !Number.isFinite(serverAtFetch) || !fetchedAtLocal) {
    previewIndex.value = 0
    return
  }
  // 用「服务端时间 + 本机经过的时间」推算当前时刻，避免本机时钟偏差
  const serverNow = serverAtFetch + (Date.now() - fetchedAtLocal)
  // 首页同款算法：从 anchorAt 起每隔 intervalSeconds 前进一条
  const elapsed = Math.max(0, serverNow - anchor)
  previewIndex.value = Math.floor(elapsed / interval) % list.length
}

async function loadRotation() {
  try {
    const result = await data.loadQuoteRotation()
    fetchedAtLocal = Date.now()
    rotation.value = {
      enabled: result.enabled,
      intervalSeconds: result.intervalSeconds,
      anchorAt: result.anchorAt,
      serverTime: result.serverTime,
      quotes: result.quotes || []
    }
    computePreviewIndex()
  } catch (e) {
    rotation.value = { ...rotation.value, quotes: [] }
    previewIndex.value = 0
  }
}

onMounted(async () => {
  await data.loadQuotes()
  intervalDraft.value = data.quoteSettings.intervalSeconds
  await loadRotation()
  tickTimer = setInterval(computePreviewIndex, 1000)
  // 每分钟重新对齐一次服务端时间，避免长时间打开后漂移
  alignTimer = setInterval(loadRotation, 60000)
})

onUnmounted(() => {
  if (tickTimer) clearInterval(tickTimer)
  if (alignTimer) clearInterval(alignTimer)
})

// ── 展示设置 ──
async function onToggleEnabled(e) {
  settingsError.value = ''
  try {
    await data.updateQuoteSettings({ enabled: e.target.checked, intervalSeconds: intervalDraft.value })
    await loadRotation()
  } catch (err) {
    settingsError.value = err.message
    e.target.checked = data.quoteSettings.enabled
  }
}

async function saveSettings() {
  settingsError.value = ''
  savingSettings.value = true
  try {
    // 服务端约束：间隔必须是 8-60 的整数
    await data.updateQuoteSettings({ enabled: data.quoteSettings.enabled, intervalSeconds: intervalDraft.value })
    await loadRotation()
  } catch (err) {
    settingsError.value = err.message
  } finally {
    savingSettings.value = false
  }
}

// ── 增删改 ──
const form = reactive({ text: '', attribution: '', enabled: true })
const editingId = ref('')
const saving = ref(false)
const editorError = ref('')
const listError = ref('')
// 幂等键：同一次「添加」重试要复用同一个 key，服务端才认得出是重复请求
let createRequestId = ''

function newRequestId() {
  return `web-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}

function resetForm() {
  editingId.value = ''
  form.text = ''
  form.attribution = ''
  form.enabled = true
  createRequestId = ''
  editorError.value = ''
}

function edit(q) {
  editingId.value = q._id
  form.text = q.text
  form.attribution = q.attribution
  editorError.value = ''
}

async function submit() {
  editorError.value = ''
  saving.value = true
  try {
    if (editingId.value) {
      await data.updateQuote({ quoteId: editingId.value, text: form.text, attribution: form.attribution })
      resetForm()
    } else {
      if (!createRequestId) createRequestId = newRequestId()
      await data.createQuote({
        createRequestId,
        text: form.text,
        attribution: form.attribution,
        enabled: form.enabled
      })
      resetForm()
    }
    await loadRotation()
  } catch (err) {
    editorError.value = err.message
  } finally {
    saving.value = false
  }
}

async function toggle(q) {
  listError.value = ''
  try {
    await data.setQuoteEnabled(q._id, !q.enabled)
    await loadRotation()
  } catch (e) {
    listError.value = e.message
  }
}

async function del(q) {
  listError.value = ''
  if (!confirm('确定删除该语录？删除后不再出现在首页轮换中。')) return
  try {
    await data.deleteQuote(q._id)
    await loadRotation()
  } catch (e) {
    listError.value = e.message
  }
}

// 排序：服务端要求提交「完整且一致」的 id 顺序数组，否则报「语录列表已变化」
async function move(index, direction) {
  listError.value = ''
  const ids = data.quotes.map((q) => q._id)
  const swap = index + direction
  if (swap < 0 || swap >= ids.length) return
  const next = ids.slice()
  const tmp = next[index]
  next[index] = next[swap]
  next[swap] = tmp
  try {
    await data.reorderQuotes(next)
    await loadRotation()
  } catch (e) {
    listError.value = e.message
  }
}
</script>

<style scoped>
.quotes-layout { display: grid; grid-template-columns: 320px 1fr; gap: 18px; align-items: start; }
@media (max-width: 900px) { .quotes-layout { grid-template-columns: 1fr; } }
.card { margin-bottom: 16px; }
.q-head { display: flex; align-items: center; justify-content: space-between; }
.q-interval { display: flex; justify-content: space-between; margin-top: 16px; font-size: 13px; color: var(--cs-body); }
.q-interval-val { color: var(--cs-accent-text); font-weight: 600; }
.q-range { width: 100%; margin-top: 8px; accent-color: var(--cs-accent); }
.q-save { width: 100%; margin-top: 14px; }
.q-version { margin-top: 10px; }

.switch { position: relative; width: 46px; height: 26px; cursor: pointer; }
.switch input { opacity: 0; width: 0; height: 0; }
.slider { position: absolute; inset: 0; background: var(--cs-fill); border: 1px solid var(--cs-border-card); border-radius: var(--cs-radius-pill); transition: .25s ease; }
.slider::before {
  content: ''; position: absolute; width: 20px; height: 20px; left: 2px; top: 2px;
  background: var(--cs-switch-knob); border-radius: 50%; transition: .25s cubic-bezier(.2, .8, .2, 1);
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.18);
}
.switch input:checked + .slider { background: var(--cs-brand-fill); border-color: transparent; }
.switch input:checked + .slider::before { transform: translateX(20px); }

.q-section-label {
  color: var(--cs-label-2); font-size: 13px; font-weight: 700;
  letter-spacing: 1px; margin: 4px 2px 12px;
}
/* 语录卡：宋体点缀（对齐用户端首页语录模块） */
.q-preview-card {
  position: relative; min-height: 120px; padding: 20px 20px 36px 48px;
  border-radius: 14px; background: var(--cs-fill);
  border: 1px solid var(--cs-border-subtle);
}
.q-preview-mark { position: absolute; top: 8px; left: 14px; color: var(--cs-accent-text); font: 700 38px/1 "Songti SC", "STSong", serif; }
.q-preview-text { color: var(--cs-label); font: 700 17px/1.6 "Songti SC", "STSong", serif; }
.q-preview-source { margin-top: 8px; color: var(--cs-label-2); font-size: 13px; text-align: right; }
.q-preview-dots { position: absolute; right: 14px; bottom: 12px; display: flex; gap: 6px; }
.q-dot { width: 6px; height: 6px; border-radius: 50%; background: var(--cs-border); }
.q-dot.active { width: 16px; border-radius: var(--cs-radius-mark); background: var(--cs-accent); }
.q-preview-hint { margin-top: 10px; }

.q-editor-actions { display: flex; gap: 10px; margin-top: 14px; }
.checkbox { display: flex; align-items: center; gap: 8px; color: var(--cs-body); font-size: 14px; margin-top: 12px; }
.q-item { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.q-item-copy { flex: 1; min-width: 0; }
.q-item-text { color: var(--cs-label); font: 600 15px/1.55 "Songti SC", "STSong", serif; }
.q-item-actions { flex-shrink: 0; flex-wrap: wrap; }
.form-error { color: var(--cs-danger); font-size: 13px; margin: 10px 0 0; }
</style>
