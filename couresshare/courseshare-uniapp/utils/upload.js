// 资料上传：文件校验 / 大小格式化 / 合并去重（移植自小程序 uploadValidation，
// 适配 H5 网页版）。H5 下会保留原始 File 对象（item.file），提交时真正上传到后端。
export const MAX_FILE_COUNT = 9
export const MAX_FILE_SIZE = 50 * 1024 * 1024
export const MATERIAL_CATEGORIES = ['课件', '作业', '试卷', '其他']

export const SUPPORTED_EXTENSIONS = new Set([
  'pdf', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx',
  'txt', 'md', 'rtf', 'csv', 'tsv', 'json', 'xml', 'html', 'htm', 'tex',
  'epub', 'mobi', 'azw3', 'key', 'pem', 'crt', 'cer',
  'jpg', 'jpeg', 'png', 'webp', 'gif', 'bmp', 'tiff', 'heic', 'svg',
  'zip', 'rar', '7z', 'tar', 'gz', 'tgz', 'bz2', 'z', 'xz',
  'mp3', 'wav', 'wma', 'm4a', 'aac', 'flac', 'ogg', 'amr', 'ape', 'wv',
  'mp4', 'mov', 'avi', 'mkv', 'flv', 'wmv', 'webm', 'm4v', '3gp',
  'py', 'js', 'ts', 'java', 'c', 'cpp', 'h', 'hpp', 'cs', 'go', 'rs',
  'php', 'rb', 'swift', 'kt', 'scala', 'sh', 'sql', 'ipynb',
  'yaml', 'yml', 'toml', 'ini', 'cfg', 'conf', 'log',
  'dwg', 'psd', 'ai', 'sketch', 'xmind', 'mm', 'drawio',
  'ttf', 'otf', 'woff', 'woff2', 'eot'
])

export function getExtension(name) {
  const match = String(name || '').trim().match(/\.([^.]+)$/)
  return match ? match[1].toLowerCase() : ''
}

// 能进 AI 知识库的扩展名 = 后端白名单 ∩ 解析器认领。
// gif/webp/bmp/zip 可以上传存档，但解析器不认领，只能提示「不进 AI 知识库」。
export const AI_INDEXABLE_EXTENSIONS = new Set([
  'pdf', 'doc', 'docx', 'ppt', 'pptx', 'xls', 'xlsx',
  'txt', 'md', 'markdown', 'csv', 'json', 'xml', 'rtf',
  'png', 'jpg', 'jpeg'
])

export function supportsAiIndex(name) {
  return AI_INDEXABLE_EXTENSIONS.has(getExtension(name))
}

export function formatFileSize(bytes) {
  const size = Number(bytes)
  if (!Number.isFinite(size) || size <= 0) return '0 B'
  if (size < 1024 * 1024) return `${formatSizeNumber(size / 1024)} KB`
  return `${formatSizeNumber(size / (1024 * 1024))} MB`
}
function formatSizeNumber(value) {
  return Number(value.toFixed(1)).toString()
}

export function createUploadItem(rawFile, createId) {
  const path = rawFile.path || rawFile.tempFilePath || ''
  const name = rawFile.name || path.split('/').pop() || '未命名资料'
  const size = Number(rawFile.size) || 0
  return {
    clientId: createId(),
    // H5：原生 File 对象，提交时用于 FormData 上传
    file: rawFile.file || null,
    path,
    originalName: name,
    size,
    formattedSize: formatFileSize(size),
    fileType: getExtension(name),
    title: String(name || '未命名资料').replace(/\.[^.]+$/, '').trim() || '未命名资料',
    category: '课件',
    intro: '',
    status: 'ready',
    progress: 0,
    errorMessage: ''
  }
}

function getFileKey(file) {
  const name = String(file.originalName || file.name || '').trim().toLowerCase()
  return `${name}:${Number(file.size) || 0}`
}

export function mergeSelectedFiles(existingItems, rawFiles, createId) {
  const accepted = []
  const rejected = []
  const existingKeys = new Set((existingItems || []).map(getFileKey))
  for (const rawFile of rawFiles || []) {
    const item = createUploadItem(rawFile, createId)
    const key = getFileKey(item)
    if (!SUPPORTED_EXTENSIONS.has(item.fileType)) {
      rejected.push({ file: rawFile, reason: 'unsupported' })
    } else if (!(item.size > 0)) {
      rejected.push({ file: rawFile, reason: 'empty' })
    } else if (item.size > MAX_FILE_SIZE) {
      rejected.push({ file: rawFile, reason: 'oversize' })
    } else if (existingKeys.has(key)) {
      rejected.push({ file: rawFile, reason: 'duplicate' })
    } else if ((existingItems || []).length + accepted.length >= MAX_FILE_COUNT) {
      rejected.push({ file: rawFile, reason: 'overflow' })
    } else {
      accepted.push(item)
      existingKeys.add(key)
    }
  }
  return { accepted, rejected }
}

export function validateUploadItem(item) {
  const title = String(item.title || '').trim()
  if (!title || title.length > 50) {
    return { valid: false, field: 'title', message: '标题不能为空且不能超过50个字符' }
  }
  if (!MATERIAL_CATEGORIES.includes(String(item.category || '').trim())) {
    return { valid: false, field: 'category', message: '请选择有效的资料分类' }
  }
  if (String(item.intro || '').trim().length > 200) {
    return { valid: false, field: 'intro', message: '简介不能超过200个字符' }
  }
  return { valid: true, field: '', message: '' }
}
