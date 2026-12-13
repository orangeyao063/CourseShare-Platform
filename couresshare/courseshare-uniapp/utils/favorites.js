// 收藏（本地 H5 版）。后端暂未提供收藏接口，先落本机存储。
// 统一存「记录数组」{ targetType('course'|'material'), targetId, createdAt }，
// 保证发现页 / Mine / 课程详情 / 收藏页的收藏态一致；接上后端后可无缝替换为 favoritesApi。
const STORAGE_KEY = 'courseshare.favorites.v2'

function readAll() {
  try {
    const raw = uni.getStorageSync(STORAGE_KEY)
    const arr = typeof raw === 'string' ? JSON.parse(raw) : raw
    return Array.isArray(arr) ? arr : []
  } catch (e) {
    return []
  }
}
function writeAll(list) {
  try {
    uni.setStorageSync(STORAGE_KEY, JSON.stringify(list))
  } catch (e) {
    console.warn('[favorites] 写入失败', e)
  }
}

export function isFavorite(targetId, targetType = 'course') {
  if (!targetId) return false
  const id = String(targetId)
  return readAll().some((r) => r.targetType === targetType && String(r.targetId) === id)
}

export function listFavorites() {
  return readAll().slice()
}

export function listFavoriteIds(targetType) {
  return readAll()
    .filter((r) => !targetType || r.targetType === targetType)
    .map((r) => String(r.targetId))
}

export function toggleFavorite(targetId, targetType = 'course') {
  if (!targetId) return { ok: false, code: 'none' }
  const id = String(targetId)
  const all = readAll()
  const idx = all.findIndex((r) => r.targetType === targetType && String(r.targetId) === id)
  let code = 'added'
  if (idx >= 0) {
    all.splice(idx, 1)
    code = 'removed'
  } else {
    all.push({ targetType, targetId: id, createdAt: new Date().toISOString() })
  }
  writeAll(all)
  return { ok: true, code, record: { targetType, targetId: id } }
}
