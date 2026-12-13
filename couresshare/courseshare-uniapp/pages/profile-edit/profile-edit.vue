<template>
  <view class="page-shell profile-edit-page">
    <cs-nav />
    <view class="profile-header">
      <view class="profile-kicker">IDENTITY FILE</view>
      <view class="cs-page-title">编辑个人资料</view>
      <view class="profile-description">公开资料可修改，校园身份由学校认证结果决定。</view>
    </view>

    <view v-if="loading" class="cs-paper edit-card">
      <view class="skeleton loading-line"></view>
      <view class="skeleton loading-line short"></view>
    </view>

    <block v-else>
      <view class="cs-paper edit-card avatar-card">
        <view class="edit-label">头像</view>
        <button class="avatar-button" @tap="onChooseAvatar">
          <image v-if="form.avatar" class="avatar-image" :src="form.avatar" mode="aspectFill" @error="onAvatarError" />
          <view v-else class="avatar-image avatar-fallback">{{ avatarText }}</view>
          <view class="avatar-hint">点击更换</view>
        </button>
        <view v-if="avatarSelecting" class="avatar-busy">头像处理中…</view>
      </view>

      <view class="cs-paper edit-card">
        <view class="edit-label">昵称</view>
        <input
          class="edit-input"
          placeholder="请输入昵称（不超过 20 字）"
          :value="form.name"
          maxlength="20"
          @input="onNameInput"
        />
        <view class="edit-counter">{{ nameLength }}/{{ maxNameLength }}</view>
      </view>

      <view v-if="verified" class="cs-paper edit-card school-identity-record">
        <view class="edit-label">学校身份（已认证，不可修改）</view>
        <view class="readonly-row">
          <text class="readonly-key">姓名</text>
          <text class="readonly-val">{{ verified.realName || '—' }}</text>
        </view>
        <view class="readonly-row">
          <text class="readonly-key">学号</text>
          <text class="readonly-val">{{ verified.studentId || '—' }}</text>
        </view>
        <view class="readonly-row">
          <text class="readonly-key">学院</text>
          <text class="readonly-val">{{ verified.college || '—' }}</text>
        </view>
        <view class="readonly-tip">如需更换学校账号，请先解绑后重新认证。</view>
        <button class="unbind-school-button cs-action-danger" @tap="handleUnbindSchool">解绑学校身份</button>
      </view>

      <button class="primary-button save-button" @tap="onSave" :disabled="submitting">
        {{ submitting ? '保存中…' : '保存' }}
      </button>
    </block>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { useUser, whenReady, setUser } from '@/store/user'
import { patchUser } from '@/api'

interface ProfileForm {
  name: string
  avatar: string
}

interface VerifiedInfo {
  realName: string
  studentId: string
  college: string
}

interface UserProfile {
  name?: string
  avatar?: string
  verifiedSchool?: boolean
  realName?: string
  studentId?: string
  college?: string
}

const userState = useUser()

const loading = ref(true)
const submitting = ref(false)
const avatarSelecting = ref(false)
const maxNameLength = ref(20)
const nameLength = ref(0)
const form = ref<ProfileForm>({ name: '', avatar: '' })
const avatarText = ref('C')
const verified = ref<VerifiedInfo | null>(null)

let pageAlive = false

onLoad(() => {
  pageAlive = true
  refresh()
})
onUnload(() => {
  pageAlive = false
})

async function refresh(): Promise<void> {
  await whenReady()
  const u = userState.user as UserProfile | null
  if (!u) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  const name = u.name || ''
  loading.value = false
  form.value = { name, avatar: u.avatar || '' }
  nameLength.value = name.length
  avatarText.value = name.slice(0, 1) || 'C'
  verified.value = u.verifiedSchool
    ? { realName: u.realName || '', studentId: u.studentId || '', college: u.college || '' }
    : null
}

function onChooseAvatar(): void {
  if (avatarSelecting.value) return
  // 网页版改用 file input 选择本地图片并预览
  if (typeof document !== 'undefined' && document.createElement) {
    const input = document.createElement('input')
    input.type = 'file'
    input.accept = 'image/*'
    input.onchange = (ev: Event) => {
      const target = ev.target as HTMLInputElement
      const file = target.files && target.files[0]
      if (!file) return
      avatarSelecting.value = true
      const reader = new FileReader()
      reader.onload = () => {
        if (pageAlive) form.value = { ...form.value, avatar: String(reader.result || '') }
        avatarSelecting.value = false
      }
      reader.onerror = () => {
        avatarSelecting.value = false
        uni.showToast({ title: '头像读取失败', icon: 'none' })
      }
      reader.readAsDataURL(file)
      input.value = ''
    }
    input.click()
  } else {
    uni.showToast({ title: '当前环境不支持更换头像', icon: 'none' })
  }
}

function onAvatarError(): void {
  form.value = { ...form.value, avatar: '' }
}

function onNameInput(e: any): void {
  const name = String(e.detail.value || '')
  form.value = { ...form.value, name }
  nameLength.value = name.length
  avatarText.value = name.slice(0, 1) || 'C'
}

function handleUnbindSchool(): void {
  // 网页版无后端解绑接口，暂不支持
  uni.showToast({ title: '网页版暂不支持解绑学校身份', icon: 'none' })
}

async function onSave(): Promise<void> {
  if (submitting.value) return
  const u = userState.user as UserProfile | null
  if (!u) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  const name = (form.value.name || '').trim()
  if (!name) {
    uni.showToast({ title: '昵称不能为空', icon: 'none' })
    return
  }
  if (name === u.name && form.value.avatar === (u.avatar || '')) {
    uni.showToast({ title: '资料未修改', icon: 'none' })
    return
  }
  submitting.value = true
  try {
    const updated = (await patchUser({ name, avatar: form.value.avatar })) as { user?: UserProfile } | null
    const nextUser = updated && updated.user ? updated.user : { ...u, name, avatar: form.value.avatar }
    setUser(nextUser)
    uni.showToast({ title: '已保存', icon: 'success' })
    setTimeout(() => {
      if (pageAlive) uni.navigateBack({ delta: 1, fail: () => uni.switchTab({ url: '/pages/mine/mine' }) })
    }, 600)
  } catch (err) {
    uni.showToast({ title: err instanceof Error && err.message ? err.message : '保存失败', icon: 'none' })
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.profile-edit-page { display: flex; padding-top: 30rpx; padding-bottom: 70rpx; flex-direction: column; gap: 20rpx; }
.profile-header { padding-bottom: 26rpx; }
.profile-kicker { margin-bottom: 10rpx; color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; letter-spacing: 3rpx; }
.profile-description { margin-top: 10rpx; color: var(--cs-label-2); font-size: 26rpx; line-height: 1.6; }

.edit-card { padding: 28rpx; }
.edit-label { margin-bottom: 16rpx; color: var(--cs-label-2); font-size: 26rpx; font-weight: 600; }

.avatar-card { display: flex; flex-direction: column; align-items: center; }
.avatar-card .edit-label { align-self: flex-start; }
.avatar-button { display: flex; padding: 0; flex-direction: column; align-items: center; gap: 14rpx; line-height: normal; background: transparent; }
.avatar-image { width: 142rpx; height: 142rpx; border: 0; border-radius: 50%; background: var(--cs-fill); }
.avatar-fallback { display: flex; align-items: center; justify-content: center; color: var(--cs-brand-text); font-size: 58rpx; font-weight: 600; }
.avatar-hint, .avatar-busy { color: var(--cs-label-2); font-size: 24rpx; }
.avatar-busy { margin-top: 10rpx; text-align: center; }

.edit-input { width: 100%; height: 88rpx; padding: 0 24rpx; border: 0; border-radius: 20rpx; background: var(--cs-fill); color: var(--cs-label); font-size: 30rpx; line-height: 88rpx; box-sizing: border-box; }
.edit-counter { margin-top: 10rpx; color: var(--cs-label-2); font-size: 22rpx; text-align: right; }

.school-identity-record { border-left: 6rpx solid var(--cs-brand-text); }
.readonly-row { display: flex; min-height: 76rpx; align-items: center; justify-content: space-between; border-bottom: 1rpx solid var(--cs-border); }
.readonly-row:last-of-type { border-bottom: 0; }
.readonly-key { color: var(--cs-label-2); font-size: 26rpx; }
.readonly-val { color: var(--cs-label); font-size: 28rpx; font-weight: 500; }
.readonly-tip { margin-top: 14rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.55; }

.unbind-school-button { display: flex; width: 100%; height: 88rpx; margin-top: 20rpx; align-items: center; justify-content: center; border: 0; border-radius: 24rpx; background: var(--cs-danger-soft); color: var(--cs-danger); font-size: 28rpx; line-height: normal; }

.save-button { width: 100%; margin-top: 4rpx; border-radius: 24rpx; }
.save-button[disabled] { opacity: .56; }

.loading-line { height: 36rpx; border-radius: 20rpx; }
.loading-line.short { width: 40%; margin-top: 16rpx; }
</style>
