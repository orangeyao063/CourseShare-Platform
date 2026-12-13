<template>
  <view class="page-shell auth-page">
    <cs-nav />
    <view class="auth-header">
      <view class="auth-kicker">FACULTY IDENTITY</view>
      <view class="cs-page-title">教师认证</view>
      <view class="auth-description">
        <block v-if="schoolMode">教师权限由学校身份或管理员审批确认，客户端不能自行声明。</block>
        <block v-else>此页仅用于开发环境验证教师视角，不会形成真实认证记录。</block>
      </view>
    </view>

    <view class="auth-section cs-paper">
      <view class="section-index">01</view>
      <view class="section-heading">实名状态</view>
      <block v-if="schoolMode">
        <view v-if="user && user.verifiedSchool" class="status-name">已通过学校实名{{ user.realName ? ' · ' + user.realName : '' }}</view>
        <view v-else class="status-name status-muted">尚未完成学校实名</view>
        <view v-if="user && user.verifiedSchool" class="status-records">
          <view class="status-record"><text>学工号</text><text>{{ user.studentId || '未知' }}</text></view>
          <view class="status-record"><text>学院</text><text>{{ user.college || '未知学院' }}</text></view>
        </view>
      </block>
      <block v-else>
        <view class="development-label">开发环境体验</view>
        <view class="status-name">{{ currentTeacher ? currentTeacher.name : '当前为学生身份' }}</view>
        <view v-if="currentTeacherCourses.length" class="status-courses">
          <text v-for="(c, i) in currentTeacherCourses" :key="i" class="status-course-tag">{{ c }}</text>
        </view>
      </block>
    </view>

    <view class="auth-section cs-paper">
      <view class="section-index">02</view>
      <view class="section-heading">申请操作</view>
      <block v-if="schoolMode">
        <view class="section-copy">提交后由学校或管理员审核；申请本身不会立即获得教师权限。</view>
        <button v-if="user && !user.teacherCertified && !teacherPending" class="auth-apply cs-action-primary" @tap="requestTeacherCert">提交教师认证申请</button>
        <view v-else-if="teacherPending" class="auth-pending-tip">申请已提交，请等待审核。</view>
        <view v-else-if="user && user.teacherCertified" class="auth-approved-tip">当前账号已具备认证教师权限。</view>
        <view v-else class="auth-pending-tip">身份状态暂不可用，请下拉刷新后重试。</view>
      </block>
      <block v-else>
        <view class="section-copy">选择预设身份验证教师端页面与课程归属，仅在本地开发环境生效。</view>
        <view class="teacher-list">
          <view
            v-for="teacher in teachers"
            :key="teacher.id"
            class="teacher-card"
            :class="{ 'teacher-active': currentTeacherId === teacher.id }"
            @tap="selectTeacher"
            :data-teacher-id="teacher.id"
          >
            <view class="teacher-info">
              <view class="teacher-name">{{ teacher.name }}</view>
              <view class="teacher-courses-preview">{{ teacher.courseNames.join('、') }}</view>
            </view>
            <view class="teacher-choice">{{ currentTeacherId === teacher.id ? '当前' : '选择' }}</view>
          </view>
        </view>
        <button v-if="currentTeacherId" class="auth-reset cs-action-danger" @tap="resetToStudent">退出教师体验</button>
      </block>
    </view>

    <view class="auth-section cs-paper">
      <view class="section-index">03</view>
      <view class="section-heading">审核结果</view>
      <block v-if="schoolMode">
        <view v-if="user && user.teacherCertified" class="result-line result-approved">已通过 · 教师权限由服务端确认</view>
        <view v-else-if="teacherPending" class="result-line result-pending">审核中 · 结果更新后会同步到当前账号</view>
        <view v-else class="result-line">尚无教师认证申请记录</view>
      </block>
      <view v-else class="result-line">开发体验不参与审核，也不会写入正式身份。</view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { useUser, whenReady, setUser } from '@/store/user'
import { PRESET_TEACHERS } from '@/utils/teachers'

interface Teacher {
  id: string
  openid: string
  name: string
  avatar?: string
  courses: string[]
  courseNames: string[]
}

interface UserProfile {
  openid?: string
  name?: string
  avatar?: string
  role?: string
  verifiedSchool?: boolean
  realName?: string
  studentId?: string
  college?: string
  teacherCertified?: boolean
  teacherPending?: boolean
  _mockStudentProfile?: unknown
}

interface TeacherBackup {
  openid?: string
  name?: string
  avatar?: string
}

const userState = useUser()

const user = ref<UserProfile | null>(null)
const teachers = ref<Teacher[]>(
  (PRESET_TEACHERS as Teacher[]).map((t) => ({ ...t, courseNames: t.courses }))
)
const currentTeacherId = ref('')
const currentTeacher = ref<Teacher | null>(null)
const currentTeacherCourses = ref<string[]>([])
const schoolMode = ref(false)
const teacherPending = ref(false)

let pageAlive = false

const MOCK_BACKUP_KEY = 'courseshare.teacherMock.v1'

onLoad(() => {
  pageAlive = true
  loadTeachers()
})
onShow(() => {
  if (pageAlive) loadTeachers()
})
onPullDownRefresh(() => {
  loadTeachers()
  uni.stopPullDownRefresh()
})

function readBackup(): TeacherBackup | null {
  try {
    const raw = uni.getStorageSync(MOCK_BACKUP_KEY)
    return (raw as TeacherBackup) || null
  } catch (e) {
    return null
  }
}
function writeBackup(profile: TeacherBackup): void {
  try {
    uni.setStorageSync(MOCK_BACKUP_KEY, profile)
  } catch (e) {}
}
function clearBackup(): void {
  try {
    uni.removeStorageSync(MOCK_BACKUP_KEY)
  } catch (e) {}
}

async function loadTeachers(): Promise<void> {
  await whenReady()
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  const u = userState.user as UserProfile
  user.value = u
  // 网页版无云端学校身份：默认走「本地开发体验」分支
  schoolMode.value = false
  teacherPending.value = Boolean(u.teacherPending)

  const teacher = teachers.value.find((t) => t.openid === u.openid) || null
  currentTeacher.value = teacher ? { ...teacher } : null
  currentTeacherId.value = teacher ? teacher.id : ''
  currentTeacherCourses.value = teacher ? teacher.courses : []
}

function selectTeacher(e: any): void {
  if (schoolMode.value) return
  const teacherId = e.currentTarget.dataset.teacherId as string | undefined
  const teacher = teachers.value.find((t) => t.id === teacherId)
  if (!teacher) return
  uni.showModal({
    title: '切换教师身份',
    content: `确认以「${teacher.name}」身份登录？你可以随时切换回学生身份。`,
    confirmText: '确认切换',
    success: (result) => {
      if (!pageAlive || !result.confirm) return
      const u = userState.user as UserProfile | null
      if (!u) return
      writeBackup({ openid: u.openid, name: u.name, avatar: u.avatar })
      setUser({
        ...u,
        openid: teacher.openid,
        name: teacher.name,
        role: 'teacher',
        avatar: teacher.avatar || u.avatar || ''
      })
      loadTeachers()
      uni.showToast({ title: `已切换为教师：${teacher.name}`, icon: 'success' })
    }
  })
}

function resetToStudent(): void {
  if (schoolMode.value) return
  uni.showModal({
    title: '退出教师模式',
    content: '确认切换回学生身份？',
    confirmText: '确认退出',
    success: (result) => {
      if (!pageAlive || !result.confirm) return
      const u = userState.user as UserProfile | null
      if (!u) return
      const restored: UserProfile = { ...u, role: 'student' }
      const backup = readBackup()
      if (backup) {
        restored.openid = backup.openid
        restored.name = backup.name
        restored.avatar = backup.avatar
      }
      delete restored._mockStudentProfile
      clearBackup()
      setUser(restored)
      loadTeachers()
      uni.showToast({ title: '已切换回学生身份', icon: 'success' })
    }
  })
}

async function requestTeacherCert(): Promise<void> {
  if (!schoolMode.value) return
  const u = userState.user as UserProfile | null
  if (!u || u.teacherCertified || u.teacherPending) return
  uni.showToast({ title: '网页版暂不支持学校审核认证', icon: 'none' })
}
</script>

<style scoped>
.auth-page { padding-top: 30rpx; padding-bottom: 80rpx; }
.auth-header { padding-bottom: 28rpx; }
.auth-kicker { margin-bottom: 10rpx; color: var(--cs-label-2); font-size: 22rpx; font-weight: 600; letter-spacing: 3rpx; }
.auth-description { margin-top: 12rpx; color: var(--cs-label-2); font-size: 26rpx; line-height: 1.65; }

.auth-section { position: relative; margin-top: 20rpx; padding: 28rpx; }
.section-index { position: absolute; top: 22rpx; right: 26rpx; color: var(--cs-border); font-family: "Songti SC", "STSong", serif; font-size: 30rpx; font-weight: 700; }
.section-heading { color: var(--cs-brand-text); font-family: "Songti SC", "STSong", "SimSun", serif; font-size: 32rpx; font-weight: 700; }

.section-copy { max-width: 570rpx; margin-top: 12rpx; color: var(--cs-label-2); font-size: 24rpx; line-height: 1.65; }

.status-name { margin-top: 18rpx; color: var(--cs-label); font-size: 32rpx; font-weight: 600; }
.status-muted { color: var(--cs-label-2); }
.status-records { margin-top: 16rpx; border-top: 1rpx solid var(--cs-border); }
.status-record { display: flex; min-height: 72rpx; align-items: center; justify-content: space-between; border-bottom: 1rpx solid var(--cs-border); color: var(--cs-body); font-size: 26rpx; }

.development-label { display: inline-block; margin-top: 16rpx; padding: 8rpx 14rpx; border-left: 6rpx solid var(--cs-accent); border-radius: 12rpx; background: var(--cs-fill); color: var(--cs-accent-text); font-size: 22rpx; font-weight: 600; }

.status-courses { display: flex; margin-top: 14rpx; flex-wrap: wrap; gap: 10rpx; }
.status-course-tag { padding: 8rpx 16rpx; border: 0; border-radius: 999rpx; background: var(--cs-fill); color: var(--cs-body); font-size: 22rpx; }

.auth-apply { display: flex; width: 100%; height: 88rpx; margin-top: 24rpx; align-items: center; justify-content: center; font-size: 28rpx; line-height: normal; background: var(--cs-brand-fill); color: var(--cs-on-brand); }

.auth-pending-tip, .auth-approved-tip { margin-top: 20rpx; padding: 20rpx 22rpx; border-left: 6rpx solid var(--cs-accent); border-radius: 16rpx; background: var(--cs-fill); color: var(--cs-body); font-size: 26rpx; }
.auth-approved-tip { border-left-color: var(--cs-brand-soft); }

.teacher-list { margin-top: 18rpx; overflow: hidden; border: 0; border-radius: 20rpx; background: var(--cs-surface); }
.teacher-card { display: flex; min-height: 100rpx; padding: 20rpx 22rpx; align-items: center; justify-content: space-between; border-bottom: 1rpx solid var(--cs-border); background: var(--cs-surface); }
.teacher-card:last-child { border-bottom: 0; }
.teacher-active { border-left: 6rpx solid var(--cs-brand-text); background: var(--cs-fill); }
.teacher-info { min-width: 0; flex: 1; }
.teacher-name { color: var(--cs-label); font-size: 28rpx; font-weight: 600; }
.teacher-courses-preview { margin-top: 6rpx; overflow: hidden; color: var(--cs-label-2); font-size: 22rpx; text-overflow: ellipsis; white-space: nowrap; }
.teacher-choice { margin-left: 18rpx; color: var(--cs-brand-text); font-size: 24rpx; font-weight: 600; }

.auth-reset { display: flex; width: 100%; height: 88rpx; margin-top: 22rpx; align-items: center; justify-content: center; border: 0; border-radius: 24rpx; background: var(--cs-danger-soft); color: var(--cs-danger); font-size: 26rpx; line-height: normal; }

.result-line { margin-top: 18rpx; color: var(--cs-label-2); font-size: 26rpx; line-height: 1.55; }
.result-approved { color: var(--cs-brand-soft); }
.result-pending { color: var(--cs-accent-text); }
</style>
