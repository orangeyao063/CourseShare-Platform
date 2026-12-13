<template>
  <div>
    <div class="toolbar">
      <h2 class="panel-title">学院管理</h2>
      <span class="toolbar-count">共 {{ data.collegeNames.length }} 个</span>
    </div>

    <div class="card college-form">
      <input
        v-model="name"
        class="field"
        type="text"
        placeholder="新增学院名称（≤30 字）"
        :maxlength="LIMITS.collegeNameMax"
        @keyup.enter="add"
      />
      <button class="btn btn-primary" :disabled="saving" @click="add">添加</button>
    </div>

    <div class="college-meta">
      共 {{ data.collegeNames.length }} 个学院
      <span v-if="data.collegeCustomized"> · 已自定义（快照中已有清单）</span>
      <span v-else> · 当前为默认清单（河南农业大学 23 个学院）</span>
    </div>

    <p v-if="error" class="form-error">{{ error }}</p>

    <div v-for="(c, i) in data.collegeNames" :key="c" class="card college-row list-card">
      <!-- 学院标识用「名称首字」而不是模块图标：清单有 23 行，逐行重复同一个图标会很吵，
           首字与课程页 coverLabel、资料页分类首字是同一套规则（.course-initial 的浅底 + 墨绿宋体） -->
      <div class="card-avatar">{{ c.charAt(0) }}</div>
      <div class="card-body">
        <div class="college-name">{{ i + 1 }}. {{ c }}</div>
      </div>
      <button class="btn btn-danger btn-sm" :disabled="saving" @click="remove(c)">删除</button>
    </div>

    <button class="btn college-reset" :disabled="saving" @click="reset">
      填入默认学院清单（{{ DEFAULT_COLLEGES.length }} 个）
    </button>
    <p class="college-hint">
      学院清单是整体替换语义（replaceColleges）：每次增删都会把完整清单提交给服务端，
      服务端校验「至少 1 个、最多 100 个、单个名称 ≤30 字、自动去重」。
    </p>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { DEFAULT_COLLEGES, LIMITS } from '../../mock/seed'

const data = useDataStore()
const name = ref('')
const error = ref('')
const saving = ref(false)

onMounted(() => { data.loadColleges() })

// 三个操作都是「本地改完，整体提交」——服务端只接受完整清单
async function submit(nextNames) {
  error.value = ''
  saving.value = true
  try {
    await data.replaceColleges(nextNames)
  } catch (e) {
    error.value = e.message
  } finally {
    saving.value = false
  }
}

function add() {
  const value = name.value.trim()
  if (!value) return
  if (data.collegeNames.includes(value)) {
    error.value = '该学院已存在'
    return
  }
  const next = data.collegeNames.concat([value])
  submit(next).then(() => { name.value = '' })
}

function remove(target) {
  const next = data.collegeNames.filter((c) => c !== target)
  submit(next)
}

function reset() {
  if (!confirm(`确定把学院清单替换为默认的 ${DEFAULT_COLLEGES.length} 个学院？当前自定义内容将丢失。`)) return
  submit(DEFAULT_COLLEGES.slice())
}
</script>

<style scoped>
/* 页面标题栏沿用 global.css 的 .toolbar / .panel-title / .toolbar-count */
.college-form { display: flex; gap: 10px; align-items: center; margin-bottom: 14px; }
.college-form .field { flex: 1; }
.college-meta { color: var(--cs-label-2); font-size: 13px; margin: 2px 4px 12px; }
.college-row { display: flex; align-items: center; justify-content: space-between; margin-bottom: 10px; }
.college-name { color: var(--cs-body); font-size: 15px; }
.college-reset { width: 100%; margin-top: 12px; }
.college-hint { margin: 10px 4px 0; color: var(--cs-label-2); font-size: 13px; line-height: 1.6; }
.form-error { color: var(--cs-danger); font-size: 13px; margin: 0 0 12px; }
</style>
