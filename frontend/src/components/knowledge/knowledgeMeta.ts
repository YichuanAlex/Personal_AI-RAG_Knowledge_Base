import type { RetrieveMode } from '@/types/knowledge'

/** 检索模式选项 */
export const RETRIEVE_MODES: { value: RetrieveMode; label: string }[] = [
  { value: 'VECTOR_ONLY', label: '纯向量' },
  { value: 'HYBRID', label: '混合' },
  { value: 'HYBRID_RERANK', label: '混合+重排' },
]

/** 集合筛选默认值 */
export const ALL_COLLECTIONS = ''

/** Mock 标注横幅文案 */
export const MOCK_BANNER_TEXT =
  '接真实 BGE 后语义相关度大幅提升；当前 Mock 向量已验证链路通路 / 排序 / 阈值 / 降级逻辑正确。'

/** 格式化相对时间 */
export function formatRelativeTime(ms: number): string {
  if (!ms) return '-'
  const now = Date.now()
  const diff = now - ms
  if (diff < 60_000) return '刚刚'
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)}分钟前`
  if (diff < 86_400_000) return `${Math.floor(diff / 3_600_000)}小时前`
  if (diff < 604_800_000) return `${Math.floor(diff / 86_400_000)}天前`
  return new Date(ms).toLocaleDateString('zh-CN')
}

/** score 格式化 */
export function formatScore(score: number): string {
  return score.toFixed(4)
}
