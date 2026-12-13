<template>
  <view class="cs-brand-bar"></view>
  <view class="page-shell mine-page">
    <brand-eyebrow style="margin-bottom: 14rpx;" />
    <view v-if="loading" class="identity-card cs-paper profile-loading">
      <view class="skeleton avatar-skeleton"></view>
      <view class="profile-loading-copy">
        <view class="skeleton name-skeleton"></view>
        <view class="skeleton line-skeleton"></view>
      </view>
    </view>

    <template v-else>
      <view class="identity-card cs-paper" @tap="openProfileEdit">
        <view class="identity-label">COURSESHARE MEMBER</view>
        <view class="profile-top">
          <image v-if="user.avatar" class="profile-avatar" :src="user.avatar" mode="aspectFill" @error="onAvatarError" />
          <view v-else class="profile-avatar avatar-fallback">{{ avatarText }}</view>
          <view class="profile-copy">
            <view class="profile-name">{{ user.name }}</view>
            <view class="profile-meta">{{ roleLabel }}{{ user.schoolName ? ' · ' + user.schoolName : '' }}</view>
          </view>
          <view class="profile-edit-hint">编辑资料 ›</view>
        </view>
        <view v-if="mockBadgeText" class="mock-badge">{{ mockBadgeText }}</view>
      </view>

      <view class="ai-memory-card cs-paper">
        <view class="ai-memory-head">
          <view>
            <view class="ai-memory-kicker">AI MEMORY</view>
            <view class="ai-memory-title">AI 记住的我</view>
          </view>
          <view v-if="aiMemory.length" class="ai-memory-clear" @tap="onClearMemory">清空</view>
        </view>
        <view v-if="aiMemoryLoading" class="ai-memory-loading">正在读取…</view>
        <template v-else>
          <view v-if="!aiMemory.length" class="ai-memory-empty">
            还没有记忆。和 AI 助教聊聊你在学什么、想考什么——它会记住，并在之后的回答里用上。
          </view>
          <view v-for="m in aiMemory" :key="m.id" class="ai-memory-item">
            <view class="ai-memory-dot"></view>
            <text class="ai-memory-text">{{ m.content }}</text>
            <view class="ai-memory-del" hover-class="ai-memory-del-hover" @tap="onForgetMemory(m.id)">×</view>
          </view>
          <view v-if="aiStats.conversations || aiStats.exerciseSets" class="ai-memory-stats">
            已陪你聊过 {{ aiStats.conversations }} 次 · 出过 {{ aiStats.exerciseSets }} 套题（{{ aiStats.exerciseQuestions }} 道）
          </view>
          <view v-if="aiWeakness.length" class="ai-weak">
            <view class="ai-weak-head">
              <text class="ai-weak-title">薄弱知识点</text>
              <text class="ai-weak-note">AI 会优先帮你补这些</text>
            </view>
            <view v-for="w in aiWeakness" :key="w.kp" class="ai-weak-item">
              <text class="ai-weak-kp">{{ w.kp || '未标注' }}</text>
              <view class="ai-weak-bar">
                <view class="ai-weak-fill" :style="{ width: pct(w.mastery) + '%' }"></view>
              </view>
              <text class="ai-weak-pct">{{ pct(w.mastery) }}%</text>
              <text class="ai-weak-practice" @tap="practiceWeakness(w)">练</text>
            </view>
          </view>
          <view v-else-if="!aiStats.exerciseSets" class="ai-weak-empty">
            做几道练习题后，这里会显示你的薄弱知识点，AI 会优先帮你补。
          </view>
        </template>
      </view>

      <view class="section-heading">
        <view class="cs-section-title">个人书架</view>
        <view class="section-note">LEARNING ARCHIVE</view>
      </view>
      <view class="personal-shelf cs-paper">
        <view
          v-for="item in shelfItems"
          :key="item.title"
          class="shelf-item cs-editorial-row"
          :data-title="item.title"
          :data-route="item.route"
          @tap="openMenu"
        >
          <view class="shelf-mark">{{ item.mark }}</view>
          <view class="shelf-title">{{ item.title }}</view>
          <view class="menu-arrow">›</view>
        </view>
      </view>

      <template v-if="isTeacher">
        <view class="section-heading section-heading-courses">
          <view class="cs-section-title">我的课程</view>
          <view v-if="myCourses.length" class="section-note">{{ myCourses.length }} 门</view>
        </view>
        <view class="my-courses cs-paper">
          <view v-if="!myCourses.length" class="my-courses-empty">
            <text>还没有自己的课程</text>
            <text class="text-action" @tap="goToCreateCourse">去发现页创建 ›</text>
          </view>
          <view
            v-for="item in myCourses"
            :key="item._id"
            class="my-course-item"
            :data-course-id="item._id"
            @tap="openMyCourse"
          >
            <view class="my-course-copy">
              <view class="my-course-name">{{ item.name }}</view>
              <view class="my-course-meta">{{ item.teacher }}{{ item.claimed ? ' · 已认领' : '' }}</view>
            </view>
            <view class="menu-arrow">›</view>
          </view>
        </view>
      </template>

      <view class="more-list">
        <button class="plain-row-button" @tap="handleFeedback">意见反馈</button>
      </view>

      <button class="logout-button" @tap="handleLogout">退出登录</button>
      <view class="version">CourseShare · H5</view>
    </template>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { listCourses } from '@/api'
import { getAiProfile, forgetAiMemory, clearAiMemory } from '@/api/ai'
import { useUser, whenReady, logout } from '@/store/user'
import { prepareCourseCard } from '@/utils/course'

interface UserProfile {
  id?: string
  openid?: string
  name?: string
  avatar?: string
  schoolName?: string
  role?: string
  isMock?: boolean
  teacherCertified?: boolean
}

interface AiMemory {
  id: string
  content: string
}

interface AiStats {
  conversations: number
  exerciseSets: number
  exerciseQuestions: number
}

interface Weakness {
  kp?: string
  mastery?: number
  courseId?: string
}

interface AiProfileResponse {
  memory?: AiMemory[]
  stats?: AiStats
  weakness?: Weakness[]
}

interface CourseCard {
  _id?: string
  id?: string
  name?: string
  teacher?: string
  status?: string
  creator?: { openid?: string }
  claimedBy?: string
  claimStatus?: string
}

interface MyCourse {
  _id: string
  name: string
  teacher: string
  claimed: boolean
}

interface ShelfItem {
  mark: string
  title: string
  route: string
}

const userState = useUser()

const loading = ref(true)
const user = ref<UserProfile>({ name: '同学', avatar: '' })
const avatarText = ref('C')
const roleLabel = ref('学生')
const mockBadgeText = ref('')
const isTeacher = ref(false)
const myCourses = ref<MyCourse[]>([])
const aiMemory = ref<AiMemory[]>([])
const aiStats = ref<AiStats>({ conversations: 0, exerciseSets: 0, exerciseQuestions: 0 })
const aiWeakness = ref<Weakness[]>([])
const aiMemoryLoading = ref(true)
const shelfItems: ShelfItem[] = [
  { mark: '上', title: '我的上传', route: '/pages/records/records?tab=uploads' },
  { mark: '下', title: '我的下载', route: '/pages/records/records?tab=downloads' },
  { mark: '错', title: '错题本', route: '/pages/wrong-book/wrong-book' },
  { mark: '藏', title: '我的收藏', route: '/pages/favorites/favorites' },
  { mark: '考', title: '考试倒计时', route: '/pages/countdown/countdown' },
  { mark: '报', title: '我的举报', route: '/pages/my-reports/my-reports' }
]

let loadedOnce = false

onShow(() => {
  loadUser()
  loadAiProfile()
})

async function loadAiProfile(): Promise<void> {
  try {
    const data = (await getAiProfile()) as AiProfileResponse | null
    aiMemory.value = (data && data.memory) || []
    aiStats.value = (data && data.stats) || { conversations: 0, exerciseSets: 0, exerciseQuestions: 0 }
    aiWeakness.value = (data && data.weakness) || []
  } catch (e) {
    aiMemory.value = []
    aiWeakness.value = []
  } finally {
    aiMemoryLoading.value = false
  }
}

/** 掌握度转整数百分比，夹在 0~100 之间 */
function pct(mastery?: number): number {
  const value = Math.round((Number(mastery) || 0) * 100)
  return Math.max(0, Math.min(100, value))
}

/**
 * 针对某个薄弱知识点去 AI 助教生成练习。
 * 带上课程 ID，出题检索才会限定在同一门课里，不会捞到别的课的同名知识点。
 */
function practiceWeakness(w: Weakness): void {
  if (!w || !w.kp || w.kp === '未标注') return
  const params = [`preset=${encodeURIComponent(`针对「${w.kp}」出5道题`)}`]
  if (w.courseId) {
    params.push(`courseId=${encodeURIComponent(w.courseId)}`)
    const course = myCourses.value.find((item) => item._id === w.courseId)
    if (course && course.name) {
      params.push(`courseName=${encodeURIComponent(course.name)}`)
    }
  }
  uni.navigateTo({ url: `/pages/ai/chat?${params.join('&')}` })
}

async function onForgetMemory(id: string): Promise<void> {
  try {
    await forgetAiMemory(id)
    aiMemory.value = aiMemory.value.filter((m) => m.id !== id)
    uni.showToast({ title: '已忘掉这条', icon: 'none' })
  } catch (e) {
    uni.showToast({ title: '操作失败，请重试', icon: 'none' })
  }
}

function onClearMemory(): void {
  uni.showModal({
    title: '清空 AI 记忆',
    content: 'AI 将忘记此前记住的关于你的信息，之后的对话会从零开始了解你。',
    confirmColor: '#d84b5b',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await clearAiMemory()
        aiMemory.value = []
        uni.showToast({ title: '已清空', icon: 'none' })
      } catch (e) {
        uni.showToast({ title: '操作失败，请重试', icon: 'none' })
      }
    }
  })
}

onPullDownRefresh(async () => {
  await loadUser()
  uni.stopPullDownRefresh()
})

async function loadUser(): Promise<void> {
  if (!loadedOnce) loading.value = true
  await whenReady()
  const u = userState.user as UserProfile | null
  if (!u) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  loadedOnce = true
  updateUser(u)
}

function getRoleLabel(u?: UserProfile | null): string {
  if (!u) return '学生'
  if (u.role === 'admin') return '学生'
  if (u.role === 'teacher') return u.isMock ? '体验教师' : '认证教师'
  return '学生'
}

function getMockBadgeText(u?: UserProfile | null): string {
  if (!u || !u.isMock) return ''
  return u.role === 'teacher' ? '本地体验教师' : '本地体验身份'
}

function updateUser(u: UserProfile): void {
  user.value = u
  avatarText.value = (u.name || 'C').slice(0, 1)
  roleLabel.value = getRoleLabel(u)
  mockBadgeText.value = getMockBadgeText(u)
  isTeacher.value = Boolean(u.teacherCertified)
  loading.value = false
  loadMyCourses(u)
}

async function loadMyCourses(u?: UserProfile): Promise<void> {
  if (!u || !isTeacher.value) {
    myCourses.value = []
    return
  }
  try {
    const list = await listCourses(0, 200)
    const me = u.openid || u.id
    const mine = (Array.isArray(list) ? (list as CourseCard[]) : [])
      .map((c) => prepareCourseCard(c) as CourseCard)
      .filter((c) => c.status !== 'merged' && ((c.creator && c.creator.openid === me) || c.claimedBy === me))
      .map((c) => ({
        _id: c._id || c.id || '',
        name: c.name || '',
        teacher: c.teacher || '',
        claimed: c.claimStatus === 'claimed'
      }))
    myCourses.value = mine
  } catch (e) {
    myCourses.value = []
  }
}

function openMyCourse(e: any): void {
  const courseId = e.currentTarget.dataset.courseId as string | undefined
  if (!courseId) return
  uni.navigateTo({ url: `/pages/course/courseDetail?courseId=${encodeURIComponent(courseId)}` })
}

function goToCreateCourse(): void {
  uni.switchTab({ url: '/pages/discover/discover' })
}

function openProfileEdit(): void {
  uni.navigateTo({ url: '/pages/profile-edit/profile-edit' })
}

function onAvatarError(): void {
  if (user.value) user.value.avatar = ''
}

function openMenu(e: any): void {
  const route = e.currentTarget.dataset.route as string | undefined
  const title = e.currentTarget.dataset.title as string | undefined
  if (route) {
    uni.navigateTo({ url: route })
    return
  }
  uni.showToast({ title: `${title || '该功能'}将在后续步骤开放`, icon: 'none' })
}

function handleFeedback(): void {
  uni.navigateTo({ url: '/pages/feedback/feedback' })
}

function handleLogout(): void {
  uni.showModal({
    title: '退出登录',
    content: '退出后将返回登录页，确定退出？',
    confirmText: '退出',
    confirmColor: '#E25B5B',
    success: (result) => {
      if (!result.confirm) return
      logout()
      uni.reLaunch({ url: '/pages/welcome/welcome' })
    }
  })
}
</script>

<style scoped>
.mine-page { padding: calc(env(safe-area-inset-top) + 24rpx) 32rpx 80rpx; max-width: 960rpx; margin: 0 auto; }
.identity-card {
  position: relative; padding: 36rpx 32rpx; border-radius: 28rpx;
  background: var(--cs-surface); border: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-sm);
  transition: transform var(--cs-transition-fast);
}
.identity-card:active { transform: scale(0.99); }
.identity-label, .section-note { color: var(--cs-label-2); font-size: 22rpx; font-weight: 700; letter-spacing: 2rpx; }
.profile-top { display: flex; margin-top: 24rpx; align-items: center; }
.profile-avatar {
  width: 104rpx; height: 104rpx; flex: none; border-radius: 50%;
  border: 2rpx solid var(--cs-border-card); box-shadow: var(--cs-shadow-xs);
}
.avatar-fallback {
  display: flex; align-items: center; justify-content: center;
  background: var(--cs-fill); color: var(--cs-brand-text); font-size: 44rpx;
  font-weight: 700; border: 2rpx solid var(--cs-border-card);
}
.profile-copy { min-width: 0; margin-left: 24rpx; flex: 1; }
.profile-name { overflow: hidden; color: var(--cs-label); font-size: 40rpx; font-weight: 700; text-overflow: ellipsis; white-space: nowrap; }
.profile-meta, .my-course-meta { margin-top: 8rpx; color: var(--cs-label-2); font-size: 24rpx; }
.profile-edit-hint {
  flex: none; color: var(--cs-brand-text); font-size: 24rpx; font-weight: 600;
  padding: 6rpx 16rpx; border-radius: 999rpx; background: var(--cs-fill);
}
.mock-badge {
  display: inline-block; margin-top: 20rpx; padding: 6rpx 16rpx;
  border-left: 6rpx solid var(--cs-accent); border-radius: 12rpx;
  background: var(--cs-fill); color: var(--cs-label-2); font-size: 22rpx; font-weight: 500;
}
.section-heading { display: flex; margin: 44rpx 0 18rpx; align-items: flex-end; justify-content: space-between; }
.section-heading-courses { margin-top: 36rpx; }
.personal-shelf { overflow: hidden; border-radius: 26rpx; }
.shelf-item { display: flex; min-height: 124rpx; padding: 24rpx; align-items: center; }
.shelf-item.cs-editorial-row::after { left: 104rpx; }
.shelf-mark {
  display: flex; width: 68rpx; height: 68rpx; flex: none; align-items: center; justify-content: center;
  border-radius: 18rpx; background: var(--cs-fill); color: var(--cs-brand-text);
  font-size: 24rpx; font-weight: 700; border: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-xs);
}
.shelf-title { margin-left: 20rpx; flex: 1; color: var(--cs-label); font-size: 29rpx; font-weight: 600; }
.menu-arrow { color: var(--cs-border); font-size: 36rpx; }

.my-courses { padding: 0 28rpx; border-radius: 26rpx; }
.my-courses-empty { display: flex; min-height: 110rpx; align-items: center; justify-content: space-between; color: var(--cs-label-2); font-size: 25rpx; }
.text-action { color: var(--cs-brand-text); font-weight: 700; }
.my-course-item { display: flex; min-height: 114rpx; align-items: center; border-bottom: 1rpx solid var(--cs-border-subtle); }
.my-course-item:last-child { border-bottom: 0; }
.my-course-copy { min-width: 0; flex: 1; }
.my-course-name { overflow: hidden; color: var(--cs-label); font-size: 29rpx; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
.more-list { margin-top: 36rpx; }
.plain-row-button {
  display: flex; width: 400rpx !important; min-height: 0 !important; height: 88rpx;
  margin: 0 auto; padding: 0 36rpx; align-items: center; justify-content: center;
  border-radius: 999rpx; background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand); font-size: 28rpx; font-weight: 600; letter-spacing: 1rpx;
  box-shadow: var(--cs-shadow-brand); transition: transform var(--cs-transition-fast);
}
.plain-row-button:active { transform: scale(0.97); }
.logout-button {
  display: flex; width: 400rpx !important; min-height: 0 !important; height: 88rpx;
  margin: 24rpx auto 0; align-items: center; justify-content: center;
  border-radius: 999rpx; background: var(--cs-danger-soft); color: var(--cs-danger);
  font-size: 28rpx; font-weight: 600; border: 1rpx solid rgba(180, 70, 58, 0.15);
  transition: transform var(--cs-transition-fast);
}
.logout-button:active { transform: scale(0.97); }
.version { margin-top: 32rpx; color: var(--cs-label-2); font-size: 22rpx; letter-spacing: 1.5rpx; text-align: center; }
.profile-loading { display: flex; min-height: 160rpx; align-items: center; border-radius: 28rpx; }
.avatar-skeleton { width: 104rpx; height: 104rpx; border-radius: 50%; }
.profile-loading-copy { margin-left: 24rpx; flex: 1; }
.name-skeleton { width: 46%; height: 32rpx; border-radius: 20rpx; }
.line-skeleton { width: 70%; height: 22rpx; margin-top: 18rpx; border-radius: 20rpx; }

/* AI 记忆卡：学者感与科技感交融 */
.ai-memory-card {
  margin-top: 24rpx; padding: 30rpx 30rpx 24rpx; border-radius: 28rpx;
  background: linear-gradient(145deg, var(--cs-surface) 0%, var(--cs-surface-subtle) 100%);
  border: 1rpx solid var(--cs-border-card); box-shadow: var(--cs-shadow-sm);
}
.ai-memory-head { display: flex; align-items: flex-start; justify-content: space-between; }
.ai-memory-kicker { color: var(--cs-label-2); font-size: 21rpx; font-weight: 700; letter-spacing: 2rpx; }
.ai-memory-title {
  margin-top: 8rpx; color: var(--cs-label);
  font-family: "Noto Serif SC", "Songti SC", serif;
  font-size: 32rpx; font-weight: 700; letter-spacing: 0.5rpx;
}
.ai-memory-clear {
  padding: 6rpx 18rpx; color: var(--cs-brand-text); font-size: 23rpx; font-weight: 600;
  border-radius: 999rpx; background: var(--cs-brand-wash);
}
.ai-memory-loading { padding: 24rpx 0 12rpx; color: var(--cs-label-2); font-size: 24rpx; }
.ai-memory-empty { padding: 22rpx 0 14rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.7; }
.ai-memory-item {
  display: flex; align-items: flex-start; gap: 14rpx; padding: 20rpx 0;
  border-bottom: 1rpx solid var(--cs-border-subtle);
}
.ai-memory-item:last-of-type { border-bottom: none; }
.ai-memory-dot {
  width: 12rpx; height: 12rpx; flex: none; margin-top: 14rpx;
  border-radius: 50%; background: var(--cs-accent);
  box-shadow: 0 0 6rpx var(--cs-accent);
}
.ai-memory-text { min-width: 0; flex: 1; color: var(--cs-label); font-size: 27rpx; line-height: 1.65; }
.ai-memory-del { flex: none; padding: 2rpx 14rpx; color: var(--cs-border); font-size: 34rpx; border-radius: 50%; }
.ai-memory-del-hover { color: var(--cs-danger); }
.ai-memory-stats {
  padding: 18rpx 0 8rpx; color: var(--cs-brand-text); font-size: 23rpx;
  font-weight: 500; border-top: 1rpx solid var(--cs-border-subtle);
}

/* 薄弱知识点（学习画像） */
.ai-weak { margin-top: 20rpx; padding-top: 18rpx; border-top: 1rpx solid var(--cs-border-subtle); }
.ai-weak-head { display: flex; align-items: baseline; justify-content: space-between; }
.ai-weak-title { color: var(--cs-label); font-size: 27rpx; font-weight: 700; }
.ai-weak-note { color: var(--cs-label-2); font-size: 21rpx; }
.ai-weak-item { display: flex; margin-top: 16rpx; align-items: center; gap: 16rpx; }
.ai-weak-kp { width: 180rpx; overflow: hidden; color: var(--cs-label); font-size: 25rpx; font-weight: 500; text-overflow: ellipsis; white-space: nowrap; }
.ai-weak-bar { height: 12rpx; flex: 1; overflow: hidden; border-radius: 999rpx; background: var(--cs-fill); }
.ai-weak-fill {
  height: 100%; border-radius: 999rpx;
  background: linear-gradient(90deg, #173F35 0%, #C8972E 100%);
  transition: width 0.4s ease;
}
.ai-weak-pct { width: 68rpx; color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; text-align: right; }
.ai-weak-practice {
  flex: none; padding: 4rpx 18rpx; border: 1rpx solid var(--cs-brand-line);
  border-radius: 999rpx; background: var(--cs-brand-wash); color: var(--cs-brand-text);
  font-size: 22rpx; font-weight: 600;
  transition: all var(--cs-transition-fast);
}
.ai-weak-practice:active { transform: scale(0.95); background: var(--cs-fill-hover); }
.ai-weak-empty { padding: 18rpx 0 6rpx; color: var(--cs-label-2); font-size: 23rpx; line-height: 1.65; }
</style>
