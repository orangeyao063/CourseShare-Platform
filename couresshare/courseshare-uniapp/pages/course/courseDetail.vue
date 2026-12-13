<template>
  <view class="course-detail-page">
    <cs-nav title="课程详情" />
    <view v-if="loading" class="detail-loading cs-page">
      <view class="skeleton header-skeleton"></view>
      <view class="skeleton row-skeleton"></view>
      <view class="skeleton row-skeleton"></view>
    </view>
    <view v-else-if="notFound" class="not-found cs-page">
      <view class="not-found-mark">?</view>
      <view class="not-found-title cs-page-title">没有找到这门课程</view>
      <view class="not-found-description">课程可能已下架，或链接中的 courseId 不正确。</view>
      <button class="primary-button back-button" @tap="backToCourses">返回课程目录</button>
    </view>
    <template v-else>
      <view class="course-header">
        <image v-if="course.coverImage" class="course-mark course-cover" :src="course.coverImage" mode="aspectFill" />
        <view v-else class="course-mark course-initial">{{ course.coverLabel }}</view>
        <view class="course-header-copy">
          <view class="course-kicker">{{ courseKicker }}</view>
          <view class="course-name cs-course-title">{{ course.name }}</view>
          <view class="course-byline">{{ courseByline }}</view>
        </view>
        <view class="course-favorite" :class="{ 'course-favorite-active': courseFavorited }" @tap="toggleCourseFavorite">{{ courseFavorited ? '★' : '☆' }}</view>
      </view>
      <view class="detail-content">
        <view class="course-ledger cs-paper">
          <view class="ledger-item"><text class="ledger-value">{{ course.materialCount }}</text><text>份资料</text></view>
          <view class="ledger-item"><text class="ledger-value">{{ course.downloads }}</text><text>次下载</text></view>
          <view class="ledger-item"><text class="ledger-value">{{ discussionPosts.length }}</text><text>条讨论</text></view>
        </view>

        <!-- AI 助教入口：把模型能力接到"这门课"上，而不是一个通用聊天框 -->
        <view class="ai-entry" hover-class="ai-entry-hover" @tap="openAiChat">
          <view class="ai-entry-badge">AI</view>
          <view class="ai-entry-copy">
            <view class="ai-entry-title">问问 AI 助教</view>
            <view class="ai-entry-sub">基于本课 {{ course.materialCount }} 份资料回答，答案标出处</view>
          </view>
          <view class="ai-entry-arrow">›</view>
        </view>

        <view v-if="course.teacherGuide" class="teacher-guide" @tap="toggleTeacherGuide">
          <view class="teacher-guide-head">
            <view class="teacher-guide-title">教师说明</view>
          </view>
          <view class="teacher-guide-content" :class="{ 'teacher-guide-expanded': teacherGuideExpanded }">{{ course.teacherGuide }}</view>
          <view v-if="course.teacherGuide" class="teacher-guide-toggle">{{ teacherGuideExpanded ? '收起' : '展开' }}</view>
        </view>

        <view class="content-tabs">
          <view
            v-for="item in tabs"
            :key="item.key"
            class="content-tab"
            :class="{ 'content-tab-active': activeTab === item.key }"
            :data-tab="item.key"
            @tap="switchContentTab"
          >
            <text>{{ item.label }}</text><text class="tab-count">{{ item.key === 'materials' ? course.materialCount : discussionPosts.length }}</text>
          </view>
        </view>

        <view v-if="activeTab === 'materials'" class="materials-panel">
          <scroll-view class="material-filters" scroll-x="true" :enhanced="true" :show-scrollbar="false">
            <view class="material-filter-track">
              <view
                v-for="item in materialFilters"
                :key="item.key"
                class="material-filter"
                :class="{ 'material-filter-active': materialFilter === item.key }"
                :data-filter="item.key"
                @tap="selectMaterialFilter"
              >{{ item.label }}</view>
            </view>
          </scroll-view>
          <view class="section-heading">
            <view><view class="section-kicker">COURSE FILES</view><view class="cs-section-title">课程资料</view></view>
            <view class="section-action" @tap="openUploadPage">上传资料 ＋</view>
          </view>
          <view v-if="!visibleMaterials.length" class="materials-empty cs-state-empty">
            <view>当前分类暂无资料</view><view class="empty-action" @tap="openUploadPage">上传第一份资料</view>
          </view>
          <view v-else class="material-list cs-paper">
            <view
              v-for="item in visibleMaterials"
              :key="item._id"
              class="material-row cs-editorial-row"
              :data-material-id="item._id"
              :data-file-type="item.fileType"
              @tap="openMaterial"
            >
              <view class="cs-file-mark">{{ item.fileTypeLabel }}</view>
              <view class="material-copy">
                <view class="material-title-line"><text class="material-title">{{ item.title }}</text><text v-if="item.teacherRecommended" class="recommend-stamp">荐</text></view>
                <view class="material-meta">{{ item.uploaderName || '课程成员' }} · {{ item.fileSize || '未知大小' }} · {{ item.downloads || 0 }} 次下载</view>
                <view v-if="item.indexStatus" class="material-index-line">
                  <text
                    class="index-badge"
                    :class="'index-' + item.indexStatus.toLowerCase()"
                    @tap.stop="showIndexInfo(item)"
                  >{{ indexLabel(item.indexStatus) }}</text>
                  <text
                    v-if="(item.indexStatus === 'FAILED' || item.indexStatus === 'SKIPPED') && item.indexError"
                    class="index-reason"
                  >{{ item.indexError }}</text>
                </view>
                <view v-if="downloadingMaterialId === item._id" class="material-progress">正在交付 {{ downloadProgress }}%</view>
              </view>
              <view class="material-row-actions">
                <view class="material-more" :data-material-id="item._id" @tap.stop="openMaterialActions"><text>···</text></view>
                <view class="material-deliver" :class="{ 'material-deliver-busy': downloadingMaterialId }" :data-material-id="item._id" @tap.stop="onDeliverTap"><text>{{ item.isArchive ? '保存' : '下载' }}</text></view>
              </view>
            </view>
          </view>
          <view class="material-tip">点「下载/保存」可打开资料；压缩包直接进入保存流程。</view>
        </view>

        <view v-if="activeTab === 'discussion'" class="discussion-panel">
          <view class="section-heading discussion-heading">
            <view><view class="section-kicker">DISCUSSION</view><view class="cs-section-title">课程讨论</view></view>
            <view class="section-action" @tap="showCreatePostForm">发布新帖 ＋</view>
          </view>
          <view class="discussion-tags">
            <view
              v-for="item in discussionTags"
              :key="item.key"
              class="discussion-tag"
              :class="{ 'discussion-tag-active': discussionTag === item.key }"
              :data-tag="item.key"
              @tap="filterDiscussionPosts"
            >{{ item.label }}</view>
          </view>
          <view v-if="discussionLoading" class="cs-state-loading">正在整理讨论…</view>
          <view v-else-if="!discussionPosts.length" class="cs-state-empty">还没有讨论，发起第一个话题吧。</view>
          <view v-else class="discussion-list cs-paper">
            <view
              v-for="item in discussionPosts"
              :key="item._id"
              class="discussion-card cs-editorial-row"
              :data-post-id="item._id"
              @tap="openDiscussionDetail"
            >
              <view class="discussion-card-top"><view class="discussion-card-tag">{{ item.tag === 'course-content' ? '课程内容' : item.tag === 'exam-prep' ? '考试备考' : '学习资源' }}</view><view>{{ item.replyCount }} 条回复</view></view>
              <view class="discussion-card-title">{{ item.title }}</view>
              <view class="discussion-card-body">{{ item.bodyPreview }}</view>
              <view class="discussion-card-meta">{{ item.authorName }} · {{ item.timeLabel }}</view>
            </view>
          </view>
          <button v-if="discussionHasMore" class="load-more-button" @tap="loadMoreDiscussions">加载更多</button>
        </view>
      </view>

      <view v-if="showCreateForm" class="create-post-mask" @click.self="hideCreatePostForm">
        <view class="create-post-sheet">
          <view class="create-post-header"><view class="create-post-title-text">发布新帖</view><view class="create-post-close" @tap="hideCreatePostForm">×</view></view>
          <view class="create-post-tags">
            <view
              v-for="item in discussionTags"
              :key="item.key"
              class="create-post-tag"
              :class="{ 'create-post-tag-active': createPostTag === item.key }"
              :data-tag="item.key"
              @tap="selectPostTag"
            >{{ item.label }}</view>
          </view>
          <input class="create-post-title cs-field" placeholder="标题（1-50字）" maxlength="50" :value="createPostTitle" @input="onPostTitleInput" @click.stop />
          <textarea class="create-post-body cs-field" placeholder="正文（1-2000字）" maxlength="2000" :value="createPostBody" @input="onPostBodyInput" @click.stop />
          <button class="create-post-submit cs-action-primary" :class="{ 'create-post-disabled': createPostSubmitting }" @tap="submitPost">提交</button>
        </view>
      </view>
    </template>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import {
  getCourse, listMaterials, listDiscussions, createDiscussion, submitReport, recordMaterialDownload
} from '@/api'
import { useUser, whenReady } from '@/store/user'
import { prepareCourseCard, normalizeBoard, BOARD_LABELS, normalizeFileUrl } from '@/utils/course'
import { isFavorite, toggleFavorite, listFavoriteIds } from '@/utils/favorites'
import { recordDownload } from '@/utils/downloads'
import { recordReport } from '@/utils/reports'
import { indexStatusLabel as indexLabel } from '@/utils/indexStatus'

interface Course {
  id?: string
  name?: string
  coverImage?: string
  coverLabel?: string
  materialCount?: number
  downloads?: number
  teacherGuide?: string
  board?: string
  semester?: string
  subject?: string
  dept?: string
  credits?: number | string
  claimedBy?: string
  creator?: unknown
  claimStatus?: string
}

interface MaterialItem {
  _id: string
  title: string
  fileType: string
  fileTypeLabel: string
  isArchive: boolean
  favorited: boolean
  categoryKey: string
  category?: string
  uploaderName: string
  fileSize: string
  downloads: number
  teacherRecommended: boolean
  fileUrl: string
  createdAt: string
  indexStatus: string
  indexError: string
}

interface DiscussionPost {
  _id: string
  title: string
  body: string
  tag: string
  replyCount: number
  authorName: string
  createdAt: string
  timeLabel: string
  bodyPreview: string
}

interface FilterOption {
  key: string
  label: string
}

interface FavoriteResult {
  ok: boolean
  code?: string
}

interface RecordDownloadResult {
  downloads?: number
}

const userState = useUser()

const MATERIAL_FILTERS = [
  { key: 'all', label: '全部' },
  { key: 'courseware', label: '课件' },
  { key: 'homework', label: '作业' },
  { key: 'exam', label: '试卷' },
  { key: 'other', label: '其他' }
]
const CATEGORY_LABELS = { courseware: '课件', homework: '作业', exam: '试卷', other: '其他' }
const ARCHIVE_TYPES = new Set(['zip', 'rar', '7z', 'tar', 'gz', 'tgz', 'bz2', 'z', 'xz'])
const FILE_LABELS = {
  pdf: 'PDF', doc: 'DOC', docx: 'DOC', ppt: 'PPT', pptx: 'PPT', xls: 'XLS', xlsx: 'XLS',
  txt: 'TXT', md: 'MD', rtf: 'RTF', csv: 'CSV', json: 'JSON', xml: 'XML', html: 'HTML', tex: 'TEX',
  epub: 'EPUB', mobi: 'MOBI', jpg: 'IMG', png: 'IMG', gif: 'IMG', svg: 'IMG', mp3: 'AUD', mp4: 'VID',
  zip: 'ZIP', rar: 'RAR', '7z': '7Z', mpga: 'AUD'
}
const DISCUSSION_TAGS = [
  { key: 'all', label: '全部' },
  { key: 'course-content', label: '课程内容' },
  { key: 'exam-prep', label: '考试备考' },
  { key: 'resource', label: '学习资源' }
]

const loading = ref(true)
const notFound = ref(false)
const course = ref<Course>({ name: '', coverLabel: '', materialCount: 0, downloads: 0, teacherGuide: '' })
const courseKicker = ref('')
const courseByline = ref('')
const courseFavorited = ref(false)
const activeTab = ref<'materials' | 'discussion'>('materials')
const tabs: FilterOption[] = [{ key: 'materials', label: '资料' }, { key: 'discussion', label: '讨论' }]
const materialFilters: FilterOption[] = MATERIAL_FILTERS
const materialFilter = ref('all')
const materialItems = ref<MaterialItem[]>([])
const visibleMaterials = ref<MaterialItem[]>([])
const teacherGuideExpanded = ref(false)
const downloadingMaterialId = ref('')
const downloadProgress = ref(0)
const discussionPosts = ref<DiscussionPost[]>([])
const discussionTag = ref('all')
const discussionLoading = ref(false)
const discussionHasMore = ref(false)
const showCreateForm = ref(false)
const createPostTitle = ref('')
const createPostBody = ref('')
const createPostSubmitting = ref(false)
const createPostTag = ref('course-content')
const discussionTags: FilterOption[] = DISCUSSION_TAGS

let pageAlive = false
let courseId = ''
let favoritedMaterialIds: string[] = []
let allPosts: DiscussionPost[] = []

onLoad((options: any = {}) => {
  pageAlive = true
  courseId = String(options.courseId || '')
  loadCourse()
})

onShow(() => {
  if (pageAlive && courseId && course.value && userState.user) {
    loadMaterialsOnly()
    if (activeTab.value === 'discussion') loadDiscussions()
  }
})

onPullDownRefresh(async () => {
  await loadCourse()
  uni.stopPullDownRefresh()
})

/** 进入 AI 助教，带上课程上下文，回答与出题都限定在这门课 */
function openAiChat() {
  const name = (course.value && course.value.name) || ''
  uni.navigateTo({
    url: `/pages/ai/chat?courseId=${encodeURIComponent(courseId)}&courseName=${encodeURIComponent(name)}`
  })
}

function formatCourseKicker(c: any): string {
  const board = normalizeBoard(c && c.board)
  if (board === 'kaoyan') return 'EXAM PREP · 考研专题'
  if (board === 'kaogong') return 'CIVIL SERVICE · 考公专题'
  return `COURSE ARCHIVE · ${(c && c.semester) || ''}`
}
function formatCourseByline(c: any = {}): string {
  const board = normalizeBoard(c.board)
  if (board !== 'course') {
    return [(BOARD_LABELS as Record<string, string>)[board], c.subject, '备考资料'].filter(Boolean).join(' · ')
  }
  return [c.dept, c.credits ? `${c.credits} 学分` : ''].filter(Boolean).join(' · ')
}
function formatRelativeTime(isoString?: string): string {
  if (!isoString) return ''
  const then = new Date(isoString).getTime()
  if (Number.isNaN(then)) return ''
  const minutes = Math.floor((Date.now() - then) / 60000)
  if (minutes < 1) return '刚刚'
  if (minutes < 60) return `${minutes} 分钟前`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours} 小时前`
  const days = Math.floor(hours / 24)
  if (days < 30) return `${days} 天前`
  const d = new Date(isoString)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}/${pad(d.getMonth() + 1)}/${pad(d.getDate())}`
}
function fileLabel(type?: string): string {
  const t = String(type || '').trim().toLowerCase()
  const labels = FILE_LABELS as Record<string, string>
  return Object.prototype.hasOwnProperty.call(labels, t) ? labels[t] : 'FILE'
}

// 下载文件名用「资料标题」而不是存储用的 UUID；标题已带扩展名就不重复追加。
function buildDownloadName(title?: string, fileType?: string, url?: string): string {
  const base = String(title || '').trim() || '资料'
  let ext = String(fileType || '').trim().toLowerCase()
  if (!ext || ext === 'file') {
    const matched = String(url || '').match(/\.([a-z0-9]{1,10})(?:[?#]|$)/i)
    ext = matched ? matched[1].toLowerCase() : ''
  }
  if (!ext) return base
  if (base.toLowerCase().endsWith('.' + ext)) return base
  return `${base}.${ext}`
}

// 触发浏览器下载并指定文件名：同源链接下 <a download> 会按给定名字保存，
// 不再沿用 UUID 文件名；非 H5（无 document）时回退为直接打开链接。
function triggerDownload(url: string, title?: string, fileType?: string): void {
  const fileName = buildDownloadName(title, fileType, url)
  if (typeof document !== 'undefined' && document.createElement) {
    const link = document.createElement('a')
    link.href = url
    link.download = fileName
    link.rel = 'noopener'
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    uni.showToast({ title: '开始下载', icon: 'none' })
    return
  }
  if (typeof window !== 'undefined' && window.open) {
    window.open(url, '_blank')
    return
  }
  uni.showToast({ title: '已打开资料', icon: 'none' })
}

async function loadCourse() {
  if (!pageAlive) return
  loading.value = true
  notFound.value = false
  await whenReady()
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  try {
    const c = (await getCourse(courseId)) as any | null
    if (!c) {
      loading.value = false
      notFound.value = true
      course.value = {}
      materialItems.value = []
      visibleMaterials.value = []
      return
    }
    const card = prepareCourseCard(c)
    course.value = {
      ...card,
      downloads: Number(c.downloads) || 0,
      teacherGuide: c.teacher_guide || c.teacherGuide || '',
      claimedBy: c.claimed_by || c.claimedBy || '',
      creator: c.creator || null,
      claimStatus: c.claim_status || c.claimStatus || '',
      materialCount: Number(c.materialCount ?? c.material_count) || 0
    }
    courseKicker.value = formatCourseKicker(c)
    courseByline.value = formatCourseByline(c)
    courseFavorited.value = isFavorite(courseId, 'course')
    loading.value = false
    notFound.value = false
    await loadMaterialsOnly()
    await loadDiscussions()
  } catch (e) {
    console.warn('[courseDetail] 读取课程失败', e)
    loading.value = false
    notFound.value = true
  }
}

function decorateMaterials(list: any[]): MaterialItem[] {
  return (list || []).map((m: any) => {
    const type = String(m.fileType || m.file_type || '').toLowerCase()
    return {
      _id: m.id,
      title: m.title || '未命名资料',
      fileType: type,
      fileTypeLabel: fileLabel(type),
      isArchive: ARCHIVE_TYPES.has(type),
      favorited: favoritedMaterialIds.includes(m.id),
      categoryKey: m.category || '',
      uploaderName: m.uploader_name || m.uploaderName || '',
      fileSize: m.file_size || m.fileSize || '',
      downloads: Number(m.downloads) || 0,
      teacherRecommended: Boolean(m.teacher_recommended || m.teacherRecommended),
      fileUrl: normalizeFileUrl(m.file_url || m.fileUrl || m.url || ''),
      createdAt: m.created_at || m.createdAt || '',
      // AI 知识库索引状态：旧资料没有该字段，空串按「未知」处理
      indexStatus: String(m.indexStatus || m.index_status || '').toUpperCase(),
      indexError: m.indexError || m.index_error || ''
    }
  })
}

/** 点徽标看详情：失败/跳过给出原因，成功给一句确认 */
function showIndexInfo(item: MaterialItem): void {
  if (!item || !item.indexStatus) return
  const status = String(item.indexStatus).toUpperCase()
  if (status === 'FAILED' || status === 'SKIPPED') {
    uni.showModal({
      title: status === 'FAILED' ? '索引失败' : '未进入 AI 知识库',
      content: item.indexError || '未知原因',
      showCancel: false
    })
  } else if (status === 'SUCCESS') {
    uni.showToast({ title: '已入库，可直接向 AI 助教提问', icon: 'none' })
  }
}
function createVisibleMaterials(list: MaterialItem[] = materialItems.value): MaterialItem[] {
  const f = materialFilter.value
  if (f === 'all') return list.slice()
  return list.filter((m) => m.categoryKey === f || m.category === (CATEGORY_LABELS as Record<string, string>)[f])
}

async function loadMaterialsOnly() {
  if (!pageAlive || !courseId) return
  try {
    const list = await listMaterials(courseId)
    favoritedMaterialIds = listFavoriteIds('material')
    materialItems.value = decorateMaterials(Array.isArray(list) ? list : [])
    visibleMaterials.value = createVisibleMaterials()
    course.value = { ...course.value, materialCount: materialItems.value.length }
  } catch (e) {
    materialItems.value = []
    visibleMaterials.value = []
  }
}

function selectMaterialFilter(e: any): void {
  const f = e.currentTarget.dataset.filter
  if (!MATERIAL_FILTERS.some((i) => i.key === f)) return
  materialFilter.value = f
  visibleMaterials.value = createVisibleMaterials()
}

function toggleTeacherGuide() {
  teacherGuideExpanded.value = !teacherGuideExpanded.value
}

async function toggleCourseFavorite() {
  if (!course.value || !userState.user) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    return
  }
  const result = toggleFavorite(courseId, 'course') as FavoriteResult
  if (result.ok) {
    courseFavorited.value = result.code === 'added'
    uni.showToast({ title: result.code === 'added' ? '已收藏' : '已取消收藏', icon: 'none' })
  }
}

// 资料交付：H5 下直接打开 / 下载文件链接（若后端给出 url）
async function deliverMaterial(e: any): Promise<void> {
  const id = e.currentTarget.dataset.materialId
  const material = materialItems.value.find((m) => m._id === id)
  if (!material) return
  if (!material.fileUrl) {
    uni.showToast({ title: '暂不支持预览（H5 网页版）', icon: 'none' })
    return
  }
  try {
    downloadingMaterialId.value = id
    await new Promise((resolve) => setTimeout(resolve, 300))
    downloadProgress.value = 100
    const url = material.fileUrl
    try {
      recordDownload({
        materialId: material._id,
        materialTitle: material.title,
        courseName: course.value && course.value.name,
        fileType: material.fileType
      })
    } catch (e) {}
    // 上报后端下载计数（资料 +1、课程 +1）；失败也先乐观 +1，保证界面即时反馈
    recordMaterialDownload(material._id)
      .then((raw) => {
        const res = (raw || {}) as RecordDownloadResult
        material.downloads = typeof res.downloads === 'number'
          ? res.downloads
          : (material.downloads || 0) + 1
      })
      .catch(() => {
        material.downloads = (material.downloads || 0) + 1
      })
    triggerDownload(url, material.title, material.fileType)
  } catch (err) {
    uni.showToast({ title: '打开失败，请稍后重试', icon: 'none' })
  } finally {
    downloadingMaterialId.value = ''
    downloadProgress.value = 0
  }
}
function onDeliverTap(e: any): void {
  deliverMaterial(e)
}
function openMaterial(e: any): void {
  deliverMaterial(e)
}

function openMaterialActions(e: any): void {
  const id = e.currentTarget.dataset.materialId
  const material = materialItems.value.find((m) => m._id === id)
  if (!material) return
  const actions = [material.favorited ? '取消收藏' : '收藏', '举报']
  uni.showActionSheet({
    itemList: actions,
    success: ({ tapIndex }) => dispatchMaterialAction(material, actions[tapIndex])
  })
}
function dispatchMaterialAction(material: MaterialItem, action: string): void {
  if (action === '收藏' || action === '取消收藏') {
    const result = toggleFavorite(material._id, 'material')
    if (result.ok) {
      favoritedMaterialIds = listFavoriteIds('material')
      materialItems.value = decorateMaterials(materialItems.value.map((m) => {
        if (m._id === material._id) return { ...m, favorited: result.code === 'added' }
        return m
      }))
      visibleMaterials.value = createVisibleMaterials()
      uni.showToast({ title: result.code === 'added' ? '已收藏' : '已取消收藏', icon: 'none' })
    }
  } else if (action === '举报') {
    reportMaterial(material)
  }
}
function reportMaterial(material: MaterialItem): void {
  if (!userState.user) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    return
  }
  uni.showModal({
    title: '举报该资料',
    editable: true,
    placeholderText: '请填写举报理由（必填）',
    success: async (result) => {
      if (!result.confirm) return
      const reason = (result.content || '').trim()
      if (!reason) {
        uni.showToast({ title: '请填写举报理由', icon: 'none' })
        return
      }
      try {
        await submitReport({ targetType: 'material', targetId: material._id, targetTitle: material.title, reason })
        try {
          recordReport({
            targetType: 'material',
            targetId: material._id,
            targetLabel: material.title,
            reason
          })
        } catch (e) {}
        uni.showToast({ title: '已提交举报，感谢反馈', icon: 'success' })
      } catch (err) {
        uni.showToast({ title: '举报提交失败', icon: 'none' })
      }
    }
  })
}

function switchContentTab(e: any): void {
  const tab = e.currentTarget.dataset.tab
  if (!tabs.some((i) => i.key === tab) || tab === activeTab.value) return
  activeTab.value = tab
}

async function loadDiscussions() {
  if (!pageAlive || !courseId) return
  discussionLoading.value = true
  try {
    const list = await listDiscussions(courseId)
    allPosts = (Array.isArray(list) ? list : []).map((p) => ({
      _id: p.id,
      title: p.title || '',
      body: p.body || '',
      // 后端枚举是 course_content / exam_prep（下划线），前端筛选键是 course-content（连字符），这里统一
      tag: String(p.tag || 'course_content').replace(/_/g, '-'),
      replyCount: Number(p.reply_count || p.replyCount) || 0,
      authorName: p.author_name || p.authorName || '匿名',
      createdAt: p.created_at || p.createdAt || '',
      timeLabel: formatRelativeTime(p.created_at || p.createdAt),
      bodyPreview: (p.body || '').slice(0, 80)
    }))
    filterDiscussionPostsToState()
  } catch (e) {
    allPosts = []
    discussionPosts.value = []
  } finally {
    discussionLoading.value = false
  }
}
function filterDiscussionPostsToState() {
  const tag = discussionTag.value
  const filtered = tag === 'all' ? allPosts : allPosts.filter((p) => p.tag === tag)
  const pageSize = 10
  discussionPosts.value = filtered.slice(0, pageSize)
  discussionHasMore.value = filtered.length > pageSize
}
function filterDiscussionPosts(e: any): void {
  discussionTag.value = e.currentTarget.dataset.tag
  filterDiscussionPostsToState()
}
function loadMoreDiscussions() {
  const pageSize = 10
  const nextPage = Math.floor(discussionPosts.value.length / pageSize) + 1
  const end = nextPage * pageSize
  const tag = discussionTag.value
  const filtered = tag === 'all' ? allPosts : allPosts.filter((p) => p.tag === tag)
  discussionPosts.value = filtered.slice(0, end)
  discussionHasMore.value = filtered.length > end
}

function openUploadPage() {
  uni.navigateTo({ url: `/pages/upload/upload?courseId=${encodeURIComponent(courseId)}` })
}
function backToCourses() {
  uni.navigateBack({ delta: 1, fail: () => uni.switchTab({ url: '/pages/discover/discover' }) })
}
function openDiscussionDetail(e: any): void {
  const postId = e.currentTarget.dataset.postId
  uni.navigateTo({ url: `/pages/discussion-detail/discussion-detail?courseId=${encodeURIComponent(courseId)}&postId=${encodeURIComponent(postId)}` })
}

function showCreatePostForm() {
  if (!userState.user) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    return
  }
  showCreateForm.value = true
  createPostTitle.value = ''
  createPostBody.value = ''
  createPostTag.value = 'course-content'
}
function hideCreatePostForm() {
  showCreateForm.value = false
}
function onPostTitleInput(e: any): void { createPostTitle.value = String(e.detail.value ?? '') }
function onPostBodyInput(e: any): void { createPostBody.value = String(e.detail.value ?? '') }
function selectPostTag(e: any): void { createPostTag.value = String(e.currentTarget.dataset.tag || '') }
async function submitPost() {
  if (createPostSubmitting.value) return
  const title = (createPostTitle.value || '').trim()
  const body = (createPostBody.value || '').trim()
  if (!title || !body) {
    uni.showToast({ title: '请填写标题与正文', icon: 'none' })
    return
  }
  createPostSubmitting.value = true
  try {
    await createDiscussion({ courseId, title, body, tag: createPostTag.value })
    showCreateForm.value = false
    uni.showToast({ title: '发帖成功', icon: 'success' })
    await loadDiscussions()
  } catch (err) {
    // 直接展示后端返回的原因（如「请先登录后再发帖」），而不是一律「发帖失败」
    const msg = err instanceof Error && err.message ? err.message : '发帖失败'
    uni.showToast({ title: msg.length > 18 ? msg.slice(0, 18) + '…' : msg, icon: 'none' })
  } finally {
    createPostSubmitting.value = false
  }
}
</script>

<style scoped>
.course-detail-page { min-height: 100vh; background: var(--cs-page-bg); color: var(--cs-label); }
.detail-loading, .not-found { padding-top: 48rpx; }
.header-skeleton { height: 190rpx; border-radius: 24rpx; }
.row-skeleton { height: 132rpx; margin-top: 18rpx; border-radius: 24rpx; }
.not-found { text-align: center; }
.not-found-mark { color: var(--cs-accent); font: 700 84rpx/1 "Noto Serif SC", "Songti SC", serif; }
.not-found-title { margin-top: 24rpx; font-weight: 700; }
.not-found-description { margin: 18rpx 0 32rpx; color: var(--cs-label-2); font-size: 26rpx; }
.back-button { width: 300rpx; margin: 0 auto; }

.course-header {
  display: flex; padding: 36rpx 32rpx 30rpx; align-items: center;
  background: var(--cs-surface); border-bottom: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-xs);
}
.course-mark {
  width: 104rpx; height: 104rpx; flex: none; border-radius: 26rpx;
  overflow: hidden; box-shadow: var(--cs-shadow-sm);
}
.course-cover { display: block; width: 100%; height: 100%; }
.course-initial {
  display: flex; align-items: center; justify-content: center;
  background: var(--cs-brand-fill); color: var(--cs-on-brand);
  font: 700 42rpx/1 "Noto Serif SC", "Songti SC", serif;
  border: 1rpx solid var(--cs-border-card);
}
.course-header-copy { min-width: 0; margin-left: 24rpx; flex: 1; }
.course-kicker, .section-kicker { color: var(--cs-label-2); font-size: 22rpx; font-weight: 700; letter-spacing: 2rpx; }
.course-name { margin-top: 8rpx; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-weight: 700; }
.course-byline { margin-top: 10rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.45; }
.course-favorite {
  display: flex; width: 88rpx; height: 88rpx; align-items: center; justify-content: center;
  color: var(--cs-label-2); font-size: 42rpx; border-radius: 50%;
  transition: all var(--cs-transition-fast);
}
.course-favorite:active { transform: scale(1.15); }
.course-favorite-active { color: var(--cs-accent); text-shadow: 0 0 10rpx rgba(200, 151, 46, 0.4); }

.detail-content { padding: 26rpx 32rpx 80rpx; max-width: 960rpx; margin: 0 auto; }
.course-ledger { display: flex; overflow: hidden; border-radius: 24rpx; }
.ledger-item {
  display: flex; min-height: 96rpx; flex: 1; align-items: center; justify-content: center;
  border-right: 1rpx solid var(--cs-border-subtle); color: var(--cs-label-2); font-size: 24rpx;
  background: var(--cs-surface);
}
.ledger-item:last-child { border-right: 0; }
.ledger-value {
  margin-right: 8rpx; color: var(--cs-brand-text);
  font: 700 34rpx/1 "Noto Serif SC", "Songti SC", serif;
}

.teacher-guide {
  margin-top: 22rpx; padding: 24rpx 28rpx; border-left: 6rpx solid var(--cs-accent);
  border-radius: 22rpx; background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card); border-left-width: 6rpx;
  box-shadow: var(--cs-shadow-xs);
}
.teacher-guide-head { display: flex; align-items: center; justify-content: space-between; }
.teacher-guide-title { color: var(--cs-label); font-size: 28rpx; font-weight: 700; }
.teacher-guide-content {
  display: -webkit-box; margin-top: 12rpx; overflow: hidden; color: var(--cs-body);
  font-size: 26rpx; line-height: 1.7; white-space: pre-wrap;
  -webkit-box-orient: vertical; -webkit-line-clamp: 2;
}
.teacher-guide-content.teacher-guide-expanded { display: block; overflow: visible; }
.teacher-guide-toggle { margin-top: 10rpx; text-align: right; color: var(--cs-brand-text); font-size: 25rpx; font-weight: 600; }

.content-tabs {
  display: flex; margin-top: 30rpx; padding: 6rpx;
  border-radius: 999rpx; background: var(--cs-fill);
  border: 1rpx solid var(--cs-border-subtle);
}
.content-tab {
  display: flex; height: 76rpx; flex: 1; align-items: center; justify-content: center;
  border-radius: 999rpx; color: var(--cs-label-2); font-size: 28rpx; font-weight: 500;
  transition: all var(--cs-transition-fast);
}
.content-tab-active {
  background: var(--cs-surface); color: var(--cs-label); font-weight: 700;
  box-shadow: var(--cs-shadow-xs);
}
.tab-count {
  margin-left: 8rpx; font-size: 21rpx; padding: 2rpx 10rpx;
  border-radius: 999rpx; background: var(--cs-fill);
}
.content-tab-active .tab-count { background: var(--cs-brand-wash); color: var(--cs-brand-text); }

.materials-panel, .discussion-panel { margin-top: 26rpx; }
.material-filters { width: 100%; white-space: nowrap; }
.material-filter-track { display: inline-flex; padding-bottom: 6rpx; gap: 14rpx; }
.material-filter {
  min-width: 112rpx; padding: 12rpx 26rpx; border: 1rpx solid var(--cs-border-card);
  border-radius: 999rpx; background: var(--cs-surface); color: var(--cs-label-2);
  font-size: 24rpx; font-weight: 500; text-align: center;
  box-shadow: var(--cs-shadow-xs);
  transition: all var(--cs-transition-fast);
}
.material-filter:active { transform: scale(0.97); }
.material-filter-active {
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand); font-weight: 600; border-color: transparent;
  box-shadow: var(--cs-shadow-brand);
}

.section-heading { display: flex; min-height: 96rpx; margin-top: 24rpx; align-items: center; justify-content: space-between; }
.section-action {
  display: flex; min-height: 80rpx; align-items: center;
  color: var(--cs-brand-text); font-size: 26rpx; font-weight: 700;
  padding: 8rpx 20rpx; border-radius: 999rpx; background: var(--cs-brand-wash);
  transition: all var(--cs-transition-fast);
}
.section-action:active { transform: scale(0.97); }

.materials-empty { border-radius: 24rpx; background: var(--cs-surface); padding: 56rpx 32rpx; text-align: center; }
.empty-action { margin-top: 16rpx; color: var(--cs-brand-text); font-size: 26rpx; font-weight: 600; text-decoration: underline; }

.material-list { overflow: hidden; border-radius: 26rpx; }
.material-row { display: flex; min-height: 146rpx; padding: 26rpx 22rpx; align-items: center; }
.cs-file-mark {
  display: flex; width: 76rpx; height: 76rpx; flex: none; align-items: center; justify-content: center;
  border-radius: 18rpx; background: var(--cs-fill); color: var(--cs-brand-text);
  font-size: 22rpx; font-weight: 700; border: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-xs);
}
.material-copy { min-width: 0; margin-left: 20rpx; flex: 1; }
.material-title-line { display: flex; min-width: 0; align-items: flex-start; }
.material-title {
  display: -webkit-box; overflow: hidden; color: var(--cs-label);
  font-size: 29rpx; font-weight: 600; line-height: 1.45;
  -webkit-box-orient: vertical; -webkit-line-clamp: 2;
}
.recommend-stamp {
  display: flex; width: 38rpx; height: 38rpx; margin-left: 10rpx; flex: none;
  align-items: center; justify-content: center; border-radius: 10rpx;
  background: var(--cs-accent-wash); color: var(--cs-accent-text);
  font: 700 22rpx/1 "Noto Serif SC", "Songti SC", serif;
  border: 1rpx solid rgba(200, 151, 46, 0.3);
}
.material-meta { margin-top: 8rpx; overflow: hidden; color: var(--cs-label-2); font-size: 22rpx; text-overflow: ellipsis; white-space: nowrap; }
.material-index-line { display: flex; margin-top: 8rpx; align-items: center; gap: 10rpx; }
.index-badge { flex: none; padding: 2rpx 12rpx; border-radius: 999rpx; font-size: 20rpx; line-height: 1.5; font-weight: 600; }
.index-pending, .index-indexing { color: var(--cs-brand-text); background: var(--cs-brand-wash); border: 1rpx solid var(--cs-brand-line); }
.index-success { color: var(--cs-ok-text, #1B5E3C); background: var(--cs-ok-soft, #E8F5EE); }
.index-failed { color: var(--cs-danger); background: var(--cs-danger-soft); }
.index-skipped { color: var(--cs-label-2); background: var(--cs-fill); }
.index-reason { min-width: 0; overflow: hidden; color: var(--cs-label-2); font-size: 20rpx; text-overflow: ellipsis; white-space: nowrap; }
.material-progress { margin-top: 8rpx; color: var(--cs-brand-soft); font-size: 22rpx; }
.material-row-actions { display: flex; margin-left: 14rpx; align-items: center; gap: 10rpx; }
.material-more {
  display: flex; min-height: 88rpx; width: 68rpx; align-items: center; justify-content: center;
  border-radius: 50%; color: var(--cs-label-2); font-size: 32rpx;
  transition: background var(--cs-transition-fast);
}
.material-more:active { background: var(--cs-fill); }
.material-deliver {
  display: flex; flex: none; align-self: center; padding: 12rpx 28rpx;
  align-items: center; justify-content: center; border-radius: 999rpx;
  background: var(--cs-fill); color: var(--cs-brand-text); font-size: 24rpx;
  font-weight: 700; line-height: normal; text-align: center;
  border: 1rpx solid var(--cs-border-card);
  transition: all var(--cs-transition-fast);
}
.material-deliver:active { transform: scale(0.96); background: var(--cs-brand-wash); }
.material-more text, .material-deliver text { text-align: center; white-space: nowrap; }
.material-deliver-busy { opacity: .5; }
.material-tip { padding: 22rpx 8rpx; color: var(--cs-label-2); font-size: 22rpx; text-align: center; }

/* 讨论区 */
.discussion-tags, .create-post-tags { display: flex; flex-wrap: wrap; gap: 14rpx; }
.discussion-tag, .create-post-tag {
  padding: 12rpx 24rpx; border-radius: 999rpx; background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card); color: var(--cs-label-2);
  font-size: 24rpx; font-weight: 500;
  transition: all var(--cs-transition-fast);
}
.discussion-tag-active, .create-post-tag-active {
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand); font-weight: 600; border-color: transparent;
}
.discussion-list { margin-top: 24rpx; overflow: hidden; border-radius: 26rpx; }
.discussion-card { padding: 28rpx 24rpx; }
.discussion-card-top { display: flex; justify-content: space-between; color: var(--cs-label-2); font-size: 22rpx; }
.discussion-card-tag {
  color: var(--cs-accent-text); font-weight: 600;
  padding: 2rpx 10rpx; border-radius: 6rpx; background: var(--cs-accent-wash);
}
.discussion-card-title { margin-top: 12rpx; color: var(--cs-label); font-size: 30rpx; font-weight: 600; line-height: 1.45; }
.discussion-card-body { margin-top: 10rpx; color: var(--cs-body); font-size: 26rpx; line-height: 1.6; }
.discussion-card-meta { margin-top: 12rpx; color: var(--cs-label-2); font-size: 22rpx; }
.load-more-button {
  display: flex; width: 260rpx; min-height: 84rpx; margin: 24rpx auto 0;
  align-items: center; justify-content: center; color: var(--cs-brand-text);
  font-size: 26rpx; font-weight: 600; border-radius: 999rpx;
  background: var(--cs-fill);
}

.create-post-mask { position: fixed; inset: 0; z-index: 50; display: flex; align-items: flex-end; background: var(--cs-scrim); backdrop-filter: blur(8px); }
.create-post-sheet {
  width: 100%; padding: 36rpx 32rpx calc(36rpx + env(safe-area-inset-bottom));
  border-radius: 36rpx 36rpx 0 0; background: var(--cs-surface);
  border-top: 1rpx solid var(--cs-border-card); box-shadow: var(--cs-shadow-lg);
  animation: cs-slideUp .25s ease both;
}
.create-post-header { display: flex; align-items: center; justify-content: space-between; }
.create-post-title-text { color: var(--cs-label); font-size: 34rpx; font-weight: 700; line-height: 1.35; }
.create-post-close { display: flex; width: 72rpx; height: 72rpx; align-items: center; justify-content: center; color: var(--cs-label-2); font-size: 40rpx; border-radius: 50%; }
.create-post-close:active { background: var(--cs-fill); }
.create-post-title, .create-post-body {
  width: 100%; margin-top: 20rpx; font-size: 28rpx; box-sizing: border-box;
  color: var(--cs-label); caret-color: var(--cs-brand-text);
  border-radius: 20rpx; background: var(--cs-fill); border: 1rpx solid var(--cs-border-subtle);
}
.create-post-title::placeholder, .create-post-body::placeholder { color: var(--cs-label-2); }
.create-post-title { height: 88rpx; padding: 0 24rpx; line-height: 88rpx; }
.create-post-body { min-height: 220rpx; padding: 22rpx 24rpx; }
.create-post-submit {
  display: flex; height: 92rpx; margin-top: 26rpx; align-items: center; justify-content: center;
  font-size: 30rpx; font-weight: 600; line-height: normal;
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand); border-radius: 24rpx;
  box-shadow: var(--cs-shadow-brand);
}
.create-post-disabled { opacity: .55; }

/* AI 助教入口：卡片高光质感 */
.ai-entry {
  display: flex;
  align-items: center;
  gap: 22rpx;
  margin-top: 26rpx;
  padding: 26rpx 28rpx;
  background: linear-gradient(135deg, rgba(23, 63, 53, 0.08) 0%, rgba(200, 151, 46, 0.08) 100%);
  border: 1rpx solid var(--cs-brand-line);
  border-radius: 26rpx;
  box-shadow: var(--cs-shadow-xs);
  transition: all var(--cs-transition-fast);
}
.ai-entry:active {
  transform: scale(0.98);
  box-shadow: var(--cs-shadow-sm);
}
.ai-entry-hover {
  opacity: 0.9;
}
.ai-entry-badge {
  flex: 0 0 72rpx;
  height: 72rpx;
  border-radius: 20rpx;
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: #FFFFFF;
  font-size: 24rpx;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
  letter-spacing: 1.5rpx;
  box-shadow: var(--cs-shadow-brand);
}
.ai-entry-copy {
  flex: 1;
  min-width: 0;
}
.ai-entry-title {
  font-size: 30rpx;
  font-weight: 700;
  color: var(--cs-label);
}
.ai-entry-sub {
  margin-top: 6rpx;
  font-size: 23rpx;
  color: var(--cs-body);
}
.ai-entry-arrow {
  font-size: 42rpx;
  color: var(--cs-brand-text);
  line-height: 1;
}
</style>
