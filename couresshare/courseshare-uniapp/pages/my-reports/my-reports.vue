<template>
  <view class="page-shell report-page">
    <cs-nav />
    <view class="page-header">
      <view class="page-kicker">REPORT &amp; FEEDBACK</view>
      <view class="cs-page-title">我的举报</view>
      <view class="page-description">这里能看到每条举报的处理进度，以及被驳回的原因</view>
      <view v-if="!loading && reports.length" class="page-summary">
        共 {{ reports.length }} 条 · 待处理 {{ pendingCount }}
      </view>
    </view>

    <view v-if="loading" class="loading-state">
      <view class="skeleton report-skeleton"></view>
      <view class="skeleton report-skeleton"></view>
    </view>

    <view v-else-if="!reports.length" class="empty-state cs-paper">
      <view class="empty-title">还没有提交过举报</view>
      <view class="empty-description">在课程资料的「举报」入口提交后，这里会记录每条举报，处理结果和被驳回的原因都会同步回来。</view>
    </view>

    <view v-else class="report-list cs-paper">
      <view v-for="item in reports" :key="item.id" class="report-card cs-editorial-row">
        <view class="report-head">
          <view class="report-target">{{ item.targetLabel }}</view>
          <view class="report-status" :class="'status-' + item.statusTone">{{ item.statusLabel }}</view>
        </view>
        <view class="report-type">{{ item.targetTypeLabel }}举报</view>
        <view class="report-reason">举报理由：{{ item.reason }}</view>
        <view v-if="item.resultLabel" class="report-result">{{ item.resultLabel }}</view>
        <view v-if="item.resolveNote" class="report-note">
          <text class="report-note-label">{{ item.statusTone === 'dismissed' ? '驳回原因' : '处理说明' }}</text>
          <text class="report-note-body">{{ item.resolveNote }}</text>
        </view>
        <view class="report-dates">
          <text>提交于 {{ item.createdAtLabel || '—' }}</text>
          <text v-if="item.resolvedAtLabel"> · 处理于 {{ item.resolvedAtLabel }}</text>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { listMyReports } from '@/utils/reports'

interface ReportItem {
  id: string
  targetLabel?: string
  targetTypeLabel?: string
  status?: string
  statusTone?: string
  statusLabel?: string
  reason?: string
  resultLabel?: string
  resolveNote?: string
  createdAt?: string
  resolvedAt?: string
  createdAtLabel?: string
  resolvedAtLabel?: string
}

const loading = ref(true)
const reports = ref<ReportItem[]>([])
const pendingCount = ref(0)

let pageAlive = false
let loadedOnce = false

onLoad(() => {
  pageAlive = true
  loadReports()
})
onShow(() => {
  if (!loadedOnce) return
  loadReports()
})
onPullDownRefresh(async () => {
  await loadReports()
  uni.stopPullDownRefresh()
})

function formatDate(value?: string): string {
  const date = new Date(value || '')
  if (Number.isNaN(date.getTime())) return '—'
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}/${pad(date.getMonth() + 1)}/${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function decorate(r: ReportItem): ReportItem {
  return {
    ...r,
    createdAtLabel: formatDate(r.createdAt),
    resolvedAtLabel: r.resolvedAt ? formatDate(r.resolvedAt) : ''
  }
}

function loadReports(): void {
  if (!pageAlive) return
  loading.value = true
  const list = (listMyReports() as ReportItem[]).map(decorate)
  loadedOnce = true
  reports.value = list
  pendingCount.value = list.filter((i) => i.status === 'pending').length
  loading.value = false
}
</script>

<style scoped>
.report-page { padding-top: 30rpx; padding-bottom: 80rpx; }
.page-header { padding-bottom: 28rpx; }
.page-kicker { margin-bottom: 10rpx; color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; letter-spacing: 3rpx; }
.page-description { margin-top: 10rpx; color: var(--cs-label-2); font-size: 26rpx; }
.page-summary { margin-top: 14rpx; color: var(--cs-accent-text); font-size: 24rpx; }

.loading-state { padding-top: 24rpx; }
.report-skeleton { height: 190rpx; margin-bottom: 16rpx; border-radius: 20rpx; }

.empty-state { margin-top: 24rpx; padding: 82rpx 32rpx; text-align: center; }
.empty-title { color: var(--cs-label); font-size: 30rpx; font-weight: 600; }
.empty-description { margin-top: 12rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.7; }

.report-list { margin-top: 24rpx; overflow: hidden; }
.report-card { display: block; padding: 26rpx 24rpx; }

.report-head { display: flex; align-items: center; justify-content: space-between; }
.report-target {
  min-width: 0; flex: 1; overflow: hidden; color: var(--cs-label); font-size: 28rpx; font-weight: 500; text-overflow: ellipsis; white-space: nowrap;
}
.report-status {
  flex: none; margin-left: 16rpx; padding: 6rpx 16rpx; border-radius: 999rpx; font-size: 22rpx; letter-spacing: 1rpx;
}
.status-pending { background: var(--cs-fill); color: var(--cs-accent-text); }
.status-resolved { background: var(--cs-fill); color: var(--cs-brand-text); }
.status-dismissed { background: var(--cs-danger-soft); color: var(--cs-danger); }

.report-type { margin-top: 8rpx; color: var(--cs-border); font-size: 22rpx; }
.report-reason { margin-top: 12rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.6; }
.report-result { margin-top: 10rpx; color: var(--cs-label); font-size: 24rpx; }
.report-note { margin-top: 14rpx; padding: 18rpx 20rpx; border-radius: 16rpx; background: var(--cs-fill); }
.report-note-label { color: var(--cs-label-2); font-size: 22rpx; }
.report-note-body { margin-left: 10rpx; color: var(--cs-label); font-size: 24rpx; line-height: 1.6; }
.report-dates { margin-top: 14rpx; color: var(--cs-border); font-size: 22rpx; }
</style>
