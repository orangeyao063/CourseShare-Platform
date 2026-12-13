// 资料 AI 索引状态 → 展示文案。
// 课程详情页与「我的上传」共用，避免两处各写一份 switch 后逐渐走样。

export type IndexStatus = 'PENDING' | 'INDEXING' | 'SUCCESS' | 'FAILED' | 'SKIPPED'

/**
 * @param status PENDING / INDEXING / SUCCESS / FAILED / SKIPPED
 * @returns 中文文案；未知状态返回空串（调用方据此决定是否展示）
 */
export function indexStatusLabel(status: string | null | undefined): string {
  switch (String(status || '').toUpperCase()) {
    case 'PENDING':
    case 'INDEXING':
      return 'AI 索引中'
    case 'SUCCESS':
      return '已入库'
    case 'FAILED':
      return '索引失败'
    case 'SKIPPED':
      return '未入库'
    default:
      return ''
  }
}
