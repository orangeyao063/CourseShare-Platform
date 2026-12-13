// 个人课表（H5 版，移植自小程序 personalSchedule，去掉 GBK 解码 / XLS 解析等与端相关逻辑）
// 提供：本地落库 load/save/saveWeek/clear，以及课表视图构建 buildWeekView / resolveOpeningWeek / withTermStartDate
const STORAGE_KEY = 'courseshare.personalSchedule.v1'

const DAY_LABELS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
const CARD_COLORS = [
  '#6F8779', '#C2A354', '#9EAF9F', '#B97963',
  '#728A9A', '#8E8068', '#8A7180'
]

/**
 * 拆分地点为「楼名/实验室名」+「房号」，便于卡片里把房号完整显示。
 *   "许昌B405"            → { label: '许昌', room: 'B405' }
 *   "A303软件体系结构实验室" → { label: '软件体系结构实验室', room: 'A303' }
 *   "线上"                 → { label: '', room: '线上' }
 */
export function splitLocation(location) {
  const text = String(location || '').trim()
  if (!text) return { label: '', room: '' }
  const match = text.match(/[A-Za-z]{0,2}\d{2,4}/)
  if (!match || match.index === undefined) {
    return { label: '', room: text }
  }
  const room = match[0]
  const label = `${text.slice(0, match.index)} ${text.slice(match.index + room.length)}`.trim()
  return { label, room }
}

function hashText(value) {
  let hash = 0
  const text = String(value || '')
  for (let index = 0; index < text.length; index += 1) {
    hash = ((hash << 5) - hash + text.charCodeAt(index)) | 0
  }
  return Math.abs(hash)
}

function parseDateOnly(value) {
  const match = String(value || '').match(/^(\d{4})-(\d{2})-(\d{2})$/)
  if (!match) return null
  const year = Number(match[1])
  const month = Number(match[2])
  const day = Number(match[3])
  const date = new Date(year, month - 1, day, 12)
  if (Number.isNaN(date.getTime()) || date.getFullYear() !== year || date.getMonth() !== month - 1 || date.getDate() !== day) {
    return null
  }
  return date
}

function formatDateOnly(date) {
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

function addDays(date, count) {
  const next = new Date(date.getTime())
  next.setDate(next.getDate() + count)
  return next
}

function normalizeSchedule(value, source) {
  const schedule = value && typeof value === 'object' ? value : {}
  const entries = Array.isArray(schedule.entries) ? schedule.entries : []
  const valid = entries.length > 0 && entries.every((entry) => (
    entry &&
    typeof entry.name === 'string' &&
    entry.name.trim() &&
    Number.isInteger(entry.day) && entry.day >= 1 && entry.day <= 7 &&
    Number.isInteger(entry.weekStart) && entry.weekStart >= 1 &&
    Number.isInteger(entry.weekEnd) && entry.weekEnd >= entry.weekStart &&
    Number.isInteger(entry.periodStart) && entry.periodStart >= 1 &&
    Number.isInteger(entry.periodEnd) && entry.periodEnd >= entry.periodStart
  ))
  if (!valid) {
    throw new Error(source === 'school' ? '教务同步数据异常' : '课表数据异常')
  }
  const normalizedEntries = entries.map((entry, index) => ({
    id: String(entry.id || `course-${entry.day}-${entry.periodStart}-${entry.weekStart}-${index}`),
    name: entry.name.trim(),
    teacher: String(entry.teacher || '').trim(),
    location: String(entry.location || '').trim(),
    day: entry.day,
    weekStart: entry.weekStart,
    weekEnd: entry.weekEnd,
    periodStart: entry.periodStart,
    periodEnd: entry.periodEnd
  }))
  const parsedStart = parseDateOnly(schedule.termStartDate)
  return {
    source: source || schedule.source || 'xls',
    academicYear: String(schedule.academicYear || '学年未标注'),
    semester: String(schedule.semester || '学期未标注'),
    termStartDate: parsedStart ? formatDateOnly(parsedStart) : '',
    maxWeek: Math.max(Number(schedule.maxWeek) || 0, ...normalizedEntries.map((e) => e.weekEnd)),
    maxPeriod: Math.max(Number(schedule.maxPeriod) || 0, ...normalizedEntries.map((e) => e.periodEnd)),
    entries: normalizedEntries
  }
}

export function withTermStartDate(schedule, value) {
  const date = parseDateOnly(value)
  if (!date) throw new Error('请选择正确的第 1 周周一日期')
  return { ...normalizeSchedule(schedule, schedule && schedule.source), termStartDate: formatDateOnly(date) }
}

export function buildWeekView(schedule, requestedWeek, today) {
  if (!schedule || !Array.isArray(schedule.entries) || !schedule.entries.length) {
    throw new Error('课表数据无效')
  }
  const maxWeek = Math.max(1, Number(schedule.maxWeek) || 1)
  const parsedWeek = Number.parseInt(requestedWeek, 10)
  const currentWeek = Math.min(maxWeek, Math.max(1, Number.isFinite(parsedWeek) ? parsedWeek : 1))
  const maxPeriod = Math.max(1, Number(schedule.maxPeriod) || 1)
  const termStart = parseDateOnly(schedule.termStartDate)
  const todayDate = parseDateOnly(today) || parseDateOnly(formatDateOnly(new Date()))
  const days = DAY_LABELS.map((label, index) => ({
    day: index + 1,
    label,
    date: termStart ? formatDateOnly(addDays(termStart, (currentWeek - 1) * 7 + index)) : '',
    dateLabel: termStart
      ? (() => {
          const date = addDays(termStart, (currentWeek - 1) * 7 + index)
          return `${date.getMonth() + 1}/${date.getDate()}`
        })()
      : '',
    isToday: Boolean(termStart && todayDate && formatDateOnly(addDays(termStart, (currentWeek - 1) * 7 + index)) === formatDateOnly(todayDate)),
    courses: schedule.entries
      .filter((entry) => entry.day === index + 1 && entry.weekStart <= currentWeek && entry.weekEnd >= currentWeek)
      .map((entry) => {
        const location = splitLocation(entry.location)
        return {
          ...entry,
          locationLabel: location.label,
          locationRoom: location.room,
          top: entry.periodStart - 1,
          span: entry.periodEnd - entry.periodStart + 1,
          color: CARD_COLORS[hashText(entry.name) % CARD_COLORS.length]
        }
      })
  }))
  return { currentWeek, maxWeek, weeks: Array.from({ length: maxWeek }, (_, i) => i + 1), periods: Array.from({ length: maxPeriod }, (_, i) => i + 1), days }
}

export function resolveOpeningWeek(schedule, today, savedWeek) {
  if (!schedule || !Array.isArray(schedule.entries) || !schedule.entries.length) {
    throw new Error('课表数据无效')
  }
  const maxWeek = Math.max(1, Number(schedule.maxWeek) || 1)
  const fallback = Math.min(maxWeek, Math.max(1, Number.parseInt(savedWeek, 10) || 1))
  const termStart = parseDateOnly(schedule.termStartDate)
  const currentDate = parseDateOnly(today) || parseDateOnly(formatDateOnly(new Date()))
  if (!termStart || !currentDate) return fallback
  const elapsedDays = Math.floor((currentDate.getTime() - termStart.getTime()) / 86400000)
  const calculated = Math.floor(elapsedDays / 7) + 1
  return calculated >= 1 && calculated <= maxWeek ? calculated : fallback
}

// ─── 本地落库 ───
export function load() {
  try {
    const raw = uni.getStorageSync(STORAGE_KEY)
    if (!raw) return null
    const stored = typeof raw === 'string' ? JSON.parse(raw) : raw
    if (!stored || stored.version !== 1 || !stored.schedule || !Array.isArray(stored.schedule.entries)) {
      return null
    }
    const schedule = normalizeSchedule(stored.schedule, stored.schedule.source)
    return { ...stored, currentWeek: buildWeekView(schedule, stored.currentWeek).currentWeek, schedule }
  } catch (error) {
    console.warn('[personalSchedule] 读取失败', error)
    return null
  }
}

export function saveSchedule(schedule, currentWeek) {
  try {
    const normalized = normalizeSchedule(schedule, schedule && schedule.source)
    const view = buildWeekView(normalized, currentWeek)
    uni.setStorageSync(STORAGE_KEY, { version: 1, currentWeek: view.currentWeek, schedule: normalized, importedAt: Date.now() })
    return true
  } catch (error) {
    console.warn('[personalSchedule] 保存失败', error)
    return false
  }
}

export function saveWeek(currentWeek) {
  const stored = load()
  if (!stored) return
  try {
    uni.setStorageSync(STORAGE_KEY, { ...stored, currentWeek: buildWeekView(stored.schedule, currentWeek).currentWeek })
  } catch (error) {
    console.warn('[personalSchedule] 周次保存失败', error)
  }
}

export function clear() {
  try {
    uni.removeStorageSync(STORAGE_KEY)
  } catch (error) {
    console.warn('[personalSchedule] 清除失败', error)
  }
}

// 兼容旧签名：save(schedule) 仍可用（默认第 1 周）
export function save(schedule) {
  return saveSchedule(schedule, 1)
}
