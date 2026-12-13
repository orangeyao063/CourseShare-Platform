<template>
  <view class="cs-brand-bar"></view>
  <view class="page-shell discover-page">
    <brand-eyebrow style="margin-bottom: 14rpx;" />
    <!-- 板块分段：课程 / 考研 / 考公 -->
    <view class="board-switch">
      <view
        v-for="item in boards"
        :key="item.value"
        class="board-option"
        :class="{ 'board-option-active': filters.board === item.value }"
        :data-board="item.value"
        @tap="switchBoard"
      >{{ item.label }}</view>
    </view>

    <view class="discover-header">
      <view>
        <view class="page-kicker">{{ boardKicker }}</view>
        <view class="page-title cs-page-title">{{ boardTitle }}</view>
        <view class="page-description">{{ boardDescription }}</view>
      </view>
      <view class="course-total">
        <view class="total-number">{{ total }}</view>
        <view class="total-label">{{ boardUnit }}</view>
      </view>
    </view>

    <view class="search-box">
      <view class="search-icon"></view>
      <input
        class="search-input"
        type="text"
        :value="filters.keyword"
        :placeholder="boardIsCourse ? '搜索课程、教师或院系' : '搜索专题或科目'"
        placeholder-class="search-placeholder"
        confirm-type="search"
        @input="handleSearchInput"
        @confirm="handleSearchConfirm"
        @blur="onSearchBlur"
        :focus="searchFocused"
      />
      <view
        v-if="filters.keyword"
        class="search-clear"
        @tap="clearSearch"
      >✕</view>
    </view>

    <!-- 筛选维度随板块变 -->
    <view class="filter-bar">
      <picker
        v-if="boardIsCourse"
        class="filter-chip-wrap"
        mode="selector"
        :range="filterOptions.depts"
        @change="onDeptFilterChange"
      >
        <view class="filter-chip" :class="{ 'filter-active': filters.dept !== '全部院系' }">
          <text class="filter-text">{{ filters.dept }}</text>
          <text class="filter-chevron">⌄</text>
        </view>
      </picker>
      <view
        v-if="!boardIsCourse"
        class="filter-chip"
        :class="{ 'filter-active': filters.subject !== '全部科目' }"
        data-key="subject"
        @tap="openFilter"
      >
        <text class="filter-text">{{ filters.subject }}</text>
        <text class="filter-chevron">⌄</text>
      </view>
      <view
        class="filter-chip"
        :class="{ 'filter-active': filters.type !== '全部类型' }"
        data-key="type"
        @tap="openFilter"
      >
        <text class="filter-text">{{ filters.type }}</text>
        <text class="filter-chevron">⌄</text>
      </view>
    </view>

    <view class="section-heading course-heading">
      <view class="heading-main">
        <view class="section-kicker">{{ boardIsCourse ? 'ALL COURSES' : 'ALL TOPICS' }}</view>
        <view class="section-title cs-section-title">{{ boardTitle }} · {{ total }}</view>
      </view>
      <view class="heading-actions">
        <button
          v-if="hasActiveFilter"
          class="clear-filter-button"
          @tap="clearAllFilters"
        >清除</button>
        <button
          v-if="showCreateEntry"
          class="course-add-button"
          hover-class="course-add-button-active"
          @tap="openCreateModal"
        >
          <text class="course-add-plus" aria-hidden="true"></text>
          <text class="course-add-label">新建专题</text>
        </button>
      </view>
    </view>

    <view v-if="initialLoading" class="course-list">
      <view
        v-for="i in skeletons"
        :key="i"
        class="course-card cs-paper"
      >
        <view class="skeleton course-cover"></view>
        <view class="course-info">
          <view class="skeleton skeleton-name"></view>
          <view class="skeleton skeleton-line"></view>
          <view class="skeleton skeleton-line small"></view>
        </view>
      </view>
    </view>

    <view v-else-if="empty" class="empty-state">
      <view class="empty-mark">
        <view class="empty-search-icon"></view>
      </view>
      <view class="empty-title">{{ boardIsCourse ? '没有找到匹配课程' : '这个板块还没有匹配的专题' }}</view>
      <view class="empty-description">
        {{ boardIsCourse ? '换个关键词，或清除筛选条件后再试试' : '换个科目或关键词，也可以自己新建一个专题' }}
      </view>
      <view class="empty-action" hover-class="empty-action-hover" @tap="clearAllFilters">清除全部条件</view>
    </view>

    <view v-else class="course-list">
      <view
        v-for="item in courses"
        :key="item._id"
        class="course-card cs-paper"
        :data-course-id="item._id"
        @tap="openCourse"
      >
        <view class="course-cover" :class="'cover-' + item.coverTheme">
          <image
            v-if="item.coverImage"
            class="cover-image"
            :src="item.coverImage"
            mode="aspectFill"
          />
          <view v-else class="cover-grid"></view>
          <text v-if="!item.coverImage" class="cover-initial">{{ item.coverLabel }}</text>
        </view>

        <view class="course-info">
          <view class="course-name">{{ item.name }}</view>
          <view class="course-meta">
            <text v-if="item.board === 'kaoyan' || item.board === 'kaogong'">{{ item.subject || '未分科目' }}</text>
            <text v-else>{{ item.dept || '未填写院系' }}</text>
          </view>
          <view class="course-bottom">
            <view class="material-count">
              <view class="material-dot"></view>
              {{ item.materialCount }} 份资料
            </view>
            <view v-if="!boardIsCourse" class="semester-text">备考资料</view>
          </view>
        </view>
        <view
          class="course-favorite"
          :class="{ 'is-on': item.favorited }"
          :data-course-id="item._id"
          @tap.stop="toggleCourseFavorite"
          :aria-label="item.favorited ? '取消收藏课程' : '收藏课程'"
        >
          {{ item.favorited ? '★' : '☆' }}
        </view>
        <view class="course-arrow">›</view>
      </view>
    </view>

    <view v-if="!initialLoading && !empty" class="list-footer">
      <view class="footer-end">
        <view class="footer-line"></view>
        <text>共 {{ total }} {{ boardUnit }}</text>
        <view class="footer-line"></view>
      </view>
    </view>

    <!-- 新建备考专题弹窗（课程统一由管理端维护，移动端不提供新建课程） -->
    <view v-if="createVisible" class="create-mask" @tap="closeCreateModal">
      <view class="create-sheet" @tap.stop>
        <view class="create-title">新建备考专题</view>
        <view class="create-tip">备考专题由同学共建；建好后资料照常走上传、下载、收藏与举报</view>

        <template v-if="createForm.board !== 'course'">
          <view class="create-field">
            <view class="create-label">所属板块 <text class="create-required">*</text></view>
            <view class="board-switch board-switch-form">
              <view
                v-for="item in createBoardOptions"
                :key="item.value"
                class="board-option board-option-sm"
                :class="{ 'board-option-active': createForm.board === item.value }"
                :data-board="item.value"
                @tap="onCreateBoardChange"
              >{{ item.label }}</view>
            </view>
          </view>
        </template>

        <view class="create-field">
          <view class="create-label">{{ createForm.board === 'course' ? '课程名' : '专题名' }} <text class="create-required">*</text></view>
          <input
            class="create-input"
            :value="createForm.name"
            data-field="name"
            maxlength="40"
            :placeholder="createForm.board === 'course' ? '如：高等数学（上）' : '如：考研政治 核心考点'"
            placeholder-class="create-placeholder"
            @input="onCreateFieldInput"
          />
        </view>

        <template v-if="createForm.board === 'course'">
          <view class="create-field">
            <view class="create-label">教师（选填）</view>
            <input
              class="create-input"
              :value="createForm.teacher"
              data-field="teacher"
              maxlength="20"
              placeholder="授课教师姓名（可留空）"
              placeholder-class="create-placeholder"
              @input="onCreateFieldInput"
            />
          </view>

          <view class="create-row">
            <picker
              class="create-picker"
              :range="createDeptOptions"
              @change="onCreateDeptChange"
            >
              <view class="create-picker-value" :class="{ 'create-picker-empty': !createForm.dept }">
                {{ createForm.dept || '选择院系 *' }}
              </view>
            </picker>
            <picker
              class="create-picker"
              :range="createSemesterOptions"
              @change="onCreateSemesterChange"
            >
              <view class="create-picker-value" :class="{ 'create-picker-empty': !createForm.semester }">
                {{ createForm.semester || '选择学期 *' }}
              </view>
            </picker>
          </view>

          <view class="create-field">
            <view class="create-label">学分（选填）</view>
            <input
              class="create-input create-input-credits"
              type="digit"
              :value="createForm.credits"
              data-field="credits"
              maxlength="13"
              placeholder="如：1.5"
              placeholder-class="create-placeholder"
              @input="onCreateFieldInput"
            />
          </view>
        </template>

        <template v-else>
          <view class="create-field">
            <view class="create-label">科目（选填）</view>
            <view class="create-row">
              <picker
                class="create-picker"
                :range="createSubjectOptions"
                @change="onCreateSubjectChange"
              >
                <view class="create-picker-value" :class="{ 'create-picker-empty': !createForm.subject }">
                  {{ createForm.subject || '选择科目' }}
                </view>
              </picker>
            </view>
          </view>
        </template>

        <view class="create-field">
          <view class="create-label">简介（选填）</view>
          <textarea
            class="create-textarea"
            :value="createForm.description"
            data-field="description"
            maxlength="200"
            auto-height
            placeholder="一句话介绍这门课（≤200 字）"
            placeholder-class="create-placeholder"
            @input="onCreateFieldInput"
          />
        </view>

        <view class="create-field">
          <view class="create-label">封面（选填）</view>
          <view class="theme-grid">
            <view
              v-for="item in themeOptions"
              :key="item"
              class="theme-swatch"
              :class="['theme-' + item, createForm.coverTheme === item && !createForm.coverImage ? 'theme-selected' : '']"
              :data-theme="item"
              @tap="onSelectTheme"
            >
              <text v-if="createForm.coverTheme === item && !createForm.coverImage" class="theme-check">✓</text>
            </view>
          </view>
          <view class="cover-upload-row">
            <button class="cover-upload-button" @tap="onChooseCover">
              {{ createForm.coverImage ? '重新上传封面' : '上传自定义封面' }}
            </button>
            <button
              v-if="createForm.coverImage"
              class="cover-remove-button"
              @tap="onRemoveCover"
            >移除</button>
          </view>
          <image
            v-if="createForm.coverImage"
            class="cover-preview"
            :src="createForm.coverImage"
            mode="aspectFill"
          />
        </view>

        <button
          class="create-submit"
          :class="{ 'create-submit-disabled': creating }"
          @tap="submitCreate"
        >
          {{ creating ? '正在创建…' : '创建专题' }}
        </button>
        <view class="create-cancel" @tap="closeCreateModal">取消</view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { onShow, onPullDownRefresh, onUnload } from '@dcloudio/uni-app'
import {
  listCourses, listColleges, createCourse
} from '@/api'
import { useUser, whenReady, getFlag } from '@/store/user'
import {
  prepareCourseCard,
  boardMeta,
  getSubjectOptions,
  getCourseFilterOptions,
  searchAndFilterCourses,
  findCourseByKey,
  suggestDuplicateCourse,
  normalizeCourseInput,
  COURSE_THEMES,
  BOARD_VALUES,
  BOARD_LABELS
} from '@/utils/course'
import { toggleFavorite, listFavoriteIds } from '@/utils/favorites'

interface CourseCard {
  _id: string
  id?: string
  name?: string
  teacher?: string
  dept?: string
  semester?: string
  credits?: number | string
  description?: string
  coverTheme?: string
  coverImage?: string
  coverLabel?: string
  board?: string
  subject?: string
  materialCount?: number
  favorited?: boolean
}

interface Filters {
  keyword: string
  dept: string
  type: string
  board: string
  subject: string
  semester?: string
}

interface FilterOptions {
  depts: string[]
  semesters: string[]
  types: string[]
}

interface CreateForm {
  name: string
  teacher: string
  dept: string
  semester: string
  credits: string
  description: string
  coverTheme: string
  coverImage: string
  board: string
  subject: string
}

interface BoardOption {
  value: string
  label: string
}

interface BoardMeta {
  kicker: string
  title: string
  description: string
  isCourse: boolean
  unit: string
}

interface NormalizedResult {
  ok: boolean
  error?: string
  course: any
}

interface DuplicateSuggestion {
  course: CourseCard
}

const userState = useUser()

const DEFAULT_FILTERS: Filters = {
  keyword: '',
  dept: '全部院系',
  type: '全部类型',
  board: 'course',
  subject: '全部科目'
}
const EMPTY_FORM: CreateForm = {
  name: '', teacher: '', dept: '', semester: '', credits: '', description: '',
  coverTheme: 'violet', coverImage: '', board: 'course', subject: ''
}
const CREATE_COOLDOWN_MS = 30 * 1000

const initialized = ref(false)
const initialLoading = ref(true)
const empty = ref(false)
const skeletons = [1, 2, 3, 4]
const courses = ref<CourseCard[]>([])
const searchFocused = ref(false)
const filters = ref<Filters>({ ...DEFAULT_FILTERS })
const filterOptions = ref<FilterOptions>({ depts: [], semesters: [], types: [] })
const boards: BoardOption[] = (BOARD_VALUES as string[]).map((value) => ({
  value,
  label: (BOARD_LABELS as Record<string, string>)[value] || value
}))
// 新建弹窗的「所属板块」不提供「课程」：课程从课程目录页直接新建，无需在此选择
const createBoardOptions = boards.filter((b) => b.value !== 'course')
const boardKicker = ref('COURSE CATALOG')
const boardTitle = ref('课程目录')
const boardDescription = ref('按课程查找校内共享资料')
const boardIsCourse = ref(true)
const boardUnit = ref('门课程')
const subjectOptions = ref<string[]>([])
const showCreateEntry = ref(false)
const total = ref(0)
const favoritedIds = ref<string[]>([])
const createVisible = ref(false)
const creating = ref(false)
const createForm = ref<CreateForm>({ ...EMPTY_FORM })
const themeOptions: string[] = COURSE_THEMES as string[]
const createDeptOptions = ref<string[]>([])
const createSemesterOptions = ref<string[]>([])
const createSubjectOptions = ref<string[]>([])

const hasActiveFilter = computed(() => {
  const f = filters.value
  return Boolean(f.keyword || f.dept !== '全部院系' || f.subject !== '全部科目' || f.type !== '全部类型')
})

let pageAlive = false
let coursePool: CourseCard[] = []
let colleges: any[] = []
let searchTimer: ReturnType<typeof setTimeout> | null = null
let favoriteSaving = false
let lastCreateAt = 0

onShow(() => {
  pageAlive = true
  consumeSearchIntent()
  ensurePageReady()
  syncFavorites()
})

onUnload(() => {
  pageAlive = false
  clearSearchTimer()
})

onPullDownRefresh(async () => {
  await whenReady()
  if (!userState.user) {
    uni.stopPullDownRefresh()
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  reloadPool()
  uni.stopPullDownRefresh()
})

function consumeSearchIntent(): void {
  if (!getFlag('discoverSearchRequested')) return
  const state = useUser() as { flags: Record<string, boolean> }
  state.flags.discoverSearchRequested = false
  searchFocused.value = true
}

async function ensurePageReady(): Promise<void> {
  await whenReady()
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  if (!initialized.value) {
    initializePage()
  } else {
    syncCreateEntry()
  }
}

async function reloadPool(): Promise<void> {
  await loadPool()
  if (pageAlive) loadFirstPage()
}

async function loadPool(): Promise<void> {
  try {
    const list = await listCourses(0, 200)
    coursePool = (Array.isArray(list) ? (list as CourseCard[]) : []).map(
      (c) => prepareCourseCard(c) as CourseCard
    )
  } catch (e) {
    console.warn('[discover] 读取课程目录失败', e)
    coursePool = []
  }
  try {
    const cols = await listColleges()
    colleges = Array.isArray(cols) ? cols : []
  } catch (e) {
    colleges = []
  }
}

async function initializePage(): Promise<void> {
  await loadPool()
  filterOptions.value = getCourseFilterOptions(coursePool, colleges) as FilterOptions
  initialized.value = true
  applyBoardMeta()
  loadFirstPage()
}

function applyBoardMeta(): void {
  const board = filters.value.board || 'course'
  const meta = boardMeta(board) as BoardMeta
  boardKicker.value = meta.kicker
  boardTitle.value = meta.title
  boardDescription.value = meta.description
  boardIsCourse.value = meta.isCourse
  boardUnit.value = meta.unit
  subjectOptions.value = getSubjectOptions(board) as string[]
  showCreateEntry.value = canCreateBoard(board)
}

function canCreateBoard(board?: string): boolean {
  // 课程统一由管理后台维护，移动端不再提供「新建课程」入口；
  // 考研 / 考公专题仍允许登录用户自建。
  const meta = boardMeta(board || 'course') as BoardMeta
  if (meta.isCourse) return false
  return Boolean(userState.user)
}

function syncCreateEntry(): void {
  showCreateEntry.value = canCreateBoard(filters.value.board)
}

function switchBoard(e: any): void {
  const board = e.currentTarget.dataset.board as string | undefined
  if (!board || board === filters.value.board) return
  clearSearchTimer()
  filters.value = { ...DEFAULT_FILTERS, board, keyword: filters.value.keyword }
  applyBoardMeta()
  loadFirstPage()
}

function getFilteredCourses(): CourseCard[] {
  return searchAndFilterCourses(coursePool, filters.value) as CourseCard[]
}

function decorateCourses(items: CourseCard[]): CourseCard[] {
  const ids = new Set(favoritedIds.value)
  return (items || []).map((item) => ({ ...item, favorited: ids.has(item._id) }))
}

function syncFavorites(): void {
  favoritedIds.value = listFavoriteIds() as string[]
  courses.value = decorateCourses(courses.value)
}

async function toggleCourseFavorite(e: any): Promise<void> {
  const courseId = e.currentTarget.dataset.courseId as string | undefined
  if (!courseId) return
  if (!userState.user) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    return
  }
  if (favoriteSaving) return
  favoriteSaving = true
  try {
    const result = toggleFavorite(courseId) as { ok: boolean; code?: string }
    if (!result.ok) {
      uni.showToast({ title: '收藏操作失败', icon: 'none' })
      return
    }
    const ids = new Set(favoritedIds.value)
    if (result.code === 'added') ids.add(courseId)
    else ids.delete(courseId)
    favoritedIds.value = [...ids]
    courses.value = decorateCourses(courses.value)
    uni.showToast({ title: result.code === 'added' ? '已收藏课程' : '已取消收藏', icon: 'none' })
  } catch (error) {
    uni.showToast({ title: error instanceof Error && error.message ? error.message : '收藏操作失败', icon: 'none' })
  } finally {
    favoriteSaving = false
  }
}

function loadFirstPage(): void {
  const list = getFilteredCourses()
  favoritedIds.value = listFavoriteIds() as string[]
  courses.value = decorateCourses(list.map((c) => (c._id ? c : (prepareCourseCard(c) as CourseCard))))
  total.value = list.length
  initialLoading.value = false
  empty.value = list.length === 0
}

function handleSearchInput(e: any): void {
  const keyword = String(e.detail.value ?? '')
  filters.value.keyword = keyword
  clearSearchTimer()
  searchTimer = setTimeout(() => {
    searchTimer = null
    loadFirstPage()
  }, 250)
}

function handleSearchConfirm(e: any): void {
  clearSearchTimer()
  filters.value.keyword = String(e.detail.value ?? '')
  loadFirstPage()
}

function clearSearch(): void {
  clearSearchTimer()
  filters.value.keyword = ''
  loadFirstPage()
}

function onSearchBlur(): void {
  searchFocused.value = false
}

function clearSearchTimer(): void {
  if (searchTimer) {
    clearTimeout(searchTimer)
    searchTimer = null
  }
}

function onDeptFilterChange(e: any): void {
  const index = Number(e.detail.value)
  const value = filterOptions.value.depts[index]
  if (!value || value === filters.value.dept) return
  filters.value.dept = value
  loadFirstPage()
}

function openFilter(e: any): void {
  const key = e.currentTarget.dataset.key as 'semester' | 'type' | 'subject' | undefined
  if (!key) return
  const options = key === 'subject'
    ? subjectOptions.value
    : key === 'semester'
      ? filterOptions.value.semesters
      : filterOptions.value.types
  if (!options || options.length === 0) return
  uni.showActionSheet({
    itemList: options,
    success: (result) => {
      const value = options[result.tapIndex]
      if (!value || value === filters.value[key]) return
      filters.value[key] = value
      loadFirstPage()
    }
  })
}

function clearAllFilters(): void {
  clearSearchTimer()
  const board = filters.value.board || 'course'
  filters.value = { ...DEFAULT_FILTERS, board }
  applyBoardMeta()
  loadFirstPage()
}

function openCourse(e: any): void {
  const courseId = e.currentTarget.dataset.courseId as string | undefined
  if (!courseId) return
  uni.navigateTo({
    url: `/pages/course/courseDetail?courseId=${encodeURIComponent(courseId)}`,
    fail: () => uni.showToast({ title: '暂时无法打开课程，请重试', icon: 'none' })
  })
}

// ─── 新建课程 ───
function openCreateModal(): void {
  if (!userState.user) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    return
  }
  if (!canCreateBoard(filters.value.board)) {
    uni.showToast({ title: '请先登录后再新建专题', icon: 'none' })
    return
  }
  const board = filters.value.board || 'course'
  createForm.value = { ...EMPTY_FORM, board }
  createDeptOptions.value = [...filterOptions.value.depts]
  createSemesterOptions.value = filterOptions.value.semesters.filter((v) => v !== '全部学期')
  createSemesterOptions.value.push('其他')
  createSubjectOptions.value = (getSubjectOptions(board) as string[]).filter((item) => item !== '全部科目')
  createVisible.value = true
}

function closeCreateModal(): void {
  if (creating.value) return
  createVisible.value = false
  createForm.value = { ...EMPTY_FORM }
}

function onCreateFieldInput(e: any): void {
  const key = e.currentTarget.dataset.field as keyof CreateForm | undefined
  if (!key) return
  createForm.value[key] = String(e.detail.value ?? '')
}

function onCreateDeptChange(e: any): void {
  const index = Number(e.detail.value)
  const value = createDeptOptions.value[index]
  if (value) createForm.value.dept = value
}

function onCreateSemesterChange(e: any): void {
  const index = Number(e.detail.value)
  const value = createSemesterOptions.value[index]
  if (value) createForm.value.semester = value
}

function onCreateBoardChange(e: any): void {
  const board = e.currentTarget.dataset.board as string | undefined
  if (!board || board === createForm.value.board) return
  createForm.value.board = board
  createForm.value.subject = ''
  createSubjectOptions.value = (getSubjectOptions(board) as string[]).filter((item) => item !== '全部科目')
}

function onCreateSubjectChange(e: any): void {
  const index = Number(e.detail.value)
  const value = createSubjectOptions.value[index]
  if (value) createForm.value.subject = value
}

function onSelectTheme(e: any): void {
  createForm.value.coverTheme = String(e.currentTarget.dataset.theme || '')
  createForm.value.coverImage = ''
}

function onChooseCover(): void {
  uni.chooseImage({
    count: 1,
    success: (res) => {
      const tempPath = res.tempFilePaths && res.tempFilePaths[0]
      if (tempPath) createForm.value.coverImage = tempPath
    }
  })
}

function onRemoveCover(): void {
  createForm.value.coverImage = ''
}

function submitCreate(): void {
  if (creating.value) return
  const user = userState.user as { teacherCertified?: boolean } | null
  if (!user) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    return
  }
  if (Date.now() - lastCreateAt < CREATE_COOLDOWN_MS) {
    uni.showToast({ title: '操作太频繁，稍后再试', icon: 'none' })
    return
  }
  const form = createForm.value
  const normalized = normalizeCourseInput({
    name: form.name, teacher: form.teacher, dept: form.dept, semester: form.semester,
    credits: form.credits, description: form.description, coverTheme: form.coverTheme,
    coverImage: form.coverImage, board: form.board, subject: form.subject
  }, user.teacherCertified ? 'teacher' : 'user') as NormalizedResult
  if (!normalized.ok) {
    uni.showToast({ title: normalized.error || '请检查填写内容', icon: 'none' })
    return
  }
  const input = normalized.course
  const exact = findCourseByKey(coursePool, input) as CourseCard | null
  const fuzzy = suggestDuplicateCourse(coursePool, input) as DuplicateSuggestion[]
  const candidate = exact || (fuzzy.length ? fuzzy[0].course : null)
  if (candidate) {
    uni.showModal({
      title: '可能已是同一门课',
      content: `已有「${candidate.name}」，是否与它为同一门课程？`,
      confirmText: '去查看',
      cancelText: '继续创建',
      success: (res) => {
        if (res.confirm) {
          closeCreateModal()
          openCourse({ currentTarget: { dataset: { courseId: candidate._id } } })
        } else {
          finalizeCreate(input)
        }
      }
    })
    return
  }
  finalizeCreate(input)
}

async function finalizeCreate(input: any): Promise<void> {
  creating.value = true
  try {
    const saved = (await createCourse(input)) as { board?: string; id?: string; _id?: string } | null
    lastCreateAt = Date.now()
    createVisible.value = false
    createForm.value = { ...EMPTY_FORM }
    uni.showToast({ title: '创建成功', icon: 'success' })
    await reloadPool()
    const createdBoard = (saved && saved.board) || filters.value.board
    if (createdBoard && createdBoard !== filters.value.board) {
      filters.value = { ...DEFAULT_FILTERS, board: createdBoard }
      applyBoardMeta()
    }
    const newId = saved && (saved.id || saved._id)
    if (newId) {
      setTimeout(() => {
        if (pageAlive) openCourse({ currentTarget: { dataset: { courseId: newId } } })
      }, 350)
    }
  } catch (error) {
    console.error('[CourseShare] 创建课程失败', error)
    const msg = error instanceof Error && error.message ? error.message : '创建失败，请重试'
    uni.showToast({ title: msg, icon: 'none' })
  } finally {
    creating.value = false
  }
}
</script>

<style scoped>
.discover-page { min-height: 100vh; background: var(--cs-page-bg); color: var(--cs-label); padding: calc(env(safe-area-inset-top) + 24rpx) 32rpx 80rpx; max-width: 960rpx; margin: 0 auto; }
.discover-header { display: flex; align-items: flex-end; justify-content: space-between; }
.page-kicker, .section-kicker { color: var(--cs-label-2); font-size: 22rpx; font-weight: 700; letter-spacing: 2rpx; }
.page-title { margin-top: 8rpx; font-weight: 700; }
.page-description { margin-top: 10rpx; color: var(--cs-label-2); font-size: 25rpx; line-height: 1.6; }
.course-total { min-width: 100rpx; text-align: right; }
.total-number { color: var(--cs-accent); font: 700 48rpx/1 "Noto Serif SC", "Songti SC", serif; }
.total-label { margin-top: 6rpx; color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; }

.search-box {
  display: flex; height: 92rpx; margin-top: 28rpx; padding: 0 26rpx;
  align-items: center; border-radius: 24rpx; background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card); box-shadow: var(--cs-shadow-xs);
  transition: all var(--cs-transition-fast);
}
.search-box:focus-within {
  border-color: var(--cs-brand-line);
  box-shadow: 0 0 0 4rpx var(--cs-brand-wash);
}
.search-icon { width: 26rpx; height: 26rpx; margin-right: 16rpx; border: 2rpx solid var(--cs-label-2); border-radius: 50%; }
.search-input { min-width: 0; height: 92rpx; flex: 1; color: var(--cs-label); font-size: 28rpx; }
.search-placeholder { color: var(--cs-label-2); }
.search-clear { display: flex; width: 64rpx; height: 64rpx; align-items: center; justify-content: center; color: var(--cs-label-2); font-size: 28rpx; }

.board-switch {
  display: flex; margin: 26rpx 0 28rpx; padding: 6rpx;
  border-radius: 999rpx; background: var(--cs-fill);
  border: 1rpx solid var(--cs-border-subtle);
}
.board-option {
  display: flex; min-height: 68rpx; flex: 1; align-items: center; justify-content: center;
  border-radius: 999rpx; color: var(--cs-label-2); font-size: 26rpx; font-weight: 500;
  transition: all var(--cs-transition-fast);
}
.board-option-active {
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand); font-weight: 600;
  box-shadow: var(--cs-shadow-brand);
}

.filter-bar { display: flex; margin-top: 16rpx; gap: 14rpx; overflow: hidden; }
.filter-chip-wrap, .filter-chip { min-width: 0; flex: 1; }
.filter-chip {
  display: flex; min-height: 74rpx; padding: 0 20rpx; align-items: center; justify-content: center;
  border-radius: 999rpx; background: var(--cs-surface); color: var(--cs-label-2);
  font-size: 24rpx; font-weight: 500; border: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-xs);
  transition: all var(--cs-transition-fast);
}
.filter-chip:active { transform: scale(0.97); }
.filter-active {
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand); font-weight: 600; border-color: transparent;
  box-shadow: var(--cs-shadow-brand);
}
.filter-text { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.filter-chevron { margin-left: 8rpx; font-size: 20rpx; }

.section-heading { display: flex; min-height: 100rpx; margin-top: 24rpx; align-items: center; justify-content: space-between; gap: 20rpx; }
.heading-main { min-width: 0; flex: 1; }
.heading-main .section-title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.heading-actions { display: flex; flex: none; align-items: center; gap: 14rpx; }
.course-add-button, .clear-filter-button {
  display: inline-flex; min-height: 70rpx; align-items: center; justify-content: center;
  border-radius: 999rpx; font-size: 24rpx; font-weight: 600; letter-spacing: .5rpx;
  line-height: 1; white-space: nowrap;
  transition: all var(--cs-transition-fast);
}
.clear-filter-button { padding: 0 26rpx; background: var(--cs-fill); color: var(--cs-label-2); font-weight: 500; }
.course-add-button {
  gap: 10rpx; padding: 0 28rpx 0 24rpx;
  border: 1rpx solid var(--cs-action-line);
  background: var(--cs-action-bg);
  color: var(--cs-brand-text);
  box-shadow: var(--cs-shadow-sm);
}
.course-add-button:active, .course-add-button-active {
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: #FFFFFF; transform: scale(.97);
  box-shadow: var(--cs-shadow-brand);
}
.course-add-plus { position: relative; display: block; width: 18rpx; height: 18rpx; flex: none; }
.course-add-plus::before, .course-add-plus::after { content: ''; position: absolute; top: 50%; left: 50%; border-radius: 2rpx; background: currentColor; transform: translate(-50%, -50%); }
.course-add-plus::before { width: 18rpx; height: 3rpx; }
.course-add-plus::after { width: 3rpx; height: 18rpx; }
.course-add-label { line-height: 1; }

.course-list { overflow: hidden; }
.course-card {
  display: flex; min-height: 140rpx; margin-bottom: 20rpx; padding: 24rpx 22rpx;
  align-items: center; border-radius: 26rpx;
}
.course-cover {
  position: relative; display: flex; width: 92rpx; height: 92rpx; flex: none;
  align-items: center; justify-content: center; overflow: hidden; border-radius: 22rpx;
  background: var(--cs-brand-fill); color: var(--cs-on-brand);
  border: 1rpx solid var(--cs-border-card); box-shadow: var(--cs-shadow-xs);
}
.course-cover.skeleton { background: var(--cs-fill); }
.cover-image { width: 100%; height: 100%; }
.cover-grid { position: absolute; inset: 0; background: rgba(255, 255, 255, 0.04); }
.cover-initial { position: relative; z-index: 1; color: #FFFFFF; font: 700 34rpx/1 "Noto Serif SC", "Songti SC", serif; }
.course-info { min-width: 0; margin-left: 22rpx; flex: 1; }
.course-name { overflow: hidden; color: var(--cs-label); font-size: 30rpx; font-weight: 700; text-overflow: ellipsis; white-space: nowrap; line-height: 1.35; }
.course-meta, .course-bottom { margin-top: 8rpx; color: var(--cs-label-2); font-size: 24rpx; }
.course-bottom { display: flex; justify-content: space-between; align-items: center; }
.semester-text { color: var(--cs-label-2); font-size: 22rpx; }
.material-count { display: flex; align-items: center; }
.material-dot { width: 10rpx; height: 10rpx; margin-right: 8rpx; border-radius: 50%; background: var(--cs-accent); }
.course-arrow { margin-left: 14rpx; color: var(--cs-label-2); font-size: 34rpx; opacity: 0.6; }
.course-favorite {
  display: flex; width: 72rpx; height: 72rpx; flex: none; margin-left: 8rpx;
  align-items: center; justify-content: center; color: var(--cs-border);
  font-size: 38rpx; transition: all var(--cs-transition-fast);
}
.course-favorite:active { transform: scale(1.15); }
.course-favorite.is-on { color: var(--cs-accent); text-shadow: 0 0 8rpx rgba(200, 151, 46, 0.4); }
.skeleton-name { width: 56%; height: 28rpx; border-radius: 20rpx; }
.skeleton-line { width: 78%; height: 20rpx; margin-top: 12rpx; border-radius: 20rpx; }
.skeleton-line.small { width: 38%; }
.empty-state { padding: 72rpx 24rpx; border: 0; border-radius: 20rpx; background: var(--cs-surface); text-align: center; }
.empty-mark { display: flex; width: 108rpx; height: 108rpx; margin: 0 auto 24rpx; align-items: center; justify-content: center; border-radius: 50%; background: var(--cs-fill); }
.empty-search-icon { width: 34rpx; height: 34rpx; border: 3rpx solid var(--cs-label-2); border-radius: 50%; }
.empty-title { color: var(--cs-label); font-size: 30rpx; font-weight: 600; }
.empty-description { margin-top: 10rpx; color: var(--cs-label-2); font-size: 24rpx; }
/* 空状态行动按钮：改为品牌实心胶囊（原本是 <button> 吃 uni 默认灰底+细边框，三个板块都发灰） */
.empty-action {
  display: inline-flex;
  min-height: 76rpx;
  margin: 30rpx auto 0;
  padding: 0 52rpx;
  align-items: center;
  justify-content: center;
  border-radius: 999rpx;
  background: var(--cs-brand-fill);
  color: var(--cs-on-brand);
  font-size: 26rpx;
  font-weight: 600;
  letter-spacing: .5rpx;
  line-height: 1;
  box-shadow: 0 6rpx 18rpx rgba(23, 63, 53, .18);
  transition: transform .18s ease, background-color .18s ease, box-shadow .18s ease;
}
.empty-action-hover {
  background: var(--cs-brand-soft);
  box-shadow: 0 3rpx 10rpx rgba(23, 63, 53, .16);
  transform: scale(.98);
}
.list-footer, .footer-end { display: flex; min-height: 92rpx; align-items: center; justify-content: center; color: var(--cs-label-2); font-size: 24rpx; }
.footer-line { width: 50rpx; height: 1rpx; margin: 0 12rpx; background: var(--cs-border); }
.create-mask { position: fixed; inset: 0; z-index: 50; display: flex; align-items: flex-end; background: var(--cs-scrim); }
.create-sheet { width: 100%; max-height: 88vh; padding: 32rpx 30rpx calc(30rpx + env(safe-area-inset-bottom)); overflow-y: auto; border-radius: 28rpx 28rpx 0 0; background: var(--cs-page-bg); }
.create-title { color: var(--cs-label); font-size: 34rpx; font-weight: 600; line-height: 1.45; }
.create-tip { margin-top: 8rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.5; }
.create-field, .create-row { margin-top: 20rpx; }
.board-switch-form { margin: 0; }
.board-option-sm { min-height: 68rpx; font-size: 24rpx; }
.create-row { display: flex; gap: 14rpx; }
.create-label { margin-bottom: 10rpx; color: var(--cs-label-2); font-size: 24rpx; }
.create-required { color: var(--cs-danger); }
.create-input, .create-textarea, .create-picker-value { width: 100%; min-height: 84rpx; padding: 0 22rpx; border: 0; border-radius: 20rpx; background: var(--cs-fill); color: var(--cs-label); font-size: 28rpx; box-sizing: border-box; }
.create-textarea { min-height: 140rpx; padding-top: 18rpx; line-height: 1.5; }
.create-picker { min-width: 0; flex: 1; }
.create-picker-value { display: flex; align-items: center; }
.create-placeholder, .create-picker-empty { color: var(--cs-label-2); }
.create-input-credits { width: 180rpx; }
.theme-grid { display: flex; gap: 12rpx; flex-wrap: wrap; }
.theme-swatch { display: flex; width: 60rpx; height: 60rpx; align-items: center; justify-content: center; border: 3rpx solid transparent; border-radius: 16rpx; background: var(--cs-fill); }
/* 12 个封面主题色（低饱和、彼此可辨）：色块与课程卡片封面共用同一套，避免「选了什么颜色看不出来」 */
.cover-violet, .theme-violet { background: #6A4B91; }
.cover-blue, .theme-blue { background: #365C89; }
.cover-indigo, .theme-indigo { background: #46568B; }
.cover-green, .theme-green { background: #386949; }
.cover-orange, .theme-orange { background: #8D4F30; }
.cover-rose, .theme-rose { background: #8D405A; }
.cover-slate, .theme-slate { background: #4D5D6D; }
.cover-cyan, .theme-cyan { background: #2C6570; }
.cover-teal, .theme-teal { background: #2A655B; }
.cover-amber, .theme-amber { background: #765616; }
.cover-yellow, .theme-yellow { background: #66591C; }
.cover-purple, .theme-purple { background: #764980; }
.theme-selected { border-color: var(--cs-brand-text); box-shadow: 0 0 0 3rpx rgba(255, 255, 255, 0.28); }
.theme-check { color: #FFFAF0; font-size: 24rpx; text-shadow: 0 1rpx 3rpx rgba(0, 0, 0, 0.55); }
.cover-upload-row { display: flex; margin-top: 14rpx; align-items: center; gap: 14rpx; }
.cover-upload-button, .cover-remove-button { min-height: 72rpx; padding: 0 22rpx; border-radius: 20rpx; font-size: 24rpx; line-height: normal; }
.cover-upload-button { border: 0; background: var(--cs-fill); color: var(--cs-brand-text); }
.cover-remove-button { background: var(--cs-danger-soft); color: var(--cs-danger); }
.cover-preview { width: 160rpx; height: 110rpx; margin-top: 14rpx; border: 0; border-radius: 16rpx; }
.create-submit { width: 100%; min-height: 88rpx; margin-top: 28rpx; border-radius: 24rpx; background: var(--cs-brand-fill); color: var(--cs-on-brand); font-size: 30rpx; line-height: normal; }
.create-submit-disabled { opacity: .55; }
.create-cancel { display: flex; min-height: 76rpx; align-items: center; justify-content: center; color: var(--cs-label-2); font-size: 26rpx; }
</style>
