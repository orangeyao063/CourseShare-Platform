<template>
  <view v-if="steps && steps.length" class="tool-steps">
    <view v-for="step in steps" :key="step.id" class="tool-step">
      <view class="tool-step-dot" :class="stepStatusClass(step.status)"></view>
      <text class="tool-step-label">{{ step.label }}</text>
      <text v-if="formatStepMs(step.durationMs)" class="tool-step-time">{{ formatStepMs(step.durationMs) }}</text>
    </view>
  </view>
</template>

<script setup lang="ts">
import type { ToolStep } from '@/utils/toolSteps'
import { stepStatusClass, formatStepMs } from '@/utils/toolSteps'

withDefaults(defineProps<{ steps?: ToolStep[] }>(), { steps: () => [] })
</script>

<style scoped>
.tool-steps {
  margin: 6rpx 0 18rpx;
  padding: 14rpx 18rpx;
  border-radius: 16rpx;
  background: var(--cs-brand-wash);
  border: 1rpx solid var(--cs-brand-line);
}
.tool-step {
  display: flex;
  padding: 5rpx 0;
  align-items: center;
  gap: 12rpx;
}
.tool-step-dot {
  width: 12rpx;
  height: 12rpx;
  flex: none;
  border-radius: 50%;
  background: var(--cs-label-2);
}
.tool-step-dot.is-running {
  background: var(--cs-brand-text);
  box-shadow: 0 0 8rpx var(--cs-brand-text);
  animation: step-pulse 1s ease-in-out infinite;
}
.tool-step-dot.is-done {
  background: var(--cs-ok, #2E7D56);
}
.tool-step-dot.is-failed {
  background: var(--cs-danger);
}
.tool-step-label {
  min-width: 0;
  flex: 1;
  font-size: 23rpx;
  font-weight: 500;
  color: var(--cs-label);
}
.tool-step-time {
  font-size: 21rpx;
  color: var(--cs-label-2);
  font-variant-numeric: tabular-nums;
}
@keyframes step-pulse {
  0%,
  100% {
    opacity: 1;
    transform: scale(1);
  }
  50% {
    opacity: 0.35;
    transform: scale(0.85);
  }
}
</style>
