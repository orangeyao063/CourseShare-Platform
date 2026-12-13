<template>
  <view class="countdown-page">
    <cs-nav />
    <view class="page-shell">
      <view class="countdown-header">
        <view>
          <view class="page-kicker">EXAM LEDGER</view>
          <view class="cs-page-title">考试倒计时</view>
        </view>
        <button class="countdown-heading-action" @tap="openAddExam">添加考试</button>
        <view class="page-description">把复习节点记在清晰的时间线上</view>
      </view>

      <view v-if="loading" class="loading-state">
        <view class="skeleton countdown-skeleton"></view>
        <view class="skeleton countdown-skeleton"></view>
      </view>

      <block v-else>
        <view v-if="!exams.length" class="empty-state cs-paper">
          <view class="empty-title">还没有考试安排</view>
          <view class="empty-description">点击页首“添加考试”，把复习节点记在时间线上。</view>
        </view>

        <view v-else class="exam-list">
          <view
            v-for="item in exams"
            :key="item._id"
            class="exam-card cs-paper"
            @tap="openEditExam"
            :data-exam-id="item._id"
          >
            <view class="exam-left" :class="{ 'exam-left-expired': item.expired }">
              <view v-if="item.expired" class="exam-days exam-expired">已结束</view>
              <view v-else-if="item.days <= 3" class="exam-days exam-urgent">{{ item.days }}</view>
              <view v-else-if="item.days <= 7" class="exam-days exam-medium">{{ item.days }}</view>
              <view v-else class="exam-days exam-normal">{{ item.days }}</view>
              <view class="exam-days-label">{{ item.days === 0 ? '今天' : item.expired ? '' : '天' }}</view>
            </view>
            <view class="exam-right">
              <view class="exam-name">{{ item.examName }}</view>
              <view class="exam-course">{{ item.courseName }}</view>
              <view class="exam-date">{{ item.dateLabel }}</view>
              <view v-if="!item.expired" class="exam-countdown">{{ item.countdownText }}</view>
            </view>
          </view>

          <view v-if="hasExpired" class="exam-divider">
            <view class="divider-line"></view>
            <text class="divider-text">已结束</text>
            <view class="divider-line"></view>
          </view>
        </view>
      </block>

      <view v-if="showForm" class="exam-form-mask" @tap="hideForm">
        <view class="exam-form-sheet" @tap.stop>
          <view class="exam-form-header">
            <view class="exam-form-title">{{ editingExamId ? '编辑考试' : '添加考试' }}</view>
            <button class="exam-form-close" @tap="hideForm">×</button>
          </view>
          <picker mode="selector" :range="courseNames" range-key="name" :value="selectedCourseIndex" @change="selectCourse">
            <view class="exam-form-item">
              <view class="exam-form-label">课程</view>
              <view class="exam-form-value">{{ selectedCourseName || '请选择课程' }}</view>
            </view>
          </picker>
          <view class="exam-form-item">
            <view class="exam-form-label">名称</view>
            <input class="exam-form-input" placeholder="考试名称" maxlength="50" :value="formExamName" @input="onExamNameInput" />
          </view>
          <picker mode="date" :value="formExamDate" @change="selectDate">
            <view class="exam-form-item">
              <view class="exam-form-label">日期</view>
              <view class="exam-form-value">{{ formExamDate || '请选择日期' }}</view>
            </view>
          </picker>
          <picker mode="time" :value="formExamTime" @change="selectTime">
            <view class="exam-form-item">
              <view class="exam-form-label">时间</view>
              <view class="exam-form-value">{{ formExamTime || '请选择时间' }}</view>
            </view>
          </picker>
          <view v-if="formError" class="exam-form-error">{{ formError }}</view>
          <view class="exam-form-footer">
            <button v-if="editingExamId" class="exam-form-delete" @tap="confirmDeleteExam">删除</button>
            <button class="exam-form-submit" @tap="submitExam">保存</button>
          </view>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow, onHide, onUnload, onPullDownRefresh } from '@dcloudio/uni-app'
import { listCourses } from '@/api'
import { useUser, whenReady } from '@/store/user'
import {
  loadExams, addExam, updateExam, deleteExam,
  sortExams, getDaysUntil, getRemaining, formatExamDate, formatCountdown,
  combineDateTime, splitDateTime
} from '@/utils/exams'

interface CourseOption {
  id: string
  name: string
}

interface Exam {
  _id: string
  courseId: string
  courseName: string
  examName: string
  examDate: string
  days?: number
  expired?: boolean
  dateLabel?: string
  countdownText?: string
}

interface DecoratedExam extends Exam {
  days: number
  expired: boolean
  dateLabel: string
  countdownText: string
}

const userState = useUser()

const loading = ref(true)
const exams = ref<DecoratedExam[]>([])
const hasExpired = ref(false)
const showForm = ref(false)
const editingExamId = ref('')
const courseNames = ref<CourseOption[]>([])
const selectedCourseIndex = ref(0)
const selectedCourseName = ref('')
const formExamName = ref('')
const formExamDate = ref('')
const formExamTime = ref('')
const formError = ref('')
const formSubmitting = ref(false)

let pageAlive = false
let ticker: ReturnType<typeof setInterval> | null = null

onLoad(() => {
  pageAlive = true
  initCourses()
  loadExamsData()
})
onShow(() => {
  if (pageAlive && !loading.value) loadExamsData()
})
onHide(() => stopTicker())
onUnload(() => {
  pageAlive = false
  stopTicker()
})
onPullDownRefresh(async () => {
  await loadExamsData()
  uni.stopPullDownRefresh()
})

async function initCourses(): Promise<void> {
  try {
    const list = await listCourses(0, 200)
    const arr = Array.isArray(list) ? (list as Array<{ id?: string; name?: string }>) : []
    courseNames.value = arr.map((c) => ({ id: String(c.id || ''), name: String(c.name || '') }))
  } catch (e) {
    courseNames.value = []
  }
}

async function loadExamsData(): Promise<void> {
  if (!pageAlive) return
  loading.value = true
  await whenReady()
  if (!pageAlive) return
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  const raw = loadExams() as Exam[]
  const decorated = (sortExams(raw) as Exam[]).map((e) => decorateOne(e, Date.now()))
  hasExpired.value = decorated.some((e) => e.expired)
  exams.value = decorated
  loading.value = false
  startTicker()
}

function decorateOne(exam: Exam, nowTs: number): DecoratedExam {
  const remaining = getRemaining(exam.examDate, nowTs)
  return {
    ...exam,
    days: Number(getDaysUntil(exam.examDate)) || 0,
    expired: !!(remaining && remaining.expired),
    dateLabel: String(formatExamDate(exam.examDate) || ''),
    countdownText: String(formatCountdown(remaining) || '')
  }
}

function refreshCountdowns(): void {
  if (!pageAlive || !exams.value.length) return
  const now = Date.now()
  exams.value = exams.value.map((e) => decorateOne(e, now))
}

function startTicker(): void {
  stopTicker()
  if (!pageAlive) return
  ticker = setInterval(refreshCountdowns, 1000)
}
function stopTicker(): void {
  if (ticker) {
    clearInterval(ticker)
    ticker = null
  }
}

function openAddExam(): void {
  if (!userState.user) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    return
  }
  showForm.value = true
  editingExamId.value = ''
  selectedCourseIndex.value = 0
  selectedCourseName.value = courseNames.value[0] ? courseNames.value[0].name : ''
  formExamName.value = ''
  formExamDate.value = ''
  formExamTime.value = ''
  formError.value = ''
}
function openEditExam(e: any): void {
  const examId = e.currentTarget.dataset.examId as string | undefined
  const exam = exams.value.find((x) => x._id === examId)
  if (!exam) return
  const courseIndex = courseNames.value.findIndex((c) => c.id === exam.courseId)
  const dt = splitDateTime(exam.examDate) as { date: string; time: string }
  showForm.value = true
  editingExamId.value = examId || ''
  selectedCourseIndex.value = courseIndex >= 0 ? courseIndex : 0
  selectedCourseName.value = exam.courseName
  formExamName.value = exam.examName
  formExamDate.value = dt.date
  formExamTime.value = dt.time
  formError.value = ''
}
function hideForm(): void {
  showForm.value = false
}

function selectCourse(e: any): void {
  const index = Number(e.detail.value)
  const course = courseNames.value[index]
  selectedCourseIndex.value = index
  selectedCourseName.value = course ? course.name : ''
}
function onExamNameInput(e: any): void {
  formExamName.value = String(e.detail.value ?? '')
}
function selectDate(e: any): void {
  formExamDate.value = String(e.detail.value ?? '')
}
function selectTime(e: any): void {
  formExamTime.value = String(e.detail.value ?? '')
}

async function submitExam(): Promise<void> {
  if (formSubmitting.value) return
  const course = courseNames.value[selectedCourseIndex.value]
  if (!course) {
    formError.value = '请选择课程'
    return
  }
  const examName = (formExamName.value || '').trim()
  if (!examName) {
    formError.value = '考试名称不能为空'
    return
  }
  const examDate = combineDateTime(formExamDate.value, formExamTime.value) as string
  if (!examDate) {
    formError.value = '请选择考试日期和时间'
    return
  }
  formSubmitting.value = true
  try {
    if (editingExamId.value) {
      updateExam(editingExamId.value, {
        courseId: course.id,
        courseName: course.name,
        examName,
        examDate
      })
    } else {
      addExam({
        courseId: course.id,
        courseName: course.name,
        examName,
        examDate
      })
    }
    hideForm()
    uni.showToast({ title: '已保存', icon: 'success' })
    await loadExamsData()
  } catch (err) {
    formError.value = err instanceof Error && err.message ? err.message : '保存失败'
  } finally {
    formSubmitting.value = false
  }
}

function confirmDeleteExam(): void {
  if (!pageAlive) return
  uni.showModal({
    title: '删除考试',
    content: '确认删除这个倒计时吗？',
    confirmColor: '#d84b5b',
    success: async (result) => {
      if (!pageAlive || !result.confirm) return
      deleteExam(editingExamId.value)
      hideForm()
      uni.showToast({ title: '已删除', icon: 'success' })
      await loadExamsData()
    }
  })
}
</script>

<style scoped>
.countdown-page { background: var(--cs-page-bg); color: var(--cs-label); }
.page-shell { min-height: 100vh; padding: 30rpx 32rpx 80rpx; box-sizing: border-box; }
.countdown-header {
  display: grid; padding-bottom: 28rpx;
  grid-template-columns: minmax(0, 1fr) max-content; column-gap: 22rpx;
  align-items: start;
}
.page-kicker { margin-bottom: 10rpx; color: var(--cs-accent); font-size: 22rpx; font-weight: 700; letter-spacing: 3rpx; }
.page-description { grid-column: 1 / -1; margin-top: 10rpx; color: var(--cs-label-2); font-size: 26rpx; }
.countdown-heading-action {
  display: flex; height: 68rpx; margin: 0; padding: 0 28rpx;
  align-items: center; justify-content: center;
  border: 1rpx solid var(--cs-border); border-radius: 999rpx; background: var(--cs-surface);
  color: var(--cs-brand-text); font-size: 25rpx; font-weight: 600; line-height: normal; white-space: nowrap;
  box-shadow: var(--cs-shadow-xs); transition: all 0.2s ease;
}
.countdown-heading-action:active { background: var(--cs-fill); transform: scale(0.96); }

.loading-state { padding-top: 24rpx; }
.countdown-skeleton { height: 132rpx; margin-bottom: 16rpx; border-radius: 24rpx; }

.empty-state { margin-top: 24rpx; padding: 88rpx 36rpx; text-align: center; border: 1rpx solid var(--cs-border-card); border-radius: 24rpx; box-shadow: var(--cs-shadow-card); }
.empty-title { color: var(--cs-label); font-family: "Songti SC", "STSong", serif; font-size: 34rpx; font-weight: 700; }
.empty-description { margin-top: 14rpx; color: var(--cs-label-2); font-size: 25rpx; line-height: 1.7; }

.exam-list { display: flex; margin-top: 24rpx; flex-direction: column; gap: 18rpx; }
.exam-card { display: flex; min-height: 148rpx; align-items: stretch; overflow: hidden; border: 1rpx solid var(--cs-border-card); border-radius: 24rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-card); transition: transform 0.15s ease, box-shadow 0.15s ease; }
.exam-card:active { transform: scale(0.99); box-shadow: var(--cs-shadow-xs); }
.exam-left { display: flex; width: 136rpx; flex: none; padding: 20rpx 10rpx; flex-direction: column; align-items: center; justify-content: center; border-right: 1rpx solid var(--cs-border-subtle); background: var(--cs-fill); text-align: center; }
.exam-left-expired { background: var(--cs-page-bg); opacity: 0.7; }
.exam-days { color: var(--cs-brand-text); font-family: "Songti SC", "STSong", "SimSun", serif; font-size: 56rpx; font-weight: 750; line-height: 1; }
.exam-urgent { color: var(--cs-danger); }
.exam-medium { color: var(--cs-accent-text); }
.exam-normal { color: var(--cs-brand-text); }
.exam-expired { color: var(--cs-label-2); font-family: inherit; font-size: 22rpx; font-weight: 600; }
.exam-days-label { margin-top: 8rpx; color: var(--cs-label-2); font-size: 20rpx; font-weight: 500; }
.exam-right { min-width: 0; padding: 22rpx 28rpx; flex: 1; display: flex; flex-direction: column; justify-content: center; }
.exam-name { color: var(--cs-label); font-size: 30rpx; font-weight: 700; line-height: 1.3; }
.exam-course { margin-top: 8rpx; color: var(--cs-body); font-size: 24rpx; }
.exam-date { margin-top: 6rpx; color: var(--cs-label-2); font-size: 22rpx; }
.exam-countdown { margin-top: 10rpx; align-self: flex-start; padding: 4rpx 14rpx; border-radius: 999rpx; background: var(--cs-brand-wash); color: var(--cs-brand-text); font-family: "SF Mono", "Roboto Mono", Menlo, Consolas, monospace; font-size: 22rpx; font-variant-numeric: tabular-nums; font-weight: 600; letter-spacing: 0.5rpx; }

.exam-divider { display: flex; padding: 24rpx 0; align-items: center; gap: 20rpx; }
.divider-line { height: 1rpx; flex: 1; background: var(--cs-border); }
.divider-text { color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; letter-spacing: 1rpx; }

.exam-form-mask { position: fixed; z-index: 1000; inset: 0; display: flex; align-items: flex-end; background: var(--cs-scrim); backdrop-filter: blur(4rpx); }
.exam-form-sheet { width: 100%; max-height: 82vh; padding: 36rpx 36rpx calc(36rpx + env(safe-area-inset-bottom)); overflow-y: auto; border-top: 1rpx solid var(--cs-border-subtle); border-radius: 36rpx 36rpx 0 0; background: var(--cs-surface); box-shadow: 0 -16rpx 48rpx rgba(0, 0, 0, 0.12); box-sizing: border-box; }
.exam-form-header { display: flex; margin-bottom: 28rpx; align-items: center; justify-content: space-between; }
.exam-form-title { color: var(--cs-label); font-family: "Songti SC", "STSong", serif; font-size: 36rpx; font-weight: 700; }
.exam-form-close { display: flex; width: 60rpx; height: 60rpx; align-items: center; justify-content: center; border-radius: 50%; color: var(--cs-label-2); font-size: 38rpx; line-height: normal; background: var(--cs-fill); transition: all 0.2s ease; }
.exam-form-close:active { background: var(--cs-border); }
.exam-form-item { display: flex; min-height: 100rpx; align-items: center; justify-content: space-between; border-bottom: 1rpx solid var(--cs-border-subtle); }
.exam-form-label { color: var(--cs-label); font-size: 28rpx; font-weight: 600; }
.exam-form-value { color: var(--cs-brand-text); font-size: 27rpx; font-weight: 500; }
.exam-form-input { width: 380rpx; height: 68rpx; padding: 0; color: var(--cs-label); font-size: 27rpx; line-height: 68rpx; text-align: right; }
.exam-form-error { padding: 16rpx 0; color: var(--cs-danger); font-size: 24rpx; }
.exam-form-footer { display: flex; margin-top: 36rpx; gap: 16rpx; }
.exam-form-delete, .exam-form-submit { display: flex; height: 88rpx; flex: 1; align-items: center; justify-content: center; border-radius: 24rpx; font-size: 28rpx; font-weight: 600; line-height: normal; transition: all 0.2s ease; }
.exam-form-delete { border: 1rpx solid rgba(212, 90, 82, 0.25); background: var(--cs-danger-soft); color: var(--cs-danger); }
.exam-form-delete:active { opacity: 0.8; transform: scale(0.985); }
.exam-form-submit { border: 0; background: var(--cs-brand-fill-gradient); color: var(--cs-on-brand); box-shadow: var(--cs-shadow-brand); }
.exam-form-submit:active { transform: scale(0.985); }
</style>
