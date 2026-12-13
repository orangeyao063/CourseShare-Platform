<template>
  <div class="login-page">
    <div class="login-card">
      <div class="brand">
        <div class="brand-mark">管</div>
        <div class="brand-text">
          <div class="brand-name">课享 · 管理端</div>
          <div class="brand-sub">CourseShare Admin</div>
        </div>
      </div>
      <p class="brand-tagline">校园资料共享平台 · 内容治理与运营后台</p>

      <form class="login-form" @submit.prevent="onSubmit">
        <label class="login-label">管理员账号</label>
        <input
          v-model="username"
          class="field"
          type="text"
          autocomplete="username"
          placeholder="请输入账号"
        />

        <label class="login-label">登录密码</label>
        <input
          v-model="password"
          class="field"
          type="password"
          autocomplete="current-password"
          placeholder="请输入密码"
        />

        <p v-if="error" class="login-error">{{ error }}</p>

        <button class="btn btn-primary login-submit" :disabled="loading" type="submit">
          {{ loading ? '登录中…' : '登录' }}
        </button>
      </form>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const username = ref('')
const password = ref('')
const error = ref('')
const loading = ref(false)

async function onSubmit() {
  error.value = ''
  loading.value = true
  try {
    // 与用户端一致：登录成功后本地留下 adminId + token（12h），
    // 失败时服务端统一返回「账号或密码错误」，不区分账号是否存在。
    await auth.login(username.value, password.value)
    const redirect = route.query.redirect || '/admin/stats'
    router.replace(redirect)
  } catch (e) {
    error.value = e.message || '登录失败'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: radial-gradient(circle at 50% 30%, rgba(23, 63, 53, 0.05) 0%, transparent 65%), var(--cs-page-bg);
}
.login-card {
  width: 100%;
  max-width: 400px;
  background: var(--cs-surface);
  border: 1px solid var(--cs-border-card);
  border-radius: 20px;
  padding: 40px 36px;
  box-shadow: var(--cs-shadow-modal);
  animation: modalIn .5s cubic-bezier(.22, .61, .36, 1) both;
}
.brand { display: flex; align-items: center; gap: 16px; }
.brand-mark {
  width: 54px; height: 54px; border-radius: 16px;
  background: linear-gradient(135deg, var(--cs-surface) 0%, var(--cs-fill) 100%);
  border: 1px solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-xs);
  color: var(--cs-brand-text);
  display: flex; align-items: center; justify-content: center;
  font: 700 28px/1 "Songti SC", "STSong", "SimSun", serif;
}
.brand-name {
  font-family: "Songti SC", "STSong", "SimSun", serif;
  font-size: 22px; font-weight: 700; color: var(--cs-brand-text);
  letter-spacing: 0.5px;
}
.brand-sub {
  font-size: 11px; letter-spacing: 1.5px; text-transform: uppercase;
  color: var(--cs-accent-text); font-weight: 700; margin-top: 3px;
}
.brand-tagline { margin: 18px 0 26px; color: var(--cs-body); font-size: 13px; line-height: 1.5; }
.login-label { display: block; font-size: 13px; font-weight: 600; color: var(--cs-label-2); margin: 16px 0 8px; }
.login-form .field { margin-bottom: 4px; }
.login-error {
  margin: 14px 0 0; padding: 10px 14px; border-radius: 10px;
  background: var(--cs-danger-soft); border: 1px solid rgba(212, 90, 82, 0.25);
  color: var(--cs-danger); font-size: 13px; text-align: center;
}
.login-submit { width: 100%; min-height: 46px; margin-top: 24px; font-size: 15px; font-weight: 600; border-radius: 12px; }
</style>
