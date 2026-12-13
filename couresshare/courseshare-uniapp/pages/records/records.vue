<template>
  <view class="page-shell records-page">
    <cs-nav />
    <view class="records-header">
      <view class="page-kicker">PERSONAL LEDGER</view>
      <view class="cs-page-title">学习记录</view>
      <view class="page-description">按时间保存你的资料上传与下载轨迹</view>
    </view>

    <view class="record-tabs cs-paper">
      <button class="record-tab" :class="{ 'record-tab-active': activeTab === 'uploads' }" data-tab="uploads" @tap="switchTab">我的上传</button>
      <button class="record-tab" :class="{ 'record-tab-active': activeTab === 'downloads' }" data-tab="downloads" @tap="switchTab">我的下载</button>
    </view>

    <view v-if="loading" class="records-loading">
      <view class="skeleton record-skeleton"></view>
      <view class="skeleton record-skeleton"></view>
    </view>

    <block v-else-if="activeTab === 'uploads'">
      <view v-if="uploadsError" class="empty-records cs-paper">
        <view class="empty-title">上传记录加载失败</view>
        <view class="empty-copy">{{ uploadsError }}</view>
      </view>
      <view v-else-if="!uploads.length" class="empty-records cs-paper">
        <view class="empty-title">还没有上传记录</view>
        <view class="empty-copy">在课程里上传资料后，会在这里留下记录</view>
      </view>
      <view v-else class="record-list cs-paper">
        <view v-for="item in uploads" :key="item.id" class="record-card cs-editorial-row">
          <view class="cs-file-mark">{{ item.fileType }}</view>
          <view class="record-copy">
            <view class="record-title">{{ item.title || item.fileName }}</view>
            <view class="record-course">{{ item.courseName || '未知课程' }}</view>
            <view class="record-meta">{{ item.timeLabel }}</view>
            <view v-if="item.indexStatus" class="record-index" :class="'index-' + item.indexStatus.toLowerCase()">
              {{ indexStatusLabel(item.indexStatus) }}<text v-if="item.indexError"> · {{ item.indexError }}</text>
            </view>
            <button v-if="item.canRetryIndex" size="mini" :disabled="!!retrying" @tap="retryIndex(item.id)">重试索引</button>
          </view>
        </view>
      </view>
    </block>

    <block v-else>
      <view v-if="!downloads.length" class="empty-records cs-paper">
        <view class="empty-title">还没有下载记录</view>
        <view class="empty-copy">下载课程资料后会在这里留下记录</view>
      </view>
      <view v-else class="record-list cs-paper">
        <view
          v-for="(item, i) in downloads"
          :key="i"
          class="record-card cs-editorial-row"
        >
          <view class="cs-file-mark download-mark">{{ item.fileType }}</view>
          <view class="record-copy">
            <view class="record-title">{{ item.materialTitle }}</view>
            <view class="record-course">{{ item.courseName }}</view>
            <view class="record-meta">{{ item.timeLabel }}</view>
          </view>
        </view>
      </view>
    </block>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { useUser, whenReady } from '@/store/user'
import { listDownloads } from '@/utils/downloads'
import { listMyUploads, retryMaterialIndex } from '@/api'
import { indexStatusLabel } from '@/utils/indexStatus'

interface DownloadRecord {
  fileType?: string
  materialTitle?: string
  courseName?: string
  createdAt?: string
  timeLabel?: string
}

interface UploadRecord {
  id: string
  fileType?: string
  title?: string
  fileName?: string
  courseName?: string
  createdAt?: string
  timeLabel?: string
  indexStatus?: string
  indexError?: string
  canRetryIndex?: boolean
}

const userState = useUser()

const loading = ref(true)
const activeTab = ref<'uploads' | 'downloads'>('downloads')
const downloads = ref<DownloadRecord[]>([])
const uploads = ref<UploadRecord[]>([])
const uploadsError = ref('')
const retrying = ref('')

let pageAlive = false
let initialLoad = true

onLoad((options: any = {}) => {
  pageAlive = true
  activeTab.value = options.tab === 'uploads' ? 'uploads' : 'downloads'
  loadRecords()
})
onShow(() => {
  if (initialLoad) {
    initialLoad = false
    return
  }
  loadRecords()
})
onPullDownRefresh(async () => {
  await loadRecords()
  uni.stopPullDownRefresh()
})

function formatDate(value?: string): string {
  const date = new Date(value || '')
  if (Number.isNaN(date.getTime())) return '—'
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}/${pad(date.getMonth() + 1)}/${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function decorate(d: DownloadRecord): DownloadRecord {
  return {
    ...d,
    timeLabel: formatDate(d.createdAt)
  }
}

function fileTypeOf(name?: string): string {
  const text = String(name || '')
  const index = text.lastIndexOf('.')
  if (index <= 0 || index === text.length - 1) return 'FILE'
  return text.slice(index + 1).toUpperCase().slice(0, 4)
}

async function loadUploads(): Promise<void> {
  try {
    const list = (await listMyUploads()) as UploadRecord[]
    uploads.value = (Array.isArray(list) ? list : []).map((m) => ({
      ...m,
      fileType: fileTypeOf(m.fileName),
      timeLabel: formatDate(m.createdAt),
      indexStatus: String(m.indexStatus || '').toUpperCase(),
      indexError: m.indexError || ''
    }))
    uploadsError.value = ''
  } catch (e) {
    uploads.value = []
    uploadsError.value = e instanceof Error && e.message ? e.message : '服务端暂不可用，请稍后重试'
  }
}

async function retryIndex(id: string): Promise<void> {
  retrying.value = id
  try {
    await retryMaterialIndex(id)
    await loadUploads()
  } catch (error) {
    uni.showToast({ title: error instanceof Error ? error.message : '重试失败', icon: 'none' })
  } finally {
    retrying.value = ''
  }
}

async function loadRecords(): Promise<void> {
  if (!pageAlive) return
  loading.value = true
  await whenReady()
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  const list = (listDownloads() as DownloadRecord[]).map(decorate)
  downloads.value = list
  await loadUploads()
  loading.value = false
}

function switchTab(e: any): void {
  const tab = e.currentTarget.dataset.tab as 'uploads' | 'downloads' | undefined
  if (tab !== 'uploads' && tab !== 'downloads') return
  activeTab.value = tab
}
</script>

<style scoped>
.records-page { padding-top: 30rpx; padding-bottom: 80rpx; }
.records-header { padding-bottom: 28rpx; }
.page-kicker { margin-bottom: 10rpx; color: var(--cs-accent); font-size: 22rpx; font-weight: 700; letter-spacing: 3rpx; }
.page-description { margin-top: 10rpx; color: var(--cs-label-2); font-size: 26rpx; }

.record-tabs { display: flex; margin-top: 24rpx; padding: 6rpx; border: 1rpx solid var(--cs-border-subtle); border-radius: 22rpx; background: var(--cs-fill); box-sizing: border-box; }
.record-tab { display: flex; height: 76rpx; flex: 1; align-items: center; justify-content: center; border-radius: 18rpx; color: var(--cs-label-2); font-size: 26rpx; font-weight: 600; line-height: normal; background: transparent; transition: all 0.2s cubic-bezier(0.2, 0.8, 0.2, 1); }
.record-tab-active { background: var(--cs-surface); color: var(--cs-brand-text); font-weight: 700; box-shadow: var(--cs-shadow-xs); }

.records-loading, .record-list { margin-top: 24rpx; }
.record-skeleton { height: 132rpx; margin-bottom: 16rpx; border-radius: 24rpx; }
.record-list { overflow: hidden; border: 1rpx solid var(--cs-border-card); border-radius: 24rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-card); }

.empty-records { display: flex; min-height: 320rpx; margin-top: 24rpx; padding: 56rpx; flex-direction: column; align-items: center; justify-content: center; text-align: center; border: 1rpx solid var(--cs-border-card); border-radius: 24rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-card); }
.empty-title { color: var(--cs-label); font-family: "Songti SC", "STSong", serif; font-size: 32rpx; font-weight: 700; }
.empty-copy { margin-top: 14rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.6; }

.record-card { position: relative; display: flex; min-height: 140rpx; padding: 26rpx 28rpx; align-items: center; border-bottom: 1rpx solid var(--cs-border-subtle); transition: background-color 0.15s ease; }
.record-card:last-child { border-bottom: 0; }
.record-card:active { background: var(--cs-fill); }
.download-mark { background: var(--cs-fill); }
.record-copy { min-width: 0; margin-left: 22rpx; flex: 1; }
.record-title { overflow: hidden; color: var(--cs-label); font-size: 28rpx; font-weight: 650; text-overflow: ellipsis; white-space: nowrap; line-height: 1.35; }
.record-course, .record-meta { margin-top: 6rpx; overflow: hidden; color: var(--cs-label-2); font-size: 24rpx; text-overflow: ellipsis; white-space: nowrap; }
.record-index { display: inline-block; margin-top: 8rpx; padding: 2rpx 12rpx; border-radius: 8rpx; font-size: 20rpx; font-weight: 600; white-space: nowrap; }
.record-index.index-pending, .record-index.index-indexing { background: var(--cs-brand-wash); color: var(--cs-brand-text); }
.record-index.index-success { background: var(--cs-ok-soft); color: var(--cs-ok-text); }
.record-index.index-failed { background: var(--cs-danger-soft); color: var(--cs-danger); }
.record-index.index-skipped { background: var(--cs-fill); color: var(--cs-label-2); }
</style>
