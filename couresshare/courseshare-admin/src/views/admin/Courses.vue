<template>
  <div>
    <div class="toolbar">
      <div class="toolbar-left">
        <h2 class="panel-title">课程管理</h2>
        <span class="toolbar-count">共 {{ filtered.length }} 门</span>
      </div>
      <button class="btn btn-primary" @click="openCreate">
        <Icon name="plus" :size="16" />
        新建课程
      </button>
    </div>

    <div class="card search-card">
      <input v-model="keyword" class="field" type="text" placeholder="搜索课程名 / 院系" />
    </div>

    <p v-if="error" class="form-error">{{ error }}</p>

    <div v-if="filtered.length === 0" class="empty-state">
      <div class="empty-mark"><Icon name="book" :size="28" /></div>
      <div>暂无课程</div>
    </div>

    <div v-for="c in filtered" :key="c._id" class="card course-card list-card">
      <div class="card-avatar">{{ Array.from((c.name || '').trim())[0] || '课' }}</div>
      <div class="card-body">
        <div class="card-title">
          {{ c.name }}
          <span v-if="c.status === 'merged'" class="badge badge-down">已合并</span>
          <span v-for="tag in c.tags || []" :key="tag" class="badge">{{ tag }}</span>
        </div>
        <div class="card-meta">院系：{{ c.dept }}</div>
        <div class="card-meta">学分：{{ c.credits }} · 资料：{{ materialCountOf(c._id) }} 份</div>
        <div class="card-meta">课程 ID：{{ c._id }} · 来源：{{ c.source }} · 认领：{{ c.claimStatus === 'unclaimed' ? '未认领' : '已认领' }}</div>
        <div class="card-actions">
          <button class="btn btn-primary btn-sm" @click="openEdit(c)">编辑</button>
          <button class="btn btn-danger btn-sm" @click="del(c)">删除</button>
        </div>
      </div>
    </div>

    <button class="btn college-reset" :disabled="saving" @click="reset">
      导入默认课程目录（{{ SEED_COURSES.length }} 门）
    </button>

    <div v-if="editTarget" class="modal-mask" @click.self="editTarget = null">
      <div class="modal">
        <div class="modal-title">{{ formMode === 'create' ? '新建课程' : '编辑课程' }}</div>
        <label class="field-label">课程名（2–40 字）</label>
        <input v-model="form.name" class="field" :maxlength="LIMITS.courseNameMax" />
        <label class="field-label">院系</label>
        <select v-model="form.dept" class="field">
          <option v-for="c in deptOptions" :key="c" :value="c">{{ c }}</option>
        </select>
        <label class="field-label">学分</label>
        <input v-model="form.credits" class="field" type="number" min="0" step="0.01" />
        <label class="field-label">简介（≤200 字）</label>
        <textarea v-model="form.description" class="field" :maxlength="LIMITS.courseDescMax"></textarea>
        <p v-if="editError" class="form-error">{{ editError }}</p>
        <div class="modal-actions">
          <button class="btn btn-ghost" @click="editTarget = null">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="save">
            {{ saving ? '保存中…' : (formMode === 'create' ? '创建' : '保存') }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, reactive, onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { SEED_COURSES, LIMITS } from '../../mock/seed'
import Icon from '../../components/Icon.vue'

const data = useDataStore()

const keyword = ref('')
const error = ref('')
const editError = ref('')
const saving = ref(false)
const editTarget = ref(null)
// 'create' = 新建课程；'edit' = 编辑已有课程（共用同一套表单字段）
const formMode = ref('edit')
const form = reactive({ name: '', teacher: '', dept: '', semester: '', credits: '', description: '' })

onMounted(async () => {
  await Promise.all([data.loadCourses(), data.loadColleges(), data.loadMaterials()])
})

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return data.courses.filter((c) =>
    !kw || [c.name, c.teacher, c.dept].join(' ').toLowerCase().includes(kw)
  )
})

// 院系用学院清单做下拉；若历史课程的院系不在清单里则临时补进去
const deptOptions = computed(() => {
  const list = data.collegeNames.slice()
  if (form.dept && !list.includes(form.dept)) list.unshift(form.dept)
  return list
})

function materialCountOf(courseId) {
  return data.materials.filter((m) => m.courseId === courseId).length
}

// 新建课程：课程统一由管理后台维护，移动端不再提供新建入口
function openCreate() {
  formMode.value = 'create'
  editTarget.value = { _id: '' }
  editError.value = ''
  Object.assign(form, {
    name: '',
    teacher: '',
    dept: deptOptions.value[0] || '',
    semester: '',
    credits: 3,
    description: ''
  })
}

function openEdit(c) {
  formMode.value = 'edit'
  editTarget.value = c
  editError.value = ''
  Object.assign(form, {
    name: c.name,
    teacher: c.teacher,
    dept: c.dept,
    semester: c.semester,
    credits: c.credits,
    description: c.description || ''
  })
}

async function save() {
  editError.value = ''
  if (!String(form.name || '').trim()) {
    editError.value = '请填写课程名'
    return
  }
  saving.value = true
  try {
    if (formMode.value === 'create') {
      // 服务端会补 coverLabel，并按 2–40 / ≤20 / ≤200 做校验
      await data.createCourse({ ...form, board: 'course' })
    } else {
      // 服务端会补 coverLabel 并按 2–40 / ≤20 / ≤200 做校验
      await data.updateCourse({ _id: editTarget.value._id, ...form })
    }
    editTarget.value = null
  } catch (e) {
    editError.value = e.message
  } finally {
    saving.value = false
  }
}

async function del(c) {
  error.value = ''
  if (!confirm(`确定删除课程「${c.name}」？该课程下的资料与讨论会一并清理。`)) return
  try {
    await data.deleteCourse(c._id)
  } catch (e) {
    error.value = e.message
  }
}

async function reset() {
  error.value = ''
  if (!confirm(`确定导入默认课程目录？相同 ID 的课程会更新，其他课程会保留。`)) return
  saving.value = true
  try {
    await data.replaceCourses(SEED_COURSES.map((c) => ({ ...c })))
  } catch (e) {
    error.value = e.message
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
/* 页面标题栏沿用 global.css 的 .toolbar / .panel-title / .toolbar-count */
.toolbar-left { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.search-card { margin-bottom: 14px; }
.course-card { margin-bottom: 14px; }
.course-card .card-avatar { background: var(--cs-brand-fill); color: var(--cs-on-brand); }
.college-reset { width: 100%; margin-top: 12px; }
.field-label { display: block; font-size: 13px; color: var(--cs-label-2); margin: 14px 0 6px; }
.form-error { color: var(--cs-danger); font-size: 13px; margin: 10px 0 0; }
</style>
