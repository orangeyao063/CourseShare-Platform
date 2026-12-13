<template>
  <view class="page-shell feedback-page">
    <cs-nav />
    <view class="page-header">
      <view class="page-kicker">FEEDBACK</view>
      <view class="cs-page-title">意见反馈</view>
      <view class="page-description">遇到问题，或有想加的功能、想改的体验，都可以在这里告诉我们。</view>
    </view>

    <view class="feedback-form cs-paper">
      <view class="form-field">
        <view class="form-label">类型</view>
        <view class="type-switch">
          <view
            v-for="item in types"
            :key="item.value"
            class="type-option"
            :class="{ 'type-option-active': form.type === item.value }"
            :data-type="item.value"
            @tap="onTypeChange"
          >{{ item.label }}</view>
        </view>
      </view>

      <view class="form-field">
        <view class="form-label">反馈内容 <text class="form-required">*</text></view>
        <textarea
          class="form-textarea"
          :value="form.content"
          maxlength="1000"
          auto-height
          placeholder="请描述你的建议、问题或遇到的情况（≤1000 字）"
          placeholder-class="form-placeholder"
          @input="onContentInput"
        />
        <view class="form-counter">{{ form.content.length }}/1000</view>
      </view>

      <view class="form-field">
        <view class="form-label">联系方式（选填）</view>
        <input
          class="form-input"
          :value="form.contact"
          maxlength="60"
          placeholder="手机号 / 微信 / 邮箱，方便我们回复你"
          placeholder-class="form-placeholder"
          @input="onContactInput"
        />
      </view>

      <button
        class="form-submit cs-action-primary"
        :class="{ 'form-submit-disabled': submitting }"
        @tap="submit"
      >{{ submitting ? '正在提交…' : '提交反馈' }}</button>
      <view class="form-tip">提交后会进入后台处理队列，我们会在合适的时候跟进。感谢你的反馈！</view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { submitFeedback } from '@/api'
import { useUser } from '@/store/user'

interface FeedbackTypeOption {
  value: string
  label: string
}

interface FeedbackForm {
  type: string
  content: string
  contact: string
}

const userState = useUser()

const types: FeedbackTypeOption[] = [
  { value: '建议', label: '功能建议' },
  { value: '问题', label: '遇到问题' },
  { value: '其他', label: '其他' }
]
const form = ref<FeedbackForm>({ type: '建议', content: '', contact: '' })
const submitting = ref(false)

function onTypeChange(e: any): void {
  form.value.type = String(e.currentTarget.dataset.type || '建议')
}
function onContentInput(e: any): void {
  form.value.content = String(e.detail.value ?? '')
}
function onContactInput(e: any): void {
  form.value.contact = String(e.detail.value ?? '')
}

async function submit(): Promise<void> {
  if (submitting.value) return
  const content = form.value.content.trim()
  if (!content) {
    uni.showToast({ title: '请填写反馈内容', icon: 'none' })
    return
  }
  submitting.value = true
  try {
    const user = (userState.user || {}) as { openid?: string; id?: string; name?: string }
    await submitFeedback({
      type: form.value.type,
      content,
      contact: form.value.contact.trim(),
      userOpenid: user.openid || user.id || '',
      userName: user.name || ''
    })
    uni.showToast({ title: '反馈已提交，感谢！', icon: 'success' })
    setTimeout(() => {
      if (typeof uni.navigateBack === 'function') {
        Promise.resolve(uni.navigateBack()).catch(() => uni.reLaunch({ url: '/pages/mine/mine' }))
      } else {
        uni.reLaunch({ url: '/pages/mine/mine' })
      }
    }, 900)
  } catch (error) {
    uni.showToast({ title: error instanceof Error && error.message ? error.message : '提交失败，请重试', icon: 'none' })
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.feedback-page { padding-top: 30rpx; padding-bottom: 80rpx; }
.page-header { padding-bottom: 28rpx; }
.page-kicker { margin-bottom: 10rpx; color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; letter-spacing: 3rpx; }
.page-description { margin-top: 10rpx; color: var(--cs-label-2); font-size: 26rpx; line-height: 1.6; }

.feedback-form { margin-top: 24rpx; padding: 32rpx 28rpx 36rpx; }
.form-field { margin-top: 28rpx; }
.form-field:first-child { margin-top: 0; }
.form-label { color: var(--cs-label); font-size: 28rpx; font-weight: 600; }
.form-required { color: var(--cs-danger); margin-left: 6rpx; }

.type-switch { display: flex; margin-top: 16rpx; gap: 16rpx; }
.type-option {
  flex: 1; padding: 20rpx 0; border: 2rpx solid var(--cs-border); border-radius: 16rpx;
  color: var(--cs-label-2); font-size: 26rpx; text-align: center; background: var(--cs-fill);
}
.type-option-active {
  border-color: var(--cs-brand-fill); color: var(--cs-on-brand); background: var(--cs-brand-fill); font-weight: 600;
}

.form-textarea {
  width: 100%; box-sizing: border-box; min-height: 220rpx; margin-top: 16rpx; padding: 22rpx;
  border: 2rpx solid var(--cs-border); border-radius: 16rpx; background: var(--cs-fill);
  color: var(--cs-label); font-size: 28rpx; line-height: 1.6;
}
.form-input {
  /* 单行 input 必须给确定高度：只写上下 padding 会让 uni-input 内部真实 input 被压扁，点不到也打不进字 */
  width: 100%; height: 88rpx; box-sizing: border-box; margin-top: 16rpx; padding: 0 22rpx;
  border: 2rpx solid var(--cs-border); border-radius: 16rpx; background: var(--cs-fill);
  color: var(--cs-label); font-size: 28rpx; line-height: 88rpx;
}
.form-placeholder { color: var(--cs-border); }
.form-counter { margin-top: 10rpx; text-align: right; color: var(--cs-border); font-size: 22rpx; }

.form-submit {
  width: 100%; margin-top: 36rpx; padding: 26rpx 0; border: none; border-radius: 18rpx;
  color: var(--cs-on-brand); font-size: 30rpx; font-weight: 600;
}
.form-submit-disabled { opacity: 0.6; }
.form-tip { margin-top: 18rpx; color: var(--cs-label-2); font-size: 22rpx; line-height: 1.6; text-align: center; }
</style>
