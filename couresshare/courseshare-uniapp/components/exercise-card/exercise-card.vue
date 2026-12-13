<template>
  <view class="ai-exercise">
    <view class="ex-head">
      <view class="ex-head-copy">
        <text class="ex-title">{{ exercise.title || '练习题' }}</text>
        <!-- 来源必须说清楚：学生拿到题会默认它来自课件，不标就是误导 -->
        <text class="ex-source" :class="exercise._general ? 'general' : 'material'">
          {{ exercise._general ? '通用练习 · 未使用课程资料' : '基于课程资料' }}
        </text>
      </view>
      <view class="ex-head-right">
        <text class="ex-meta">{{ exercise.exercises.length }} 题 · 已记录 {{ recordedCount(exercise) }}</text>
        <text
          v-if="exercise._submissionId && !exercise._submitting && !exercise._submitted"
          class="ex-submit"
          @click="emit('submit', exercise)"
        >重试提交</text>
        <text v-if="exercise._submitting" class="ex-submit ex-submit-loading">提交中</text>
        <text v-if="exercise._submitted" class="ex-submit ex-submit-done">已记录</text>
        <text class="ex-download" @click="emit('download', exercise)">下载文档</text>
      </view>
    </view>
    <view v-for="(ex, ei) in exercise.exercises" :key="ex.id" class="ex-item">
      <view class="ex-stem-row">
        <text class="ex-stem">{{ ei + 1 }}. {{ ex.stem }}</text>
        <text class="ex-type">{{ ex.typeName || '单选题' }}</text>
      </view>
      <text v-if="!canPick(ex)" class="ex-meta">历史题目缺少完整答案，可重新生成练习</text>
      <view
        v-for="(opt, oi) in ex.options"
        :key="oi"
        class="ex-opt"
        :class="optionClass(ex, oi)"
        @click="canPick(ex) && !exercise._submissionId && !exercise._submitted && !ex._submissionId && verdict(ex) === undefined && emit('pick', exercise, ex, oi)"
      >
        <text class="ex-opt-key">{{ optionKey(ex, oi) }}</text>
        <text class="ex-opt-text">{{ opt }}</text>
      </view>
      <text v-if="ex._submitting" class="ex-item-status">记录中…</text>
      <button
        v-else-if="canPick(ex) && !exercise._submissionId && !exercise._submitted && verdict(ex) === undefined && hasAnswer(ex)"
        class="ex-item-action"
        @tap="emit('submit-item', exercise, ex)"
      >{{ ex._submissionId ? '重试记录' : ex.type === 'multi' ? '确认本题' : '记录作答' }}</button>
      <view v-if="verdict(ex) !== undefined" class="ex-explain">
        <text class="ex-verdict" :class="verdict(ex) ? 'ok' : 'bad'">
          {{ verdict(ex) ? '答对了' : '答错了' }}
        </text>
        <view v-if="ex.explanation" class="ex-explain-text" v-html="renderAiMarkdown(ex.explanation, true)"></view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { renderAiMarkdown } from '@/utils/safeMarkdown'

interface ExerciseItem {
  id: string
  stem: string
  type: string
  typeName?: string
  options?: string[]
  answerIndex?: number
  answerIndexes?: number[]
  explanation?: string
  _picked?: number
  _pickedIndexes?: number[]
  _correct?: boolean
  _submitting?: boolean
  _submissionId?: string
}

interface ExerciseSet {
  id: string
  title?: string
  _general?: boolean
  _submitting?: boolean
  _submissionId?: string
  _submitted?: boolean
  exercises: ExerciseItem[]
}

defineProps<{ exercise: ExerciseSet }>()

const emit = defineEmits<{
  (e: 'pick', exercise: ExerciseSet, ex: ExerciseItem, index: number): void
  (e: 'submit-item', exercise: ExerciseSet, ex: ExerciseItem): void
  (e: 'submit', exercise: ExerciseSet): void
  (e: 'download', exercise: ExerciseSet): void
}>()


function canPick(ex: ExerciseItem) {
  return ex.type !== 'multi' || (ex.answerIndexes?.length ?? 0) >= 2
}

function hasAnswer(ex: ExerciseItem) {
  return ex.type === 'multi' ? !!ex._pickedIndexes?.length : ex._picked !== undefined
}

function recordedCount(exercise: ExerciseSet) {
  return exercise.exercises.filter((ex) => ex._correct !== undefined).length
}

function verdict(ex: ExerciseItem) {
  return ex._correct
}

function optionClass(ex: ExerciseItem, index: number) {
  const picked = ex.type === 'multi' ? ex._pickedIndexes?.includes(index) : ex._picked === index
  if (verdict(ex) === undefined) return picked ? 'selected' : ''
  const correct = ex.type === 'multi' ? ex.answerIndexes?.includes(index) : ex.answerIndex === index
  if (correct) return 'correct'
  return picked ? 'wrong' : 'dim'
}

function optionKey(ex: ExerciseItem, index: number) {
  return ex.type === 'judge' ? '·' : String.fromCharCode(65 + index)
}

</script>

<style scoped>
.ai-exercise {
  width: 100%;
  padding: 30rpx 32rpx;
  background: var(--cs-surface);
  border: 1rpx solid var(--cs-border-card);
  border-radius: 28rpx;
  box-shadow: var(--cs-shadow-sm);
  box-sizing: border-box;
}
.ex-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 22rpx;
  border-bottom: 1rpx solid var(--cs-border-subtle);
  gap: 16rpx;
}
.ex-title {
  font-family: "Noto Serif SC", "Source Han Serif SC", "Songti SC", serif;
  font-size: 32rpx;
  font-weight: 700;
  color: var(--cs-label);
  letter-spacing: 0.5rpx;
}
.ex-meta {
  font-size: 22rpx;
  font-weight: 500;
  color: var(--cs-label-2);
}
.ex-item {
  padding: 28rpx 0;
  border-bottom: 1rpx solid var(--cs-border-subtle);
}
.ex-item:last-child {
  border-bottom: none;
  padding-bottom: 4rpx;
}
.ex-stem-row {
  display: flex;
  align-items: flex-start;
  gap: 14rpx;
}
.ex-stem {
  flex: 1;
  font-size: 29rpx;
  font-weight: 600;
  line-height: 1.65;
  color: var(--cs-label);
}
.ex-type {
  flex: 0 0 auto;
  font-size: 20rpx;
  font-weight: 600;
  color: var(--cs-brand-text);
  background: var(--cs-brand-wash);
  border: 1rpx solid var(--cs-brand-line);
  border-radius: 8rpx;
  padding: 4rpx 12rpx;
}
.ex-opt {
  display: flex;
  align-items: flex-start;
  gap: 16rpx;
  margin-top: 18rpx;
  padding: 20rpx 22rpx;
  border: 1rpx solid var(--cs-border);
  border-radius: 18rpx;
  background: var(--cs-surface);
  transition: all var(--cs-transition-fast);
}
.ex-opt:active {
  transform: scale(0.99);
}
.ex-opt.selected {
  border-color: var(--cs-brand-soft);
  background: var(--cs-brand-wash);
}
.ex-opt.correct {
  border-color: var(--cs-ok, #2E7D56);
  background: var(--cs-ok-soft, #E8F5EE);
}
.ex-opt.wrong {
  border-color: var(--cs-danger);
  background: var(--cs-danger-soft);
}
.ex-opt.dim {
  opacity: 0.45;
}
.ex-opt-key {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44rpx;
  height: 44rpx;
  flex: 0 0 44rpx;
  border-radius: 50%;
  background: var(--cs-fill);
  font-size: 24rpx;
  font-weight: 700;
  color: var(--cs-body);
}
.ex-opt.selected .ex-opt-key {
  background: var(--cs-brand-fill);
  color: #FFFFFF;
}
.ex-opt.correct .ex-opt-key {
  background: var(--cs-ok, #2E7D56);
  color: #FFFFFF;
}
.ex-opt.wrong .ex-opt-key {
  background: var(--cs-danger);
  color: #FFFFFF;
}
.ex-opt-text {
  flex: 1;
  font-size: 27rpx;
  line-height: 1.55;
  color: var(--cs-label);
  padding-top: 4rpx;
}
.ex-item-action,
.ex-item-status {
  display: block;
  width: fit-content;
  margin: 18rpx 0 0 auto;
  font-size: 24rpx;
  line-height: 1.5;
}
.ex-item-action {
  padding: 10rpx 22rpx;
  border: 1rpx solid var(--cs-brand-line);
  border-radius: 999rpx;
  background: var(--cs-brand-wash);
  color: var(--cs-brand-text);
}
.ex-item-action::after {
  border: 0;
}
.ex-item-status {
  color: var(--cs-label-2);
}
.ex-explain {
  margin-top: 20rpx;
  padding: 20rpx 22rpx;
  background: var(--cs-fill);
  border-radius: 16rpx;
  border: 1rpx solid var(--cs-border-subtle);
}
.ex-verdict {
  display: inline-block;
  font-size: 22rpx;
  font-weight: 700;
  padding: 4rpx 14rpx;
  border-radius: 8rpx;
}
.ex-verdict.ok {
  color: var(--cs-ok-text, #1B5E3C);
  background: var(--cs-ok-soft, #E8F5EE);
}
.ex-verdict.bad {
  color: var(--cs-danger);
  background: var(--cs-danger-soft);
}
.ex-explain-text {
  display: block;
  margin-top: 12rpx;
  font-size: 25rpx;
  line-height: 1.7;
  color: var(--cs-body);
}
.ex-head-copy {
  flex: 1;
  min-width: 0;
}
.ex-source {
  display: inline-block;
  margin-top: 8rpx;
  font-size: 20rpx;
  font-weight: 600;
  padding: 4rpx 14rpx;
  border-radius: 8rpx;
}
.ex-source.material {
  color: var(--cs-brand-text);
  background: var(--cs-brand-wash);
  border: 1rpx solid var(--cs-brand-line);
}
.ex-source.general {
  color: var(--cs-accent-text);
  background: var(--cs-accent-wash);
  border: 1rpx solid rgba(200, 151, 46, 0.3);
}
.ex-head-right {
  display: flex;
  align-items: center;
  gap: 16rpx;
  flex: 0 0 auto;
}
.ex-download {
  font-size: 22rpx;
  font-weight: 600;
  color: var(--cs-brand-text);
  background: var(--cs-fill);
  border-radius: 10rpx;
  padding: 6rpx 14rpx;
  transition: all var(--cs-transition-fast);
}
.ex-download:active { background: var(--cs-brand-wash); }
.ex-submit {
  font-size: 22rpx;
  font-weight: 600;
  color: #fff;
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  border-radius: 10rpx;
  padding: 6rpx 20rpx;
  box-shadow: var(--cs-shadow-brand);
  transition: transform var(--cs-transition-fast);
}
.ex-submit:active { transform: scale(0.96); }
.ex-submit-loading {
  opacity: 0.6;
}
.ex-submit-done {
  background: var(--cs-fill);
  color: var(--cs-label-2);
  padding: 6rpx 16rpx;
  box-shadow: none;
}
</style>
