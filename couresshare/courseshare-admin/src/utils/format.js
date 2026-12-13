// 展示用的格式化工具。用户端数据统一用 ISO 时间字符串，页面上要转成人看的格式。

export function formatDateTime(iso) {
  if (!iso) return '—'
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return String(iso)
  const p = (n) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())} ${p(date.getHours())}:${p(date.getMinutes())}`
}

export function formatDate(iso) {
  if (!iso) return '—'
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return String(iso)
  const p = (n) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())}`
}

// 资料记录里 fileSize 已经是「1.2 MB」这样的文案（用户端 uploadValidation.formatFileSize 产物），
// 这里只在缺失时按字节数兜底。
export function formatFileSize(value, bytes) {
  if (value) return String(value)
  const size = Number(bytes)
  if (!Number.isFinite(size) || size <= 0) return '—'
  const round = (n) => Number(n.toFixed(1)).toString()
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${round(size / 1024)} KB`
  return `${round(size / (1024 * 1024))} MB`
}

// 「已处理 / 已驳回 / 待处理」等举报状态文案
export function reportStatusText(report) {
  if (!report) return ''
  if (report.status === 'resolved') return '已下架结案'
  if (report.status === 'dismissed') return '已驳回'
  return '待处理'
}

export function reportTargetTypeText(targetType) {
  return targetType === 'material' ? '资料' : String(targetType || '')
}
