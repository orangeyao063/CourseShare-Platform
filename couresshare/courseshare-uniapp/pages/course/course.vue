<template>
  <view class="page">
    <view v-if="course" class="head">
      <view class="title">{{ course.name }}</view>
      <view class="sub">{{ course.teacher }} · {{ course.semester }}</view>
      <view class="desc">{{ course.description }}</view>
    </view>
    <view v-for="m in materials" :key="m.id" class="card">
      <view class="card-title">{{ m.title }}</view>
      <view class="card-sub">{{ m.fileName }} · {{ m.fileSize }}</view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getCourse, listMaterials } from '@/api/course'

const course = ref<any>(null)
const materials = ref<any[]>([])

onLoad(async (opts: any) => {
  const c = (await getCourse(opts.id)) as any
  course.value = c.data
  const m = (await listMaterials(opts.id)) as any
  materials.value = m.data || []
})
</script>

<style scoped>
.head { padding: 32rpx 24rpx 8rpx; }
.title { font-size: 36rpx; font-weight: 700; }
.sub { font-size: 24rpx; color: #888; margin-top: 8rpx; }
.desc { font-size: 26rpx; color: #555; margin-top: 12rpx; }
.card { margin: 16rpx 24rpx; padding: 24rpx; background: #fff; border-radius: 16rpx; }
.card-title { font-size: 30rpx; font-weight: 600; }
.card-sub { font-size: 24rpx; color: #888; margin-top: 8rpx; }
</style>
