// 课程目录归一、筛选、板块元数据（移植自小程序 courseService，适配 REST 返回的 course 字段）
// REST course 字段：id, name, teacher, dept, semester, cover_image,
// cover_theme, board, subject, downloads, material_count, status ...

// 板块：课程 / 考研 / 考公。资料模型仍挂在 course 上，用 board 区分归属。
export const BOARD_VALUES = ['course', 'kaoyan', 'kaogong']
export const BOARD_LABELS = { course: '课程', kaoyan: '考研', kaogong: '考公' }

// 旧资料地址兜底：库里早期数据存的是 /uploads/xxx，统一改写成 /api/files/xxx，
// 这样开发期（Vite 只代理 /api）和生产（Nginx 反代 /api）都能正确取到文件。
// 绝对地址（http/https）与其他前缀原样返回。
export function normalizeFileUrl(url) {
  if (!url) return ''
  return String(url).replace(/^\/uploads\//, '/api/files/')
}
const BOARD_SUBJECTS = {
  kaoyan: ['政治', '英语', '数学', '专业课', '其他'],
  kaogong: ['行测', '申论', '面试', '公基', '其他']
}
export function normalizeBoard(value) {
  return BOARD_VALUES.includes(value) ? value : 'course'
}
export function getSubjectOptions(board) {
  return ['全部科目'].concat(BOARD_SUBJECTS[normalizeBoard(board)] || [])
}

// 默认封面主题调色板
export const COURSE_THEMES = [
  'violet', 'blue', 'indigo', 'green', 'orange',
  'rose', 'slate', 'cyan', 'teal', 'amber', 'yellow', 'purple'
]

function courseInitial(name) {
  return Array.from(name.trim())[0] || '课'
}

export function prepareCourseCard(course) {
  const name = course.name || ''
  // 后端 Spring Boot + Jackson 默认输出驼峰（materialCount / coverImage）；
  // 老数据/CloudBase 时代是下划线。两种都兼容，否则计数会永远被读成 0。
  const materialCount = Number(course.materialCount ?? course.material_count) || 0
  return {
    _id: course.id,
    id: course.id,
    name,
    teacher: course.teacher || '',
    dept: course.dept || '',
    semester: course.semester || '',
    board: course.board || 'course',
    subject: course.subject || '',
    coverImage: normalizeFileUrl(course.coverImage || course.cover_image || ''),
    coverLabel: courseInitial(name),
    coverTheme: course.coverTheme || course.cover_theme || '',
    downloads: Number(course.downloads) || 0,
    materialCount,
    hasMaterials: materialCount > 0,
    discussionCount: Number(course.discussionCount ?? course.discussion_count) || 0,
    hasDiscussion: (Number(course.discussionCount ?? course.discussion_count) || 0) > 0,
    status: course.status || 'active'
  }
}

export function getPopularCourses(courses, limit = 3) {
  return (courses || [])
    .filter((c) => c && c.status !== 'merged' && c.status !== 'deleted')
    .slice()
    .sort((a, b) => (Number(b.downloads) || 0) - (Number(a.downloads) || 0))
    .slice(0, limit)
}

// 热门课程方块：课名越长字号越小（沿用小程序 courseTileNameClass）
export function courseTileNameClass(name) {
  const length = String(name || '').length
  if (length >= 10) return 'is-longer'
  if (length >= 6) return 'is-long'
  return ''
}

// ─── 发现页筛选 / 板块元数据 ───

export function boardMeta(board) {
  if (board === 'kaoyan') {
    return {
      kicker: 'EXAM PREP',
      title: '考研资料',
      description: '考研公共课与专业课资料共享',
      isCourse: false,
      unit: '个专题'
    }
  }
  if (board === 'kaogong') {
    return {
      kicker: 'CIVIL SERVICE',
      title: '考公资料',
      description: '行测申论等公考资料共享',
      isCourse: false,
      unit: '个专题'
    }
  }
  return {
    kicker: 'COURSE CATALOG',
    title: '课程目录',
    description: '按课程查找校内共享资料',
    isCourse: true,
    unit: '门课程'
  }
}

function uniqueValues(courses, key) {
  const values = []
  const seen = new Set()
  for (const course of courses || []) {
    const value = course[key]
    if (value && !seen.has(value)) {
      seen.add(value)
      values.push(value)
    }
  }
  return values
}

// 院系优先用学校学院清单；若清单为空（学院表没数据），则回退为从课程池的 dept 去重，
// 保证「院系」下拉能列出全部真实院系。学期/类型从课程池推导。
export function getCourseFilterOptions(courses, colleges = []) {
  const collegeNames = (colleges || [])
    .map((c) => (typeof c === 'string' ? c : c.name))
    .filter(Boolean)
  const courseDepts = uniqueValues(courses, 'dept')
  const deptNames = [...new Set([...collegeNames, ...courseDepts])].filter(Boolean)
  return {
    depts: ['全部院系', ...deptNames, '其他'],
    semesters: ['全部学期', ...uniqueValues(courses, 'semester')],
    types: ['全部类型', '资料', '讨论']
  }
}

export function searchAndFilterCourses(courses, criteria = {}) {
  const keyword = String(criteria.keyword || '').trim().toLowerCase()
  const dept = criteria.dept || '全部院系'
  const semester = criteria.semester || '全部学期'
  const type = criteria.type || '全部类型'
  const board = normalizeBoard(criteria.board)
  const subject = String(criteria.subject || '').trim()

  return (courses || []).filter((course) => {
    const card = course._id ? course : prepareCourseCard(course)
    const searchable = [card.name, card.teacher, card.dept, card.subject]
      .join(' ')
      .toLowerCase()
    const keywordMatch = !keyword || searchable.includes(keyword)
    const deptMatch = dept === '全部院系' || card.dept === dept
    const semesterMatch = semester === '全部学期' || card.semester === semester
    const typeMatch = type === '全部类型'
      || (type === '资料' && card.hasMaterials)
      || (type === '讨论' && card.hasDiscussion)
    const boardMatch = (card.board || 'course') === board
    const subjectMatch =
      !subject ||
      subject === '全部科目' ||
      (card.subject || '') === subject
    return keywordMatch && deptMatch && semesterMatch && typeMatch && boardMatch && subjectMatch
  })
}

function normalizeCourseName(value) {
  return String(value || '')
    .trim()
    .toLowerCase()
    .replace(/[\s\p{P}]+/gu, '')
}

// 四元组精确匹配（强去重）
export function findCourseByKey(courses, key = {}) {
  const name = String(key.name || '').trim().toLowerCase()
  const teacher = String(key.teacher || '').trim().toLowerCase()
  const dept = String(key.dept || '').trim().toLowerCase()
  const semester = String(key.semester || '').trim().toLowerCase()
  const board = normalizeBoard(key.board)
  return (courses || []).find((course) => {
    const card = course._id ? course : prepareCourseCard(course)
    return (
      String(card.name || '').trim().toLowerCase() === name &&
      String(card.teacher || '').trim().toLowerCase() === teacher &&
      String(card.dept || '').trim().toLowerCase() === dept &&
      String(card.semester || '').trim().toLowerCase() === semester &&
      (card.board || 'course') === board
    )
  }) || null
}

// 模糊重复检测（教师相同 + 名称相似，或名称高度相似）
export function suggestDuplicateCourse(courses, input = {}, limit = 3) {
  const ni = normalizeCourseName(input.name)
  const it = String(input.teacher || '').trim()
  const ib = normalizeBoard(input.board)
  if (!ni) return []
  function levenshtein(left, right) {
    const a = String(left || '')
    const b = String(right || '')
    if (a === b) return 0
    if (!a.length) return b.length
    if (!b.length) return a.length
    const prev = new Array(b.length + 1)
    const curr = new Array(b.length + 1)
    for (let j = 0; j <= b.length; j++) prev[j] = j
    for (let i = 1; i <= a.length; i++) {
      curr[0] = i
      for (let j = 1; j <= b.length; j++) {
        const cost = a[i - 1] === b[j - 1] ? 0 : 1
        curr[j] = Math.min(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
      }
      for (let j = 0; j <= b.length; j++) prev[j] = curr[j]
    }
    return curr[b.length]
  }
  const candidates = []
  for (const course of courses || []) {
    if (course.status === 'merged') continue
    const card = course._id ? course : prepareCourseCard(course)
    if ((card.board || 'course') !== ib) continue
    const ct = String(card.teacher || '').trim()
    const cn = normalizeCourseName(card.name)
    if (!cn) continue
    const sameTeacher = Boolean(it && ct && it === ct)
    const nameContains = cn.includes(ni) || ni.includes(cn)
    const dist = levenshtein(cn, ni)
    const maxLen = Math.max(cn.length, ni.length)
    const similarity = maxLen > 0 ? 1 - dist / maxLen : 0
    const nameSimilar = nameContains || (maxLen >= 2 && dist <= 2) || similarity >= 0.8
    let score = 0
    let reason = ''
    if (sameTeacher && nameSimilar) {
      score = similarity >= 0.9 ? 0.95 : 0.85
      reason = '教师相同且课程名相似'
    } else if (sameTeacher) {
      score = similarity >= 0.5 ? 0.8 : 0
      reason = '同一位教师'
    } else if (nameSimilar) {
      score = similarity >= 0.9 ? 0.8 : 0.7
      reason = '课程名高度相似'
    }
    if (score >= 0.5) candidates.push({ course: card, score, reason })
  }
  candidates.sort((a, b) => b.score - a.score)
  return candidates.slice(0, limit)
}

// 校验 + 补全新建课程默认值（前端兜底；后端也会再校验一次）
export function normalizeCourseInput(input = {}, _role = 'user') {
  const name = String(input.name || '').trim()
  const teacher = String(input.teacher || '').trim()
  const dept = String(input.dept || '').trim()
  const semester = String(input.semester || '').trim()
  const credits = Number(input.credits)
  const description = String(input.description || '').trim()
  const board = normalizeBoard(input.board)
  const subject = String(input.subject || '').trim()
  const coverTheme = input.coverTheme ? String(input.coverTheme).trim() : 'violet'
  const coverImage = input.coverImage ? String(input.coverImage).trim() : ''

  if (name.length < 2 || name.length > 40) {
    return { ok: false, error: '课程名需为 2–40 个字' }
  }
  if (subject.length > 10) {
    return { ok: false, error: '科目不超过 10 字' }
  }
  const isCourse = board === 'course'
  if (isCourse) {
    if (teacher && teacher.length > 20) {
      return { ok: false, error: '教师姓名不超过 20 字' }
    }
    if (!dept) {
      return { ok: false, error: '请选择院系' }
    }
    if (!semester) {
      return { ok: false, error: '请选择学期' }
    }
  }
  if (description.length > 200) {
    return { ok: false, error: '简介不超过 200 字' }
  }
  const result = {
    name,
    teacher: isCourse ? teacher : (teacher || ''),
    credits: Number.isFinite(credits) && credits > 0 ? credits : 0,
    semester: isCourse ? semester : (semester || ''),
    dept: isCourse ? dept : (dept || ''),
    board,
    subject: isCourse ? '' : subject,
    coverTheme,
    coverImage,
    coverLabel: courseInitial(name),
    description
  }
  return { ok: true, course: result }
}
