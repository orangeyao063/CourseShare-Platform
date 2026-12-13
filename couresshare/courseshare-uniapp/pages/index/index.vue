<template>
  <view
    class="home-page"
    @touchstart="onGestureStart"
    @touchmove="onGestureMove"
    @touchend="onGestureEnd"
    @touchcancel="onGestureEnd"
  >
    <!-- 下拉浮出的 AI 面板：平时藏在屏幕上方，跟手下移，松手过阈值进 AI 助教 -->
    <view
      class="ai-reveal"
      :class="{ 'is-settling': revealSettling }"
      :style="{ transform: 'translateY(' + revealPanelY + 'px)' }"
    >
      <view class="ai-reveal-head">
        <text class="ai-reveal-eyebrow">COURSESHARE AI</text>
        <text class="ai-reveal-course">课享 · AI 助教</text>
      </view>
      <view class="ai-reveal-title">课享 AI 助教</view>
      <view class="ai-reveal-slogan">你的每一份资料，我都读过。</view>
      <view class="ai-reveal-progress">
        <view class="reveal-orb">
          <view class="reveal-orb-ring-outer"></view>
          <view class="reveal-orb-ring-inner"></view>
          <view class="reveal-orb-core"></view>
        </view>
        <view>
          <view class="ai-reveal-pct">{{ revealProgress }}%</view>
          <view class="ai-reveal-pct-label">下拉进度</view>
        </view>
      </view>
      <view class="ai-reveal-action" :class="{ 'is-ready': revealPull >= REVEAL_THRESHOLD }">
        {{ revealPull >= REVEAL_THRESHOLD ? '▲ 松开进入 AI 助教' : '继续下拉…' }}
      </view>
    </view>

    <view
      class="home-shift"
      :class="{ 'is-settling': revealSettling }"
      :style="{ transform: 'translateY(' + revealContentShift + 'px)', opacity: revealDim }"
    >
      <view class="cs-brand-bar"></view>
      <view v-if="loading" class="loading-state cs-page">
      <view class="skeleton loading-title"></view>
      <view class="skeleton loading-card"></view>
      <view class="skeleton loading-card"></view>
    </view>
    <view v-else class="home-content">
      <view class="pull-hint" aria-label="下拉唤出 AI 助教">
        <text class="pull-hint-arrow">↓</text>
        <text :key="pullHintIndex" class="pull-hint-text">{{ pullHintTexts[pullHintIndex] }}</text>
      </view>
      <view class="home-header">
        <view>
          <view class="eyebrow">{{ greeting }} · COURSESHARE</view>
          <view class="welcome-title cs-page-title">{{ user.name }}的课程资料库</view>
        </view>
        <image v-if="user.avatar" class="header-avatar" :src="user.avatar" mode="aspectFill" @error="onAvatarError" />
        <view v-else class="header-avatar avatar-fallback">{{ avatarText }}</view>
      </view>

      <view class="search-entry cs-paper" @tap="goToDiscover">
        <view class="search-mark">⌕</view>
        <view class="search-copy">
          <view class="search-title">搜索课程与资料</view>
          <view class="search-hint">进入课程目录查找</view>
        </view>
        <view class="entry-arrow">→</view>
      </view>

      <view v-if="notice" class="notice-banner cs-status-edge">
        <view class="notice-label">公告</view>
        <view class="notice-body" @tap="openNoticeDetail">
          <view class="notice-title">{{ notice.title }}</view>
          <view class="notice-text">{{ notice.content }}</view>
        </view>
        <view class="notice-close" @tap="dismissNotice">×</view>
      </view>

      <view v-if="currentQuote" class="quote-card cs-paper">
        <view class="quote-mark">“</view>
        <view class="quote-copy">
          <view class="quote-text">{{ currentQuote.text }}</view>
          <view v-if="currentQuote.attribution" class="quote-attribution">— {{ currentQuote.attribution }}</view>
        </view>
        <view class="quote-status" aria-label="语录正在轮换">
          <view v-for="(dot, i) in quoteStatusDots" :key="i" class="quote-status-dot" :class="{ 'is-active': dot }"></view>
        </view>
      </view>

      <view v-if="popularCourses.length" class="section-header">
        <view>
          <view class="section-kicker">MOST READ</view>
          <view class="cs-section-title">热门课程</view>
        </view>
        <view class="section-caption">按下载量</view>
      </view>
      <scroll-view v-if="popularCourses.length" class="course-carousel" scroll-x="true" :enhanced="true" :show-scrollbar="false">
        <view class="course-carousel-track">
          <view
            v-for="item in popularCourses"
            :key="item._id"
            class="course-tile cs-paper"
            @tap="openCourse(item._id)"
          >
            <view class="course-tile-cover">
              <image v-if="item.coverImage" class="course-tile-image" :src="item.coverImage" mode="aspectFill" />
              <text v-else class="course-tile-initial">{{ item.coverLabel }}</text>
            </view>
            <view class="course-tile-name" :class="item.nameClass">{{ item.name }}</view>
          </view>
        </view>
      </scroll-view>

      <view class="section-header">
        <view>
          <view class="section-kicker">TIMETABLE PICKS</view>
          <view class="cs-section-title">课表推荐</view>
        </view>
        <view class="section-caption">{{ scheduleCaption }}</view>
      </view>
      <view v-if="schedulePicks.length" class="pick-list cs-paper">
        <view
          v-for="item in schedulePicks"
          :key="item._id"
          class="pick-row cs-editorial-row"
          @tap="openCourse(item._id)"
        >
          <view class="pick-mark">{{ item.mark }}</view>
          <view class="pick-copy">
            <view class="pick-name">{{ item.name }}</view>
            <view v-if="item.scheduleLabel" class="pick-slot">{{ item.scheduleLabel }}</view>
            <view v-if="item.meta" class="pick-meta">{{ item.meta }}</view>
          </view>
          <view class="pick-chevron">›</view>
        </view>
      </view>
      <view v-else-if="hasSchedule" class="pick-empty cs-paper">
        <view class="pick-empty-title">课表里的课还没进目录</view>
        <view class="pick-empty-text">你的课表有 {{ scheduleTotal }} 门课，课程目录里暂时没有对应的课程，可以先把它建出来。</view>
        <view class="pick-empty-action" @tap="openFeature('/pages/discover/discover')">去课程目录</view>
      </view>
      <view v-else class="pick-empty cs-paper">
        <view class="pick-empty-title">还没有个人课表</view>
        <view class="pick-empty-text">导入或同步学校课表后，这里会按你的课表推荐对应的课程与资料。</view>
        <view class="pick-empty-action" @tap="openFeature('/pages/school-import/school-import')">导入课表</view>
      </view>
      <view v-if="schedulePicks.length && schedulePending.length" class="pick-pending cs-paper">
        <view class="pick-pending-title">还有 {{ schedulePending.length }} 门课在目录里没找到</view>
        <view class="pick-pending-list">
          <view v-for="item in schedulePending" :key="item.name" class="pick-pending-item">
            {{ item.name }}<text class="pick-pending-slot">{{ item.label }}</text>
          </view>
        </view>
        <view class="pick-pending-action" @tap="openFeature('/pages/discover/discover')">去创建课程 ›</view>
      </view>
    </view>
    </view>

    <view v-if="noticeDetailVisible && notice" class="notice-detail-layer" @tap="closeNoticeDetail">
      <view class="notice-detail" @tap.stop>
        <view class="notice-detail-head">
          <view class="notice-detail-label">公告</view>
          <view class="notice-detail-close" @tap="closeNoticeDetail">×</view>
        </view>
        <view class="notice-detail-title">{{ notice.title }}</view>
        <scroll-view class="notice-detail-scroll" scroll-y="true">
          <view class="notice-detail-content">{{ notice.content }}</view>
        </scroll-view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { onShow, onHide, onUnload, onPageScroll } from '@dcloudio/uni-app'
import { listCourses, listNotices, getQuoteRotation } from '@/api'
import { useUser, whenReady, setFlag } from '@/store/user'
import { prepareCourseCard, getPopularCourses, courseTileNameClass } from '@/utils/course'
import { buildScheduleSuggestions } from '@/utils/scheduleCourseMatch'
import { load as loadSchedule } from '@/utils/personalSchedule'
import { normalizeQuotes, quoteAt, quoteIndexAt, millisecondsUntilNextQuote } from '@/utils/quoteRotation'

interface UserProfile {
  name?: string
  avatar?: string
}

interface CourseCard {
  _id: string
  name?: string
  coverImage?: string
  coverLabel?: string
  teacher?: string
  dept?: string
  materialCount?: number | string
  status?: string
  nameClass?: string
}

interface Notice {
  id?: string
  title?: string
  content?: string
  active?: boolean
}

interface Quote {
  text: string
  attribution?: string
}

interface ScheduleMatch {
  course: CourseCard
  label: string
  extraLabel?: string
}

interface SchedulePendingItem {
  name: string
  label: string
}

interface ScheduleSuggestions {
  hasSchedule: boolean
  matches: ScheduleMatch[]
  unmatched: SchedulePendingItem[]
  scheduleCourseCount: number
}

interface SchedulePick {
  _id: string
  name: string
  mark: string
  scheduleLabel: string
  meta: string
}

interface StoredSchedule {
  schedule?: { semester?: string }
}

const userState = useUser()

const loadedOnce = ref(false)

const loading = ref(true)
const user = ref<UserProfile>({ name: '同学', avatar: '' })
const avatarText = ref('C')
const greeting = ref('你好')
const notice = ref<Notice | null>(null)
const noticeDetailVisible = ref(false)
const currentQuote = ref<Quote | null>(null)
const quoteActiveDot = ref(0)
const quoteStatusDots = ref<boolean[]>([true, false, false, false])
const popularCourses = ref<CourseCard[]>([])
const hasSchedule = ref(false)
const schedulePicks = ref<SchedulePick[]>([])
const schedulePending = ref<SchedulePendingItem[]>([])
const scheduleTotal = ref(0)
const scheduleCaption = ref('按个人课表')

let pageAlive = false
let quoteTimer: ReturnType<typeof setTimeout> | null = null
let quoteRotation: Quote[] | null = null

/* ── 首页顶部动态提示：文案轮换（3 秒一条，淡入切换） ── */
const pullHintTexts = [
  '轻轻下拉，AI 助教马上出现',
  '课件看不懂？下拉问问 AI',
  '下拉唤醒 AI，问题秒速作答',
]
const pullHintIndex = ref(0)
let hintTimer: ReturnType<typeof setInterval> | null = null

function startPullHint(): void {
  stopPullHint()
  hintTimer = setInterval(() => {
    if (!pageAlive) return
    pullHintIndex.value = (pullHintIndex.value + 1) % pullHintTexts.length
  }, 3000)
}

function stopPullHint(): void {
  if (hintTimer != null) { clearInterval(hintTimer); hintTimer = null }
}

function getGreeting(): string {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 11) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
}

onShow(() => {
  pageAlive = true
  loadUser()
  startPullHint()
})

onHide(() => {
  pageAlive = false
  stopQuoteRotation()
  stopPullHint()
})

onUnload(() => {
  pageAlive = false
  stopQuoteRotation()
})

/* ───────────── 下拉唤出 AI 助教 ─────────────
 * 页面在顶部时继续下拉：AI 面板从屏幕上方跟手浮出（0.6 系数，越拉越沉），
 * 首页内容同帧被推下去并压暗；松手过 120px 阈值直接进入 AI 助教，否则弹性回位。
 * 用它顶替了原本的下拉刷新——onShow 每次回到首页都会重新拉数据，刷新并不损失。 */
const REVEAL_THRESHOLD = 120
const REVEAL_MAX = 170
const REVEAL_PANEL_HEIGHT = 200
const revealPull = ref(0)
const revealSettling = ref(false)
let pageScrollTop = 0
let gestureStartY = 0
let gestureEngaged = false
let gestureActive = false

onPageScroll((e) => { pageScrollTop = e.scrollTop })

function onGestureStart(event: any): void {
  const touch = event.touches && event.touches[0]
  if (!touch) return
  gestureStartY = touch.clientY
  gestureEngaged = pageScrollTop <= 0
  gestureActive = false
  revealSettling.value = false
}

function onGestureMove(event: any): void {
  if (!gestureEngaged) return
  const touch = event.touches && event.touches[0]
  if (!touch) return
  const deltaY = touch.clientY - gestureStartY
  if (!gestureActive) {
    // 下拉超过一小段才接管，避免误触和与点击/横滑打架
    if (deltaY > 12) gestureActive = true
    else return
  }
  const next = Math.min(Math.max(deltaY, 0), REVEAL_MAX)
  if (next !== revealPull.value) revealPull.value = next
}

function onGestureEnd(): void {
  if (!gestureEngaged) return
  gestureEngaged = false
  gestureActive = false
  if (revealPull.value >= REVEAL_THRESHOLD) {
    revealPull.value = 0
    revealSettling.value = true
    uni.navigateTo({ url: '/pages/ai/chat', fail: () => { revealSettling.value = false } })
    return
  }
  if (revealPull.value > 0) {
    revealSettling.value = true
    revealPull.value = 0
    setTimeout(() => { revealSettling.value = false }, 280)
  }
}

const revealPanelY = computed(() => -(REVEAL_PANEL_HEIGHT) + revealPull.value * 0.6)
const revealContentShift = computed(() => revealPull.value * 0.35)
const revealProgress = computed(() => Math.min(Math.round((revealPull.value / REVEAL_THRESHOLD) * 100), 100))
const revealDim = computed(() => 1 - Math.min(revealPull.value / 480, 0.35))

async function loadUser(): Promise<void> {
  if (!loadedOnce.value) loading.value = true
  await whenReady()
  const u = userState.user as UserProfile | null
  if (!u) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  user.value = u
  avatarText.value = (u.name || 'C').slice(0, 1)
  greeting.value = getGreeting()

  // 课程目录（公开接口）
  let coursePool: CourseCard[] = []
  try {
    const list = await listCourses(0, 100)
    coursePool = (Array.isArray(list) ? (list as CourseCard[]) : []).map(
      (c) => prepareCourseCard(c) as CourseCard
    )
  } catch (e) {
    console.warn('[index] 读取课程目录失败', e)
  }
  popularCourses.value = (getPopularCourses(coursePool, 3) as CourseCard[]).map((c) =>
    Object.assign({}, c, { nameClass: String(courseTileNameClass(c.name) || '') })
  )

  // 课表推荐：读本机个人课表，匹配课程目录
  const stored = loadSchedule() as StoredSchedule | null
  const schedule = stored && stored.schedule ? stored.schedule : null
  const suggestions = buildScheduleSuggestions(schedule, coursePool) as ScheduleSuggestions
  if (pageAlive) {
    hasSchedule.value = suggestions.hasSchedule
    schedulePicks.value = suggestions.matches.map((match) => {
      const card = prepareCourseCard(match.course) as CourseCard
      const metaParts: string[] = []
      if (card.teacher) metaParts.push(card.teacher)
      if (card.dept) metaParts.push(card.dept)
      if (card.materialCount != null) metaParts.push(`${card.materialCount} 份资料`)
      return {
        _id: card._id || '',
        name: card.name || '',
        mark: card.coverLabel || String(card.name || '').slice(0, 1),
        scheduleLabel: match.extraLabel ? `${match.label} · ${match.extraLabel}` : match.label,
        meta: metaParts.join(' · ')
      }
    })
    schedulePending.value = suggestions.unmatched
    scheduleTotal.value = suggestions.scheduleCourseCount
    scheduleCaption.value = (schedule && schedule.semester) || '按个人课表'
    loading.value = false
    loadedOnce.value = true
  }

  // 公告 + 语录（公开接口）
  await Promise.all([loadNotice(), loadQuotes()])
}

async function loadNotice(): Promise<void> {
  try {
    const list = await listNotices()
    const arr = Array.isArray(list) ? (list as Notice[]) : []
    const picked = arr.find((n) => n.active) || arr[0] || null
    if (pageAlive && picked) notice.value = picked
  } catch (e) {
    console.warn('[CourseShare] 公告读取失败')
  }
}

function openNoticeDetail(): void {
  if (notice.value) noticeDetailVisible.value = true
}
function closeNoticeDetail(): void { noticeDetailVisible.value = false }
function dismissNotice(): void { notice.value = null; noticeDetailVisible.value = false }
function onAvatarError(): void { if (user.value) user.value.avatar = '' }

async function loadQuotes(): Promise<void> {
  stopQuoteRotation()
  try {
    const payload = await getQuoteRotation()
    const quotes = normalizeQuotes(payload) as Quote[]
    if (!pageAlive) return
    quoteRotation = quotes
    renderCurrentQuote()
    scheduleQuoteRotation()
  } catch (e) {
    if (pageAlive) { quoteRotation = null; currentQuote.value = null; quoteActiveDot.value = 0 }
    console.warn('[CourseShare] 首页语录读取失败')
  }
}

function renderCurrentQuote(): void {
  const now = Date.now()
  const quotes = quoteRotation || []
  const current = quoteAt(quotes, now) as Quote | null
  const idx = Number(quoteIndexAt(quotes, now)) || 0
  currentQuote.value = current
  quoteActiveDot.value = idx < 0 ? 0 : idx % 4
  quoteStatusDots.value = [0, 1, 2, 3].map((i) => i === quoteActiveDot.value)
}

function scheduleQuoteRotation(): void {
  const delay = millisecondsUntilNextQuote(quoteRotation || [], Date.now()) as number | null
  if (delay == null || !pageAlive) return
  quoteTimer = setTimeout(() => {
    quoteTimer = null
    if (!pageAlive) return
    renderCurrentQuote()
    scheduleQuoteRotation()
  }, delay)
}

function stopQuoteRotation(): void {
  if (quoteTimer != null) { clearTimeout(quoteTimer); quoteTimer = null }
}

function goToDiscover(): void {
  setFlag('discoverSearchRequested', true)
  uni.switchTab({ url: '/pages/discover/discover' })
}

function openFeature(route?: string): void {
  if (!route) return
  if (route === '/pages/discover/discover' || route === '/pages/school-import/school-import') {
    uni.switchTab({ url: route })
  } else {
    uni.navigateTo({ url: route })
  }
}

function openCourse(courseId: string): void {
  uni.navigateTo({
    url: `/pages/course/courseDetail?courseId=${encodeURIComponent(courseId)}`,
    fail: () => uni.showToast({ title: '打开课程失败', icon: 'none' })
  })
}
</script>

<style scoped>
.home-page { min-height: 100vh; background: var(--cs-page-bg); color: var(--cs-label); overscroll-behavior-y: contain; }
.home-shift { will-change: transform; }
.is-settling { transition: transform 280ms cubic-bezier(0.22, 0.61, 0.36, 1), opacity 280ms ease; }

/* 下拉浮出的 AI 面板：深邃墨绿渐变 + 晶莹质感 */
.ai-reveal {
  position: fixed; z-index: 60; top: 0; left: 0; right: 0;
  height: 200px; padding: 20px 20px 0; box-sizing: border-box;
  background: linear-gradient(180deg, #0E2922 0%, #173F35 100%);
  color: #F6F3EC; will-change: transform;
  box-shadow: 0 8px 32px rgba(14, 41, 34, 0.4);
}
.ai-reveal-head { display: flex; align-items: center; justify-content: space-between; }
.ai-reveal-eyebrow { font-size: 11px; letter-spacing: 2.5px; opacity: 0.72; font-weight: 600; }
.ai-reveal-course {
  font-size: 11px; border: 1px solid rgba(246, 243, 236, 0.32);
  background: rgba(255, 255, 255, 0.08);
  border-radius: 999px; padding: 3px 12px; opacity: 0.9;
  backdrop-filter: blur(4px);
}
.ai-reveal-title {
  margin-top: 14px;
  font-family: "Noto Serif SC", "Source Han Serif SC", "Songti SC", "STSong", serif;
  font-size: 22px; font-weight: 700; letter-spacing: 1.5px;
  text-shadow: 0 2px 10px rgba(0, 0, 0, 0.25);
}
.ai-reveal-slogan { margin-top: 6px; font-size: 12px; opacity: 0.8; letter-spacing: 0.5px; }
.ai-reveal-progress { display: flex; align-items: center; gap: 14px; margin-top: 14px; }
.reveal-orb { position: relative; width: 46px; height: 46px; }
.reveal-orb-ring-outer {
  position: absolute; inset: 0; border: 1.5px solid rgba(200, 151, 46, 0.45);
  border-radius: 50%; animation: orbRotate 6s linear infinite;
}
.reveal-orb-ring-inner {
  position: absolute; inset: 7px; border: 1.5px dashed rgba(246, 243, 236, 0.65);
  border-radius: 50%; animation: orbRotateRev 4s linear infinite;
}
.reveal-orb-core {
  position: absolute; inset: 15px; background: #C8972E;
  border-radius: 50%; box-shadow: 0 0 12px rgba(200, 151, 46, 0.8);
}
@keyframes orbRotate { from { transform: rotate(0deg); } to { transform: rotate(360deg); } }
@keyframes orbRotateRev { from { transform: rotate(0deg); } to { transform: rotate(-360deg); } }
.ai-reveal-pct { font-size: 17px; font-weight: 700; color: #FFFFFF; font-variant-numeric: tabular-nums; }
.ai-reveal-pct-label { margin-top: 2px; font-size: 11px; opacity: 0.75; }
.ai-reveal-action {
  position: absolute; left: 0; right: 0; bottom: 0; height: 36px;
  display: flex; align-items: center; justify-content: center;
  background: rgba(246, 243, 236, 0.96); color: #173F35;
  font-size: 13px; font-weight: 700; letter-spacing: 1px;
  transition: all 200ms ease;
}
.ai-reveal-action.is-ready {
  background: #C8972E; color: #FFFFFF;
  box-shadow: 0 -2px 14px rgba(200, 151, 46, 0.4);
}

.home-content { padding: calc(env(safe-area-inset-top) + 24rpx) 32rpx 80rpx; max-width: 960rpx; margin: 0 auto; }
.home-content > view { animation: cs-slideUp .5s var(--cs-transition-slow, cubic-bezier(.22,.61,.36,1)) both; }
.home-content > view:nth-child(2) { animation-delay: .06s; }
.home-content > view:nth-child(3) { animation-delay: .12s; }
.home-content > view:nth-child(4) { animation-delay: .18s; }
.home-content > view:nth-child(5) { animation-delay: .24s; }
.home-content > view:nth-child(6) { animation-delay: .30s; }
.home-content > scroll-view { animation: cs-slideUp .5s cubic-bezier(.22,.61,.36,1) .20s both; }
@keyframes cs-slideUp { from { opacity: 0; transform: translateY(22rpx); } to { opacity: 1; transform: none; } }

.pull-hint {
  display: flex; align-items: center; justify-content: center; gap: 10rpx;
  margin: 0 auto 22rpx; padding: 12rpx 28rpx; width: fit-content;
  border: 1rpx solid var(--cs-brand-line); border-radius: 999rpx;
  background: var(--cs-brand-wash); box-shadow: var(--cs-shadow-xs);
  transition: all 200ms ease;
}
.pull-hint-arrow { color: var(--cs-brand-text); font-size: 26rpx; font-weight: 700; animation: hintBounce 1.4s ease-in-out infinite; }
.pull-hint-text { color: var(--cs-brand-text); font-size: 23rpx; font-weight: 600; letter-spacing: 0.5rpx; animation: hintIn 420ms ease; }
@keyframes hintBounce { 0%, 100% { transform: translateY(-4rpx); opacity: 0.6; } 50% { transform: translateY(4rpx); opacity: 1; } }
@keyframes hintIn { from { opacity: 0; transform: translateY(8rpx); } to { opacity: 1; transform: none; } }

.loading-title { width: 65%; height: 58rpx; border-radius: 20rpx; }
.loading-card { height: 148rpx; margin-top: 22rpx; border-radius: 24rpx; }
.loading-state { padding: 12rpx 0; }

.home-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 6rpx; }
.eyebrow, .section-kicker { color: var(--cs-label-2); font-size: 22rpx; font-weight: 700; letter-spacing: 2rpx; }
.welcome-title { margin-top: 10rpx; font-weight: 800; }
.header-avatar {
  display: flex; width: 92rpx; height: 92rpx; align-items: center; justify-content: center;
  border: 2rpx solid var(--cs-border-card); border-radius: 50%;
  background: var(--cs-fill); color: var(--cs-brand-text); font-size: 34rpx; font-weight: 700;
  box-shadow: var(--cs-shadow-sm); overflow: hidden;
  transition: transform var(--cs-transition-fast);
}
.header-avatar:active { transform: scale(0.95); }

/* 搜索栏：尊贵墨绿微光质感 */
.search-entry.cs-paper {
  min-height: 96rpx; margin-top: 26rpx; padding: 22rpx 28rpx;
  border-radius: 26rpx;
  background: var(--cs-brand-fill-gradient, linear-gradient(135deg, #1C4D41 0%, #13352C 100%));
  border: 1rpx solid rgba(255, 255, 255, 0.12);
  box-shadow: var(--cs-shadow-brand, 0 6px 18px rgba(23, 63, 53, 0.22));
  transition: all var(--cs-transition-fast, 180ms ease);
}
.search-entry:active {
  transform: scale(.98);
  box-shadow: var(--cs-shadow-sm, 0 2px 8px rgba(23, 63, 53, 0.14));
}
.search-entry { display: flex; align-items: center; }
.search-mark {
  display: flex; width: 50rpx; height: 50rpx; align-items: center; justify-content: center;
  border: 0; color: #FFFFFF; font-size: 36rpx; font-weight: 600;
}
.search-copy { margin-left: 14rpx; flex: 1; }
.search-title { color: #FFFFFF; font-size: 30rpx; font-weight: 600; letter-spacing: 0.5rpx; }
.search-hint { margin-top: 4rpx; color: rgba(255, 255, 255, 0.76); font-size: 23rpx; }
.entry-arrow { color: #FFFFFF; font-size: 36rpx; opacity: .88; font-weight: 300; }

/* 公告横幅 */
.notice-banner {
  display: flex; margin-top: 22rpx; padding: 22rpx 26rpx; align-items: flex-start;
  border-radius: 24rpx;
  background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-xs);
}
.notice-label {
  color: var(--cs-accent);
  font: 700 24rpx/1.4 "Noto Serif SC", "Songti SC", serif;
  padding: 2rpx 10rpx; border-radius: 8rpx; background: var(--cs-accent-wash);
}
.notice-body { min-width: 0; margin-left: 16rpx; flex: 1; }
.notice-title { color: var(--cs-label); font-size: 28rpx; font-weight: 600; }
.notice-text {
  display: -webkit-box; margin-top: 6rpx; overflow: hidden;
  color: var(--cs-label-2); font-size: 24rpx; line-height: 1.55;
  -webkit-box-orient: vertical; -webkit-line-clamp: 2;
}
.notice-close {
  display: flex; width: 56rpx; height: 56rpx; align-items: center; justify-content: center;
  color: var(--cs-label-2); font-size: 34rpx; border-radius: 50%;
  transition: background var(--cs-transition-fast);
}
.notice-close:active { background: var(--cs-fill); }

/* 语录卡片 */
.quote-card.cs-paper {
  margin-top: 22rpx; padding: 28rpx 30rpx 38rpx;
  border-radius: 26rpx;
  background: linear-gradient(145deg, var(--cs-surface) 0%, var(--cs-surface-subtle) 100%);
}
.quote-card {
  position: relative; display: flex; align-items: flex-start; overflow: hidden;
  transition: opacity 180ms ease, transform var(--cs-transition-normal, 280ms ease);
}
.quote-mark {
  width: 56rpx; color: var(--cs-accent);
  font: 700 64rpx/1 "Noto Serif SC", "Songti SC", serif;
  opacity: 0.88;
}
.quote-copy { min-width: 0; padding-top: 6rpx; flex: 1; }
.quote-text {
  color: var(--cs-label);
  font: 700 31rpx/1.7 "Noto Serif SC", "Source Han Serif SC", "Songti SC", serif;
  letter-spacing: 0.5rpx;
}
.quote-attribution {
  margin-top: 12rpx; color: var(--cs-label-2); font-size: 24rpx;
  font-weight: 500; text-align: right;
}
.quote-status {
  position: absolute; right: 28rpx; bottom: 18rpx;
  display: flex; gap: 8rpx; align-items: center;
}
.quote-status-dot {
  width: 8rpx; height: 8rpx; border-radius: 50%;
  background: var(--cs-border);
  transition: all 220ms ease;
}
.quote-status-dot.is-active {
  width: 26rpx; border-radius: 8rpx; background: var(--cs-accent);
  box-shadow: 0 0 6rpx var(--cs-accent);
}

.section-header {
  display: flex; min-height: 92rpx; margin-top: 32rpx;
  align-items: center; justify-content: space-between;
}
.section-header .cs-section-title { margin-top: 6rpx; }
.section-caption { color: var(--cs-label-2); font-size: 24rpx; font-weight: 500; }

/* 热门课程轮播 */
.course-carousel { width: 100%; white-space: nowrap; }
.course-carousel-track { display: inline-flex; padding: 6rpx 4rpx 14rpx; gap: 20rpx; }
.course-tile {
  display: flex; width: 232rpx; flex: none; padding: 26rpx 20rpx;
  flex-direction: column; align-items: center; text-align: center;
  border-radius: 26rpx;
}
.course-tile-cover {
  display: flex; width: 96rpx; height: 96rpx; align-items: center; justify-content: center;
  overflow: hidden; border-radius: 22rpx;
  background: var(--cs-brand-fill); color: var(--cs-on-brand);
  border: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-xs);
}
.course-tile-image { width: 100%; height: 100%; }
.course-tile-initial { font: 700 38rpx/1 "Noto Serif SC", "Songti SC", serif; }
.course-tile-name {
  display: -webkit-box; width: 100%; margin-top: 18rpx;
  overflow: hidden; color: var(--cs-label); font-size: 26rpx;
  font-weight: 600; line-height: 1.42; word-break: break-word;
  -webkit-box-orient: vertical; -webkit-line-clamp: 3;
}
.course-tile-name.is-long { font-size: 24rpx; }
.course-tile-name.is-longer { font-size: 22rpx; }

/* 课表推荐列表 */
.pick-list { overflow: hidden; border-radius: 26rpx; }
.pick-row { display: flex; min-height: 154rpx; padding: 26rpx 24rpx; align-items: center; }
.pick-row.cs-editorial-row::after { left: 110rpx; }
.pick-mark {
  display: flex; width: 72rpx; height: 72rpx; flex: 0 0 72rpx; margin-right: 18rpx;
  align-items: center; justify-content: center; border-radius: 20rpx;
  background: var(--cs-brand-fill); color: var(--cs-on-brand);
  border: 1rpx solid var(--cs-border-card);
  font: 700 28rpx/1 "Noto Serif SC", "Songti SC", serif;
  box-shadow: var(--cs-shadow-xs);
}
.pick-copy { min-width: 0; flex: 1; }
.pick-name { color: var(--cs-label); font-size: 30rpx; font-weight: 600; line-height: 1.35; }
.pick-slot {
  display: inline-block; margin-top: 8rpx;
  color: var(--cs-accent-text); font-size: 23rpx; font-weight: 600;
}
.pick-meta { margin-top: 6rpx; color: var(--cs-label-2); font-size: 22rpx; }
.pick-chevron { margin-left: 14rpx; color: var(--cs-label-2); font-size: 36rpx; opacity: 0.6; }

.pick-empty { padding: 56rpx 36rpx; text-align: center; border-radius: 26rpx; }
.pick-empty-title { color: var(--cs-label); font-size: 32rpx; font-weight: 700; }
.pick-empty-text { margin-top: 12rpx; color: var(--cs-label-2); font-size: 25rpx; line-height: 1.7; max-width: 520rpx; margin-left: auto; margin-right: auto; }
.pick-empty-action {
  display: inline-flex; min-height: 72rpx; margin-top: 28rpx;
  padding: 0 44rpx; align-items: center; justify-content: center;
  border-radius: 24rpx;
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand); font-size: 26rpx; font-weight: 600;
  box-shadow: var(--cs-shadow-brand);
  transition: transform var(--cs-transition-fast);
}
.pick-empty-action:active { transform: scale(0.97); }

.pick-pending { margin-top: 18rpx; padding: 28rpx 26rpx; border-radius: 24rpx; }
.pick-pending-title { color: var(--cs-label); font-size: 26rpx; font-weight: 600; }
.pick-pending-list { margin-top: 12rpx; }
.pick-pending-item { margin-top: 8rpx; color: var(--cs-label-2); font-size: 24rpx; }
.pick-pending-slot { margin-left: 14rpx; color: var(--cs-accent-text); font-size: 22rpx; }
.pick-pending-action {
  margin-top: 18rpx; color: var(--cs-brand-text); font-size: 26rpx;
  font-weight: 600; text-align: right;
}

/* 公告详情弹层 */
.notice-detail-layer {
  position: fixed; z-index: 40; inset: 0; display: flex;
  padding: 32rpx; align-items: center; justify-content: center;
  background: var(--cs-scrim); backdrop-filter: blur(8px);
}
.notice-detail {
  width: 100%; max-height: 75vh; padding: 36rpx 32rpx;
  border-radius: 32rpx; background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-lg);
  animation: cs-slideUp .25s ease both;
}
.notice-detail-head { display: flex; align-items: center; justify-content: space-between; }
.notice-detail-label {
  color: var(--cs-accent);
  font: 700 24rpx/1.4 "Noto Serif SC", "Songti SC", serif;
  letter-spacing: 2rpx;
  padding: 4rpx 14rpx; border-radius: 8rpx; background: var(--cs-accent-wash);
}
.notice-detail-close {
  display: flex; width: 64rpx; height: 64rpx; align-items: center; justify-content: center;
  color: var(--cs-label-2); font-size: 38rpx; border-radius: 50%;
  transition: background var(--cs-transition-fast);
}
.notice-detail-close:active { background: var(--cs-fill); }
.notice-detail-title {
  margin-top: 20rpx; color: var(--cs-label);
  font-size: 36rpx; font-weight: 700; line-height: 1.45;
}
.notice-detail-scroll { max-height: 50vh; margin-top: 22rpx; }
.notice-detail-content {
  padding-bottom: 12rpx; color: var(--cs-body);
  font-size: 28rpx; line-height: 1.85; white-space: pre-wrap;
}
</style>
