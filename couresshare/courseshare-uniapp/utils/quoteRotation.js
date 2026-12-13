// 首页语录轮换（H5 简化版）：后端 /quotes/rotation 仅返回语录列表，
// 没有小程序那套 interval/anchor 信封，这里固定 15s 间隔按本地时间轮换。
const INTERVAL_MS = 15000

function normalizeQuote(q) {
  if (!q || typeof q !== 'object') return null
  const text = typeof q.text === 'string' ? q.text.trim() : ''
  if (!text) return null
  return {
    _id: q.id != null ? String(q.id) : '',
    text,
    attribution: typeof q.attribution === 'string' ? q.attribution.trim() : ''
  }
}

export function normalizeQuotes(payload) {
  const raw = Array.isArray(payload) ? payload : (payload && Array.isArray(payload.quotes) ? payload.quotes : [])
  return raw.map(normalizeQuote).filter(Boolean)
}

function positiveModulo(value, divisor) {
  return ((value % divisor) + divisor) % divisor
}

export function quoteIndexAt(quotes, nowMs) {
  if (!quotes || quotes.length === 0) return -1
  if (quotes.length === 1) return 0
  const elapsed = Math.floor(nowMs / INTERVAL_MS)
  return positiveModulo(elapsed, quotes.length)
}

export function quoteAt(quotes, nowMs) {
  const index = quoteIndexAt(quotes, nowMs)
  return index < 0 ? null : quotes[index]
}

export function millisecondsUntilNextQuote(quotes, nowMs) {
  if (!quotes || quotes.length < 2) return null
  const elapsedInInterval = positiveModulo(nowMs, INTERVAL_MS)
  return INTERVAL_MS - elapsedInInterval
}

export { INTERVAL_MS }
