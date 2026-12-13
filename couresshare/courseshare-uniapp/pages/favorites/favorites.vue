<template>
  <view class="page-shell fav-page">
    <cs-nav />
    <view class="page-header">
      <view class="page-kicker">PERSONAL COLLECTION</view>
      <view class="cs-page-title">我的收藏</view>
      <view class="page-description">保留值得反复查阅的课程与资料</view>
      <view v-if="!loading && favorites.length" class="page-summary">
        课程 {{ courseCount }} · 资料 {{ materialCount }}
      </view>
    </view>

    <view v-if="loading" class="loading-state">
      <view class="skeleton fav-skeleton"></view>
      <view class="skeleton fav-skeleton"></view>
    </view>

    <view v-else-if="!favorites.length" class="empty-state cs-paper">
      <view class="empty-title">收藏夹还是空的</view>
      <view class="empty-description">去课程目录，点课程卡右侧的 ☆ 收藏课程，收藏的内容会集中在这里。</view>
      <view class="empty-action" @tap="goToCatalog">去课程目录</view>
    </view>

    <view v-else class="fav-list cs-paper">
      <view
        v-for="item in favorites"
        :key="item.key"
        class="fav-card cs-editorial-row"
        @tap="openFav"
        :data-target-id="item.targetId"
        :data-target-type="item.targetType"
        :data-course-id="item.courseId"
        :data-missing="item.missing"
      >
        <view class="fav-card-type" :class="item.targetType === 'course' ? 'course-mark' : 'cs-file-mark'">
          {{ item.mark }}
        </view>
        <view class="fav-card-copy">
          <view class="fav-card-name">{{ item.targetName }}</view>
          <view v-if="item.meta" class="fav-card-meta">{{ item.kindLabel }} · {{ item.meta }}</view>
          <view v-else class="fav-card-meta">{{ item.kindLabel }}</view>
          <view v-if="item.createdAt" class="fav-card-date">收藏于 {{ item.createdAt }}</view>
        </view>
        <view class="fav-card-remove" @tap.stop="removeFav" :data-target-id="item.targetId" :data-target-type="item.targetType">移除</view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { listCourses } from '@/api'
import { useUser, whenReady } from '@/store/user'
import { prepareCourseCard } from '@/utils/course'
import { listFavorites, toggleFavorite } from '@/utils/favorites'

interface CourseCard {
  id: string
  name?: string
  dept?: string
  status?: string
  coverLabel?: string
  materialCount?: number | string
}

interface FavoriteRecord {
  targetId: string
  targetType: string
  createdAt?: string
}

interface DecoratedFavorite extends FavoriteRecord {
  key: string
  targetName?: string
  mark: string
  kindLabel: string
  meta: string
  missing: boolean
  createdAt: string
  courseId?: string
}

interface TapEvent {
  currentTarget: {
    dataset: {
      targetId?: string
      targetType?: string
      missing?: boolean | string
    }
  }
}

const userState = useUser()

const loading = ref(true)
const favorites = ref<DecoratedFavorite[]>([])
const courseCount = ref(0)
const materialCount = ref(0)

let pageAlive = false

onLoad(() => {
  pageAlive = true
  loadFavs()
})
onShow(() => {
  if (!loading.value) loadFavs()
})
onPullDownRefresh(async () => {
  await loadFavs()
  uni.stopPullDownRefresh()
})

function formatTime(iso?: string): string {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}/${pad(d.getMonth() + 1)}/${pad(d.getDate())}`
}

async function buildCourseIndex(): Promise<Map<string, CourseCard>> {
  try {
    const list = await listCourses(0, 200)
    const arr = Array.isArray(list) ? (list as CourseCard[]) : []
    const map = new Map<string, CourseCard>()
    arr.forEach((c) => {
      if (c && c.status !== 'merged' && c.status !== 'deleted') {
        map.set(String(c.id), prepareCourseCard(c) as CourseCard)
      }
    })
    return map
  } catch (e) {
    return new Map()
  }
}

function countMaterials(course?: CourseCard): number | null {
  return course ? Number(course.materialCount) || 0 : null
}

function decorateFavorite(favorite: FavoriteRecord, courseIndex: Map<string, CourseCard>): DecoratedFavorite {
  const createdAt = formatTime(favorite.createdAt)
  if (favorite.targetType === 'course') {
    const course = courseIndex.get(String(favorite.targetId))
    if (!course) {
      return {
        ...favorite,
        key: 'course:' + favorite.targetId,
        mark: '课',
        kindLabel: '课程',
        meta: '课程已不在目录',
        missing: true,
        createdAt
      }
    }
    const materials = countMaterials(course)
    const metaParts: string[] = []
    if (course.dept) metaParts.push(course.dept)
    if (materials != null) metaParts.push(`${materials} 份资料`)
    return {
      ...favorite,
      key: 'course:' + favorite.targetId,
      targetName: course.name || favorite.targetId,
      mark: course.coverLabel || String(course.name || '课').slice(0, 1),
      kindLabel: '课程',
      meta: metaParts.join(' · '),
      missing: false,
      createdAt
    }
  }
  return {
    ...favorite,
    key: 'material:' + favorite.targetId,
    mark: 'FILE',
    kindLabel: '课程资料',
    targetName: '收藏的课程资料',
    meta: '课程资料',
    missing: false,
    createdAt
  }
}

async function loadFavs(): Promise<void> {
  if (!pageAlive) return
  loading.value = true
  await whenReady()
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  const records = listFavorites() as FavoriteRecord[]
  const courseIndex = await buildCourseIndex()
  const decorated = records
    .slice()
    .sort((left, right) => (Date.parse(right.createdAt || '') || 0) - (Date.parse(left.createdAt || '') || 0))
    .map((f) => decorateFavorite(f, courseIndex))
  courseCount.value = decorated.filter((i) => i.targetType === 'course').length
  materialCount.value = decorated.length - courseCount.value
  favorites.value = decorated
  loading.value = false
}

function openFav(e: any): void {
  const { targetId, targetType, missing } = e.currentTarget.dataset as TapEvent['currentTarget']['dataset']
  if (!targetId) return
  if (targetType === 'course') {
    if (missing === true || missing === 'true') {
      uni.showToast({ title: '该课程已不在目录', icon: 'none' })
      return
    }
    uni.navigateTo({ url: `/pages/course/courseDetail?courseId=${encodeURIComponent(targetId)}` })
  } else {
    // 资料收藏无课程上下文，引导回课程目录浏览
    uni.showToast({ title: '可在对应课程详情查看资料', icon: 'none' })
  }
}

function goToCatalog(): void {
  uni.switchTab({ url: '/pages/discover/discover' })
}

function removeFav(e: any): void {
  const { targetId, targetType } = e.currentTarget.dataset as TapEvent['currentTarget']['dataset']
  if (!targetId || !targetType) return
  const result = toggleFavorite(targetId, targetType)
  if (result.ok) {
    uni.showToast({ title: '已取消收藏', icon: 'success' })
    loadFavs()
  } else {
    uni.showToast({ title: '操作失败', icon: 'none' })
  }
}
</script>

<style scoped>
.fav-page { padding-top: 30rpx; padding-bottom: 80rpx; }
.page-header { padding-bottom: 28rpx; }
.page-kicker { margin-bottom: 10rpx; color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; letter-spacing: 3rpx; }
.page-description { margin-top: 10rpx; color: var(--cs-label-2); font-size: 26rpx; }

.loading-state { padding-top: 24rpx; }
.fav-skeleton { height: 124rpx; margin-bottom: 16rpx; border-radius: 20rpx; }

.page-summary { margin-top: 14rpx; color: var(--cs-accent-text); font-size: 24rpx; }

.empty-state { margin-top: 24rpx; padding: 82rpx 32rpx; text-align: center; }
.empty-title { color: var(--cs-label); font-size: 30rpx; font-weight: 600; }
.empty-description { margin-top: 12rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.7; }

.empty-action {
  display: inline-flex;
  min-height: 68rpx;
  margin-top: 26rpx;
  padding: 0 40rpx;
  align-items: center;
  justify-content: center;
  border-radius: 24rpx;
  background: var(--cs-brand-fill);
  color: var(--cs-on-brand);
  font-size: 26rpx;
}

.fav-list { margin-top: 24rpx; overflow: hidden; }
.fav-card { display: flex; min-height: 126rpx; padding: 24rpx; align-items: center; }
.course-mark { display: flex; width: 72rpx; height: 72rpx; flex: 0 0 72rpx; align-items: center; justify-content: center; border: 0; border-radius: 18rpx; background: var(--cs-brand-fill); color: var(--cs-on-brand); font-family: "Songti SC", "STSong", "SimSun", serif; font-size: 28rpx; font-weight: 700; }
.fav-card-copy { min-width: 0; margin-left: 20rpx; flex: 1; }
.fav-card-name { overflow: hidden; color: var(--cs-label); font-size: 28rpx; font-weight: 500; text-overflow: ellipsis; white-space: nowrap; }
.fav-card-meta { margin-top: 8rpx; color: var(--cs-label-2); font-size: 22rpx; }
.fav-card-date { margin-top: 4rpx; color: var(--cs-border); font-size: 22rpx; }
.fav-card-remove { flex: none; padding: 16rpx 0 16rpx 20rpx; color: var(--cs-danger); font-size: 24rpx; }
</style>
