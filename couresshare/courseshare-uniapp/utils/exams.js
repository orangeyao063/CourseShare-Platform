// 考试倒计时：本地存储 + 日期计算（移植自小程序 examService，H5 下无后端 exams 接口）
// 存储格式 YYYY-MM-DD HH:mm（24 小时制，无秒），兼容旧的 YYYY-MM-DD。
const STORAGE_KEY = 'courseshare.exams.v1'

const DATE_TIME_RE = /^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::(\d{2}))?)?$/

function parseExamDateTime(str) {
  if (!str || typeof str !== 'string') return null
  const m = str.match(DATE_TIME_RE)
  if (!m) return null
  const year = Number(m[1])
  const month = Number(m[2])
  const day = Number(m[3])
  const hour = m[4] != null ? Number(m[4]) : 0
  const minute = m[5] != null ? Number(m[5]) : 0
  const date = new Date(year, month - 1, day, hour, minute, 0, 0)
  if (Number.isNaN(date.getTime())) return null
  if (
    date.getFullYear() !== year ||
    date.getMonth() !== month - 1 ||
    date.getDate() !== day ||
    date.getHours() !== hour ||
    date.getMinutes() !== minute
  ) {
    return null
  }
  return date
}

export function getDaysUntil(examDate) {
  const date = parseExamDateTime(examDate)
  if (!date) return null
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return Math.ceil((date.getTime() - today.getTime()) / (1000 * 60 * 60 * 24))
}

export function getRemaining(examDate, nowTs) {
  const date = parseExamDateTime(examDate)
  if (!date) return null
  const now = typeof nowTs === 'number' ? nowTs : Date.now()
  const diff = date.getTime() - now
  const expired = diff < 0
  const totalSeconds = Math.floor(Math.abs(diff) / 1000)
  const days = Math.floor(totalSeconds / 86400)
  const hours = Math.floor((totalSeconds % 86400) / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  return { totalMs: diff, expired, days, hours, minutes, seconds }
}

export function formatExamDate(examDate) {
  const date = parseExamDateTime(examDate)
  if (!date) return examDate || ''
  const pad = (n) => String(n).padStart(2, '0')
  const base = `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
  return /:\d{2}/.test(String(examDate))
    ? `${base} ${pad(date.getHours())}:${pad(date.getMinutes())}`
    : base
}

export function formatCountdown(remaining) {
  if (!remaining) return ''
  if (remaining.expired) return '已结束'
  const pad = (n) => String(n).padStart(2, '0')
  if (remaining.days > 0) {
    return `${remaining.days}天 ${pad(remaining.hours)}:${pad(remaining.minutes)}:${pad(remaining.seconds)}`
  }
  return `${pad(remaining.hours)}:${pad(remaining.minutes)}:${pad(remaining.seconds)}`
}

export function sortExams(exams) {
  if (!Array.isArray(exams)) return []
  const decorated = exams.map((e) => {
    const date = parseExamDateTime(e.examDate)
    const t = date ? date.getTime() : Infinity
    const expired = date ? date.getTime() < Date.now() : false
    return { exam: e, t, expired }
  })
  decorated.sort((a, b) => {
    if (a.expired !== b.expired) return a.expired ? 1 : -1
    if (a.expired) return b.t - a.t
    return a.t - b.t
  })
  return decorated.map((x) => x.exam)
}

export function combineDateTime(date, time) {
  if (!date) return ''
  return time ? `${date} ${time}` : date
}
export function splitDateTime(str) {
  const m = String(str || '').match(/^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2}))?$/)
  if (!m) return { date: '', time: '' }
  return { date: m[1], time: m[2] || '' }
}

let counter = 0
function genId() {
  counter += 1
  return `exam-${Date.now()}-${counter}`
}

export function loadExams() {
  try {
    const raw = uni.getStorageSync(STORAGE_KEY)
    const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw
    return Array.isArray(parsed) ? parsed : []
  } catch (e) {
    return []
  }
}
export function saveExams(exams) {
  try {
    uni.setStorageSync(STORAGE_KEY, exams)
  } catch (e) {}
}
export function addExam({ courseId, courseName, examName, examDate }) {
  const exams = loadExams()
  const exam = {
    _id: genId(),
    courseId: courseId || '',
    courseName: courseName || '',
    examName: examName || '',
    examDate: examDate || '',
    createdAt: new Date().toISOString()
  }
  exams.push(exam)
  saveExams(exams)
  return { ok: true, exam }
}
export function updateExam(id, patch) {
  const exams = loadExams()
  const idx = exams.findIndex((e) => e._id === id)
  if (idx < 0) return { ok: false, reason: '考试不存在' }
  exams[idx] = { ...exams[idx], ...patch }
  saveExams(exams)
  return { ok: true, exam: exams[idx] }
}
export function deleteExam(id) {
  const exams = loadExams().filter((e) => e._id !== id)
  saveExams(exams)
  return { ok: true }
}
