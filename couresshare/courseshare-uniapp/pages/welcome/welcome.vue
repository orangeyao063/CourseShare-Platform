<template>
  <view class="welcome-page" :style="{ paddingTop: statusBarHeight + 'px' }">
    <view class="cs-brand-bar"></view>

    <view class="welcome-content">
      <view class="brand-block">
        <view class="brand-mark">
          <text class="brand-mark-main">C</text>
          <view class="brand-mark-dot"></view>
        </view>
        <view class="brand-name">课享</view>
        <view class="brand-en">CourseShare</view>
        <view class="brand-slogan">分享知识，也让每一次学习被看见</view>
      </view>

      <view class="login-card">
        <view class="mode-switch">
          <view
            class="mode-tab"
            :class="{ 'mode-tab-active': mode === 'login' }"
            data-mode="login"
            @tap="switchMode"
          >登录</view>
          <view
            class="mode-tab"
            :class="{ 'mode-tab-active': mode === 'register' }"
            data-mode="register"
            @tap="switchMode"
          >注册</view>
        </view>

        <view class="login-heading">{{ mode === 'register' ? '注册账号' : '账号登录' }}</view>
        <view class="login-description">
          {{ mode === 'register' ? `注册一个课享账号，用于上传资料、参与讨论等（密码至少 ${MIN_PASSWORD_LENGTH} 位）` : '使用课享账号登录；课程与资料可公开浏览，上传与互动需登录' }}
        </view>

        <view class="field">
          <view class="field-label">账号</view>
          <input
            class="text-input"
            type="text"
            maxlength="60"
            placeholder="请输入账号"
            placeholder-class="input-placeholder"
            :value="account"
            @input="handleAccountInput"
            confirm-type="next"
          />
        </view>
        <view class="field">
          <view class="field-label">密码</view>
          <input
            class="text-input"
            type="text"
            :password="true"
            maxlength="32"
            placeholder="请输入密码"
            placeholder-class="input-placeholder"
            :value="password"
            @input="handlePasswordInput"
            confirm-type="next"
          />
        </view>
        <view v-if="mode === 'register'" class="field">
          <view class="field-label">确认密码</view>
          <input
            class="text-input"
            type="text"
            :password="true"
            maxlength="32"
            placeholder="请再次输入密码"
            placeholder-class="input-placeholder"
            :value="confirmPwd"
            @input="handleConfirmInput"
            confirm-type="done"
          />
        </view>

        <view v-if="errorMsg" class="form-error">{{ errorMsg }}</view>

        <button
          class="primary-button login-button"
          :loading="submitting"
          :disabled="submitting"
          @tap="handleSubmit"
        >{{ submitting ? '正在处理' : (mode === 'register' ? '注册并登录' : '登录') }}</button>

        <view
          v-if="mode === 'login'"
          class="guest-link"
          data-mode="register"
          @tap="switchMode"
        >还没有账号？去注册</view>
        <view
          v-else
          class="guest-link"
          data-mode="login"
          @tap="switchMode"
        >已有账号？去登录</view>

        <view class="agreement">登录即表示你同意遵守校园资料共享与内容合规规范</view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { login, register, getUserMe } from '@/api'
import { useUser, whenReady, setTokenAndUser } from '@/store/user'

type AuthMode = 'login' | 'register'
const MIN_PASSWORD_LENGTH = 8

const userState = useUser()

const statusBarHeight = ref(20)
const mode = ref<AuthMode>('login')
const account = ref('')
const password = ref('')
const confirmPwd = ref('')
const submitting = ref(false)
const errorMsg = ref('')

onLoad((_options: any) => {
  try {
    const uniAny = uni as any
    const windowInfo = uniAny.getWindowInfo ? uniAny.getWindowInfo() : uni.getSystemInfoSync()
    statusBarHeight.value = Number(windowInfo.statusBarHeight) || 20
  } catch (error) {
    console.warn('[CourseShare] 无法读取窗口信息', error)
  }
})

onShow(async () => {
  await whenReady()
  if (userState.user) {
    uni.switchTab({ url: '/pages/index/index' })
  }
})

function switchMode(event: any): void {
  const m = event.currentTarget.dataset.mode as AuthMode | undefined
  if (m && m !== mode.value) {
    mode.value = m
    errorMsg.value = ''
  }
}

function handleAccountInput(event: any): void { account.value = String(event.detail.value ?? '') }
function handlePasswordInput(event: any): void { password.value = String(event.detail.value ?? '') }
function handleConfirmInput(event: any): void { confirmPwd.value = String(event.detail.value ?? '') }

async function enterWithToken(token: string): Promise<void> {
  setTokenAndUser(token, { name: account.value || '课享用户', role: 'student' })
  const user = await getUserMe().catch(() => null)
  if (user) setTokenAndUser(token, user)
  uni.switchTab({ url: '/pages/index/index' })
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return
  const acc = (account.value || '').trim()
  const pwd = password.value || ''
  errorMsg.value = ''
  if (!acc || !pwd) {
    errorMsg.value = '请输入账号与密码'
    return
  }
  if (mode.value === 'register') {
    if (pwd.length < MIN_PASSWORD_LENGTH) {
      errorMsg.value = `密码长度至少为 ${MIN_PASSWORD_LENGTH} 位`
      return
    }
    if (pwd !== confirmPwd.value) { errorMsg.value = '两次输入的密码不一致'; return }
  }
  submitting.value = true
  try {
    const token = (mode.value === 'register'
      ? await register(acc, pwd, acc)
      : await login(acc, pwd)) as string
    if (!token) throw new Error('未获取到登录令牌')
    await enterWithToken(token)
  } catch (error) {
    errorMsg.value = error instanceof Error && error.message ? error.message : '操作失败，请稍后再试'
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.welcome-page { min-height: 100vh; background: var(--cs-page-bg); color: var(--cs-label); }
.welcome-content { max-width: 680rpx; margin: 0 auto; padding: 48rpx 40rpx 64rpx; }
.brand-block { padding: 40rpx 0 48rpx; text-align: center; }
.brand-mark { position: relative; display: flex; width: 112rpx; height: 112rpx; margin: 0 auto; align-items: center; justify-content: center; border: 1rpx solid var(--cs-brand-line); border-radius: 32rpx; background: linear-gradient(135deg, var(--cs-surface) 0%, var(--cs-fill) 100%); box-shadow: var(--cs-shadow-card); }
.brand-mark-main { color: var(--cs-brand-text); font-family: "Songti SC", "STSong", "SimSun", serif; font-size: 60rpx; font-weight: 750; }
.brand-mark-dot { display: block; position: absolute; top: 22rpx; right: 24rpx; width: 12rpx; height: 12rpx; border-radius: 50%; background: var(--cs-accent); box-shadow: 0 0 8rpx rgba(200, 151, 46, 0.6); }
.brand-name { margin-top: 28rpx; color: var(--cs-brand-text); font-family: "Songti SC", "STSong", "SimSun", serif; font-size: 56rpx; font-weight: 700; letter-spacing: 8rpx; }
.brand-en { margin-top: 6rpx; color: var(--cs-accent); font-size: 20rpx; font-weight: 700; letter-spacing: 5rpx; text-transform: uppercase; }
.brand-slogan { margin-top: 20rpx; color: var(--cs-label-2); font-size: 26rpx; letter-spacing: 1rpx; }
.login-card { padding: 40rpx 36rpx; border: 1rpx solid var(--cs-border-card); border-radius: 28rpx; background: var(--cs-surface); box-shadow: var(--cs-shadow-card); }
.login-heading { margin-top: 4rpx; color: var(--cs-label); font-family: "Songti SC", "STSong", serif; font-size: 38rpx; font-weight: 700; }
.login-description { margin-top: 10rpx; color: var(--cs-label-2); font-size: 25rpx; line-height: 1.6; }
.mode-switch { display: flex; width: 100%; margin-bottom: 32rpx; padding: 6rpx; border: 1rpx solid var(--cs-border-subtle); border-radius: 22rpx; background: var(--cs-fill); box-sizing: border-box; }
.mode-tab { flex: 1; padding: 16rpx 0; border-radius: 18rpx; color: var(--cs-label-2); font-size: 26rpx; font-weight: 600; text-align: center; transition: all 0.2s cubic-bezier(0.2, 0.8, 0.2, 1); }
.mode-tab-active { background: var(--cs-surface); color: var(--cs-brand-text); font-weight: 700; box-shadow: var(--cs-shadow-xs); }
.field { margin-top: 28rpx; }
.field-label { margin-bottom: 12rpx; color: var(--cs-label-2); font-size: 24rpx; font-weight: 600; letter-spacing: 0.5rpx; }
.text-input { width: 100%; height: 92rpx; padding: 0 28rpx; border: 1rpx solid var(--cs-border-subtle); border-radius: 22rpx; background: var(--cs-fill); color: var(--cs-label); font-size: 29rpx; box-sizing: border-box; transition: all 0.2s ease; }
.text-input:focus { border-color: var(--cs-brand-line); background: var(--cs-surface); box-shadow: 0 0 0 4rpx var(--cs-brand-wash); }
.input-placeholder { color: var(--cs-label-2); opacity: 0.6; }
.form-error { margin-top: 24rpx; padding: 16rpx 24rpx; border: 1rpx solid rgba(212, 90, 82, 0.2); border-radius: 16rpx; background: rgba(212, 90, 82, 0.08); color: var(--cs-danger); font-size: 24rpx; text-align: center; line-height: 1.4; }
.login-button { margin-top: 36rpx; height: 92rpx; border-radius: 26rpx; background: var(--cs-brand-fill-gradient); box-shadow: var(--cs-shadow-brand); font-size: 30rpx; font-weight: 650; }
.login-button:active { transform: scale(0.985); }
.guest-link { margin-top: 28rpx; color: var(--cs-brand-text); font-size: 26rpx; font-weight: 600; text-align: center; transition: opacity 0.15s ease; }
.guest-link:active { opacity: 0.7; }
.agreement { margin-top: 28rpx; color: var(--cs-label-2); font-size: 22rpx; line-height: 1.5; text-align: center; opacity: 0.85; }
</style>
