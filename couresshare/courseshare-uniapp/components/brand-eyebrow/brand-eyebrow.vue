<template>
  <view class="brand-eyebrow">{{ greeting }} · COURSESHARE</view>
</template>

<script setup>
import { ref } from 'vue'

/** 时段问候：与首页口径一致，所有主页面顶部共用 */
const greeting = ref(getGreeting())
function getGreeting() {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 11) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
}
</script>

<style scoped>
.brand-eyebrow { color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; letter-spacing: 2rpx; }
</style>
