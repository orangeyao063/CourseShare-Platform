// Agent 工具执行步骤：解析 SSE block 事件，按 toolCallId 合并成一份步骤列表。
//
// 为什么单独成文件：这段逻辑要能脱离页面单测（running → done 的覆盖、失败态、耗时格式），
// 放在 chat.vue 里既测不了，也会继续把那个大文件撑大。

export type ToolStepStatus = 'running' | 'done' | 'failed' | 'denied' | 'interrupted' | string

export interface ToolStep {
  id: string
  label: string
  status: ToolStepStatus
  durationMs: number
}

/** 消息对象只需要有可选的 steps，chat.vue 的消息结构天然满足 */
export interface ToolStepHost {
  steps?: ToolStep[]
}

/** SSE block 事件的工具载荷（只声明用到的字段） */
export interface ToolProgressData {
  kind?: string
  toolCallId?: string
  name?: string
  displayName?: string
  status?: string
  durationMs?: number
  callIndex?: number
}

/**
 * 把一条工具状态合并进消息对象的 steps。
 * 同一 toolCallId 会先来 running、再来 done/failed，按 id 覆盖而不是追加。
 */
export function applyToolProgress(
  msg: ToolStepHost | null | undefined,
  data: ToolProgressData | null | undefined
): void {
  if (!msg || !data || data.kind !== 'tool') return
  const id = data.toolCallId || `${data.name || 'tool'}-${data.callIndex || 0}`
  if (!msg.steps) msg.steps = []
  const existing = msg.steps.find((item) => item.id === id)
  const next: ToolStep = {
    id,
    label: data.displayName || data.name || '工具',
    status: data.status || 'running',
    durationMs: data.durationMs || 0
  }
  if (existing) Object.assign(existing, next)
  else msg.steps.push(next)
}

/**
 * 流结束/中断时收尾：把还在 running 的步骤标成终态，
 * 否则历史消息里会留下永远转圈的圆点。
 */
export function settleRunningSteps(
  msg: ToolStepHost | null | undefined,
  status: ToolStepStatus = 'interrupted'
): void {
  if (!msg || !Array.isArray(msg.steps)) return
  msg.steps.forEach((step) => {
    if (step.status === 'running') step.status = status
  })
}

/** 状态 → 圆点样式类 */
export function stepStatusClass(status?: string): string {
  if (status === 'done') return 'is-done'
  if (status === 'failed' || status === 'denied' || status === 'interrupted') return 'is-failed'
  return 'is-running'
}

/** 耗时格式化：<1s 用 ms，否则保留一位小数秒；0 不显示 */
export function formatStepMs(ms?: number | string | null): string {
  const value = Number(ms) || 0
  if (value <= 0) return ''
  return value < 1000 ? `${value}ms` : `${(value / 1000).toFixed(1)}s`
}
