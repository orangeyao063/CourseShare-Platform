// 下载记录：网页版后端不提供「我的下载」接口，故在本地记录用户打开过的资料，
// 供「学习记录 - 我的下载」展示（与小程序 mock 库行为对齐）。
const STORAGE_KEY = 'courseshare.downloads.v1'

export function recordDownload({ materialId, materialTitle, courseName, fileType }) {
  try {
    const list = listDownloads()
    list.unshift({
      materialId,
      materialTitle: materialTitle || '未命名资料',
      courseName: courseName || '',
      fileType: String(fileType || 'file').toUpperCase(),
      createdAt: new Date().toISOString()
    })
    // 同一资料只保留最新一条
    const seen = new Set()
    const deduped = []
    for (const d of list) {
      if (seen.has(d.materialId)) continue
      seen.add(d.materialId)
      deduped.push(d)
    }
    uni.setStorageSync(STORAGE_KEY, deduped)
  } catch (e) {}
}

export function listDownloads() {
  try {
    const raw = uni.getStorageSync(STORAGE_KEY)
    const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw
    return Array.isArray(parsed) ? parsed : []
  } catch (e) {
    return []
  }
}
