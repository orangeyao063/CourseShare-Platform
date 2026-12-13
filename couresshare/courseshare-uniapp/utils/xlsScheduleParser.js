// 本地 XLS 课表解析（H5，纯前端；文件不上传服务器）
//
// 支持两大类文件：
//   1) 标准 Excel（.xlsx / .xls 二进制）
//      - 列表式：每行一条安排，含 课程名称 / 星期 / 节次 / 周次 等列
//      - 网格式：第一行是「星期一…星期日」，行首是「一/二/三…」大节
//   2) 教务系统导出的「伪 xls」：实际是 HTML 表格（常见 GBK 编码）
//      - 单元格 class/id 形如 k{列}{行}，列=星期、行=大节
//      - 单元格内容为多行：课程名 / 教师 / 1-14[1-2] / 教室（可能多门课堆叠）
//
// 兼容写法：
//   星期：周一、星期一、周1、1
//   节次：1-2节、第1-2节、1,2、3、[1-2]
//   周次：1-16周、1-8,10-16周、第1-16周、1-16(单周)、1-16(双周)
import * as XLSX from 'xlsx'

const DAY_CHARS = { 一: 1, 二: 2, 三: 3, 四: 4, 五: 5, 六: 6, 日: 7, 天: 7 }

const NAME_KEYS = ['课程名称', '课程名', '教学班名称', '教学班', '课程', '科目']
const TEACHER_KEYS = ['任课教师', '授课教师', '上课教师', '教师', '老师']
const LOCATION_KEYS = ['上课地点', '上课教室', '教室', '地点', '场地']
const DAY_KEYS = ['星期', '周几', '上课星期', '上课日']
const PERIOD_KEYS = ['上课节次', '节次', '上课时间', '节']
const WEEK_KEYS = ['上课周次', '起止周', '周次', '周数']

const SKIP_NAME = /^(合计|小计|备注|说明|注[:：]?|课程名称|序号)/

function text(value) {
  return String(value == null ? '' : value).replace(/\s+/g, ' ').trim()
}

function stripTags(html) {
  return String(html || '')
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<[^>]*>/g, '')
    .replace(/&ensp;|&nbsp;|&#160;/gi, ' ')
    .replace(/&amp;/gi, '&')
    .replace(/&lt;/gi, '<')
    .replace(/&gt;/gi, '>')
    .replace(/&quot;/gi, '"')
}

// ───────────────────────── 值解析 ─────────────────────────

/** 星期：周一 / 星期一 / 周1 / 1 / 三 */
function parseDay(raw) {
  const value = text(raw)
  if (!value) return null
  const cn = value.match(/[一二三四五六日天]/)
  if (cn) return DAY_CHARS[cn[0]] || null
  const num = value.match(/[1-7]/)
  return num ? Number(num[0]) : null
}

/** 把 "1-2,5-6" 拆成 [[1,2],[5,6]]；单值 "3" 拆成 [[3,3]] */
function parseRanges(raw) {
  const value = text(raw).replace(/[第]/g, '')
  if (!value) return []
  const parts = value.split(/[,，、;；/]/)
  const ranges = []
  for (const part of parts) {
    const span = part.match(/(\d+)\s*[-~—–至到]\s*(\d+)/)
    if (span) {
      const a = Number(span[1])
      const b = Number(span[2])
      if (a >= 1 && b >= a) ranges.push([a, b])
      continue
    }
    const nums = part.match(/\d+/g)
    if (!nums) continue
    if (nums.length === 1) ranges.push([Number(nums[0]), Number(nums[0])])
    else {
      const a = Number(nums[0])
      const b = Number(nums[1])
      if (a >= 1 && b >= a) ranges.push([a, b])
    }
  }
  return ranges
}

/** 周次：支持单双周，展开成逐周区间（便于复用连续区间模型） */
function parseWeeks(raw) {
  const value = text(raw)
  if (!value) return []
  const odd = /单周/.test(value)
  const even = /双周/.test(value)
  const cleaned = value.replace(/[周()（）[\]【】]/g, '')
  let ranges = parseRanges(cleaned)
  if (!odd && !even) return ranges
  if (!ranges.length) ranges = [[1, 20]]
  const expanded = []
  ranges.forEach(([start, end]) => {
    for (let week = start; week <= end; week += 1) {
      if (odd && week % 2 === 1) expanded.push([week, week])
      if (even && week % 2 === 0) expanded.push([week, week])
    }
  })
  return expanded
}

// ───────────────────────── HTML 版课表 ─────────────────────────

function decodeHtmlBuffer(buffer) {
  const head = new TextDecoder('latin1').decode(buffer.slice(0, 2048))
  const match = head.match(/charset\s*=\s*["']?\s*([\w-]+)/i)
  const charset = (match ? match[1] : 'gbk').toLowerCase()
  try {
    return new TextDecoder(charset).decode(buffer)
  } catch (error) {
    return new TextDecoder('gbk').decode(buffer)
  }
}

function htmlMeta(html, id) {
  const re = new RegExp(`id=['"]${id}['"][^>]*value=['"]([^'"]*)`, 'i')
  const match = html.match(re)
  return match ? text(match[1]) : ''
}

/**
 * 解析教务系统「HTML 课表」。
 * 依赖单元格 id="k{列}{行}"：列 1-7 = 周一~周日，行 1-N = 第 1~N 大节。
 * 解析不到结构化标记时返回 null，交给调用方走表格兜底。
 */
function parseHtmlTimetable(html) {
  const marks = [...html.matchAll(/id=['"]k(\d)(\d+)['"]/gi)]
  if (!marks.length) return null

  const entries = []
  const seen = new Set()
  let skipped = 0

  for (let index = 0; index < marks.length; index += 1) {
    const day = Number(marks[index][1])
    if (!(day >= 1 && day <= 7)) { skipped += 1; continue }
    const start = marks[index].index
    const end = index + 1 < marks.length ? marks[index + 1].index : html.length
    const segment = html.slice(start, end)

    // 一个单元格里可能堆叠多门课，每门课一个 padding-bottom:5px 的 div
    const blocks = segment.split(/<div[^>]*padding-bottom\s*:\s*5px[^>]*>/i).slice(1)
    if (!blocks.length) continue

    for (const block of blocks) {
      const nameMatch = block.match(/<font[^>]*>([\s\S]*?)<\/font>/i)
      if (!nameMatch) { skipped += 1; continue }
      const name = text(stripTags(nameMatch[1]))
      if (!name || SKIP_NAME.test(name)) { skipped += 1; continue }

      const lines = stripTags(block).split('\n').map((line) => text(line)).filter(Boolean)
      // 形如 "1-14[1-2]" / "1-8,10-14[5-6]"
      const specIndex = lines.findIndex((line) => /\[\s*\d+\s*-\s*\d+\s*\]/.test(line))
      if (specIndex < 0) { skipped += 1; continue }
      const spec = lines[specIndex].match(/([\d\s,，、\-~—–至到]+?)\s*\[\s*(\d+)\s*-\s*(\d+)\s*\]/)
      if (!spec) { skipped += 1; continue }

      const weekRanges = parseWeeks(spec[1])
      const periodStart = Number(spec[2])
      const periodEnd = Number(spec[3])
      if (!weekRanges.length || !(periodStart >= 1) || !(periodEnd >= periodStart)) { skipped += 1; continue }

      const teacher = specIndex > 1 ? lines[1] : ''
      const location = lines[specIndex + 1] || ''

      weekRanges.forEach(([weekStart, weekEnd]) => {
        const key = `${name}|${day}|${periodStart}|${periodEnd}|${weekStart}|${weekEnd}|${location}`
        if (seen.has(key)) return
        seen.add(key)
        entries.push({
          id: `xls-${day}-${periodStart}-${weekStart}-${entries.length}`,
          name,
          teacher,
          location,
          day,
          weekStart,
          weekEnd,
          periodStart,
          periodEnd
        })
      })
    }
  }

  if (!entries.length) return null

  const xn = htmlMeta(html, 'xn')
  const xq = htmlMeta(html, 'xq_m')
  const academicYear = /^\d{4}$/.test(xn) ? `${xn}-${Number(xn) + 1}` : '学年未标注'
  const semester = xq === '1' ? '第二学期' : xq === '0' ? '第一学期' : '学期未标注'

  return {
    source: 'xls',
    academicYear,
    semester,
    termStartDate: '',
    maxWeek: Math.max(...entries.map((entry) => entry.weekEnd)),
    maxPeriod: Math.max(...entries.map((entry) => entry.periodEnd)),
    entries,
    skipped
  }
}

// ───────────────────────── 列表式表格 ─────────────────────────

function findHeaderRow(rows) {
  const limit = Math.min(rows.length, 30)
  for (let index = 0; index < limit; index += 1) {
    const row = (rows[index] || []).map(text)
    const joined = row.join('|')
    if (!/(课程|科目|教学班)/.test(joined)) continue
    let score = 2
    if (/(教师|老师)/.test(joined)) score += 1
    if (/(教室|地点|场地)/.test(joined)) score += 1
    if (/(星期|周几)/.test(joined)) score += 1
    if (/(节次|节)/.test(joined)) score += 1
    if (/(周次|周数)/.test(joined)) score += 1
    if (score >= 5) return index
  }
  return -1
}

function pickColumn(header, keys) {
  for (const key of keys) {
    const index = header.findIndex((cell) => cell.includes(key))
    if (index >= 0) return index
  }
  return -1
}

function cell(row, index) {
  if (index < 0) return ''
  return text(row[index])
}

function detectTerm(rows) {
  const head = rows.slice(0, 12).map((row) => row.map(text).join(' ')).join(' ')
  const year = head.match(/(20\d{2})\s*[-—~至]\s*(20\d{2})/)
  const semesterHit = head.match(/(第一学期|第二学期|上学期|下学期|秋季学期|春季学期|秋|春)/)
  let semester = '学期未标注'
  if (semesterHit) {
    const hit = semesterHit[1]
    if (/一|上|秋/.test(hit)) semester = '第一学期'
    else if (/二|下|春/.test(hit)) semester = '第二学期'
  }
  return {
    academicYear: year ? `${year[1]}-${year[2]}` : '学年未标注',
    semester
  }
}

function parseListTable(rows) {
  const headerIndex = findHeaderRow(rows)
  if (headerIndex < 0) return null

  const header = (rows[headerIndex] || []).map(text)
  const columns = {
    name: pickColumn(header, NAME_KEYS),
    teacher: pickColumn(header, TEACHER_KEYS),
    location: pickColumn(header, LOCATION_KEYS),
    day: pickColumn(header, DAY_KEYS),
    period: pickColumn(header, PERIOD_KEYS),
    week: pickColumn(header, WEEK_KEYS)
  }
  const missing = []
  if (columns.name < 0) missing.push('课程名称')
  if (columns.day < 0) missing.push('星期')
  if (columns.period < 0) missing.push('节次')
  if (columns.week < 0) missing.push('周次')
  if (missing.length) {
    throw new Error(`缺少必需的列：${missing.join('、')}。当前表头：${header.filter(Boolean).slice(0, 8).join(' / ')}`)
  }

  const entries = []
  const seen = new Set()
  let skipped = 0

  for (let index = headerIndex + 1; index < rows.length; index += 1) {
    const row = rows[index] || []
    const name = cell(row, columns.name)
    if (!name || SKIP_NAME.test(name)) { skipped += 1; continue }
    const day = parseDay(cell(row, columns.day))
    const periods = parseRanges(cell(row, columns.period))
    const weeks = parseWeeks(cell(row, columns.week))
    if (!day || !periods.length || !weeks.length) { skipped += 1; continue }

    const teacher = cell(row, columns.teacher)
    const location = cell(row, columns.location)

    periods.forEach(([periodStart, periodEnd]) => {
      weeks.forEach(([weekStart, weekEnd]) => {
        const key = `${name}|${day}|${periodStart}|${periodEnd}|${weekStart}|${weekEnd}|${location}`
        if (seen.has(key)) return
        seen.add(key)
        entries.push({
          id: `xls-${day}-${periodStart}-${weekStart}-${entries.length}`,
          name,
          teacher,
          location,
          day,
          weekStart,
          weekEnd,
          periodStart,
          periodEnd
        })
      })
    })
  }

  if (!entries.length) return null

  const { academicYear, semester } = detectTerm(rows)
  return {
    source: 'xls',
    academicYear,
    semester,
    termStartDate: '',
    maxWeek: Math.max(...entries.map((entry) => entry.weekEnd)),
    maxPeriod: Math.max(...entries.map((entry) => entry.periodEnd)),
    entries,
    skipped
  }
}

// ───────────────────────── 入口 ─────────────────────────

export async function parseScheduleFile(file) {
  const raw = new Uint8Array(await file.arrayBuffer())
  const sniff = new TextDecoder('latin1').decode(raw.slice(0, 1024)).toLowerCase()
  const looksHtml = /<!doctype\s+html|<html[\s>]|<table[\s>]/.test(sniff)

  // ① 教务系统「伪 xls」：实际是 HTML 表格
  if (looksHtml) {
    const html = decodeHtmlBuffer(raw)
    const structured = parseHtmlTimetable(html)
    if (structured) return structured

    // HTML 但没有 k{列}{行} 标记 → 让 SheetJS 当表格读，再按列表式尝试
    try {
      const workbook = XLSX.read(html, { type: 'string', cellDates: true })
      for (const name of workbook.SheetNames) {
        const rows = XLSX.utils.sheet_to_json(workbook.Sheets[name], { header: 1, blankrows: false, defval: '' })
        const result = parseListTable(rows)
        if (result) return result
      }
    } catch (error) { /* 落到统一报错 */ }

    throw new Error('这是教务导出的「网页格式表格」，但没找到可识别的课表结构。请把文件用 Excel 打开后另存为 .xlsx 再试')
  }

  // ② 标准 Excel 文件
  let workbook
  try {
    workbook = XLSX.read(raw, { type: 'array', cellDates: true })
  } catch (error) {
    throw new Error('文件无法读取，请确认是 Excel 文件且未加密')
  }
  if (!workbook.SheetNames.length) throw new Error('Excel 里没有工作表')

  let lastError = null
  for (const name of workbook.SheetNames) {
    const rows = XLSX.utils.sheet_to_json(workbook.Sheets[name], { header: 1, blankrows: false, defval: '' })
    try {
      const result = parseListTable(rows)
      if (result) return result
    } catch (error) {
      lastError = error
    }
  }

  if (lastError) throw lastError
  throw new Error('没能识别到课表表头。请确认表格是「列表式」：每行一条安排，并包含课程名称、星期、节次、周次这几列')
}

export default { parseScheduleFile }
