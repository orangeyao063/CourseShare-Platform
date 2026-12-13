// 课表 × 课程目录匹配（纯函数，移植自小程序 scheduleCourseMatch.js）
// 用于首页「课表推荐」：把个人课表里的课按名字对应到课程目录。
const DAY_LABELS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

function normalizeText(value) {
  return String(value || '')
    .replace(/（/g, '(')
    .replace(/）/g, ')')
    .replace(/[\s\p{P}]+/gu, '')
    .toLowerCase()
}

function stripNameSuffix(value) {
  return normalizeText(
    String(value || '').replace(/[(（][^()（）]*[)）]\s*$/, '')
  )
}

function isUsableCourse(course) {
  return Boolean(course) &&
    typeof course === 'object' &&
    Boolean(course.name) &&
    course.status !== 'merged' &&
    course.status !== 'deleted'
}

function isUsableEntry(entry) {
  return Boolean(entry) &&
    typeof entry === 'object' &&
    Boolean(String(entry.name || '').trim()) &&
    Number.isInteger(entry.day) &&
    Number.isInteger(entry.periodStart)
}

function formatPeriod(entry) {
  return entry.periodEnd > entry.periodStart
    ? `${entry.periodStart}-${entry.periodEnd} 节`
    : `${entry.periodStart} 节`
}

function buildEntryLabel(entry) {
  if (!entry) return ''
  const parts = [`${DAY_LABELS[entry.day - 1] || ''} ${formatPeriod(entry)}`.trim()]
  if (entry.location) parts.push(String(entry.location))
  return parts.filter(Boolean).join(' · ')
}

function sortEntries(left, right) {
  return (left.day - right.day) || (left.periodStart - right.periodStart)
}

function teacherMatches(courseTeacher, entryTeacher) {
  const course = normalizeText(courseTeacher)
  const entry = normalizeText(entryTeacher)
  if (!course || !entry) return false
  return course.includes(entry) || entry.includes(course)
}

function pickNewest(candidates) {
  return candidates.slice().sort((left, right) => {
    const bySemester = String(right.semester || '').localeCompare(String(left.semester || ''))
    if (bySemester !== 0) return bySemester
    return (Number(right.createdAt) || 0) - (Number(left.createdAt) || 0)
  })[0]
}

function pickCandidate(candidates, entry) {
  const list = (candidates || []).filter(Boolean)
  if (!list.length) return null
  if (list.length === 1) return list[0]
  const byTeacher = list.filter((course) => teacherMatches(course.teacher, entry.teacher))
  return pickNewest(byTeacher.length ? byTeacher : list)
}

function indexBy(index, key, course) {
  if (!key) return
  if (!index.has(key)) index.set(key, [])
  index.get(key).push(course)
}

function matchEntry(exactIndex, looseIndex, entry) {
  const exact = pickCandidate(exactIndex.get(normalizeText(entry.name)), entry)
  if (exact) return { course: exact, matchType: 'exact' }
  const loose = pickCandidate(looseIndex.get(stripNameSuffix(entry.name)), entry)
  return loose ? { course: loose, matchType: 'loose' } : null
}

export function buildScheduleSuggestions(schedule, courses, options = {}) {
  const entries = (schedule && Array.isArray(schedule.entries) ? schedule.entries : [])
    .filter(isUsableEntry)
  const pool = (Array.isArray(courses) ? courses : []).filter(isUsableCourse)
  const maxMatches = Number.isInteger(options.maxMatches) && options.maxMatches > 0
    ? options.maxMatches
    : null

  const exactIndex = new Map()
  const looseIndex = new Map()
  for (const course of pool) {
    indexBy(exactIndex, normalizeText(course.name), course)
    indexBy(looseIndex, stripNameSuffix(course.name), course)
  }

  const groups = new Map()
  const pendingMap = new Map()
  for (const entry of entries) {
    const matched = matchEntry(exactIndex, looseIndex, entry)
    if (!matched) {
      const key = normalizeText(entry.name)
      if (!pendingMap.has(key)) {
        pendingMap.set(key, { name: entry.name, teacher: entry.teacher || '', entries: [] })
      }
      pendingMap.get(key).entries.push(entry)
      continue
    }
    const id = matched.course._id || matched.course.name
    if (!groups.has(id)) {
      groups.set(id, { course: matched.course, matchType: matched.matchType, entries: [] })
    }
    groups.get(id).entries.push(entry)
  }

  const ordered = [...groups.values()]
    .map((group) => {
      const slots = group.entries.slice().sort(sortEntries)
      const first = slots[0]
      return {
        course: group.course,
        matchType: group.matchType,
        entries: slots,
        entryCount: slots.length,
        label: buildEntryLabel(first),
        extraLabel: slots.length > 1 ? `等 ${slots.length} 个时段` : '',
        sortKey: first.day * 100 + first.periodStart
      }
    })
    .sort((left, right) => left.sortKey - right.sortKey)

  const unmatched = [...pendingMap.values()].map((item) => {
    const slots = item.entries.slice().sort(sortEntries)
    return {
      name: item.name,
      teacher: item.teacher,
      label: buildEntryLabel(slots[0]),
      entryCount: slots.length
    }
  })

  return {
    matches: maxMatches ? ordered.slice(0, maxMatches) : ordered,
    unmatched,
    hasSchedule: entries.length > 0,
    entryCount: entries.length,
    scheduleCourseCount: new Set(entries.map((entry) => normalizeText(entry.name))).size,
    matchedEntryCount: entries.length - unmatched.reduce((sum, item) => sum + item.entryCount, 0)
  }
}

export { normalizeText, stripNameSuffix, buildEntryLabel }
