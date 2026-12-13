// 我的举报：后端 /reports 仅管理员可见，网页版不提供「我的举报」只读接口，
// 因此在本地缓存自己提交过的举报，保证「我的举报」页面可回看进度。
const STORAGE_KEY = 'courseshare.reports.v1'

function typeLabel(targetType) {
  if (targetType === 'material') return '资料'
  if (targetType === 'course') return '课程'
  if (targetType === 'reply' || targetType === 'comment') return '评论'
  return '内容'
}

export function recordReport({ targetType, targetId, targetLabel, reason }) {
  try {
    const list = listMyReports()
    list.unshift({
      id: `local-${Date.now()}`,
      targetType,
      targetId,
      targetLabel: targetLabel || '',
      targetTypeLabel: typeLabel(targetType),
      reason: reason || '',
      status: 'pending',
      statusTone: 'pending',
      statusLabel: '待处理',
      resultLabel: '',
      resolveNote: '',
      createdAt: new Date().toISOString(),
      resolvedAt: ''
    })
    uni.setStorageSync(STORAGE_KEY, list)
  } catch (e) {}
}

export function listMyReports() {
  try {
    const raw = uni.getStorageSync(STORAGE_KEY)
    const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw
    return Array.isArray(parsed) ? parsed : []
  } catch (e) {
    return []
  }
}
