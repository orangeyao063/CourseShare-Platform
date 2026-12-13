<template>
  <view class="page-shell wrong-page">
    <cs-nav />
    <view class="page-header">
      <view class="page-kicker">MISTAKE NOTEBOOK</view>
      <view class="cs-page-title">错题本</view>
      <view class="page-description">答错的题、正确答案与解析都收在这里，点一下可以针对知识点再练</view>
      <view v-if="!loading && attempts.length" class="page-summary">最近 {{ attempts.length }} 道错题</view>
    </view>

    <view v-if="loading" class="loading-state">
      <view class="skeleton wrong-skeleton"></view>
      <view class="skeleton wrong-skeleton"></view>
    </view>

    <view v-else-if="loadFailed" class="empty-state cs-paper">
      <view class="empty-title">错题本暂时加载失败</view>
      <view class="empty-action" @tap="load">重试</view>
    </view>

    <view v-else-if="!attempts.length" class="empty-state cs-paper">
      <view class="empty-title">还没有错题</view>
      <view class="empty-description">在 AI 助教中作答，多选题选完后确认。答错的题会收进这里。</view>
      <view class="empty-action" @tap="goPractice">去出题</view>
    </view>

    <view v-else class="wrong-list">
      <view v-for="item in attempts" :key="item.id" class="wrong-card cs-paper">
        <view class="wrong-head">
          <text class="wrong-kp">{{ item.kp || '未标注' }}</text>
          <text class="wrong-time">{{ formatTime(item.submitTime) }}</text>
        </view>

        <view class="wrong-stem">{{ item.stem }}</view>

        <view class="wrong-options">
          <view
            v-for="(opt, oi) in item.options"
            :key="oi"
            class="wrong-option"
            :class="optionClass(item, oi)"
          >
            <text class="wrong-option-key">{{ optionKey(item, oi) }}</text>
            <text class="wrong-option-text">{{ opt }}</text>
          </view>
        </view>

        <view class="wrong-answer-line">
          <text class="wrong-label">你选了</text>
          <text class="wrong-pick">{{ pickedText(item) }}</text>
          <text class="wrong-label">正确答案</text>
          <text class="wrong-correct">{{ answerText(item) }}</text>
        </view>

        <view v-if="item.explanation" class="wrong-explain">解析：{{ item.explanation }}</view>

        <view class="wrong-actions">
          <text v-if="item.kp" class="wrong-practice" @tap="practice(item)">针对这个知识点再练</text>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow, onUnload, onPullDownRefresh } from '@dcloudio/uni-app'
import { getWrongAttempts } from '@/api/ai'
import { whenReady } from '@/store/user'

interface WrongAttempt {
  id: string
  stem?: string
  type?: string
  options?: string[]
  answerIndex?: number
  pickedIndex?: number
  pickedIndexes?: number[]
  answerIndexes?: number[]
  answer?: string
  explanation?: string
  kp?: string
  courseId?: string
  submitTime?: string
}

const loading = ref(true)
const loadFailed = ref(false)
const attempts = ref<WrongAttempt[]>([])

let pageAlive = false
let loadVersion = 0

onLoad(() => {
  pageAlive = true
})

// onShow 而不是 onLoad：从 AI 助教练完返回时也要刷新，才能看到新的错题
onShow(() => {
  load()
})

onUnload(() => {
  pageAlive = false
})

onPullDownRefresh(async () => {
  await load()
  uni.stopPullDownRefresh()
})

async function load(): Promise<void> {
  const version = ++loadVersion
  loading.value = true
  loadFailed.value = false
  try {
    await whenReady()
    const list = (await getWrongAttempts({ wrongOnly: true, limit: 50 })) as WrongAttempt[]
    if (!pageAlive || version !== loadVersion) return
    attempts.value = Array.isArray(list) ? list : []
  } catch {
    if (!pageAlive || version !== loadVersion) return
    attempts.value = []
    loadFailed.value = true
  } finally {
    if (pageAlive && version === loadVersion) loading.value = false
  }
}

function optionKey(item: WrongAttempt, index: number): string {
  return item.type === 'judge' ? '·' : String.fromCharCode(65 + index)
}


function optionClass(item: WrongAttempt, index: number): string {
  if (item.answerIndexes?.includes(index) || index === item.answerIndex) return 'is-correct'
  if (item.pickedIndexes?.includes(index) || index === item.pickedIndex) return 'is-wrong'
  return ''
}

function choicesText(item: WrongAttempt, indexes: number[] | undefined, index: number | undefined): string {
  const choices = indexes?.length ? indexes : typeof index === 'number' ? [index] : []
  return choices.filter((value) => item.options?.[value])
    .map((value) => optionKey(item, value) + '. ' + item.options?.[value]).join('；')
}

function pickedText(item: WrongAttempt): string {
  return choicesText(item, item.pickedIndexes, item.pickedIndex) || '未作答'
}

function answerText(item: WrongAttempt): string {
  if (['multi', 'multiple', 'multi_choice'].includes(item.type || '') && !item.answerIndexes?.length) return '历史题目缺少完整参考答案'
  return choicesText(item, item.answerIndexes, item.answerIndex) || item.answer || ''
}

function formatTime(value?: string): string {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getMonth() + 1}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function practice(item: WrongAttempt): void {
  if (!item || !item.kp || item.kp === '未标注') return
  const params = [`preset=${encodeURIComponent(`针对「${item.kp}」出5道题`)}`]
  if (item.courseId) params.push(`courseId=${encodeURIComponent(item.courseId)}`)
  uni.navigateTo({ url: `/pages/ai/chat?${params.join('&')}` })
}

function goPractice(): void {
  uni.navigateTo({ url: '/pages/ai/chat' })
}
</script>

<style scoped>
.wrong-page { padding-bottom: 60rpx; max-width: 960rpx; margin: 0 auto; }

.page-header { padding-bottom: 28rpx; }
.page-kicker { margin-bottom: 10rpx; color: var(--cs-label-2); font-size: 22rpx; font-weight: 700; letter-spacing: 3rpx; }
.page-description { margin-top: 12rpx; color: var(--cs-label-2); font-size: 25rpx; line-height: 1.7; }
.page-summary {
  display: inline-block; margin-top: 16rpx; padding: 4rpx 16rpx;
  border-radius: 999rpx; background: var(--cs-accent-wash);
  color: var(--cs-accent-text); font-size: 22rpx; font-weight: 600;
  border: 1rpx solid rgba(200, 151, 46, 0.25);
}

.loading-state { padding-top: 24rpx; }
.wrong-skeleton { height: 220rpx; margin-bottom: 18rpx; border-radius: 24rpx; }

.empty-state { margin-top: 24rpx; padding: 88rpx 36rpx; text-align: center; border-radius: 28rpx; }
.empty-title { color: var(--cs-label); font-size: 32rpx; font-weight: 700; }
.empty-description { margin-top: 14rpx; color: var(--cs-label-2); font-size: 25rpx; line-height: 1.7; max-width: 500rpx; margin-left: auto; margin-right: auto; }
.empty-action {
  display: inline-flex; min-height: 72rpx; margin-top: 28rpx; padding: 0 44rpx;
  align-items: center; justify-content: center; border-radius: 999rpx;
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  color: var(--cs-on-brand); font-size: 26rpx; font-weight: 600;
  box-shadow: var(--cs-shadow-brand);
}

.wrong-list { display: flex; flex-direction: column; gap: 24rpx; }
.wrong-card { padding: 30rpx 28rpx; border-radius: 26rpx; }
.wrong-head { display: flex; align-items: center; justify-content: space-between; gap: 14rpx; }
.wrong-kp {
  padding: 4rpx 16rpx; border: 1rpx solid var(--cs-brand-line);
  border-radius: 999rpx; background: var(--cs-brand-wash);
  color: var(--cs-brand-text); font-size: 21rpx; font-weight: 600;
}
.wrong-time { flex: none; color: var(--cs-label-2); font-size: 22rpx; font-variant-numeric: tabular-nums; }
.wrong-stem { margin-top: 18rpx; color: var(--cs-label); font-size: 29rpx; font-weight: 600; line-height: 1.65; }
.wrong-options { margin-top: 16rpx; display: flex; flex-direction: column; gap: 12rpx; }
.wrong-option {
  display: flex; padding: 14rpx 18rpx; border: 1rpx solid var(--cs-border-card);
  border-radius: 14rpx; gap: 12rpx; background: var(--cs-surface);
}
.wrong-option.is-correct {
  border-color: var(--cs-ok, #2E7D56);
  background: var(--cs-ok-soft, #E8F5EE);
}
.wrong-option.is-wrong {
  border-color: var(--cs-danger);
  background: var(--cs-danger-soft);
}
.wrong-option-key { flex: none; color: var(--cs-label-2); font-size: 24rpx; font-weight: 600; }
.wrong-option-text { flex: 1; color: var(--cs-label); font-size: 26rpx; line-height: 1.5; }
.wrong-answer-line {
  margin-top: 18rpx; display: flex; flex-wrap: wrap; align-items: center;
  gap: 12rpx; font-size: 23rpx; padding: 12rpx 16rpx; border-radius: 12rpx;
  background: var(--cs-fill);
}
.wrong-label { color: var(--cs-label-2); font-weight: 500; }
.wrong-pick { color: var(--cs-danger); font-weight: 700; }
.wrong-correct { color: var(--cs-ok-text, #1B5E3C); font-weight: 700; }
.wrong-explain {
  margin-top: 14rpx; padding: 16rpx 20rpx; border-radius: 14rpx;
  background: var(--cs-fill); color: var(--cs-body); font-size: 24rpx;
  line-height: 1.7; border: 1rpx solid var(--cs-border-subtle);
}
.wrong-actions { margin-top: 18rpx; display: flex; justify-content: flex-end; }
.wrong-practice {
  display: inline-flex; align-items: center; padding: 10rpx 24rpx;
  border: 1rpx solid var(--cs-brand-line); border-radius: 999rpx;
  background: var(--cs-brand-wash); color: var(--cs-brand-text);
  font-size: 23rpx; font-weight: 600;
  transition: all var(--cs-transition-fast);
}
.wrong-practice:active { transform: scale(0.96); background: var(--cs-fill-hover); }
</style>
