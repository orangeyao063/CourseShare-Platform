<template>
  <view class="cs-page ai-page">
    <!-- 自定义导航：沿用全站 cs-nav 体系 -->
    <view class="cs-nav">
      <view class="cs-nav-bar">
        <view class="cs-nav-back" hover-class="cs-nav-back-hover" @click="goBack">
          <text class="ai-back-glyph">‹</text>
        </view>
        <text class="ai-nav-title">AI 助教</text>
        <view class="ai-nav-clear" hover-class="ai-nav-clear-hover" @click="clearConversation">
          <text class="ai-nav-clear-text">清空</text>
        </view>
        <view class="ai-nav-course" hover-class="cs-nav-back-hover" @click="switchCourse">
          <text class="ai-nav-course-name">{{ courseId ? (courseName || '已选课程') : '全部课程' }}</text>
          <text class="ai-nav-course-caret">▾</text>
        </view>
      </view>
    </view>

    <view class="ai-model-bar">
      <text>阿里云百炼</text>
      <text class="ai-model-settings" @click="openModelSettings">
        {{ modelConfig?.configured ? '管理 API Key' : '填写 API Key' }}
      </text>
    </view>

    <!-- 消息区：height:0 + flex:1 锁定滚动区域，内容增长只滚这里，不推输入栏 -->
    <scroll-view class="ai-stream" scroll-y :scroll-top="scrollTop">
      <view v-if="!messages.length" class="ai-empty">
        <text class="ai-empty-title">{{ courseName ? '问问这门课' : '问问课程资料' }}</text>
        <text class="ai-empty-sub">
          {{ courseName ? `回答只基于「${courseName}」的资料，并标出出处` : '不选课程则按全库检索；选一门课，回答会更准确' }}
        </text>
        <view class="ai-empty-photo" hover-class="ai-photo-hint-hover" @click="pickImage">
          <view class="cam-icon cam-icon-sm"><view class="cam-lens"></view></view>
          <text class="ai-empty-photo-text">有课件截图？直接拍给我看也可以</text>
        </view>
        <view class="ai-suggests">
          <view
            v-for="(item, index) in suggests"
            :key="index"
            class="ai-suggest"
            hover-class="ai-suggest-hover"
            @click="send(item)"
          >
            {{ item }}
          </view>
        </view>
      </view>

      <!-- 答题卡：题目是结构化数据，直接渲染成能点的组件，而不是让用户读一段文本 -->
      <view v-for="(msg, index) in messages" :id="'msg' + index" :key="index" class="ai-msg" :class="msg.role">
        <exercise-card
          v-if="msg.role === 'exercise'"
          :exercise="msg.exercise"
          @pick="pickOption"
          @submit-item="submitExerciseItem"
          @submit="submitExercise"
          @download="downloadDoc"
        />

        <view
          v-else-if="msg.role === 'docfile'"
          class="ai-doc-card"
          hover-class="ai-doc-card-hover"
          @click="downloadDoc(msg.doc)"
        >
          <view class="doc-icon">⬇</view>
          <view class="doc-copy">
            <view class="doc-name">{{ msg.doc.title }}</view>
            <view class="doc-meta">{{ msg.doc.count }} 道题 · 点击下载文档</view>
          </view>
        </view>

        <view
          v-else-if="msg.role === 'hint'"
          class="ai-photo-hint"
          hover-class="ai-photo-hint-hover"
          @click="pickImage"
        >
          <view class="cam-icon cam-icon-sm"><view class="cam-lens"></view></view>
          <text class="ai-photo-hint-text">{{ msg.text }}</text>
        </view>

        <view v-else class="ai-bubble" :class="msg.role">
          <view v-if="msg.thinking && !(msg.steps && msg.steps.length)" class="ai-thinking">
            <view class="ai-dot"></view>
            <text class="ai-thinking-text">{{ msg.thinkingText }}</text>
          </view>

          <!-- 工具执行过程：把 Agent 做了什么摊开给用户看 -->
          <tool-steps :steps="msg.steps" />

          <!-- AI 回答是 Markdown，渲染成富文本；用户消息保持纯文本 -->
          <view
            v-if="msg.text && msg.role === 'ai'"
            class="ai-text ai-md"
            v-html="renderAiMarkdown(msg.text)"
            @click="onMarkdownClick($event, msg)"
          ></view>
          <text v-else-if="msg.text" class="ai-text">{{ msg.text }}</text>

          <!-- 出处：从回答里抽出来的引用，单独成行，便于一眼确认"它从哪知道的" -->
          <view v-if="msg.sources && msg.sources.length" class="ai-sources">
            <text class="ai-sources-label">依据</text>
            <text v-for="(src, si) in msg.sources" :key="si" class="ai-source">{{ src }}</text>
          </view>

          <!-- 下载 Word：前端直接渲染显眼按钮，不依赖模型写链接 -->
          <view
            v-if="msg.role === 'ai' && msg.downloadable && !msg.thinking"
            class="ai-docx-cta"
            hover-class="ai-docx-cta-hover"
            @click="downloadAnswer(msg)"
          >
            <text class="ai-docx-cta-icon">⬇</text>
            <text class="ai-docx-cta-text">下载 Word 文档</text>
          </view>

          <!-- 朗读回答 -->
          <view
            v-if="msg.role === 'ai' && msg.text && !msg.thinking && ttsSupported"
            class="ai-msg-actions"
          >
            <text class="ai-tts" @click="toggleSpeak(index, msg.text)">
              {{ speakingIndex === index ? '停止朗读' : '朗读' }}
            </text>
          </view>

          <view v-if="msg.error" class="ai-error">
            <text class="ai-error-text">{{ msg.error }}</text>
            <text class="ai-retry" @click="retry(index)">重试</text>
          </view>
        </view>
      </view>

      <view class="ai-bottom-anchor"></view>
    </scroll-view>

    <!-- 清空确认：品牌风弹层，替代系统 showModal -->
    <view v-if="clearConfirmVisible" class="confirm-layer" @tap="clearConfirmVisible = false">
      <view class="confirm-card" @tap.stop>
        <view class="confirm-title">清空当前对话</view>
        <view class="confirm-desc">将清除本页聊天记录并开始新会话；题库与已生成的文档不受影响。</view>
        <view class="confirm-actions">
          <button class="confirm-btn confirm-cancel" @tap="clearConfirmVisible = false">取消</button>
          <button class="confirm-btn confirm-ok" @tap="doClearConversation">清空</button>
        </view>
      </view>
    </view>

    <!-- 课程选择浮层：就地切换课程，不离开 AI 页 -->
    <course-picker
      :visible="coursePickerVisible"
      :courses="courseList"
      :loading="courseListLoading"
      :course-id="courseId"
      @close="closeCoursePicker"
      @pick="pickCourse"
    />

    <!-- 待发图片预览 -->
    <view v-if="pendingImagePreview" class="ai-image-preview">
      <image :src="pendingImagePreview" class="ai-image-thumb" mode="aspectFill" />
      <view class="ai-image-info">
        <text class="ai-image-name">{{ pendingImageName }}</text>
        <text class="ai-image-hint">输入问题后发送，AI 会结合图片回答</text>
      </view>
      <view class="ai-image-remove" @click="clearPendingImage">×</view>
    </view>

    <text v-if="voiceBusy" class="ai-voice-status" aria-live="polite">正在处理语音…</text>

    <view v-if="modelSettingsVisible" class="ai-model-overlay" @click.self="closeModelSettings">
      <view class="ai-model-panel" role="dialog" aria-modal="true" aria-label="百炼 API Key">
        <view class="ai-model-heading">
          <text>百炼 API Key</text>
          <text class="ai-model-settings" @click="closeModelSettings">关闭</text>
        </view>
        <text class="ai-model-help">
          {{ modelConfig?.configured ? '当前密钥：' + modelConfig.apiKeyMasked : '填写自己的百炼密钥后即可提问。' }}
        </text>
        <input v-model="modelKeyDraft" class="ai-model-input" :password="true"
          :disabled="modelSaving" :maxlength="1027" placeholder="输入百炼 API Key" />
        <text v-if="modelSettingsError" class="ai-model-error" role="alert">{{ modelSettingsError }}</text>
        <view class="ai-model-actions">
          <button v-if="modelConfig?.configured" class="ai-model-remove"
            :disabled="modelSaving" @click="updateModelConfig(true)">移除密钥</button>
          <button class="ai-model-save" :disabled="modelSaving || !modelKeyDraft.trim()" :loading="modelSaving"
            @click="updateModelConfig(false)">验证并保存</button>
        </view>
      </view>
    </view>

    <!-- 输入区 -->
    <composer
      v-model="draft"
      :sending="sending"
      :listening="listening"
      :voice-busy="voiceBusy"
      :has-image="!!pendingImage"
      :asr-supported="asrSupported"
      @send="send()"
      @stop="stop()"
      @pick-image="pickImage"
      @toggle-voice="toggleVoiceInput"
    />
  </view>
</template>

<script setup lang="ts">
import { ref, nextTick, computed, onMounted, watch } from 'vue'
import { onLoad, onUnload, onHide } from '@dcloudio/uni-app'
import { renderAiMarkdown } from '@/utils/safeMarkdown'
import { useUser, whenReady } from '@/store/user'
import { isTtsSupported, isRecordingSupported, speak, stopSpeaking, startVoiceRecording, type VoiceRecording } from '@/utils/speech'
import { applyToolProgress, settleRunningSteps } from '@/utils/toolSteps'
import { streamChat, streamVisionChat, transcribeAudio, generateExercises, downloadExerciseDoc, downloadDocx, submitExerciseAttempts, type AttemptItem } from '@/api/ai'
import { getBailianModelConfig, saveBailianModelConfig, removeBailianModelConfig, type BailianModelConfig } from '@/api/ai'
import { listCourses } from '@/api'
import { getToken } from '@/api/request'

interface ChatMessage {
  role: 'user' | 'ai' | 'exercise' | 'docfile' | 'hint'
  text?: string
  sources?: string[]
  steps?: any[]
  thinking?: boolean
  thinkingText?: string
  error?: string
  downloadable?: boolean
  exercise?: any
  doc?: any
}

interface CourseOption {
  id: string
  name: string
}

interface ExerciseItem {
  id: string
  stem: string
  type: string
  typeName?: string
  options?: string[]
  answerIndex?: number
  answerIndexes?: number[]
  explanation?: string
  _picked?: number
  _pickedIndexes?: number[]
  _correct?: boolean
  _submitting?: boolean
  _submissionId?: string
}

interface ExerciseSet {
  id: string
  title?: string
  options?: string
  exercises: ExerciseItem[]
  _general?: boolean
  _submitting?: boolean
  _submissionId?: string
  _submitted?: boolean
}

interface AttemptFeedback {
  exerciseId: string
  correct: boolean
  answerIndexes?: number[]
}

interface AttemptResult {
  total: number
  correctCount: number
  feedback: AttemptFeedback[]
}

const userState = useUser()
const account = computed(() => String((userState.user as { openid?: string } | null)?.openid || ''))
let historyOwner = ''
let pageActive = true
const messages = ref<ChatMessage[]>([])
const draft = ref('')
const sending = ref(false)
const courseId = ref('')
const courseName = ref('')
const conversationId = ref('')
const scrollTop = ref(0)
const courseList = ref<CourseOption[]>([])
const coursePickerVisible = ref(false)
const courseListLoading = ref(false)
const pendingImage = ref<File | null>(null)
const pendingImageName = ref('')
const pendingImagePreview = ref('')
const retryImages = new WeakMap<ChatMessage, File>()
const clearConfirmVisible = ref(false)
const exerciseLoading = ref(false)
const modelConfig = ref<BailianModelConfig | null>(null)
const modelSettingsVisible = ref(false)
const modelKeyDraft = ref('')
const modelSaving = ref(false)
const modelSettingsError = ref('')
let modelConfigRevision = 0
/** 正在朗读的消息下标；-1 表示没有在朗读 */
const speakingIndex = ref(-1)
const listening = ref(false)
const voiceBusy = ref(false)
const ttsSupported = isTtsSupported()
const asrSupported = isRecordingSupported()
let voiceController: AbortController | null = null
let voiceRecording: VoiceRecording | null = null

/** 出题指令：用户消息本身就是出题意图时，不走问答流，直接生成题目（渲染成答题卡） */
const EXERCISE_INTENT = /(出|来|做|生成|给我|想要)[^。？！.??]{0,12}(练习题|题目|题|测验)|考考我|测一测/
let controller: AbortController | null = null
let conversationRevision = 0

/** 出处提取：把「（第 3 章 · 栈与队列）」「(P12)」这类引用挑出来单独展示 */
const SOURCE_PATTERN = /[（(]([^（）()]{0,30}?(?:第\s*\d+\s*[章节页]|P\s*\d+|页码)[^（）()]{0,20})[)）]/g

const suggests = computed(() => {
  if (courseName.value) {
    return [`${courseName.value} 主要讲什么`, '这门课最难的知识点是什么', '帮我梳理一下重点章节']
  }
  return ['帮我总结课程资料的重点', '有哪些课程资料可以提问', '帮我梳理一下知识框架']
})

onLoad(async (options: any) => {
  await whenReady()
  if (!pageActive) return
  historyOwner = account.value
  if (!getToken() || !historyOwner) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    setTimeout(() => {
      if (pageActive) uni.navigateTo({ url: '/pages/welcome/welcome' })
    }, 800)
    return
  }
  const preset = options && options.preset ? decodeURIComponent(options.preset) : ''
  if (options && options.courseId) {
    // 从课程页进入：显式带了课程参数
    courseId.value = options.courseId
    courseName.value = options.courseName ? decodeURIComponent(options.courseName) : ''
    saveLastScope()
  } else {
    // 从首页进入：恢复上次聊的课程范围，让对话接着上次的进行
    try {
      const raw = uni.getStorageSync(scopeKey())
      const last = typeof raw === 'string' ? JSON.parse(raw) : raw
      if (last && last.courseId) {
        courseId.value = last.courseId
        courseName.value = last.courseName || ''
      }
    } catch (e) {}
  }
  resolveCourseName()
  restoreHistory()
  await refreshModelConfig()
  // 从「我的」页薄弱知识点跳进来：自动把出题指令发出去，省得用户再打一遍
  if (preset) {
    nextTick(() => {
      setTimeout(() => {
        if (!pageActive || !requireModelConfig()) return
        messages.value.push({ role: 'user', text: preset, sources: [] })
        nextTick(() => {
          scrollToBottom()
          makeExercises(preset, false)
        })
      }, 80)
    })
  }
})

onUnload(() => {
  pageActive = false
  invalidatePendingConversation()
  // 离开页面必须停掉语音，否则朗读会在别的页面继续响
  stopSpeaking()
  speakingIndex.value = -1
  clearPendingImage()
  modelKeyDraft.value = ''
  saveHistory()
})

// #ifdef H5
// uni-h5 的内层 textarea 默认文字顶部对齐；uni 编译会把标签选择器改写成 uni-textarea，
// 样式表打不中真正的 <textarea>，所以挂载后直接给内联样式（内联不受改写影响）。
// 高度必须自己算：uni 的 auto-height 只撑外层 wrapper，内层 textarea 一旦写死高度，
// 多行内容就会被裁掉（看起来 wrapper 长高了，实际可编辑区还是 42px）。
const TA_MIN_H = 42
const TA_MAX_H = 110

function autosize(): void {
  // host 必须保持 auto，否则之前写死的 42px 会把多行文字裁掉
  const host = document.querySelector('.ai-textarea') as HTMLElement | null
  if (host) host.style.height = 'auto'
  const inner = document.querySelector('.ai-textarea textarea') as HTMLTextAreaElement | null
  if (!inner) return
  // 先回到最小高度再读 scrollHeight，否则删字后高度不会回缩
  inner.style.height = TA_MIN_H + 'px'
  const height = Math.min(Math.max(inner.scrollHeight, TA_MIN_H), TA_MAX_H)
  inner.style.height = height + 'px'
  const wrap = inner.parentElement
  if (wrap && wrap.classList.contains('uni-textarea-wrapper')) {
    wrap.style.height = height + 'px'
  }
}

onMounted(() => {
  nextTick(() => {
    const inner = document.querySelector('.ai-textarea textarea') as HTMLTextAreaElement | null
    if (inner) {
      inner.style.height = TA_MIN_H + 'px'
      inner.style.padding = '9px 0'
      inner.style.boxSizing = 'border-box'
      inner.style.lineHeight = '1.6'
      inner.style.overflowY = 'auto'
    }
    autosize()
  })
})

/** 清空时直接钉回最小高度，不依赖 textarea 的 DOM value 是否已经更新 */
function resetInputHeight(): void {
  const inner = document.querySelector('.ai-textarea textarea') as HTMLTextAreaElement | null
  if (!inner) return
  inner.style.height = TA_MIN_H + 'px'
  const wrap = (inner.closest('.uni-textarea-wrapper') || inner.parentElement) as HTMLElement | null
  if (wrap) wrap.style.height = TA_MIN_H + 'px'
  const host = document.querySelector('.ai-textarea') as HTMLElement | null
  // host 不钉死，交给 CSS 的 height:auto，否则多行文字会被裁
  if (host) host.style.height = 'auto'
}

// 输入值现在要经过 composer 的 prop 再渲染一帧；清空时直接重置，
// 非空时再等一个宏任务量 scrollHeight，避免读到旧高度。
watch(draft, (value) => {
  nextTick(() => {
    if (!value) {
      resetInputHeight()
      return
    }
    setTimeout(autosize, 0)
  })
})
// #endif

onHide(() => {
  stopSpeaking()
  speakingIndex.value = -1
  cancelVoiceInput()
  saveHistory()
})

/* ───────────── 会话本地持久化：按课程维度保存，重进接着上次聊 ───────────── */
function historyKey() {
  return 'ai_chat_history_v2_' + JSON.stringify([historyOwner, courseId.value])
}

function scopeKey() {
  return 'ai_chat_last_scope_v2_' + historyOwner
}

function hasHistoryOwner() {
  return !!historyOwner && account.value === historyOwner
}

watch(account, () => {
  if (historyOwner && !hasHistoryOwner()) {
    invalidatePendingConversation()
    draft.value = ''
    clearPendingImage()
    modelConfig.value = null
    modelKeyDraft.value = ''
    modelSettingsVisible.value = false
    historyOwner = ''
    conversationId.value = ''
    messages.value = []
  }
}, { flush: 'sync' })

function isCurrentConversation(revision: number) {
  return pageActive && hasHistoryOwner() && revision === conversationRevision
}

async function refreshModelConfig(): Promise<void> {
  if (!hasHistoryOwner()) return
  const owner = historyOwner
  const revision = modelConfigRevision
  try {
    const config = await getBailianModelConfig()
    if (pageActive && hasHistoryOwner() && historyOwner === owner && revision === modelConfigRevision
      && !modelSaving.value) {
      modelConfig.value = config
    }
  } catch (error) {
    if (pageActive && historyOwner === owner && modelSettingsVisible.value) {
      modelSettingsError.value = error instanceof Error ? error.message : '无法加载模型设置'
    }
  }
}

function openModelSettings(): void {
  if (!hasHistoryOwner()) return
  modelSettingsError.value = ''
  modelSettingsVisible.value = true
  void refreshModelConfig()
}

function closeModelSettings(): void {
  if (modelSaving.value) return
  modelSettingsVisible.value = false
  modelKeyDraft.value = ''
}

function requireModelConfig(): boolean {
  if (!hasHistoryOwner()) return false
  if (modelConfig.value?.configured) return true
  openModelSettings()
  return false
}

async function updateModelConfig(remove: boolean): Promise<void> {
  if (!hasHistoryOwner() || modelSaving.value) return
  const owner = historyOwner
  modelConfigRevision += 1
  modelSaving.value = true
  modelSettingsError.value = ''
  try {
    const result = remove ? await removeBailianModelConfig() : await saveBailianModelConfig(modelKeyDraft.value.trim())
    if (pageActive && hasHistoryOwner() && historyOwner === owner) {
      modelConfig.value = result
      modelKeyDraft.value = ''
      modelSettingsVisible.value = false
    }
  } catch (error) {
    if (pageActive && historyOwner === owner) {
      modelSettingsError.value = error instanceof Error ? error.message : '模型设置暂时不可用'
    }
  } finally {
    modelSaving.value = false
  }
}

function invalidatePendingConversation() {
  conversationRevision += 1
  cancelVoiceInput()
  controller?.abort()
  controller = null
  sending.value = false
  exerciseLoading.value = false
}

/** 记住上次会话的课程范围：从首页进入（无参数）时据此恢复 */
function saveLastScope() {
  if (!hasHistoryOwner()) return
  try {
    uni.setStorageSync(scopeKey(), JSON.stringify({ courseId: courseId.value, courseName: courseName.value }))
  } catch (e) {}
}

function saveHistory() {
  if (!hasHistoryOwner()) return
  try {
    const msgs = messages.value
      .filter((m: ChatMessage) => !m.thinking && m.role !== 'hint')
      .slice(-50)
      .map((m) => m.exercise ? {
        ...m,
        exercise: {
          ...m.exercise,
          _submitting: false,
          exercises: m.exercise.exercises.map((ex: ExerciseItem) => ({ ...ex, _submitting: false }))
        }
      } : m)
    uni.setStorageSync(
      historyKey(),
      JSON.stringify({ conversationId: conversationId.value, messages: msgs, savedAt: Date.now() })
    )
  } catch (e) {
    // 存储失败不阻塞聊天（隐私模式/容量满）
  }
}

function restoreHistory() {
  if (!hasHistoryOwner()) return
  try {
    const raw = uni.getStorageSync(historyKey())
    if (!raw) return
    const data = typeof raw === 'string' ? JSON.parse(raw) : raw
    if (!data || !Array.isArray(data.messages)) return
    // 恢复时清理流式中断留下的空壳消息
    messages.value = data.messages.filter(
      (m: ChatMessage) => m.role === 'exercise' || m.role === 'docfile' || (m.text && m.text.trim()) || m.error
    )
    conversationId.value = data.conversationId || ''
    if (messages.value.length) {
      nextTick(() => scrollToBottom())
    }
  } catch (e) {
    // 记录损坏则视为无历史
  }
}

function clearConversation() {
  clearConfirmVisible.value = true
}

function doClearConversation() {
  clearConfirmVisible.value = false
  invalidatePendingConversation()
  messages.value = []
  conversationId.value = ''
  if (hasHistoryOwner()) {
    try { uni.removeStorageSync(historyKey()) } catch (e) {}
  }
  uni.showToast({ title: '已开始新会话', icon: 'none' })
}

function goBack() {
  uni.navigateBack({ delta: 1 })
}

/**
 * 课程 ID 有值但名字缺失时（旧缓存 / 外部跳转只带 id），从课程目录补一次名字，
 * 避免 chip 误显示成「全部课程」——那样用户以为没限定范围，实际回答只基于某门课。
 */
function resolveCourseName() {
  if (!courseId.value || courseName.value) return
  listCourses(0, 100)
    .then((list) => {
      const found = (Array.isArray(list) ? list : []).find((c) => c.id === courseId.value)
      if (found && found.name) {
        courseName.value = found.name
        saveLastScope()
      }
    })
    .catch(() => {})
}

function switchCourse() {
  coursePickerVisible.value = true
  if (!courseList.value.length) {
    courseListLoading.value = true
    listCourses(0, 100)
      .then((list) => {
        courseList.value = (Array.isArray(list) ? list : []).map((c) => ({ id: c.id, name: c.name || '未命名课程' }))
      })
      .catch(() => uni.showToast({ title: '课程目录读取失败', icon: 'none' }))
      .finally(() => { courseListLoading.value = false })
  }
}

function closeCoursePicker() { coursePickerVisible.value = false }

function pickCourse(id: string, name: string): void {
  if (courseId.value === id) { coursePickerVisible.value = false; return }
  // 当前范围的对话先归档，再载入新范围的历史（每个课程一份对话）
  saveHistory()
  invalidatePendingConversation()
  courseId.value = id
  courseName.value = id ? name : ''
  saveLastScope()
  messages.value = []
  conversationId.value = ''
  coursePickerVisible.value = false
  restoreHistory()
  uni.showToast({ title: id ? '已切换：' + name : '已切换为全部课程', icon: 'none' })
}

function extractSources(text?: string): string[] {
  if (!text) return []
  const found = []
  const seen = new Set()
  let match
  SOURCE_PATTERN.lastIndex = 0
  while ((match = SOURCE_PATTERN.exec(text)) !== null) {
    const value = match[1].trim()
    // 「（如「第5章…」）」这类示例不是真实出处，别当依据展示
    if (/^(如|例如|比如|譬如)/.test(value)) continue
    if (value && !seen.has(value)) {
      seen.add(value)
      found.push(value)
    }
  }
  return found.slice(0, 4)
}

/**
 * 流式跟随滚动：scroll-top 同值不会重新定位，用「超过内容高度的大值交替」实现
 * 每次都滚到底；120ms 节流，流式高频触发时不会抖动。
 */
let scrollTimer: ReturnType<typeof setTimeout> | null = null
function scrollToBottom() {
  if (scrollTimer) return
  scrollTimer = setTimeout(() => {
    scrollTimer = null
    // 不带动画的小步跟随：内容涨一点钉一次底，避免动画互相打断的上下蹦跳
    scrollTop.value = scrollTop.value >= 999999 ? 999998 : 999999
  }, 80)
}

async function send(preset?: string, retryImage?: File): Promise<void> {
  const imageFile = retryImage || pendingImage.value
  const hasImage = !!imageFile
  const question = (preset || draft.value || '').trim()
  if (!hasHistoryOwner() || (!question && !hasImage) || sending.value) return
  if (!requireModelConfig()) return
  const revision = conversationRevision
  // 发新消息时收起语音：朗读与录音都不该跨轮次继续
  stopSpeaking()
  speakingIndex.value = -1
  cancelVoiceInput()
  const effectiveQuestion = question || '请看看这张图片，讲解里面的内容'

  // 简答题不走出题卡：直接走问答流，让模型用 Markdown 列题目 + 参考答案
  const wantsShortAnswer = /简答|问答|主观题/.test(question)
  // Word 下载：显式要 Word/文档时给；PDF 明确不支持，不显示
  const wantsWord = /word|docx/i.test(question)
    || (/(生成|导出|整理|输出|给我)/.test(question) && /(文档|文件)/.test(question) && !/pdf/i.test(question))
  const offerDownload = wantsShortAnswer || wantsWord
  // 出题指令：直接生成题目并渲染答题卡，不进问答流（避免 AI 工具再出一份重复的题）
  if (!hasImage && !wantsShortAnswer && EXERCISE_INTENT.test(question)) {
    draft.value = ''
    messages.value.push({ role: 'user', text: question, sources: [] })
    await nextTick()
    if (!isCurrentConversation(revision)) return
    scrollToBottom()
    // 指令里提到文档（如「生成…题目文档」）：生成后自动下载；否则按常规出题卡处理
    makeExercises(question, /文档|文件|pdf|word|docx/i.test(question))
    return
  }

  draft.value = ''
  sending.value = true
  messages.value.push({ role: 'user', text: (hasImage ? '📷 ' : '') + effectiveQuestion, sources: [] })
  if (!retryImage) clearPendingImage()

  const aiMessage: ChatMessage = {
    role: 'ai',
    text: '',
    thinking: true,
    thinkingText: hasImage ? '正在阅读图片…' : '正在检索这门课的资料…',
    sources: [],
    steps: [],
    error: '',
    downloadable: offerDownload
  }
  messages.value.push(aiMessage)
  const aiIndex = messages.value.length - 1
  await nextTick()
  if (!isCurrentConversation(revision)) return
  scrollToBottom()

  controller = typeof AbortController !== 'undefined' ? new AbortController() : null

  try {
    const streamOptions = {
      question: effectiveQuestion,
      courseId: courseId.value,
      conversationId: conversationId.value,
      signal: controller ? controller.signal : undefined,
      onFrame: (frame: any) => {
        if (!isCurrentConversation(revision)) return
        const msg = messages.value[aiIndex]
        if (!msg) return

        if (frame.event === 'meta') {
          if (frame.data && frame.data.conversationId) {
            conversationId.value = frame.data.conversationId
            saveHistory()
          }
          return
        }

        if (frame.event === 'error') {
          msg.error = (frame.data && frame.data.message) || '回答中断了'
          msg.thinking = false
          return
        }

        // 工具执行状态：检索、出题、记忆等，让人看得见 Agent 做了什么
        if (frame.event === 'block' && frame.data) {
          applyToolProgress(msg as any, frame.data)
          return
        }

        if (frame.event !== 'message' || !frame.data) return

        const { type, delta } = frame.data
        if (type === 'answer' && delta) {
          // 第一个字到了就收起"检索中"，让状态和内容对应得上
          if (msg.thinking) {
            msg.thinking = false
            msg.thinkingText = ''
          }
          msg.text = (msg.text || '') + delta
          scrollToBottom()
        } else if (type === 'reasoning') {
          // 思考链默认不下发，这里只防御性处理，不渲染内容
        }
      }
    }
    if (imageFile) {
      await streamVisionChat({ image: imageFile, ...streamOptions })
    } else {
      await streamChat(streamOptions)
    }
    if (!isCurrentConversation(revision)) return
    maybeShowPhotoHint(hasImage)

    const msg = messages.value[aiIndex]
    if (msg) {
      msg.thinking = false
      settleRunningSteps(msg as any)
      // 出题工具的产物标记（[[FILE:{...}]]）只会出现在末尾，直接截掉，不露给用户
      msg.text = (msg.text || '').split('[[FILE:')[0].trim()
      msg.sources = extractSources(msg.text)
      if (!msg.text && !msg.error) {
        msg.error = '没有拿到回答，请再试一次'
      }
      scrollToBottom()
    }
    // 清理完再存：否则历史里会留下 [[FILE:...]] 标记
    saveHistory()
  } catch (error) {
    if (!isCurrentConversation(revision)) return
    const msg = messages.value[aiIndex]
    if (msg) {
      msg.thinking = false
      // 中断时把没跑完的工具步骤收尾，避免历史里一直转圈
      settleRunningSteps(msg as any)
      // 用户主动停止不算错误，不弹提示
      if (error instanceof Error && error.name === 'AbortError') {
        msg.error = msg.text ? '' : '已停止'
      } else {
        msg.error = error instanceof Error && error.message ? error.message : '请求失败，请稍后再试'
      }
    }
  } finally {
    if (isCurrentConversation(revision)) {
      const msg = messages.value[aiIndex]
      if (msg?.error && imageFile) retryImages.set(msg, imageFile)
      sending.value = false
      controller = null
    }
  }
}

function stop() {
  controller?.abort()
}

/* ---------------- 拍照提示：不定期提醒可用 ---------------- */
const PHOTO_HINTS = [
  '课件截图也能直接问我',
  '拍下看不懂的课件，我来讲解',
  '有图更省事——点这里发给我',
]
let answeredRounds = 0
let photoHintCursor = 0

function maybeShowPhotoHint(usedImage: boolean): void {
  // 刚用过图片就别再提示了；每 4 次回答提示一次，避免打扰
  if (usedImage) return
  answeredRounds += 1
  if (answeredRounds % 4 !== 0) return
  const last = messages.value[messages.value.length - 1]
  if (last && last.role === 'hint') return
  messages.value.push({ role: 'hint', text: PHOTO_HINTS[photoHintCursor % PHOTO_HINTS.length] })
  photoHintCursor += 1
  scrollToBottom()
}

/* ---------------- 拍照问课件：选图 ---------------- */
function pickImage(): void {
  if (!requireModelConfig()) return
  if (typeof document === 'undefined') {
    uni.showToast({ title: '拍照问课件暂只支持网页版', icon: 'none' })
    return
  }
  if (window.matchMedia('(pointer: coarse)').matches) {
    uni.showActionSheet({
      itemList: ['拍照', '从相册选择'],
      success: ({ tapIndex }) => openImagePicker(tapIndex === 0)
    })
    return
  }
  openImagePicker(false)
}

function openImagePicker(capture: boolean): void {
  const input = document.createElement('input')
  input.type = 'file'
  input.accept = 'image/*'
  if (capture) input.setAttribute('capture', 'environment')
  input.onchange = (event: Event) => {
    const target = event.target as HTMLInputElement
    const file = target.files && target.files[0]
    if (file) setPendingImage(file)
  }
  input.click()
}

function setPendingImage(file: File): void {
  if (file.size > 10 * 1024 * 1024) {
    uni.showToast({ title: '图片不能超过 10MB', icon: 'none' })
    return
  }
  clearPendingImage()
  pendingImage.value = file
  pendingImageName.value = file.name || '图片'
  pendingImagePreview.value = URL.createObjectURL(file)
}

function clearPendingImage() {
  if (pendingImagePreview.value) URL.revokeObjectURL(pendingImagePreview.value)
  pendingImage.value = null
  pendingImageName.value = ''
  pendingImagePreview.value = ''
}

/* ---------------- 出题（用户发出出题指令时触发） ---------------- */

/**
 * 以用户的出题指令原文作为出题范围。
 * 从指令里解析题量与题型（如「出5道判断题」→ 5 道 judge），解析不到用默认值。
 * 没用课程资料时后端会标 source=model_knowledge，这里如实显示，不假装是课件内容。
 */
async function makeExercises(instruction?: string, wantDoc = false): Promise<void> {
  if (exerciseLoading.value || !requireModelConfig()) return
  const revision = conversationRevision
  const topic = (instruction || courseName.value || '').trim()
  if (!topic) return

  const countMatch = topic.match(/(\d+)\s*道/)
  const count = countMatch ? Math.min(parseInt(countMatch[1], 10) || 5, 10) : 5
  const types = /多选/.test(topic)
    ? ['multi']
    : /判断/.test(topic)
      ? ['judge']
      : /单选/.test(topic)
        ? ['single']
        : ['single', 'judge']

  exerciseLoading.value = true
  const pendingIdx = messages.value.length
  messages.value.push({
    role: 'ai', text: '', thinking: true, thinkingText: '正在出题，检索资料后生成，需要一点时间…', sources: [], error: ''
  })
  await nextTick()
  if (!isCurrentConversation(revision)) return
  scrollToBottom()
  try {
    const detail = (await generateExercises({ topic, count, types, courseId: courseId.value })) as ExerciseSet
    if (!isCurrentConversation(revision)) return
    if (!detail || !detail.exercises || !detail.exercises.length) {
      throw new Error('没出到题，换个说法再试一次')
    }
    detail.exercises = detail.exercises.map((ex: ExerciseItem) => ({ ...ex, _picked: undefined }))
    detail._general = readSource(detail.options) === 'model_knowledge'
    const message: ChatMessage = wantDoc
      ? { role: 'docfile', doc: { id: detail.id, title: detail.title || topic, count: detail.exercises.length } }
      : { role: 'exercise', exercise: detail }
    messages.value.splice(pendingIdx, 1, message)
    saveHistory()
    await nextTick()
    if (!isCurrentConversation(revision)) return
    scrollToBottom()
    if (wantDoc) downloadDoc(detail)
  } catch (error) {
    if (!isCurrentConversation(revision)) return
    const msg = messages.value[pendingIdx]
    if (msg) {
      msg.thinking = false
      msg.error = error instanceof Error && error.message ? error.message : '出题失败'
    }
  } finally {
    if (isCurrentConversation(revision)) exerciseLoading.value = false
  }
}

/**
 * 从套卷的 options（JSON 字符串）里读来源。
 * 解析失败按"基于资料"处理——宁可少警示一次，也不要在正常流程里冒出假警告。
 */
function readSource(options?: string): string {
  if (!options) return ''
  try {
    const parsed = typeof options === 'string' ? JSON.parse(options) : options
    return (parsed && parsed.source) || ''
  } catch (e) {
    return ''
  }
}

/** 下载题目文档：AI 侧生成 Markdown（题目页 + 答案页），这里只负责触发浏览器下载 */
async function downloadDoc(exercise: ExerciseSet): Promise<void> {
  if (!exercise || !exercise.id) return
  try {
    uni.showLoading({ title: '生成文档…', mask: true })
    const filename = await downloadExerciseDoc(exercise.id, `${exercise.title || '练习题'}.md`)
    uni.hideLoading()
    uni.showToast({ title: '已下载 ' + filename, icon: 'none' })
  } catch (error) {
    uni.hideLoading()
    uni.showToast({ title: error instanceof Error && error.message ? error.message : '下载失败', icon: 'none' })
  }
}


function newSubmissionId(): string {
  return globalThis.crypto?.randomUUID?.()
    || Date.now().toString(36) + Math.random().toString(36).slice(2).padEnd(12, '0')
}

function attemptItem(ex: ExerciseItem): AttemptItem | undefined {
  if (ex.type === 'multi') {
    return ex._pickedIndexes?.length ? { exerciseId: ex.id, pickedIndexes: ex._pickedIndexes } : undefined
  }
  return ex._picked === undefined ? undefined : { exerciseId: ex.id, pickedIndex: ex._picked }
}

function applyAttemptFeedback(ex: ExerciseItem, feedback: AttemptFeedback): void {
  ex._correct = feedback.correct
  ex.answerIndexes = feedback.answerIndexes ?? ex.answerIndexes
}

async function submitExerciseItem(exercise: ExerciseSet, ex: ExerciseItem): Promise<void> {
  if (!hasHistoryOwner() || exercise._submissionId || exercise._submitted || ex._submitting || ex._correct !== undefined) return
  const item = attemptItem(ex)
  if (!item) return
  const revision = conversationRevision
  ex._submissionId ||= newSubmissionId()
  ex._submitting = true
  saveHistory()
  try {
    const result = await submitExerciseAttempts({
      setId: exercise.id,
      submissionId: ex._submissionId,
      items: [item]
    }) as AttemptResult
    if (!isCurrentConversation(revision)) return
    const feedback = result.feedback.find((entry) => entry.exerciseId === ex.id)
    if (!feedback) throw new Error('未收到本题的判分结果')
    applyAttemptFeedback(ex, feedback)
    saveHistory()
  } catch (error) {
    if (isCurrentConversation(revision)) {
      uni.showToast({ title: error instanceof Error && error.message ? error.message : '作答记录失败，请重试', icon: 'none' })
    }
  } finally {
    ex._submitting = false
  }
}

// 旧版已发出的整组作答用原提交编号重试，避免重复入库。
async function submitExercise(exercise: ExerciseSet): Promise<void> {
  if (!hasHistoryOwner() || !exercise._submissionId || exercise._submitting || exercise._submitted) return
  const revision = conversationRevision
  const items = exercise.exercises.map(attemptItem).filter((item): item is AttemptItem => item !== undefined)
  if (!items.length) return
  exercise._submitting = true
  saveHistory()
  try {
    const result = (await submitExerciseAttempts({
      setId: exercise.id,
      submissionId: exercise._submissionId,
      items
    })) as AttemptResult
    if (!isCurrentConversation(revision)) return
    const feedback = new Map(result.feedback.map((item) => [item.exerciseId, item]))
    for (const ex of exercise.exercises) {
      const item = feedback.get(ex.id)
      if (item) applyAttemptFeedback(ex, item)
    }
    exercise._submitted = true
    saveHistory()
    uni.showToast({ title: '已记录 · 答对 ' + result.correctCount + '/' + result.total, icon: 'none' })
  } catch (error) {
    if (isCurrentConversation(revision)) {
      uni.showToast({ title: error instanceof Error && error.message ? error.message : '提交失败', icon: 'none' })
    }
  } finally {
    exercise._submitting = false
  }
}

function pickOption(exercise: ExerciseSet, ex: ExerciseItem, index: number): void {
  if (!hasHistoryOwner() || exercise._submissionId || exercise._submitted || ex._submissionId || ex._correct !== undefined) return
  if (ex.type === 'multi') {
    const picked = ex._pickedIndexes ?? []
    ex._pickedIndexes = picked.includes(index) ? picked.filter((value) => value !== index) : [...picked, index]
    saveHistory()
  } else if (ex._picked === undefined) {
    ex._picked = index
    void submitExerciseItem(exercise, ex)
  }
}

/** 朗读 / 停止朗读一条 AI 回答 */
function toggleSpeak(index: number, text?: string): void {
  if (speakingIndex.value === index) {
    stopSpeaking()
    speakingIndex.value = -1
    return
  }
  speakingIndex.value = -1
  const started = speak(text || '', {
    onEnd: () => { speakingIndex.value = -1 },
    onError: () => {
      speakingIndex.value = -1
      uni.showToast({ title: '朗读失败，请重试', icon: 'none' })
    }
  })
  if (started) speakingIndex.value = index
  else uni.showToast({ title: '当前环境不支持朗读', icon: 'none' })
}

/** 摘要类回答没有题目正文时，回退到上一条含完整题目/答案的 AI 回答 */
function wordSource(msg: ChatMessage): string {
  const text = String((msg && msg.text) || '')
  const looksFull = /###\s*\d+\./.test(text) || text.includes('参考答案：')
  if (looksFull) return text
  const idx = messages.value.indexOf(msg)
  for (let i = idx - 1; i >= 0; i--) {
    const prev = messages.value[i]
    if (!prev || prev.role !== 'ai' || !prev.text) continue
    const prevText = String(prev.text)
    if (/###\s*\d+\./.test(prevText) || prevText.includes('参考答案：')) return prevText
  }
  return text
}

/** 点击正文里的「下载 Word」链接：触发真实下载，而不是跳路由 */
function onMarkdownClick(event: any, msg: ChatMessage): void {
  const target = event && event.target
  if (target && typeof target.closest === 'function' && target.closest('.ai-docx-link')) {
    downloadAnswer(msg)
  }
}

/** 下载一条 AI 回答为 Word（摘要回答会自动回退到上一条完整题目） */
async function downloadAnswer(msg: ChatMessage): Promise<void> {
  if (!msg || !msg.text) return
  const source = wordSource(msg)
  try {
    uni.showLoading({ title: '生成 Word…', mask: true })
    const filename = await downloadDocx(source, '课享回答')
    uni.hideLoading()
    uni.showToast({ title: '已下载 ' + filename, icon: 'none' })
  } catch (error) {
    uni.hideLoading()
    uni.showToast({ title: error instanceof Error && error.message ? error.message : 'Word 生成失败', icon: 'none' })
  }
}

function cancelVoiceInput(): void {
  voiceController?.abort()
  voiceController = null
  voiceRecording = null
  listening.value = false
  voiceBusy.value = false
}

async function toggleVoiceInput(): Promise<void> {
  if (voiceRecording) {
    voiceRecording.stop()
    return
  }
  if (!asrSupported || voiceController || sending.value || !requireModelConfig()) return

  const recordingController = new AbortController()
  voiceController = recordingController
  voiceBusy.value = true
  const signal = recordingController.signal
  try {
    const recording = await startVoiceRecording(signal)
    if (!signal.aborted) {
      voiceRecording = recording
      listening.value = true
      voiceBusy.value = false
    }
    const audio = await recording.audio
    if (signal.aborted) return
    voiceRecording = null
    listening.value = false
    voiceBusy.value = true
    const text = await transcribeAudio(audio, signal)
    if (!signal.aborted) {
      draft.value = draft.value.trim() ? draft.value.trimEnd() + ' ' + text : text
    }
  } catch (error) {
    if (!signal.aborted) {
      const message = error instanceof Error && error.name === 'NotAllowedError'
        ? '未授权麦克风，请在浏览器允许后重试'
        : error instanceof Error ? error.message : '语音识别失败，请重试'
      uni.showToast({ title: message, icon: 'none' })
    }
  } finally {
    if (voiceController === recordingController) cancelVoiceInput()
  }
}

function retry(index: number): void {
  if (sending.value) return
  // 找到这条 AI 回答对应的上一条用户提问，重发
  for (let i = index - 1; i >= 0; i--) {
    if (messages.value[i].role === 'user') {
      const previous = messages.value[i].text || ''
      const wasPhoto = previous.startsWith('📷 ')
      const question = wasPhoto ? previous.slice('📷 '.length) : previous
      const image = wasPhoto ? retryImages.get(messages.value[index]) : undefined
      if (wasPhoto && !image) {
        draft.value = question
        uni.showToast({ title: '请重新选择图片后发送', icon: 'none' })
        return
      }
      messages.value.splice(i, messages.value.length - i)
      send(question, image)
      return
    }
  }
}
</script>

<style>
.ai-model-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10rpx 32rpx;
  border-bottom: 1rpx solid var(--cs-border-subtle);
  color: var(--cs-label-2);
  font-size: 24rpx;
}
.ai-model-settings {
  color: var(--cs-brand-text);
  cursor: pointer;
}
.ai-model-overlay {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  justify-content: center;
  align-items: center;
  background: rgba(17, 32, 26, .42);
}
.ai-model-panel {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
  width: min(88vw, 440px);
  padding: 28rpx;
  box-sizing: border-box;
  border-radius: 22rpx;
  background: var(--cs-surface);
  color: var(--cs-label);
}
.ai-model-heading {
  display: flex;
  justify-content: space-between;
  font-weight: 600;
}
.ai-model-help,
.ai-model-error { font-size: 26rpx; }
.ai-model-help { color: var(--cs-label-2); }
.ai-model-error { color: var(--cs-danger); }
.ai-model-input {
  width: 100%;
  padding: 12rpx 16rpx;
  box-sizing: border-box;
  border: 1rpx solid var(--cs-border-card);
  border-radius: 12rpx;
  background: var(--cs-fill);
}
.ai-model-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12rpx;
}
.ai-model-actions button {
  margin: 0;
  padding: 0 20rpx;
  font-size: 26rpx;
}
.ai-model-save {
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand);
}

.ai-voice-status {
  padding: 0 32rpx 12rpx;
  color: var(--cs-label-2);
  font-size: 24rpx;
}

.ai-page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  padding: 0;
  box-sizing: border-box;
  background: var(--cs-page-bg);
}

/* 导航 */
.ai-nav-bar {
  display: flex;
  align-items: center;
}
.ai-back-glyph {
  font-size: 46rpx;
  line-height: 1;
  color: var(--cs-label);
  margin-top: -6rpx;
}
.ai-nav-title {
  font-size: 32rpx;
  font-weight: 700;
  color: var(--cs-label);
  margin-left: 8rpx;
  letter-spacing: 0.5rpx;
}
.ai-nav-clear {
  margin-left: auto;
  padding: 8rpx 18rpx;
  border-radius: 999rpx;
  border: 1rpx solid var(--cs-border-subtle);
  background: var(--cs-surface);
  transition: all var(--cs-transition-fast);
}
.ai-nav-clear-hover { background: var(--cs-fill); }
.ai-nav-clear-text { font-size: 23rpx; color: var(--cs-label-2); font-weight: 500; }
.ai-nav-course {
  margin-left: 14rpx;
  display: flex;
  align-items: center;
  max-width: 46%;
  padding: 8rpx 20rpx;
  border-radius: 999rpx;
  background: var(--cs-surface);
  border: 1rpx solid var(--cs-brand-line);
  box-shadow: var(--cs-shadow-xs);
  transition: all var(--cs-transition-fast);
}
.ai-nav-course:active { transform: scale(0.97); }
.ai-nav-course-name {
  font-size: 23rpx;
  font-weight: 600;
  color: var(--cs-brand-text);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.ai-nav-course-caret {
  font-size: 22rpx;
  color: var(--cs-accent);
  margin-left: 8rpx;
}

/* 消息区：height:0 + flex:1 把滚动区高度锁死，内容再长也只在这里滚 */
.ai-stream {
  flex: 1;
  height: 0;
  min-height: 0;
  padding: 24rpx 32rpx 16rpx;
  box-sizing: border-box;
}
.ai-bottom-anchor {
  height: 28rpx;
}

.ai-empty {
  padding: 60rpx 12rpx 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  animation: cs-slideUp .45s ease both;
}
.ai-empty-title {
  font-family: "Noto Serif SC", "Source Han Serif SC", "Songti SC", "STSong", serif;
  font-size: 46rpx;
  font-weight: 700;
  color: var(--cs-label);
  letter-spacing: 1.5rpx;
}
.ai-empty-sub {
  margin-top: 14rpx;
  font-size: 26rpx;
  color: var(--cs-label-2);
  line-height: 1.7;
}
.ai-suggests {
  margin-top: 44rpx;
  display: flex;
  flex-direction: column;
  gap: 18rpx;
  width: 100%;
}
.ai-suggest {
  padding: 26rpx 28rpx;
  background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card);
  border-radius: 22rpx;
  font-size: 28rpx;
  font-weight: 500;
  color: var(--cs-label);
  box-shadow: var(--cs-shadow-xs);
  transition: all var(--cs-transition-fast);
}
.ai-suggest-hover {
  background: var(--cs-fill);
  border-color: var(--cs-brand-line);
  transform: translateX(4rpx);
}

.ai-msg {
  display: flex;
  margin-bottom: 32rpx;
  animation: cs-slideUp .35s ease both;
}
.ai-msg.user {
  justify-content: flex-end;
}
.ai-msg.ai {
  justify-content: flex-start;
}

.ai-bubble {
  max-width: 88%;
  padding: 24rpx 28rpx;
  border-radius: 26rpx;
  box-sizing: border-box;
}
.ai-bubble.user {
  background: var(--cs-brand-fill-gradient, linear-gradient(135deg, #1C4D41 0%, #13352C 100%));
  border-bottom-right-radius: 8rpx;
  box-shadow: var(--cs-shadow-brand, 0 4px 14rpx rgba(23, 63, 53, 0.18));
}
.ai-bubble.ai {
  background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card);
  border-bottom-left-radius: 8rpx;
  box-shadow: var(--cs-shadow-sm, 0 2rpx 8rpx rgba(23, 63, 53, 0.05));
}
.ai-bubble.user .ai-text {
  color: #FFFFFF;
}
.ai-text {
  display: block;
  font-size: 29rpx;
  line-height: 1.75;
  color: var(--cs-label);
  white-space: pre-wrap;
  word-break: break-word;
}

/* Markdown 渲染（AI 气泡）：块级布局替代纯文本的 pre-wrap */
.ai-md { white-space: normal; }
.ai-md h1, .ai-md h2, .ai-md h3, .ai-md h4 {
  margin: 22rpx 0 12rpx;
  font-family: "Noto Serif SC", "Songti SC", serif;
  font-weight: 700;
  color: var(--cs-brand-text);
  line-height: 1.45;
}
.ai-md h1 { font-size: 34rpx; }
.ai-md h2 { font-size: 31rpx; }
.ai-md h3 { font-size: 29rpx; }
.ai-md p { margin: 10rpx 0; }
.ai-md ul, .ai-md ol { margin: 10rpx 0; padding-left: 36rpx; }
.ai-md li { margin: 8rpx 0; line-height: 1.65; }
.ai-md strong { font-weight: 700; color: var(--cs-brand-text); }
.ai-md code {
  padding: 3rpx 12rpx;
  border-radius: 8rpx;
  background: var(--cs-fill);
  color: var(--cs-brand-text);
  font-family: Consolas, Monaco, "Courier New", monospace;
  font-size: 26rpx;
}
.ai-md pre {
  margin: 16rpx 0;
  padding: 20rpx 22rpx;
  border-radius: 16rpx;
  background: #1E2923;
  color: #E2ECE5;
  border: 1rpx solid rgba(255, 255, 255, 0.08);
  box-shadow: inset 0 1px 3px rgba(0, 0, 0, 0.3);
  overflow-x: auto;
}
.ai-md pre code { padding: 0; background: transparent; color: inherit; font-size: 25rpx; }
.ai-md hr { margin: 20rpx 0; border: none; border-top: 1rpx solid var(--cs-border-subtle); }

.ai-md table { border-collapse: collapse; margin: 16rpx 0; width: 100%; border-radius: 12rpx; overflow: hidden; }
.ai-md th {
  background: var(--cs-fill);
  color: var(--cs-brand-text);
  font-weight: 700;
  border: 1rpx solid var(--cs-border);
  padding: 12rpx 16rpx;
  font-size: 25rpx;
}
.ai-md td { border: 1rpx solid var(--cs-border); padding: 10rpx 14rpx; font-size: 25rpx; }
.ai-md blockquote {
  margin: 14rpx 0;
  padding: 12rpx 22rpx;
  border-left: 6rpx solid var(--cs-brand-soft);
  background: var(--cs-fill);
  border-radius: 0 12rpx 12rpx 0;
  color: var(--cs-body);
}

/* 思考状态：灵动的科技微光 */
.ai-thinking {
  display: flex;
  align-items: center;
  gap: 14rpx;
  padding: 4rpx 0;
}
.ai-dot {
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  background: var(--cs-brand-soft);
  box-shadow: 0 0 10rpx var(--cs-brand-soft);
  animation: ai-pulse 1.1s ease-in-out infinite;
}
@keyframes ai-pulse {
  0%, 100% { opacity: 0.3; transform: scale(0.85); }
  50% { opacity: 1; transform: scale(1.2); }
}
.ai-thinking-text {
  font-size: 26rpx;
  color: var(--cs-brand-soft);
  font-weight: 500;
}

/* 出处 */
.ai-sources {
  margin-top: 20rpx;
  padding-top: 18rpx;
  border-top: 1rpx solid var(--cs-border-subtle);
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12rpx;
}
.ai-sources-label {
  font-size: 22rpx;
  font-weight: 600;
  color: var(--cs-label-2);
  margin-right: 4rpx;
}
.ai-source {
  font-size: 22rpx;
  font-weight: 500;
  color: var(--cs-brand-text);
  background: var(--cs-brand-wash);
  border: 1rpx solid var(--cs-brand-line);
  border-radius: 10rpx;
  padding: 4rpx 14rpx;
}
.ai-msg-actions {
  margin-top: 16rpx;
  display: flex;
  justify-content: flex-end;
}
.ai-tts {
  padding: 6rpx 14rpx;
  font-size: 22rpx;
  font-weight: 600;
  color: var(--cs-brand-text);
  background: var(--cs-fill);
  border-radius: 999rpx;
  transition: all var(--cs-transition-fast);
}
.ai-tts:active { background: var(--cs-brand-wash); }
.ai-download {
  margin-left: 18rpx;
  padding: 4rpx 10rpx;
  font-size: 22rpx;
  color: var(--cs-brand-text);
  text-decoration: underline;
}
.ai-docx-cta {
  display: inline-flex;
  margin-top: 20rpx;
  padding: 16rpx 28rpx;
  align-items: center;
  gap: 10rpx;
  border-radius: 18rpx;
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: #FFFFFF;
  box-shadow: var(--cs-shadow-brand);
  transition: transform var(--cs-transition-fast);
}
.ai-docx-cta:active {
  transform: scale(0.97);
}
.ai-docx-cta-hover {
  opacity: 0.9;
}
.ai-docx-cta-icon {
  font-size: 30rpx;
}
.ai-docx-cta-text {
  font-size: 26rpx;
  font-weight: 600;
  letter-spacing: 0.5rpx;
}
.ai-docx-link {
  color: var(--cs-brand-text);
  text-decoration: underline;
  cursor: pointer;
}

/* 错误 */
.ai-error {
  margin-top: 14rpx;
  display: flex;
  align-items: center;
  gap: 16rpx;
}
.ai-error-text {
  font-size: 24rpx;
  color: var(--cs-danger);
}
.ai-retry {
  font-size: 24rpx;
  color: var(--cs-brand-text);
  text-decoration: underline;
}

/* 清空确认弹层 */
.confirm-layer {
  position: fixed; z-index: 90; inset: 0;
  display: flex; align-items: center; justify-content: center;
  padding: 48rpx; background: var(--cs-scrim);
  backdrop-filter: blur(8px);
}
.confirm-card {
  width: 100%; max-width: 560rpx; padding: 40rpx 36rpx 32rpx;
  border-radius: 32rpx; background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-lg);
  animation: cs-slideUp .25s ease both;
}
.confirm-title {
  color: var(--cs-label);
  font-family: "Noto Serif SC", "Songti SC", serif;
  font-size: 34rpx; font-weight: 700; text-align: center;
}
.confirm-desc {
  margin-top: 16rpx; color: var(--cs-label-2);
  font-size: 26rpx; line-height: 1.7; text-align: center;
}
.confirm-actions { display: flex; gap: 20rpx; margin-top: 32rpx; }
.confirm-btn {
  flex: 1; height: 84rpx; display: flex; align-items: center; justify-content: center;
  border-radius: 24rpx; font-size: 28rpx; font-weight: 600;
  transition: transform var(--cs-transition-fast);
}
.confirm-btn:active { transform: scale(0.97); }
.confirm-btn::after { border: 0; }
.confirm-cancel { background: var(--cs-fill); color: var(--cs-label); }
.confirm-ok { background: var(--cs-danger); color: #FFFFFF; box-shadow: 0 4rpx 14rpx rgba(180, 70, 58, 0.3); }

/* 待发图片预览 */
.ai-image-preview {
  display: flex; align-items: center; gap: 16rpx;
  margin: 0 32rpx 14rpx; padding: 16rpx 20rpx;
  border: 1rpx solid var(--cs-border-card); border-radius: 20rpx;
  background: var(--cs-surface); box-shadow: var(--cs-shadow-xs);
}
.ai-image-thumb { width: 92rpx; height: 92rpx; flex: none; border-radius: 14rpx; background: var(--cs-fill); }
.ai-image-info { min-width: 0; flex: 1; }
.ai-image-name { display: block; overflow: hidden; color: var(--cs-label); font-size: 25rpx; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
.ai-image-hint { display: block; margin-top: 4rpx; color: var(--cs-label-2); font-size: 21rpx; }
.ai-image-remove { flex: none; padding: 10rpx 14rpx; color: var(--cs-label-2); font-size: 34rpx; border-radius: 50%; }

.cam-icon { position: relative; width: 34rpx; height: 26rpx; border: 3rpx solid var(--cs-brand-text); border-radius: 6rpx; }
.cam-icon::before { content: ''; position: absolute; top: -9rpx; left: 5rpx; width: 12rpx; height: 8rpx; border: 3rpx solid var(--cs-brand-text); border-bottom: none; border-radius: 4rpx 4rpx 0 0; }
.cam-icon::after { content: ''; position: absolute; top: 3rpx; right: 4rpx; width: 5rpx; height: 5rpx; background: var(--cs-brand-text); border-radius: 50%; opacity: .65; }
.cam-lens { position: absolute; top: 50%; left: 50%; width: 11rpx; height: 11rpx; margin: -5.5rpx 0 0 -5.5rpx; border: 3rpx solid var(--cs-brand-text); border-radius: 50%; }

/* 拍照提示（对话内不定期出现） */
.ai-photo-hint {
  display: flex; align-self: center; align-items: center; gap: 12rpx;
  margin: 6rpx auto 26rpx; padding: 12rpx 26rpx;
  border: 1rpx solid var(--cs-brand-line); border-radius: 999rpx;
  background: var(--cs-brand-wash); box-shadow: var(--cs-shadow-xs);
  transition: all var(--cs-transition-fast);
}
.ai-photo-hint-hover { opacity: 0.85; transform: scale(0.98); }
.ai-photo-hint-text { color: var(--cs-brand-text); font-size: 23rpx; font-weight: 600; }
.cam-icon-sm { width: 28rpx; height: 22rpx; border-width: 2.5rpx; }
.cam-icon-sm::before { top: -7rpx; left: 3rpx; width: 9rpx; height: 6rpx; border-width: 2.5rpx; border-bottom: none; }
.cam-icon-sm::after { top: 2rpx; right: 3rpx; width: 4rpx; height: 4rpx; }
.cam-icon-sm .cam-lens { width: 8rpx; height: 8rpx; margin: -4rpx 0 0 -4rpx; border-width: 2.5rpx; }
.ai-empty-photo {
  display: flex; align-self: flex-start; align-items: center; gap: 12rpx;
  margin-top: 28rpx; padding: 14rpx 26rpx;
  border: 1rpx solid var(--cs-border-card); border-radius: 999rpx;
  background: var(--cs-surface); box-shadow: var(--cs-shadow-xs);
  transition: all var(--cs-transition-fast);
}
.ai-empty-photo:active { transform: scale(0.98); }
.ai-empty-photo-text { color: var(--cs-label-2); font-size: 23rpx; font-weight: 500; }

/* 文档卡片（要文档的出题指令） */
.ai-doc-card {
  display: flex; width: 100%; align-items: center; gap: 16rpx;
  padding: 26rpx 28rpx; border: 1rpx solid var(--cs-border-card);
  border-radius: 24rpx; background: var(--cs-surface);
  box-shadow: var(--cs-shadow-sm);
  transition: all var(--cs-transition-fast);
}
.ai-doc-card:active { transform: scale(0.98); }
.ai-doc-card-hover { opacity: 0.88; }
.doc-icon {
  display: flex; width: 72rpx; height: 72rpx; flex: 0 0 72rpx;
  align-items: center; justify-content: center; border-radius: 18rpx;
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: #FFFFFF; font-size: 32rpx; box-shadow: var(--cs-shadow-brand);
}
.doc-copy { min-width: 0; flex: 1; }
.doc-name { overflow: hidden; color: var(--cs-label); font-size: 28rpx; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
.doc-meta { margin-top: 6rpx; color: var(--cs-brand-text); font-size: 23rpx; font-weight: 500; }

</style>
