<template>
  <view class="upload-page">
    <cs-nav title="上传资料" />
    <view v-if="loading" class="state-panel cs-state-loading">
      <view class="skeleton skeleton-title"></view><view class="skeleton skeleton-line"></view><view class="skeleton skeleton-card"></view>
    </view>
    <view v-else-if="pageError" class="state-panel cs-state-error">
      <text class="state-mark">!</text><text class="state-title">暂时无法上传</text><text class="state-copy">{{ pageError }}</text>
    </view>
    <view v-else class="upload-content" :class="{ 'has-submit-dock': uploadItems.length }">
      <view class="course-summary cs-paper">
        <view class="summary-head">
          <text class="eyebrow">{{ uploadTargetLabel }}</text>
          <text v-if="boardLabel !== '课程'" class="board-tag">{{ boardLabel }} · {{ course.subject || '未分科目' }}</text>
        </view>
        <text class="course-name cs-course-title">{{ course.name }}</text>
      </view>
      <view class="selection-panel cs-paper">
        <view class="section-heading"><text class="cs-section-title">添加资料</text><text class="section-caption">最多 9 份 · 单份 50MB</text></view>
        <view class="choice-row">
          <button class="choice-button cs-action-primary" @tap="chooseFiles" :disabled="submitting">选择文件</button>
          <button class="choice-button cs-action-secondary" @tap="chooseMedia" :disabled="submitting">选择图片/视频</button>
        </view>
        <text class="format-hint">支持 PDF / Word / PPT / Excel / TXT / Markdown / CSV / JSON / XML / RTF / 图片；ZIP、GIF、WebP、BMP 仅存档</text>
      </view>
      <view v-if="!uploadItems.length" class="empty-panel cs-paper cs-state-empty">
        <text class="empty-title">还没有选择资料</text>
        <text class="empty-copy">选择文件或图片后，逐份补充标题、分类和简介。</text>
      </view>
      <view v-else class="items-section">
        <view class="section-heading list-heading"><text class="cs-section-title">待上传资料</text><text class="section-caption">{{ uploadItems.length }} 份</text></view>
        <view
          v-for="item in uploadItems"
          :key="item.clientId"
          class="upload-item cs-paper"
          :class="{ 'is-expanded': expandedClientId === item.clientId, 'is-success': item.status === 'success', 'is-failed': item.status === 'failed' }"
        >
          <view class="item-summary" @tap="toggleExpandedItem" :data-client-id="item.clientId">
            <view class="cs-file-mark">{{ item.fileType || 'FILE' }}</view>
            <view class="file-summary">
              <text class="file-name">{{ item.title || item.originalName }}</text>
              <text class="file-meta">{{ item.category || '待选择分类' }} · {{ item.formattedSize || item.size + ' B' }}</text>
              <text v-if="item.status === 'success'" class="status-text success-text">已上传，信息已锁定</text>
              <text v-else-if="item.status === 'failed'" class="status-text failure-text">{{ item.errorMessage }}</text>
              <text v-else-if="item.status === 'uploading'" class="status-text">正在上传…</text>
              <text v-else class="status-text">{{ expandedClientId === item.clientId ? '正在编辑' : '点击展开编辑' }}</text>
              <text v-if="!supportsAiIndex(item.originalName)" class="status-text index-hint">仅存档 · 不进 AI 知识库</text>
            </view>
            <view class="summary-actions">
              <text class="expand-mark">{{ expandedClientId === item.clientId ? '−' : '＋' }}</text>
              <button v-if="!submitting && item.status !== 'success'" class="remove-button" @tap.stop="removeItem" :data-client-id="item.clientId">移除</button>
            </view>
          </view>
          <view v-if="expandedClientId === item.clientId && item.status !== 'success'" class="metadata-form">
            <view class="field-group"><text class="field-label">资料标题</text><input class="field-control cs-field" :value="item.title" placeholder="请输入清晰的资料标题" @input="updateTitle" :data-client-id="item.clientId" :disabled="submitting" /></view>
            <view class="field-group"><text class="field-label">分类</text><picker class="field-control cs-field picker-control" :range="categories" @change="changeCategory" :data-client-id="item.clientId" :disabled="submitting"><view>{{ item.category || '请选择分类' }}</view></picker></view>
            <view class="field-group"><text class="field-label">资料简介（选填）</text><textarea class="field-control cs-field intro-control" :value="item.intro" placeholder="介绍资料包含的内容和适用场景" @input="updateIntro" :data-client-id="item.clientId" :disabled="submitting" maxlength="200" auto-height></textarea></view>
          </view>
        </view>
      </view>
    </view>
    <view v-if="uploadItems.length" class="submit-dock">
      <view class="dock-copy"><text class="dock-count">共 {{ uploadItems.length }} 份</text><text v-if="completedCount" class="dock-completed"> · 已完成 {{ completedCount }}</text></view>
      <button class="submit-button cs-action-primary" @tap="submitUploads" :loading="submitting" :disabled="submitting">{{ submitting ? '上传中…' : '提交上传' }}</button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onUnload, onPullDownRefresh } from '@dcloudio/uni-app'
import { getCourse, createMaterial } from '@/api'
import { uploadFile } from '@/api/request'
import { useUser, whenReady } from '@/store/user'
import { normalizeBoard, BOARD_LABELS } from '@/utils/course'
import {
  MAX_FILE_COUNT, MATERIAL_CATEGORIES,
  mergeSelectedFiles, validateUploadItem, supportsAiIndex
} from '@/utils/upload'

type UploadStatus = 'ready' | 'uploading' | 'success' | 'failed'

interface Course {
  id?: string
  name?: string
  board?: string
  subject?: string
}

interface UploadItem {
  clientId: string
  file: File | null
  path: string
  originalName: string
  size: number
  formattedSize: string
  fileType: string
  title: string
  category: string
  intro: string
  status: UploadStatus
  progress: number
  errorMessage: string
}

interface RawFile {
  name?: string
  size?: number
  path?: string
  tempFilePath?: string
  file?: File
}

interface MergeResult {
  accepted: UploadItem[]
  rejected: Array<{ reason: string; file?: RawFile }>
}

interface ValidateResult {
  valid: boolean
  field?: string
  message?: string
}

const userState = useUser()

const loading = ref(true)
const pageError = ref('')
const course = ref<Course>({ name: '', board: '', subject: '' })
const boardLabel = ref('课程')
const uploadTargetLabel = ref('上传到课程')
const uploadItems = ref<UploadItem[]>([])
const categories = ref<string[]>(MATERIAL_CATEGORIES as string[])
const submitting = ref(false)
const completedCount = ref(0)
const expandedClientId = ref('')

let pageAlive = false
let courseId = ''
let clientCounter = 0

onLoad((options: any = {}) => {
  pageAlive = true
  courseId = String(options.courseId || '').trim()
  loadPage()
})
onUnload(() => {
  pageAlive = false
})
onPullDownRefresh(async () => {
  await loadPage()
  uni.stopPullDownRefresh()
})

function createClientId(): string {
  clientCounter += 1
  return `upload-${Date.now()}-${clientCounter}`
}

async function loadPage(): Promise<void> {
  if (!courseId) {
    loading.value = false
    pageError.value = '未找到课程信息，请返回后重试。'
    course.value = { name: '', board: '', subject: '' }
    return
  }
  try {
    await whenReady()
  } catch (e) {}
  if (!pageAlive) return
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  try {
    const c = (await getCourse(courseId)) as Course | null
    if (!c) {
      loading.value = false
      pageError.value = '该课程不存在或已不可用。'
      course.value = { name: '', board: '', subject: '' }
      return
    }
    const board = String(normalizeBoard(c.board) || '')
    boardLabel.value = String((BOARD_LABELS as Record<string, string>)[board] || '课程')
    course.value = c
    uploadTargetLabel.value = board === 'course' ? '上传到课程' : `上传到${boardLabel.value}专题`
    loading.value = false
    pageError.value = ''
  } catch (e) {
    loading.value = false
    pageError.value = '读取课程信息失败，请稍后重试。'
  }
}

function remainingCapacity(): number {
  return Math.max(0, MAX_FILE_COUNT - uploadItems.value.length)
}

/**
 * H5 网页版用原生 file input 选文件。
 * 必须先把 input 挂到 document.body 再 click()：iOS Safari 对游离节点的
 * 程序化 click() 会静默失败，表现就是「点了没反应 / 按钮像不存在」。
 */
function openPicker(accept: string): void {
  const count = remainingCapacity()
  if (!count || submitting.value) return

  if (typeof document === 'undefined' || !document.createElement) {
    uni.showToast({ title: '当前环境不支持选择文件', icon: 'none' })
    return
  }

  const input = document.createElement('input')
  input.type = 'file'
  input.multiple = true
  input.accept = accept
  input.style.position = 'fixed'
  input.style.left = '-9999px'
  input.style.top = '0'
  input.style.width = '1px'
  input.style.height = '1px'
  input.style.opacity = '0'
  document.body.appendChild(input)

  const cleanup = () => {
    if (input.parentNode) input.parentNode.removeChild(input)
  }

  input.onchange = (ev: Event) => {
    const target = ev.target as HTMLInputElement
    const fileList = target.files
    const picked: File[] = []
    if (fileList) {
      for (let i = 0; i < fileList.length; i += 1) picked.push(fileList[i])
    }
    const files: RawFile[] = picked.slice(0, count).map((f) => ({
      name: f.name,
      size: f.size,
      path: '',
      file: f
    }))
    addRawFiles(files)
    cleanup()
  }
  // 部分浏览器取消选择时触发 cancel，清理掉临时节点
  input.addEventListener('cancel', cleanup, { once: true })

  input.click()
}

function chooseFiles(): void {
  openPicker('*/*')
}

function chooseMedia(): void {
  openPicker('image/*,video/*')
}

function addRawFiles(rawFiles: RawFile[]): void {
  if (!pageAlive || submitting.value) return
  const result = mergeSelectedFiles(uploadItems.value, rawFiles, createClientId) as MergeResult
  if (result.accepted.length) {
    const preferredId = expandedClientId.value || result.accepted[0].clientId
    uploadItems.value = [...uploadItems.value, ...result.accepted]
    expandedClientId.value = preferredId
  }
  if (result.rejected.length) {
    const labels: Record<string, string> = {
      unsupported: '不支持', oversize: '超出大小', duplicate: '重复', overflow: '超过数量', empty: '空文件'
    }
    const reasons: Record<string, number> = {}
    result.rejected.forEach((r) => { reasons[r.reason] = (reasons[r.reason] || 0) + 1 })
    const summary = Object.keys(labels).filter((k) => reasons[k]).map((k) => `${labels[k]}${reasons[k]}个`).join('，')
    uni.showToast({ title: `已忽略：${summary}`, icon: 'none' })
  }
}

function findNextEditableId(items: UploadItem[], preferredId: string): string {
  if (items.some((it) => it.clientId === preferredId && it.status !== 'success')) return preferredId
  const editable = items.find((it) => it.status !== 'success')
  return editable ? editable.clientId : ''
}

function toggleExpandedItem(e: any): void {
  if (submitting.value) return
  const clientId = e.currentTarget.dataset.clientId as string | undefined
  if (!clientId) return
  const item = uploadItems.value.find((it) => it.clientId === clientId)
  if (!item || item.status === 'success') return
  expandedClientId.value = expandedClientId.value === clientId ? '' : clientId
}

function updateItem(clientId: string, update: Partial<UploadItem>): void {
  uploadItems.value = uploadItems.value.map((it) =>
    it.clientId === clientId && it.status !== 'success' ? { ...it, ...update } : it
  )
  const preferred = expandedClientId.value || clientId
  expandedClientId.value = findNextEditableId(uploadItems.value, preferred)
}
function updateTitle(e: any): void {
  if (submitting.value) return
  const clientId = e.currentTarget.dataset.clientId as string | undefined
  if (!clientId) return
  updateItem(clientId, { title: String(e.detail.value ?? '') })
}
function updateIntro(e: any): void {
  if (submitting.value) return
  const clientId = e.currentTarget.dataset.clientId as string | undefined
  if (!clientId) return
  updateItem(clientId, { intro: String(e.detail.value ?? '') })
}
function changeCategory(e: any): void {
  if (submitting.value) return
  const clientId = e.currentTarget.dataset.clientId as string | undefined
  if (!clientId) return
  const index = Number(e.detail.value)
  updateItem(clientId, { category: String(MATERIAL_CATEGORIES[index] || '') })
}
function removeItem(e: any): void {
  if (submitting.value) return
  const clientId = e.currentTarget.dataset.clientId as string | undefined
  if (!clientId) return
  const item = uploadItems.value.find((it) => it.clientId === clientId)
  if (!item || item.status === 'success') return
  const removedIndex = uploadItems.value.findIndex((it) => it.clientId === clientId)
  uploadItems.value = uploadItems.value.filter((it) => it.clientId !== clientId)
  const sibling = uploadItems.value[removedIndex] || uploadItems.value[removedIndex - 1]
  expandedClientId.value = expandedClientId.value === clientId
    ? (sibling && sibling.clientId) || ''
    : expandedClientId.value
}

// 提交上传：逐个「上传文件 → 建资料记录」，失败项保留可重试。
async function submitUploads(): Promise<void> {
  if (submitting.value || !uploadItems.value.length) return

  const pending = uploadItems.value.filter((it) => it.status !== 'success')
  if (!pending.length) {
    uni.showToast({ title: '全部资料已上传', icon: 'none' })
    return
  }

  for (const item of pending) {
    const check = validateUploadItem(item) as ValidateResult
    if (!check.valid) {
      uni.showToast({ title: check.message || '请检查资料信息', icon: 'none' })
      expandedClientId.value = item.clientId
      return
    }
    if (!item.file) {
      uni.showToast({ title: '文件已失效，请重新选择', icon: 'none' })
      expandedClientId.value = item.clientId
      return
    }
  }

  submitting.value = true
  let okCount = 0
  let failCount = 0

  for (const item of pending) {
    if (!pageAlive) break
    item.status = 'uploading'
    item.errorMessage = ''
    try {
      if (!item.file) throw new Error('文件已失效，请重新选择')
      const uploaded = await uploadFile(item.file, item.originalName)
      await createMaterial({
        courseId,
        title: item.title,
        fileUrl: uploaded.url,
        fileSize: item.formattedSize
      })

      item.status = 'success'
      item.progress = 100
      okCount += 1
    } catch (error) {
      item.status = 'failed'
      item.errorMessage = error instanceof Error && error.message ? error.message : '上传失败'
      failCount += 1
    }
    if (pageAlive) {
      completedCount.value = uploadItems.value.filter((it) => it.status === 'success').length
    }
  }

  submitting.value = false
  if (!pageAlive) return

  if (failCount === 0) {
    uni.showToast({ title: `已上传 ${okCount} 份`, icon: 'success' })
  } else if (okCount === 0) {
    uni.showToast({ title: `${failCount} 份上传失败，可重试`, icon: 'none' })
  } else {
    uni.showToast({ title: `成功 ${okCount} 份，失败 ${failCount} 份`, icon: 'none' })
  }
}
</script>

<style scoped>
.upload-page { min-height: 100vh; background: var(--cs-page-bg); color: var(--cs-label); }
.upload-content { padding: 28rpx; }
.has-submit-dock { padding-bottom: calc(160rpx + env(safe-area-inset-bottom)); }
.course-summary, .selection-panel, .empty-panel { margin-bottom: 22rpx; padding: 30rpx; border: 1rpx solid var(--cs-border-card); border-radius: 24rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-card); }
.eyebrow, .section-caption, .file-meta, .state-copy { color: var(--cs-label-2); font-size: 24rpx; }
.summary-head { display: flex; align-items: center; justify-content: space-between; }
.board-tag { padding: 6rpx 18rpx; border-radius: 999rpx; background: var(--cs-fill); color: var(--cs-accent-text); font-size: 22rpx; font-weight: 600; }
.course-name { display: block; margin-top: 10rpx; font-family: "Songti SC", "STSong", serif; font-size: 38rpx; font-weight: 700; color: var(--cs-brand-text); }

.section-heading, .choice-row, .item-summary, .submit-dock { display: flex; align-items: center; }
.section-heading { justify-content: space-between; margin-bottom: 20rpx; }
.list-heading { margin: 32rpx 0 18rpx; }
.choice-row { gap: 18rpx; }
.choice-button { min-height: 92rpx; flex: 1; font-size: 28rpx; font-weight: 600; border-radius: 24rpx; transition: all 0.2s cubic-bezier(0.2, 0.8, 0.2, 1); }
.choice-button:active { transform: scale(0.985); }
.choice-button.cs-action-primary { background: var(--cs-brand-fill-gradient); color: var(--cs-on-brand); box-shadow: var(--cs-shadow-brand); border: 0; }
.choice-button.cs-action-secondary { background: var(--cs-surface); color: var(--cs-brand-text); border: 1rpx solid var(--cs-border); box-shadow: var(--cs-shadow-xs); }

.state-panel { min-height: 70vh; display: flex; padding: 64rpx 32rpx; flex-direction: column; align-items: center; justify-content: center; }
.state-mark { color: var(--cs-danger); font-size: 64rpx; }
.state-title, .empty-title { color: var(--cs-label); font-family: "Songti SC", "STSong", serif; font-size: 34rpx; font-weight: 700; line-height: 1.4; }
.state-copy, .empty-copy { display: block; margin-top: 14rpx; line-height: 1.6; }

.skeleton-title { width: 46%; height: 44rpx; border-radius: 20rpx; }
.skeleton-line { width: 72%; height: 24rpx; margin-top: 18rpx; border-radius: 20rpx; }
.skeleton-card { width: 100%; height: 180rpx; margin-top: 28rpx; border-radius: 24rpx; }

.upload-item { margin-bottom: 18rpx; overflow: hidden; border: 1rpx solid var(--cs-border-card); border-radius: 24rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-card); transition: all 0.2s ease; }
.is-expanded { border-left: 8rpx solid var(--cs-brand-text); }
.is-success { border-left: 8rpx solid var(--cs-ok); }
.is-failed { border-left: 8rpx solid var(--cs-danger); }

.item-summary { min-height: 136rpx; padding: 24rpx; }
.file-summary { min-width: 0; margin-left: 20rpx; flex: 1; }
.file-name { display: block; overflow: hidden; color: var(--cs-label); font-size: 28rpx; font-weight: 700; text-overflow: ellipsis; white-space: nowrap; }
.file-meta, .status-text { display: block; margin-top: 6rpx; color: var(--cs-label-2); font-size: 22rpx; }
.success-text { color: var(--cs-ok); font-weight: 600; }
.failure-text { color: var(--cs-danger); font-weight: 600; }
.format-hint { display: block; margin-top: 16rpx; color: var(--cs-label-2); font-size: 22rpx; line-height: 1.6; }
.index-hint { color: var(--cs-accent); font-weight: 500; }
.summary-actions { display: flex; min-width: 80rpx; margin-left: 12rpx; flex-direction: column; align-items: flex-end; }
.expand-mark { color: var(--cs-brand-text); font-size: 34rpx; font-weight: 700; }
.remove-button { display: flex; min-height: 60rpx; margin-top: 6rpx; align-items: center; color: var(--cs-danger); font-size: 22rpx; font-weight: 600; background: transparent; }

.metadata-form { padding: 26rpx; border-top: 1rpx solid var(--cs-border-subtle); background: var(--cs-fill); }
.field-group { margin-bottom: 22rpx; }
.field-group:last-child { margin-bottom: 0; }
.field-label { display: block; margin-bottom: 10rpx; color: var(--cs-label-2); font-size: 24rpx; font-weight: 600; }
.field-control { width: 100%; min-height: 88rpx; padding: 0 24rpx; color: var(--cs-label); font-size: 28rpx; line-height: 88rpx; border-radius: 20rpx; box-sizing: border-box; }
.picker-control { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.intro-control { min-height: 156rpx; padding-top: 20rpx; line-height: 1.55; }

.submit-dock { position: fixed; right: 0; bottom: 0; left: 0; z-index: 20; min-height: 124rpx; padding: 18rpx 32rpx calc(18rpx + env(safe-area-inset-bottom)); justify-content: space-between; border-top: 1rpx solid var(--cs-border-subtle); background: rgba(255, 255, 255, 0.95); backdrop-filter: blur(12rpx); box-shadow: 0 -8rpx 36rpx rgba(0, 0, 0, 0.08); box-sizing: border-box; }
.dock-copy { color: var(--cs-label-2); font-size: 26rpx; }
.dock-count { color: var(--cs-label); font-weight: 700; }
.dock-completed { color: var(--cs-ok); font-weight: 600; }
.submit-button { display: flex; width: 250rpx; min-height: 88rpx; align-items: center; justify-content: center; font-size: 28rpx; font-weight: 650; line-height: normal; background: var(--cs-brand-fill-gradient); color: var(--cs-on-brand); border-radius: 24rpx; box-shadow: var(--cs-shadow-brand); transition: all 0.2s cubic-bezier(0.2, 0.8, 0.2, 1); }
.submit-button:active { transform: scale(0.98); }
.submit-button[disabled], .choice-button[disabled] { opacity: .55; box-shadow: none; }
</style>
