<template>
  <view class="cs-brand-bar"></view>
  <view class="schedule-page">
    <brand-eyebrow style="margin: 0 28rpx 14rpx;" />
    <view v-if="loading" class="loading-state">
      <view class="loading-orbit"><view class="loading-dot"></view></view>
      <view class="loading-copy">正在读取个人课表…</view>
    </view>

    <view v-else-if="!schedule" class="empty-state">
      <view class="empty-visual">
        <view class="empty-week">MON</view>
        <view class="empty-card empty-card-one"></view>
        <view class="empty-card empty-card-two"></view>
        <view class="empty-card empty-card-three"></view>
        <view class="empty-number">01</view>
      </view>
      <view class="empty-kicker">MY WEEK · MY RHYTHM</view>
      <view class="empty-title">把本学期装进口袋</view>
      <view class="empty-copy">优先同步教务课表，也可以选择学校导出的 XLS 文件。个人课表只在这里展示。</view>
      <button class="sync-button" :disabled="syncing || importing" @tap="syncFromSchool">
        <text class="button-icon">↻</text>
        {{ syncing ? '正在同步…' : '同步教务课表' }}
      </button>
      <button class="xls-button" :disabled="syncing || importing" @tap="chooseLocalXls">
        <text class="button-icon">＋</text>
        {{ importing ? '正在识别…' : '选择本地 XLS' }}
      </button>
      <view class="privacy-note">课表数据保存在当前设备，不会加入发现页课程目录</view>
    </view>

    <template v-else>
      <view class="schedule-transition" :class="weekTransitionClass">
        <view class="schedule-hero">
          <view class="hero-copy">
            <view class="week-title">第 {{ currentWeek }} 周</view>
            <view class="term-label">{{ schedule.academicYear }} · {{ schedule.semester }}</view>
          </view>
          <view class="more-button" @tap="openMoreActions" aria-label="更多课表操作">
            <view class="more-dot"></view>
            <view class="more-dot"></view>
            <view class="more-dot"></view>
          </view>
        </view>

        <view class="week-strip-wrap">
        <scroll-view class="week-strip" scroll-x="true" :enhanced="true" :show-scrollbar="false" :scroll-into-view="'week-' + currentWeek">
          <view class="week-strip-inner">
            <view
              v-for="item in weeks"
              :key="item"
              :id="'week-' + item"
              class="week-pill"
              :class="{ 'week-pill-active': item === currentWeek }"
              :data-week="item"
              @tap="selectWeek"
            >第{{ item }}周</view>
          </view>
        </scroll-view>
        <view
          v-if="showBackToNow"
          class="week-now-btn"
          hover-class="week-now-btn-hover"
          :data-week="realWeek"
          @tap="selectWeek"
        >⌖ 本周</view>
        </view>

        <view class="timetable-shell" @touchstart="handleWeekTouchStart" @touchend="handleWeekTouchEnd">
          <view class="weekday-header">
            <view class="period-corner">#</view>
            <view
              v-for="day in days"
              :key="day.day"
              class="weekday-cell"
              :class="{ 'weekday-today': day.isToday, 'is-first': day.day === 1 }"
            >
              <view class="weekday-name">{{ day.label }}</view>
              <view class="weekday-date">{{ day.dateLabel }}</view>
            </view>
          </view>

          <view class="schedule-grid">
            <view class="period-rail">
              <view v-for="p in periods" :key="p" class="period-cell">{{ p }}</view>
            </view>
            <view class="day-columns">
              <view
                v-for="dayItem in days"
                :key="dayItem.day"
                class="day-column"
                :class="{ 'day-today': dayItem.isToday }"
                :style="{ height: gridHeight + 'rpx' }"
              >
                <view
                  v-for="course in dayItem.courses"
                  :key="course.id"
                  class="course-card"
                  :data-course-id="course.id"
                  @tap="openCourseDetail"
                  :style="cardStyle(course)"
                >
                  <view class="course-name">{{ course.name }}</view>
                  <view class="course-location" :class="{ 'location-compact': course.span <= 1 }">
                    <text v-if="course.locationLabel" class="location-label">{{ course.locationLabel }}</text>
                    <text class="location-room">{{ course.locationRoom || '地点未标注' }}</text>
                  </view>
                </view>
              </view>
            </view>
          </view>
        </view>
      </view>

      <view class="floating-add" @tap="openAddActions" aria-label="同步或导入课表">＋</view>
    </template>

    <view v-if="showImportConfirm" class="sheet-mask" @tap="cancelImport"></view>
    <view v-if="showImportConfirm" class="bottom-sheet import-sheet" @tap.stop>
      <view class="sheet-handle"></view>
      <view class="sheet-kicker">CHECK BEFORE SAVING</view>
      <view class="sheet-title">确认课表信息</view>
      <view class="sheet-term">{{ pendingSchedule.academicYear }} · {{ pendingSchedule.semester }}</view>
      <view class="recognized-count">
        <text class="recognized-number">{{ pendingSchedule.entries.length }}</text>
        <text> 条上课安排已识别</text>
      </view>
      <picker mode="date" :value="pendingStartDate" @change="changeStartDate">
        <view class="date-picker-row">
          <view>
            <view class="date-picker-label">第 1 周周一</view>
            <view class="date-picker-hint">用于计算每周的具体日期</view>
          </view>
          <view class="date-picker-value">{{ pendingStartDate }} ›</view>
        </view>
      </picker>
      <button class="confirm-button" @tap="confirmImport">保存个人课表</button>
      <view class="sheet-cancel" @tap="cancelImport">取消</view>
    </view>

    <view v-if="selectedCourse" class="sheet-mask" @tap="closeCourseDetail"></view>
    <view v-if="selectedCourse" class="bottom-sheet course-sheet" @tap.stop>
      <view class="sheet-handle"></view>
      <view class="course-detail-color" :style="{ background: selectedCourse.color }"></view>
      <view class="sheet-title course-detail-title">{{ selectedCourse.name }}</view>
      <view class="course-detail-grid">
        <view class="detail-item">
          <view class="detail-label">教师</view>
          <view class="detail-value">{{ selectedCourse.teacher || '未标注' }}</view>
        </view>
        <view class="detail-item">
          <view class="detail-label">地点</view>
          <view class="detail-value">{{ selectedCourse.location || '未标注' }}</view>
        </view>
        <view class="detail-item">
          <view class="detail-label">周次</view>
          <view class="detail-value">第{{ selectedCourse.weekStart }}–{{ selectedCourse.weekEnd }}周</view>
        </view>
        <view class="detail-item">
          <view class="detail-label">节次</view>
          <view class="detail-value">第{{ selectedCourse.periodStart }}–{{ selectedCourse.periodEnd }}节</view>
        </view>
      </view>
      <view class="detail-close" @tap="closeCourseDetail">知道了</view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { onShow, onUnload } from '@dcloudio/uni-app'
import { useUser, whenReady } from '@/store/user'
import {
  load, saveSchedule, saveWeek, clear,
  buildWeekView, resolveOpeningWeek, withTermStartDate
} from '@/utils/personalSchedule'

interface ScheduleCourse {
  id: string
  name: string
  span: number
  top: number
  color?: string
  locationLabel?: string
  locationRoom?: string
  teacher?: string
  location?: string
  weekStart?: number
  weekEnd?: number
  periodStart?: number
  periodEnd?: number
  topRpx?: number
  heightRpx?: number
}

interface ScheduleDay {
  day: number
  label: string
  dateLabel: string
  isToday: boolean
  courses: ScheduleCourse[]
}

interface Schedule {
  academicYear?: string
  semester?: string
  termStartDate?: string
  entries: any[]
  skipped?: number
}

interface WeekView {
  currentWeek: number
  maxWeek: number
  weeks: number[]
  periods: Array<string | number>
  days: ScheduleDay[]
}

interface StoredSchedule {
  schedule?: Schedule
  currentWeek?: number
}

const userState = useUser()
const ROW_HEIGHT = 128

const loading = ref(true)
const schedule = ref<Schedule | null>(null)
const currentWeek = ref(1)
const maxWeek = ref(1)
const weeks = ref<number[]>([])

/** 真实「本周」：按学期第一周日期推算；算不出（学期日期缺失/超出范围）返回 null */
const realWeek = computed(() => {
  const sched = schedule.value
  if (!sched || !weeks.value.length) return null
  const start = sched.termStartDate || defaultTermStart(sched)
  if (!start) return null
  const startDate = new Date(start + 'T12:00:00')
  if (Number.isNaN(startDate.getTime())) return null
  const today = new Date()
  today.setHours(12, 0, 0, 0)
  const diffDays = Math.floor((today.getTime() - startDate.getTime()) / 86400000)
  const week = Math.floor(diffDays / 7) + 1
  if (!Number.isFinite(week) || week < 1 || week > weeks.value.length) return null
  return week
})

/** 只有看的是别的周、且本周可算出来时，才显示「回到本周」 */
const showBackToNow = computed(() => realWeek.value != null && currentWeek.value !== realWeek.value)
const periods = ref<Array<string | number>>([])
const days = ref<ScheduleDay[]>([])
const gridHeight = ref(0)
const syncing = ref(false)
const importing = ref(false)
const pendingSchedule = ref<Schedule>({ entries: [] })
const pendingStartDate = ref('')
const showImportConfirm = ref(false)
const selectedCourse = ref<ScheduleCourse | null>(null)
const weekTransitionClass = ref('')

let pageAlive = false
let weekTouchStart: { x: number; y: number } | null = null

function formatDateOnly(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}
function currentWeekMonday(): string {
  const date = new Date()
  const mondayOffset = (date.getDay() + 6) % 7
  date.setDate(date.getDate() - mondayOffset)
  return formatDateOnly(date)
}

function mondayOfWeekContaining(year: number, month: number, day: number): string {
  const date = new Date(year, month - 1, day, 12)
  const mondayOffset = (date.getDay() + 6) % 7
  date.setDate(date.getDate() - mondayOffset)
  return formatDateOnly(date)
}

/**
 * 推断「第 1 周周一」的默认值：按教务的学年/学期推算，而不是用「今天这一周的周一」。
 *  - 第一学期（秋季）：9 月 1 日所在周的周一；2026-2027 即 2026-08-31
 *  - 第二学期（春季）：3 月 1 日所在周的周一
 * 只有学年缺失时才退回当前周周一。
 */
function defaultTermStart(sched?: Schedule | null): string {
  const yearMatch = String((sched && sched.academicYear) || '').match(/^(20\d{2})/)
  if (!yearMatch) return currentWeekMonday()
  const startYear = Number(yearMatch[1])
  const semester = String((sched && sched.semester) || '')
  if (/二|下|春/.test(semester)) {
    return mondayOfWeekContaining(startYear + 1, 3, 1)
  }
  return mondayOfWeekContaining(startYear, 9, 1)
}

onShow(() => {
  pageAlive = true
  ensureReady()
})

onUnload(() => {
  pageAlive = false
  weekTouchStart = null
})

async function ensureReady(): Promise<void> {
  await whenReady()
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  const stored = load() as StoredSchedule | null
  if (!stored) {
    loading.value = false
    schedule.value = null
    return
  }
  applyStoredSchedule(stored)
}

function applyStoredSchedule(stored: StoredSchedule | null): void {
  if (!stored || !stored.schedule) {
    loading.value = false
    schedule.value = null
    return
  }
  const openingWeek = resolveOpeningWeek(stored.schedule, formatDateOnly(new Date()), stored.currentWeek) as number
  schedule.value = stored.schedule
  currentWeek.value = openingWeek
  refreshView(stored.schedule, openingWeek)
  if (openingWeek !== stored.currentWeek) saveWeek(openingWeek)
  loading.value = false
}

function refreshView(sched: Schedule | null = schedule.value, week: number = currentWeek.value): void {
  if (!sched) return
  const view = buildWeekView(sched, week) as WeekView
  currentWeek.value = view.currentWeek
  maxWeek.value = view.maxWeek
  weeks.value = view.weeks
  periods.value = view.periods
  days.value = view.days.map((day) => ({
    ...day,
    courses: day.courses.map((course) => ({
      ...course,
      topRpx: course.top * ROW_HEIGHT + 8,
      heightRpx: course.span * ROW_HEIGHT - 16
    }))
  }))
  gridHeight.value = view.periods.length * ROW_HEIGHT
}

function cardStyle(course: ScheduleCourse): string {
  return `top: ${course.topRpx}rpx; height: ${course.heightRpx}rpx; background: ${course.color}`
}

function selectWeek(e: any): void {
  const week = Number(e.currentTarget.dataset.week)
  animateToWeek(week)
}

function handleWeekTouchStart(e: any): void {
  if (!schedule.value) return
  const touch = e && e.touches && e.touches[0]
  if (!touch) return
  weekTouchStart = { x: Number(touch.clientX), y: Number(touch.clientY) }
}
function handleWeekTouchEnd(e: any): void {
  const start = weekTouchStart
  weekTouchStart = null
  if (!start) return
  const touch = e && e.changedTouches && e.changedTouches[0]
  if (!touch) return
  const deltaX = Number(touch.clientX) - start.x
  const deltaY = Number(touch.clientY) - start.y
  if (Math.abs(deltaX) < 54 || Math.abs(deltaX) <= Math.abs(deltaY)) return
  animateToWeek(currentWeek.value + (deltaX < 0 ? 1 : -1))
}

function animateToWeek(requestedWeek: number): void {
  if (!schedule.value) return
  const numericWeek = Number(requestedWeek)
  if (!Number.isFinite(numericWeek)) return
  const targetWeek = Math.max(1, Math.min(maxWeek.value, numericWeek))
  if (targetWeek === currentWeek.value) return
  refreshView(schedule.value, targetWeek)
  try { saveWeek(targetWeek) } catch (e) { uni.showToast({ title: '周次保存失败', icon: 'none' }) }
}

// ─── 同步教务（需要学校统一身份认证，H5 暂未接入） ───
function syncFromSchool(): void {
  uni.showModal({
    title: '教务同步暂未开放',
    content: '教务系统同步需要学校统一身份认证，当前版本请先用「选择本地 XLS」导入教务导出的课表文件。',
    confirmText: '我知道了',
    showCancel: false
  })
}

// ─── 本地 XLS 导入（纯前端解析，文件不会上传服务器） ───
function chooseLocalXls(): void {
  if (syncing.value || importing.value) return
  if (typeof document === 'undefined' || !document.createElement) {
    uni.showToast({ title: '当前环境不支持选择文件', icon: 'none' })
    return
  }
  const input = document.createElement('input')
  input.type = 'file'
  input.accept = '.xls,.xlsx,application/vnd.ms-excel,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
  input.onchange = async (event: Event) => {
    const target = event.target as HTMLInputElement
    const file = target.files && target.files[0]
    input.value = ''
    if (!file) return
    importing.value = true
    uni.showLoading({ title: '正在识别课表…', mask: true })
    try {
      // xlsx 体积大（~300KB），只在真正选文件时加载，避免首开课表页就背上它
      const { parseScheduleFile } = await import('@/utils/xlsScheduleParser')
      const parsed = (await parseScheduleFile(file)) as Schedule
      uni.hideLoading()
      importing.value = false
      if (!pageAlive) return
      pendingSchedule.value = parsed
      pendingStartDate.value = defaultTermStart(parsed)
      showImportConfirm.value = true
      if (parsed.skipped) {
        uni.showToast({ title: `识别 ${parsed.entries.length} 条，跳过 ${parsed.skipped} 行`, icon: 'none' })
      }
    } catch (error) {
      uni.hideLoading()
      importing.value = false
      uni.showModal({
        title: '这个文件没能识别',
        content: error instanceof Error && error.message ? error.message : '请确认是教务导出的课表 XLS 文件',
        showCancel: false,
        confirmText: '我知道了'
      })
    }
  }
  input.click()
}

function openAddActions(): void {
  uni.showActionSheet({
    itemList: ['导入本地 XLS'],
    success: ({ tapIndex }) => {
      if (tapIndex === 0) chooseLocalXls()
    }
  })
}

function openMoreActions(): void {
  uni.showActionSheet({
    itemList: ['重新设置第一周日期', '清空课表'],
    success: ({ tapIndex }) => {
      if (tapIndex === 0) resetStartDate()
      if (tapIndex === 1) clearSchedule()
    }
  })
}

function resetStartDate(): void {
  if (!schedule.value) return
  pendingSchedule.value = schedule.value
  pendingStartDate.value = schedule.value.termStartDate || currentWeekMonday()
  showImportConfirm.value = true
}

async function clearSchedule(): Promise<void> {
  if (!schedule.value) return
  try {
    const res = await new Promise<{ confirm?: boolean }>((resolve) => uni.showModal({
      title: '清空个人课表', content: '清空后需要重新同步或导入 XLS，确定继续？', confirmText: '清空', confirmColor: '#D45A52', success: (r) => resolve(r), fail: () => resolve({ confirm: false })
    }))
    if (!res.confirm || !pageAlive) return
    clear()
    schedule.value = null
    currentWeek.value = 1
    maxWeek.value = 1
    weeks.value = []
    periods.value = []
    days.value = []
    gridHeight.value = 0
    selectedCourse.value = null
  } catch (e) {}
}

function changeStartDate(e: any): void {
  pendingStartDate.value = String(e.detail.value ?? '')
}

function cancelImport(): void {
  pendingSchedule.value = { entries: [] }
  pendingStartDate.value = ''
  showImportConfirm.value = false
}

async function confirmImport(): Promise<void> {
  const pending = pendingSchedule.value
  if (!pending || !pendingStartDate.value) {
    uni.showToast({ title: '请选择第 1 周周一日期', icon: 'none' })
    return
  }
  try {
    const sched = withTermStartDate(pending, pendingStartDate.value) as Schedule
    const openingWeek = resolveOpeningWeek(sched, formatDateOnly(new Date()), 1) as number
    saveSchedule(sched, openingWeek)
    pendingSchedule.value = { entries: [] }
    pendingStartDate.value = ''
    showImportConfirm.value = false
    applyStoredSchedule(load() as StoredSchedule | null)
    uni.showToast({ title: '个人课表已保存', icon: 'success' })
  } catch (error) {
    uni.showToast({ title: error instanceof Error && error.message ? error.message : '课表保存失败', icon: 'none' })
  }
}

function openCourseDetail(e: any): void {
  const courseId = e.currentTarget.dataset.courseId as string | undefined
  let selected: ScheduleCourse | null = null
  for (const day of days.value) {
    selected = day.courses.find((course) => course.id === courseId) || null
    if (selected) break
  }
  if (selected) selectedCourse.value = selected
}

function closeCourseDetail(): void {
  selectedCourse.value = null
}
</script>

<style scoped>
.schedule-page { min-height: 100vh; padding-top: calc(env(safe-area-inset-top) + 12rpx); padding-bottom: calc(140rpx + env(safe-area-inset-bottom)); background: var(--cs-page-bg); color: var(--cs-label); }
.loading-state, .empty-state { display: flex; min-height: 86vh; padding: 54rpx 44rpx; flex-direction: column; align-items: center; justify-content: center; }
.loading-orbit { position: relative; width: 72rpx; height: 72rpx; border: 3rpx solid var(--cs-border); border-radius: 50%; animation: spin 2.4s linear infinite; }
@keyframes spin { 100% { transform: rotate(360deg); } }
.loading-dot { position: absolute; top: -6rpx; left: 27rpx; width: 14rpx; height: 14rpx; border-radius: 50%; background: var(--cs-brand-fill); box-shadow: 0 0 12rpx rgba(23, 63, 53, 0.4); }
.loading-copy { margin-top: 24rpx; color: var(--cs-label-2); font-size: 26rpx; letter-spacing: 1rpx; }
.empty-visual { position: relative; width: 288rpx; height: 224rpx; margin-bottom: 40rpx; overflow: hidden; border: 1rpx solid var(--cs-border-card); border-radius: 24rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-card); }
.empty-visual::after { position: absolute; top: 0; bottom: 0; left: 62rpx; width: 1rpx; background: var(--cs-border); content: ''; }
.empty-week { position: absolute; top: 26rpx; left: 18rpx; color: var(--cs-brand-text); font-size: 22rpx; font-weight: 750; letter-spacing: 2rpx; writing-mode: vertical-rl; }
.empty-number { position: absolute; right: 14rpx; bottom: -16rpx; color: rgba(23, 63, 53, 0.08); font-family: "Songti SC", "STSong", serif; font-size: 116rpx; font-weight: 700; user-select: none; }
.empty-card { position: absolute; left: 80rpx; height: 44rpx; border-radius: 12rpx; box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.06); }
.empty-card-one { top: 26rpx; width: 168rpx; background: linear-gradient(135deg, #6F8779, #5b7365); }
.empty-card-two { top: 86rpx; width: 130rpx; background: linear-gradient(135deg, #C2A354, #b09142); }
.empty-card-three { top: 146rpx; width: 152rpx; background: linear-gradient(135deg, #9EAF9F, #8a9c8b); }
.empty-kicker, .sheet-kicker { color: var(--cs-accent); font-size: 22rpx; font-weight: 700; letter-spacing: 3rpx; text-align: center; }
.empty-title { margin-top: 14rpx; color: var(--cs-brand-text); font-family: "Songti SC", "STSong", "SimSun", serif; font-size: 44rpx; font-weight: 700; text-align: center; letter-spacing: 1rpx; }
.empty-copy { max-width: 580rpx; margin-top: 18rpx; color: var(--cs-label-2); font-size: 26rpx; line-height: 1.7; text-align: center; }
.sync-button, .xls-button, .confirm-button { display: flex; width: 100%; height: 92rpx; align-items: center; justify-content: center; border-radius: 26rpx; font-size: 28rpx; font-weight: 600; line-height: normal; transition: all 0.2s cubic-bezier(0.2, 0.8, 0.2, 1); }
.sync-button { margin-top: 40rpx; background: var(--cs-brand-fill-gradient); color: var(--cs-on-brand); box-shadow: var(--cs-shadow-brand); }
.sync-button:active { transform: scale(0.985); }
.xls-button { margin-top: 18rpx; border: 1rpx solid var(--cs-border); background: var(--cs-surface); color: var(--cs-brand-text); box-shadow: var(--cs-shadow-xs); }
.xls-button:active { background: var(--cs-fill); transform: scale(0.985); }
.sync-button[disabled], .xls-button[disabled] { opacity: 0.55; box-shadow: none; }
.button-icon { margin-right: 12rpx; font-size: 32rpx; }
.privacy-note { margin-top: 24rpx; color: var(--cs-label-2); font-size: 22rpx; line-height: 1.55; text-align: center; }
.schedule-transition { transition: opacity 180ms ease; }
.week-leave-left, .week-leave-right { pointer-events: none; }
.schedule-hero { display: flex; padding: 26rpx 32rpx 22rpx; align-items: center; justify-content: space-between; border-top: 0; }
.hero-copy { min-width: 0; }
.week-title { color: var(--cs-brand-text); font-family: "Songti SC", "STSong", "SimSun", serif; font-size: 52rpx; font-weight: 700; line-height: 1.1; letter-spacing: 0.5rpx; }
.term-label { margin-top: 10rpx; color: var(--cs-label-2); font-size: 24rpx; }
.more-button { display: flex; width: 72rpx; height: 72rpx; flex: none; flex-direction: column; align-items: center; justify-content: center; border: 1rpx solid var(--cs-border-subtle); border-radius: 22rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-xs); transition: all 0.2s ease; }
.more-button:active { transform: scale(0.94); background: var(--cs-fill); }
.more-dot { width: 7rpx; height: 7rpx; margin: 3rpx 0; border-radius: 50%; background: var(--cs-brand-text); }
.week-strip-wrap { display: flex; align-items: center; gap: 12rpx; }
.week-strip { flex: 1; min-width: 0; padding: 8rpx 0 20rpx; white-space: nowrap; }
.week-strip-inner { display: inline-flex; padding: 0 28rpx; gap: 14rpx; }
.week-now-btn { flex: none; display: flex; height: 60rpx; margin-right: 28rpx; margin-bottom: 12rpx; padding: 0 24rpx; align-items: center; border: 1rpx solid var(--cs-brand-line); border-radius: 999rpx; background: var(--cs-surface); color: var(--cs-brand-text); font-size: 22rpx; font-weight: 600; box-shadow: var(--cs-shadow-xs); transition: all 0.2s ease; }
.week-now-btn:active, .week-now-btn-hover { background: var(--cs-brand-wash); transform: scale(0.96); }
.week-pill { display: flex; width: 140rpx; height: 72rpx; align-items: center; justify-content: center; border: 1rpx solid transparent; border-radius: 999rpx; background: var(--cs-fill); color: var(--cs-body); font-size: 24rpx; transition: all 0.2s cubic-bezier(0.2, 0.8, 0.2, 1); }
.week-pill-active { background: var(--cs-brand-fill-gradient); color: var(--cs-on-brand); font-weight: 600; box-shadow: var(--cs-shadow-sm); }
.timetable-shell { overflow: hidden; border: 1rpx solid var(--cs-border-card); border-radius: 24rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-card); }
.weekday-header { display: grid; grid-template-columns: 68rpx repeat(7, minmax(0, 1fr)); border-bottom: 2rpx solid var(--cs-border); background: var(--cs-fill); }
.period-corner, .weekday-cell { display: flex; min-width: 0; height: 90rpx; padding: 10rpx 2rpx; flex-direction: column; align-items: center; justify-content: center; text-align: center; }
.period-corner { color: var(--cs-brand-text); font-size: 26rpx; font-weight: 700; font-family: "Songti SC", "STSong", serif; opacity: 0.8; }
.weekday-name { overflow: hidden; max-width: 100%; color: var(--cs-label); font-size: 24rpx; font-weight: 600; white-space: nowrap; }
.weekday-date { margin-top: 4rpx; color: var(--cs-label-2); font-size: 20rpx; font-variant-numeric: tabular-nums; }
.weekday-cell { border-left: 1rpx solid var(--cs-border); }
.weekday-cell.is-first { border-left: none; }
.weekday-today { background: rgba(200, 151, 46, 0.08); box-shadow: inset 0 -6rpx var(--cs-accent); }
.weekday-today .weekday-name { color: var(--cs-brand-text); font-weight: 750; }
.weekday-today .weekday-date { color: var(--cs-accent); font-weight: 700; }
.schedule-grid { display: flex; background: var(--cs-surface); }
.period-rail { width: 68rpx; flex: none; background: var(--cs-fill); }
.period-cell { display: flex; height: 128rpx; align-items: center; justify-content: center; border-bottom: 1rpx solid var(--cs-border); color: var(--cs-brand-text); font-family: "Songti SC", "STSong", serif; font-size: 28rpx; font-weight: 700; opacity: 0.85; }
.day-columns { display: flex; min-width: 0; flex: 1; }
.day-column { position: relative; min-width: 0; flex: 1; border-left: 1rpx solid var(--cs-border); background-color: var(--cs-surface); background-image: repeating-linear-gradient(to bottom, transparent 0 126rpx, var(--cs-border) 126rpx 128rpx); }
.day-today { background-color: rgba(23, 63, 53, 0.02); }
.course-card { position: absolute; right: 4rpx; left: 4rpx; display: flex; flex-direction: column; overflow: hidden; padding: 10rpx 8rpx; border: 1rpx solid rgba(23, 35, 29, 0.16); border-radius: 14rpx; box-shadow: 0 4rpx 10rpx rgba(0, 0, 0, 0.06); transition: transform 0.15s ease, box-shadow 0.15s ease; backdrop-filter: saturate(1.1); }
.course-card:active { transform: scale(0.96); box-shadow: 0 1rpx 4rpx rgba(0, 0, 0, 0.1); }
.course-name { display: -webkit-box; overflow: hidden; color: #15221b; font-size: 22rpx; font-weight: 750; line-height: 1.3; word-break: break-all; -webkit-box-orient: vertical; -webkit-line-clamp: 5; text-shadow: 0 1rpx 0 rgba(255, 255, 255, 0.4); }
/* 地点分两行：上面楼名（可省略），下面房号（完整显示、不换行不截断） */
.course-location { margin-top: auto; padding-top: 6rpx; color: #15221b; line-height: 1.2; }
.location-label { display: block; overflow: hidden; font-size: 18rpx; font-weight: 600; opacity: .75; text-overflow: ellipsis; white-space: nowrap; }
.location-room { display: block; overflow: hidden; font-size: 22rpx; font-weight: 750; letter-spacing: 0.5rpx; text-overflow: ellipsis; white-space: nowrap; }
/* 单节课的卡片高度不够，只保留房号 */
.location-compact .location-label { display: none; }
.floating-add { position: fixed; right: 32rpx; bottom: calc(var(--window-bottom) + 32rpx + env(safe-area-inset-bottom)); z-index: 20; display: flex; width: 104rpx; height: 104rpx; align-items: center; justify-content: center; border: 0; border-radius: 32rpx; background: var(--cs-brand-fill-gradient); color: var(--cs-on-brand); font-size: 52rpx; box-shadow: 0 12rpx 36rpx rgba(23, 63, 53, 0.38); transition: transform 0.2s cubic-bezier(0.2, 0.8, 0.2, 1); }
.floating-add:active { transform: scale(0.92); }
.sheet-mask { position: fixed; z-index: 40; inset: 0; background: var(--cs-scrim); backdrop-filter: blur(4rpx); }
.bottom-sheet { position: fixed; right: 0; bottom: 0; left: 0; z-index: 41; padding: 20rpx 36rpx calc(36rpx + env(safe-area-inset-bottom)); border-top: 1rpx solid var(--cs-border-subtle); border-radius: 36rpx 36rpx 0 0; background: var(--cs-surface); box-shadow: 0 -16rpx 48rpx rgba(0, 0, 0, 0.12); }
.sheet-handle { width: 80rpx; height: 8rpx; margin: 0 auto 28rpx; border-radius: 999rpx; background: var(--cs-border); }
.sheet-title { margin-top: 8rpx; color: var(--cs-brand-text); font-family: "Songti SC", "STSong", "SimSun", serif; font-size: 38rpx; font-weight: 700; text-align: center; }
.sheet-term { margin-top: 10rpx; color: var(--cs-label-2); font-size: 24rpx; text-align: center; }
.recognized-count { display: flex; margin-top: 28rpx; padding: 22rpx; align-items: baseline; justify-content: center; border: 1rpx solid var(--cs-border-subtle); border-radius: 22rpx; background: var(--cs-fill); color: var(--cs-body); font-size: 24rpx; }
.recognized-number { margin-right: 8rpx; color: var(--cs-brand-text); font-family: "Songti SC", "STSong", serif; font-size: 40rpx; font-weight: 700; }
.date-picker-row { display: flex; min-height: 104rpx; margin-top: 18rpx; padding: 22rpx 26rpx; align-items: center; justify-content: space-between; border: 1rpx solid var(--cs-border-subtle); border-radius: 22rpx; background: var(--cs-fill); }
.date-picker-label { color: var(--cs-label); font-size: 28rpx; font-weight: 600; }
.date-picker-hint { margin-top: 6rpx; color: var(--cs-label-2); font-size: 22rpx; }
.date-picker-value { color: var(--cs-brand-text); font-size: 26rpx; font-weight: 600; }
.confirm-button { margin-top: 28rpx; background: var(--cs-brand-fill-gradient); color: var(--cs-on-brand); box-shadow: var(--cs-shadow-brand); }
.confirm-button:active { transform: scale(0.985); }
.sheet-cancel, .detail-close { padding: 26rpx 0 8rpx; color: var(--cs-label-2); font-size: 26rpx; text-align: center; transition: color 0.15s ease; }
.sheet-cancel:active, .detail-close:active { color: var(--cs-brand-text); }
.course-detail-color { width: 80rpx; height: 10rpx; margin: 0 auto 20rpx; border-radius: 999rpx; box-shadow: 0 2rpx 6rpx rgba(0, 0, 0, 0.1); }
.course-detail-title { margin: 0 auto; padding: 0 26rpx; line-height: 1.35; }
.course-detail-grid { display: grid; margin-top: 28rpx; grid-template-columns: 1fr 1fr; gap: 14rpx; }
.detail-item { min-height: 116rpx; padding: 22rpx; border: 1rpx solid var(--cs-border-subtle); border-radius: 22rpx; background: var(--cs-fill); box-shadow: var(--cs-shadow-xs); }
.detail-label { color: var(--cs-label-2); font-size: 22rpx; }
.detail-value { margin-top: 8rpx; color: var(--cs-label); font-size: 26rpx; font-weight: 650; line-height: 1.45; }
.detail-close { margin-top: 10rpx; color: var(--cs-brand-text); font-weight: 650; }
</style>
