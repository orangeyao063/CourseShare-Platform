// 应用级错误：与用户端 services/appError.js 同形（code / message / retryable）。
// 页面只负责展示 message，错误码用于分支判断。

export function createAppError(code, message, extra = {}) {
  const error = new Error(String(message || '操作失败'))
  error.name = 'AppError'
  error.code = String(code || 'UNKNOWN')
  error.retryable = Boolean(extra.retryable)
  if (extra.detail !== undefined) error.detail = extra.detail
  return error
}

export function isAppError(value) {
  return Boolean(value) && value.name === 'AppError'
}

// 把任意异常归一成 AppError，非 AppError 一律套用 fallback 文案。
export function toAppError(error, fallback = {}) {
  if (isAppError(error)) return error
  return createAppError(
    fallback.code || 'UNKNOWN',
    fallback.message || (error && error.message) || '操作失败',
    { retryable: Boolean(fallback.retryable), detail: error }
  )
}
