<template>
  <view class="ai-input-bar">
    <view
      v-if="asrSupported"
      class="ai-mic-btn"
      :class="{ 'is-listening': listening, 'is-busy': voiceBusy || sending }"
      hover-class="ai-mic-btn-hover"
      @click="emit('toggleVoice')"
      :aria-label="listening ? '结束录音' : '语音提问'"
      :aria-disabled="voiceBusy || sending"
    >
      <view class="mic-icon"><view class="mic-body"></view><view class="mic-stand"></view></view>
    </view>
    <view
      class="ai-image-btn"
      hover-class="ai-image-btn-hover"
      @click="emit('pickImage')"
      aria-label="拍照问课件"
    >
      <view class="cam-icon"><view class="cam-lens"></view></view>
    </view>
    <textarea
      :value="modelValue"
      class="ai-input ai-textarea"
      :disabled="sending"
      placeholder="问点关于这门课的…"
      :maxlength="-1"
      :auto-height="false"
      :disable-default-padding="true"
      :show-confirm-bar="false"
      @input="onInput"
      @confirm="emitSend"
      @keydown.enter.exact.prevent="emitSend"
    />
    <view v-if="sending" class="ai-stop" hover-class="ai-stop-hover" @click="emit('stop')">
      <text class="ai-stop-text">停止</text>
    </view>
    <view
      v-else
      class="ai-send"
      :class="{ disabled: !modelValue.trim() && !hasImage }"
      hover-class="ai-send-hover"
      @click="emitSend"
    >
      <text class="ai-send-text">发送</text>
    </view>
  </view>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    modelValue: string
    sending?: boolean
    listening?: boolean
    asrSupported?: boolean
    voiceBusy?: boolean
    hasImage?: boolean
  }>(),
  { sending: false, listening: false, asrSupported: false }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'send'): void
  (e: 'stop'): void
  (e: 'pickImage'): void
  (e: 'toggleVoice'): void
}>()

function onInput(event: any) {
  // uni-app 的 textarea 事件在部分平台走 detail.value，H5 原生事件走 target.value
  const value = event?.detail?.value ?? event?.target?.value ?? ''
  emit('update:modelValue', value)
}

function emitSend() {
  emit('send')
}
</script>

<!--
  非 scoped 是有意的：uni-app 在 textarea 内生成的 placeholder div 不带 scope 属性，
  scoped 选择器打不中它，placeholder 会失去垂直居中。
  类名统一用 ai-/mic-/cam- 前缀，避免污染其他页面。
-->
<style>
.ai-image-btn,
.ai-mic-btn {
  display: flex;
  width: var(--ai-composer-control-size);
  height: var(--ai-composer-control-size);
  flex: none;
  box-sizing: border-box;
  align-items: center; justify-content: center;
  border-radius: 26rpx; background: var(--cs-fill);
  border: 1rpx solid var(--cs-border-subtle);
  transition: all var(--cs-transition-fast);
}
.ai-image-btn:active { transform: scale(0.92); }
.ai-image-btn-hover { background: var(--cs-fill-hover); }
.ai-mic-btn:active { transform: scale(0.92); }
.ai-mic-btn-hover { background: var(--cs-fill-hover); }
.mic-icon { position: relative; width: 30rpx; height: 34rpx; }
.mic-body { position: absolute; top: 0; left: 50%; width: 14rpx; height: 20rpx; border-radius: 7rpx; background: var(--cs-brand-text); transform: translateX(-50%); }
.mic-stand { position: absolute; bottom: 0; left: 50%; width: 24rpx; height: 14rpx; box-sizing: border-box; border: 3rpx solid var(--cs-brand-text); border-top: none; border-radius: 0 0 12rpx 12rpx; transform: translateX(-50%); }
.ai-mic-btn.is-listening { background: var(--cs-danger-soft); border-color: var(--cs-danger); animation: mic-pulse 1.2s ease-in-out infinite; }
.ai-mic-btn.is-listening .mic-body { background: var(--cs-danger); }
.ai-mic-btn.is-listening .mic-stand { border-color: var(--cs-danger); }
.ai-mic-btn.is-busy { opacity: .5; }
@keyframes mic-pulse { 0%, 100% { opacity: 1; transform: scale(1); } 50% { opacity: 0.6; transform: scale(0.95); } }
.cam-icon { position: relative; width: 34rpx; height: 26rpx; border: 3rpx solid var(--cs-brand-text); border-radius: 6rpx; }
.cam-icon::before { content: ''; position: absolute; top: -9rpx; left: 5rpx; width: 12rpx; height: 8rpx; border: 3rpx solid var(--cs-brand-text); border-bottom: none; border-radius: 4rpx 4rpx 0 0; }
.cam-icon::after { content: ''; position: absolute; top: 3rpx; right: 4rpx; width: 5rpx; height: 5rpx; background: var(--cs-brand-text); border-radius: 50%; opacity: .65; }
.cam-lens { position: absolute; top: 50%; left: 50%; width: 11rpx; height: 11rpx; margin: -5.5rpx 0 0 -5.5rpx; border: 3rpx solid var(--cs-brand-text); border-radius: 50%; }

/* 输入区：微光浮动 + 优雅圆弧 */
.ai-input-bar {
  --ai-composer-control-size: 78rpx;
  /* #ifdef H5 */
  /* H5 原生输入框最小高度 42px，另给上下边框各留 1px。 */
  --ai-composer-control-size: max(78rpx, 44px);
  /* #endif */
  display: flex;
  align-items: center;
  gap: 16rpx;
  padding: 20rpx 32rpx calc(20rpx + env(safe-area-inset-bottom));
  background: var(--cs-surface);
  border-top: 1rpx solid var(--cs-border-card);
  box-shadow: 0 -4rpx 24rpx rgba(23, 63, 53, 0.05);
}
.ai-input {
  flex: 1;
  min-width: 0;
  min-height: var(--ai-composer-control-size);
  padding: 16rpx 28rpx;
  box-sizing: border-box;
  background: var(--cs-fill);
  border: 1rpx solid var(--cs-border-subtle);
  border-radius: 26rpx;
  font-size: 28rpx;
  color: var(--cs-label);
  line-height: 1.5;
  transition: all var(--cs-transition-fast);
}
.ai-input:focus {
  background: var(--cs-surface);
  border-color: var(--cs-brand-line);
  box-shadow: 0 0 0 4rpx var(--cs-brand-wash);
}
.ai-textarea {
  height: auto;
  max-height: 220rpx;
  overflow-y: auto;
}
/* #ifdef H5 */
/* H5 的内层 textarea 自带上下内边距及多行高度限制。 */
.ai-textarea {
  display: flex;
  align-items: center;
  padding-block: 0;
  max-height: none;
}
.ai-textarea .uni-textarea-wrapper {
  width: 100%;
  min-height: 0;
}
/* uni-h5 的 placeholder 是绝对定位 div（top:0），需单独垂直居中；class 选择器不会被 uni 改写 */
.ai-textarea .uni-textarea-placeholder {
  display: flex;
  align-items: center;
  color: var(--cs-label-2);
  font-size: 27rpx;
}
/* #endif */
.ai-send,
.ai-stop {
  flex: 0 0 auto;
  padding: 0 32rpx;
  height: var(--ai-composer-control-size);
  box-sizing: border-box;
  border-radius: 999rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all var(--cs-transition-fast);
}
.ai-send {
  background: var(--cs-brand-fill-gradient, var(--cs-brand-fill));
  box-shadow: var(--cs-shadow-brand);
}
.ai-send:active { transform: scale(0.95); }
.ai-send.disabled {
  opacity: 0.45;
  box-shadow: none;
}
.ai-send-hover {
  opacity: 0.9;
}
.ai-send-text {
  font-size: 28rpx;
  font-weight: 600;
  letter-spacing: 1rpx;
  color: var(--cs-on-brand);
}
.ai-stop {
  background: var(--cs-danger-soft);
  border: 1rpx solid rgba(180, 70, 58, 0.2);
}
.ai-stop:active { transform: scale(0.95); }
.ai-stop-hover {
  background: var(--cs-danger-soft);
}
.ai-stop-text {
  font-size: 28rpx;
  font-weight: 600;
  color: var(--cs-danger);
}
</style>
