// H5 朗读回答与麦克风录音。录音交给课享后端转写。

export function isTtsSupported(): boolean {
  return typeof window !== 'undefined' && !!window.speechSynthesis && typeof SpeechSynthesisUtterance !== 'undefined'
}

export function isRecordingSupported(): boolean {
  return typeof navigator !== 'undefined' && typeof navigator.mediaDevices?.getUserMedia === 'function'
    && typeof MediaRecorder !== 'undefined'
}

// 朗读用的裸 LaTeX 判据：出现明确的数学命令就整行读作「公式」，
// 否则 \frac{1}{3} 被逐段剥掉后会留下 {3} 这种会被念出来的碎片。
const MATH_COMMAND = /\\(?:frac|dfrac|sqrt|times|div|cdot|sum|prod|int|lim|log|ln|sin|cos|tan|alpha|beta|gamma|delta|theta|lambda|mu|pi|rho|sigma|tau|phi|omega|left|right|text|mathrm|mathbf|overline|vec|leq|geq|neq|approx|infty|partial|nabla|binom|begin|end|quad|qquad|cdots|ldots)(?![a-zA-Z])/
// 盘符路径不按公式处理
const DRIVE_PATH = /^[A-Za-z]:[\\/]/

/**
 * 把 Markdown / LaTeX / 代码清理成适合朗读的纯文本。
 * <p>
 * 直接念原文会把 `**`、`\frac{1}{3}`、代码符号逐个念出来，听感极差；
 * 公式与代码块统一替换成「公式」「代码块」，保留可理解的正文。
 */
export function toSpeakableText(markdown: string | null | undefined): string {
  if (!markdown) return ''
  let text = String(markdown)
  // 代码块整体替换，行内代码只去反引号
  text = text.replace(/```[\s\S]*?```/g, '（代码块）')
  text = text.replace(/`([^`]+)`/g, '$1')
  // 数学公式：块级 / 行内定界符统一成「公式」
  text = text.replace(/\$\$[\s\S]*?\$\$/g, '（公式）')
  text = text.replace(/\\\[[\s\S]*?\\\]/g, '（公式）')
  text = text.replace(/\\\([\s\S]*?\\\)/g, '（公式）')
  text = text.replace(/\$[^$\n]+?\$/g, '（公式）')
  // 未加定界符的裸公式行：整行读作「公式」，不给花括号/反斜杠留下可念的碎片
  text = text
    .split('\n')
    .map((line) => {
      const trimmed = line.trim()
      if (!trimmed || DRIVE_PATH.test(trimmed) || !MATH_COMMAND.test(trimmed)) return line
      return '（公式）'
    })
    .join('\n')
  // 标题 / 引用 / 列表标记
  text = text.replace(/^\s{0,3}(#{1,6}|>|[-*+]|\d+[.)])\s+/gm, '')
  // 图片取 alt，链接取文字
  text = text.replace(/!\[([^\]]*)\]\([^)]*\)/g, '$1')
  text = text.replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
  // 强调 / 删除线
  text = text.replace(/[*_~]{1,3}([^*_~]+)[*_~]{1,3}/g, '$1')
  // HTML 标签与常见实体
  text = text.replace(/<[^>]+>/g, '')
  text = text.replace(/&nbsp;/g, ' ').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&')
  // 兜底：任何残留的 LaTeX 命令连同后续花括号组一起去掉，避免念出反斜杠
  text = text.replace(/\\[a-zA-Z]+(?:\{[^{}]*\})*/g, '')
  return text.replace(/[ \t]{2,}/g, ' ').replace(/\n{3,}/g, '\n\n').trim()
}

/** 选一个中文音色；拿不到就返回 null，由 utterance.lang 让浏览器自己挑 */
function pickChineseVoice(): SpeechSynthesisVoice | null {
  if (!isTtsSupported()) return null
  const voices = window.speechSynthesis.getVoices() || []
  return voices.find((voice) => /^zh([-_]|$)/i.test(voice.lang) || /chinese|中文|普通话/i.test(voice.name)) || null
}

export interface SpeakOptions {
  onEnd?: () => void
  onError?: (event: SpeechSynthesisErrorEvent) => void
}

/**
 * 朗读文本。会先停掉上一段（同一时刻只读一段）。
 *
 * @returns 是否成功发起；不支持或没有可读内容时返回 false
 */
export function speak(text: string, { onEnd, onError }: SpeakOptions = {}): boolean {
  if (!isTtsSupported()) return false
  const content = toSpeakableText(text)
  if (!content) return false
  stopSpeaking()
  const utterance = new SpeechSynthesisUtterance(content)
  utterance.lang = 'zh-CN'
  utterance.rate = 1.02
  utterance.pitch = 1
  const voice = pickChineseVoice()
  if (voice) utterance.voice = voice
  utterance.onend = () => {
    if (onEnd) onEnd()
  }
  utterance.onerror = (event) => {
    // 用户点「停止朗读」时浏览器会抛 canceled / interrupted，这不是失败，不弹提示
    if (event.error === 'canceled' || event.error === 'interrupted') return
    if (onError) onError(event)
  }
  window.speechSynthesis.speak(utterance)
  return true
}

export function stopSpeaking(): void {
  if (!isTtsSupported()) return
  try {
    window.speechSynthesis.cancel()
  } catch (e) {
    // 浏览器可能在页面隐藏后拒绝取消，忽略即可
  }
}

export interface VoiceRecording {
  audio: Promise<Blob>
  stop(): void
}

export async function startVoiceRecording(signal: AbortSignal): Promise<VoiceRecording> {
  const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
  const releaseMic = () => stream.getTracks().forEach((track) => track.stop())
  const cancelled = () => new DOMException('录音已取消', 'AbortError')
  if (signal.aborted) {
    releaseMic()
    throw cancelled()
  }
  let recorder: MediaRecorder
  try {
    const mimeType = ['audio/webm;codecs=opus', 'audio/mp4', 'audio/ogg;codecs=opus']
      .find((type) => MediaRecorder.isTypeSupported(type))
    recorder = new MediaRecorder(stream, { mimeType, audioBitsPerSecond: 64_000 })
  } catch (error) {
    releaseMic()
    throw error
  }
  const stop = () => {
    if (recorder.state !== 'inactive') recorder.stop()
  }
  const audio = new Promise<Blob>((resolve, reject) => {
    const chunks: Blob[] = []
    let timer: ReturnType<typeof setTimeout> | undefined
    const cleanup = () => {
      clearTimeout(timer)
      signal.removeEventListener('abort', abort)
      releaseMic()
    }
    const abort = () => {
      stop()
      cleanup()
      reject(cancelled())
    }
    signal.addEventListener('abort', abort, { once: true })
    recorder.ondataavailable = (event) => {
      if (event.data.size) chunks.push(event.data)
    }
    recorder.onerror = () => {
      cleanup()
      reject(new Error('麦克风录音失败，请重试'))
    }
    recorder.onstop = () => {
      cleanup()
      if (chunks.length) {
        resolve(new Blob(chunks, { type: recorder.mimeType || chunks[0].type }))
      } else {
        reject(new Error('没有录到声音，请再说一次'))
      }
    }
    try {
      recorder.start()
      timer = setTimeout(stop, 60_000)
    } catch (error) {
      cleanup()
      reject(error)
    }
  })
  return { audio, stop }
}
