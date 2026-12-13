// AI 学习助手接口层。
//
// 与普通接口的区别：这是 SSE 流式响应，uni.request 拿不到增量，所以 H5 下直接用 fetch + ReadableStream。
// 其他平台没有流式能力（小程序/App 的 webview 环境限制），降级为"一次性返回"，功能不受影响只是没有逐字效果。
import request, { getToken } from './request'

const BASE_URL: string = (import.meta.env.VITE_API_BASE as string | undefined) || '/api'

export interface BailianModelConfig {
  configured: boolean
  apiKeyMasked?: string
}

export function getBailianModelConfig(): Promise<BailianModelConfig> {
  return request<BailianModelConfig>({ url: '/ai/model-config' })
}

export function saveBailianModelConfig(apiKey: string): Promise<BailianModelConfig> {
  return request<BailianModelConfig>({ url: '/ai/model-config', method: 'PUT', data: { apiKey } })
}

export function removeBailianModelConfig(): Promise<BailianModelConfig> {
  return request<BailianModelConfig>({ url: '/ai/model-config', method: 'DELETE' })
}

export interface StreamFrame {
  event: string
  data: any
}

export type StreamFrameHandler = (frame: StreamFrame) => void

export interface StreamChatOptions {
  question: string
  courseId?: string
  conversationId?: string
  onFrame: StreamFrameHandler
  signal?: AbortSignal
}

export interface StreamVisionChatOptions {
  image: File | Blob
  question: string
  courseId?: string
  onFrame: StreamFrameHandler
  signal?: AbortSignal
}

export interface GenerateExercisesOptions {
  topic: string
  count?: number
  types?: string[]
  courseId?: string
}

export interface AttemptItem {
  exerciseId: string
  pickedIndex?: number
  pickedIndexes?: number[]
}

export interface AttemptPayload {
  setId: string
  submissionId: string
  items: AttemptItem[]
}

export interface WrongAttemptsOptions {
  courseId?: string
  wrongOnly?: boolean
  limit?: number
}

/**
 * 解析一帧 SSE（event: xxx \n data: {...}）。
 * 后端会发 meta / message / block / error / finish 等，解析失败直接跳过，不让一帧坏数据打断整条流。
 */
function parseFrame(raw: string): StreamFrame | null {
  let event = 'message'
  const dataLines: string[] = []
  raw.split('\n').forEach((line) => {
    if (line.startsWith('event:')) {
      event = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trim())
    }
  })
  if (!dataLines.length) return null
  try {
    return { event, data: JSON.parse(dataLines.join('\n')) }
  } catch (e) {
    return null
  }
}

/**
 * 流式提问。
 */
export function streamChat({
  question,
  courseId,
  conversationId,
  onFrame,
  signal
}: StreamChatOptions): Promise<void> {
  const params = new URLSearchParams({ question })
  if (courseId) params.set('courseId', courseId)
  if (conversationId) params.set('conversationId', conversationId)

  // #ifdef H5
  return streamByFetch(BASE_URL + '/ai/chat?' + params.toString(), onFrame, signal)
  // #endif

  // #ifndef H5
  return streamByRequest(BASE_URL + '/ai/chat?' + params.toString(), onFrame, signal)
  // #endif
}

// #ifdef H5
async function streamByFetch(
  url: string,
  onFrame: StreamFrameHandler,
  signal?: AbortSignal,
  init?: { method?: string; body?: BodyInit | null }
): Promise<void> {
  const res = await fetch(url, {
    method: init?.method || 'GET',
    headers: {
      Authorization: 'Bearer ' + getToken(),
      Accept: 'text/event-stream'
    },
    body: init?.body,
    signal
  })

  if (res.status === 401) {
    throw new Error('登录已过期，请重新登录')
  }
  // 后端在"还没开始写流"时返回的是 JSON 错误，不是 SSE
  const contentType = res.headers.get('content-type') || ''
  if (!contentType.includes('text/event-stream')) {
    let message = 'AI 服务暂时不可用'
    try {
      const body = await res.json()
      message = body.message || message
    } catch (e) {
      /* 保持默认提示 */
    }
    throw new Error(message)
  }

  if (!res.body) throw new Error('AI 服务暂时不可用')
  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    // stream: true 保证多字节中文被截断时不会解出乱码
    if (value) buffer = (buffer + decoder.decode(value, { stream: true })).replace(/\r\n/g, '\n')
    let sep = buffer.indexOf('\n\n')
    while (sep >= 0) {
      const frame = parseFrame(buffer.slice(0, sep))
      buffer = buffer.slice(sep + 2)
      if (frame) onFrame(frame)
      sep = buffer.indexOf('\n\n')
    }
  }
  // 收尾：最后一帧可能没有以空行结束
  if (buffer.trim()) {
    const frame = parseFrame(buffer)
    if (frame) onFrame(frame)
  }
}
// #endif

// #ifndef H5
function streamByRequest(url: string, onFrame: StreamFrameHandler, signal?: AbortSignal): Promise<void> {
  return new Promise<void>((resolve, reject) => {
    const cancelled = () => Object.assign(new Error('已停止'), { name: 'AbortError' })
    if (signal?.aborted) return reject(cancelled())
    const task = uni.request({
      url,
      method: 'GET',
      header: { Authorization: 'Bearer ' + getToken(), Accept: 'text/event-stream' },
      success: (res) => {
        if (res.statusCode === 401) return reject(new Error('登录已过期，请重新登录'))
        if (res.statusCode >= 400) {
          const body = res.data as { message?: string } | null
          return reject(new Error(body?.message || 'AI 服务暂时不可用'))
        }
        const text = typeof res.data === 'string' ? res.data : ''
        text.replace(/\r\n/g, '\n').split('\n\n').forEach((chunk) => {
          const frame = parseFrame(chunk)
          if (frame) onFrame(frame)
        })
        resolve()
      },
      fail: () => reject(signal?.aborted ? cancelled() : new Error('网络异常，请稍后重试')),
      complete: () => signal?.removeEventListener('abort', abort)
    })
    function abort() { task.abort() }
    signal?.addEventListener('abort', abort, { once: true })
  })
}
// #endif

/**
 * 拍照问课件：选一张图片 + 一句话，AI 结合图片与本课资料作答（SSE 流式）。
 */
export function streamVisionChat({
  image,
  question,
  courseId,
  onFrame,
  signal
}: StreamVisionChatOptions): Promise<void> {
  const form = new FormData()
  form.append('image', image)
  form.append('question', question)
  if (courseId) form.append('courseId', courseId)

  // #ifdef H5
  return streamByFetch(BASE_URL + '/ai/vision', onFrame, signal, { method: 'POST', body: form })
  // #endif

  // #ifndef H5
  return Promise.reject(new Error('拍照问课件暂只支持网页版'))
  // #endif
}

export async function transcribeAudio(audio: Blob, signal: AbortSignal): Promise<string> {
  const form = new FormData()
  const container = audio.type.split(';')[0].split('/')[1]
  form.append('audio', audio, 'question.' + (container || 'webm'))
  const response = await fetch(BASE_URL + '/ai/transcribe', {
    method: 'POST',
    headers: { Authorization: 'Bearer ' + getToken() },
    body: form,
    signal
  })
  if (response.status === 401) throw new Error('登录已过期，请重新登录')
  const result = await response.json().catch(() => null)
  if (!response.ok || result?.code !== 0 || typeof result.data?.text !== 'string') {
    throw new Error(result?.message || '语音识别失败，请重试')
  }
  return result.data.text
}

/**
 * 生成练习题（非流式，一次性拿到整卷）。
 */
export function generateExercises({
  topic,
  count = 5,
  types = ['single', 'judge'],
  courseId
}: GenerateExercisesOptions): Promise<unknown> {
  const data: { topic: string; count: number; types: string[]; courseId?: string } = {
    topic,
    count,
    types
  }
  // 带上课程：检索限定在本课资料，套卷也能回写 course_id（薄弱点按课程隔离要用）
  if (courseId) data.courseId = courseId
  return request({
    url: '/ai/exercises',
    method: 'POST',
    data,
    // 检索 + 生成 + 入库，实测 20~60 秒；默认 60s 会卡在边缘
    timeout: 180000
  })
}

/**
 * 下载题目文档（Markdown：题目页 + 答案页）。
 *
 * 用 fetch 而不是 uni.request：需要拿二进制和响应头里的文件名，
 * uni.request 在 H5 下会把 blob 转成字符串，中文会乱。
 */
export async function downloadExerciseDoc(setId: string, fallbackName?: string): Promise<string> {
  const res = await fetch(`${BASE_URL}/ai/exercises/${setId}/export`, {
    headers: { Authorization: 'Bearer ' + getToken() }
  })
  if (!res.ok) {
    let message = '下载失败'
    try {
      const body = await res.json()
      message = body.message || message
    } catch (e) {
      /* 二进制错误响应不解析 */
    }
    throw new Error(message)
  }

  const blob = await res.blob()
  let filename = fallbackName || '练习题.md'
  const disposition = res.headers.get('Content-Disposition') || ''
  const marker = "UTF-8''"
  const index = disposition.indexOf(marker)
  if (index >= 0) {
    try {
      filename = decodeURIComponent(disposition.slice(index + marker.length).replace(/"/g, '').trim())
    } catch (e) {
      /* 解析不出来就用兜底名 */
    }
  }

  if (typeof document === 'undefined') {
    throw new Error('当前环境不支持下载')
  }
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
  return filename
}

/**
 * 下载 AI 回答为 Word（.docx）：把 Markdown 发给课享后端，用 POI 生成。
 */
export async function downloadDocx(text: string, title?: string): Promise<string> {
  const res = await fetch(`${BASE_URL}/ai/docx`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer ' + getToken()
    },
    body: JSON.stringify({ title: title || '课享文档', markdown: text || '' })
  })
  if (!res.ok) {
    let message = 'Word 生成失败'
    try {
      const body = await res.json()
      message = body.message || message
    } catch (e) {
      /* 错误响应可能不是 JSON */
    }
    throw new Error(message)
  }

  const blob = await res.blob()
  let filename = (title || '课享文档') + '.docx'
  const disposition = res.headers.get('Content-Disposition') || ''
  const marker = "UTF-8''"
  const index = disposition.indexOf(marker)
  if (index >= 0) {
    try {
      filename = decodeURIComponent(disposition.slice(index + marker.length).replace(/"/g, '').trim())
    } catch (e) {
      /* 解析不出来就用兜底名 */
    }
  }

  if (typeof document === 'undefined') {
    throw new Error('当前环境不支持下载')
  }
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
  return filename
}

/* ---------------- 我的页 AI 个性化 ---------------- */

/** 长期记忆 + 学习足迹 */
export function getAiProfile(): Promise<unknown> {
  return request({ url: '/ai/profile' })
}

/** 忘掉单条记忆 */
export function forgetAiMemory(id: string): Promise<unknown> {
  return request({ url: '/ai/profile/memory/' + id, method: 'DELETE' })
}

/** 清空全部记忆 */
export function clearAiMemory(): Promise<unknown> {
  return request({ url: '/ai/profile/memory', method: 'DELETE' })
}

/* ---------------- 练习 / 答题卡 ---------------- */

/**
 * 拉取练习套卷详情（含题目与答案，供判分后回显）。
 */
export function getExerciseSet(setId: string): Promise<unknown> {
  return request({ url: '/ai/exercises/' + setId })
}

/**
 * 提交作答：只传每题所选下标，判分与薄弱点刷新都在服务端完成。
 */
export function submitExerciseAttempts(payload: AttemptPayload): Promise<unknown> {
  return request({ url: '/ai/exercises/attempt', method: 'POST', data: payload })
}

/**
 * 错题本：拉取作答记录（默认只看答错的）。
 */
export function getWrongAttempts({
  courseId,
  wrongOnly = true,
  limit = 50
}: WrongAttemptsOptions = {}): Promise<unknown> {
  let query = `wrongOnly=${wrongOnly ? 'true' : 'false'}&limit=${limit}`
  if (courseId) query += `&courseId=${encodeURIComponent(courseId)}`
  return request({ url: '/ai/exercises/attempts?' + query })
}
