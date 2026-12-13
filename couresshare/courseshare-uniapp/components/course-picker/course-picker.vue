<template>
  <view v-if="visible" class="picker-layer" @tap="close">
    <view class="picker-sheet" @tap.stop>
      <view class="picker-head">
        <text class="picker-title">选择课程</text>
        <view class="picker-close" @tap="close">×</view>
      </view>
      <scroll-view class="picker-list" scroll-y>
        <view class="picker-option" :class="{ 'is-active': !courseId }" @tap="pick('', '全部课程')">
          <text class="picker-option-name">全部课程（不限定检索范围）</text>
          <text v-if="!courseId" class="picker-check">✓</text>
        </view>
        <view
          v-for="c in courses"
          :key="c.id"
          class="picker-option"
          :class="{ 'is-active': courseId === c.id }"
          @tap="pick(c.id, c.name)"
        >
          <text class="picker-option-name">{{ c.name }}</text>
          <text v-if="courseId === c.id" class="picker-check">✓</text>
        </view>
        <view v-if="loading" class="picker-loading">正在加载课程…</view>
      </scroll-view>
    </view>
  </view>
</template>

<script setup lang="ts">
interface CourseOption {
  id: string
  name: string
}

withDefaults(
  defineProps<{
    visible: boolean
    courses?: CourseOption[]
    loading?: boolean
    courseId?: string
  }>(),
  { courses: () => [], loading: false, courseId: '' }
)

const emit = defineEmits<{
  (e: 'close'): void
  (e: 'pick', id: string, name: string): void
}>()

function close() {
  emit('close')
}

function pick(id: string, name: string) {
  emit('pick', id, name)
}
</script>

<style scoped>
.picker-layer {
  position: fixed;
  z-index: 80;
  inset: 0;
  background: var(--cs-scrim);
  display: flex;
  align-items: flex-end;
}
.picker-sheet {
  width: 100%;
  max-height: 68vh;
  padding-bottom: calc(16rpx + env(safe-area-inset-bottom));
  border-radius: 28rpx 28rpx 0 0;
  background: var(--cs-surface);
}
.picker-head {
  display: flex;
  min-height: 96rpx;
  padding: 0 28rpx;
  align-items: center;
  justify-content: space-between;
  border-bottom: 0.5px solid var(--cs-border);
}
.picker-title {
  color: var(--cs-label);
  font-size: 30rpx;
  font-weight: 600;
}
.picker-close {
  display: flex;
  width: 60rpx;
  height: 60rpx;
  align-items: center;
  justify-content: center;
  color: var(--cs-label-2);
  font-size: 36rpx;
}
.picker-list {
  max-height: 56vh;
}
.picker-option {
  display: flex;
  min-height: 96rpx;
  padding: 0 28rpx;
  align-items: center;
  justify-content: space-between;
  border-bottom: 0.5px solid var(--cs-border);
}
.picker-option.is-active {
  background: var(--cs-brand-wash);
}
.picker-option-name {
  overflow: hidden;
  color: var(--cs-label);
  font-size: 28rpx;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.picker-option.is-active .picker-option-name {
  color: var(--cs-brand-text);
  font-weight: 600;
}
.picker-check {
  color: var(--cs-brand-text);
  font-size: 28rpx;
}
.picker-loading {
  padding: 28rpx;
  color: var(--cs-label-2);
  font-size: 24rpx;
  text-align: center;
}
</style>
