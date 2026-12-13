<template>
  <view class="cs-nav">
    <view class="cs-nav-bar">
      <view class="cs-nav-back" hover-class="cs-nav-back-hover" :hover-stay-time="60" @tap="handleBack">
        <view class="cs-nav-arrow"></view>
      </view>
      <text v-if="title" class="cs-nav-title">{{ title }}</text>
    </view>
  </view>
</template>

<script setup>
defineProps({
  title: { type: String, default: '' }
})

function handleBack() {
  const pages = typeof getCurrentPages === 'function' ? getCurrentPages() : []
  if (pages.length > 1) {
    uni.navigateBack({ delta: 1 })
    return
  }
  uni.switchTab({
    url: '/pages/index/index',
    fail: () => uni.reLaunch({ url: '/pages/index/index' })
  })
}
</script>
