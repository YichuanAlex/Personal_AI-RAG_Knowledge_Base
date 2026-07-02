import type { RetrieveMode } from '@/types/knowledge'

/** 检索模式选项 */
export const RETRIEVE_MODES: { value: RetrieveMode; label: string }[] = [
  { value: 'VECTOR_ONLY', label: '纯向量' },
  { value: 'HYBRID', label: '混合' },
  { value: 'HYBRID_RERANK', label: '混合+重排' },
]

/** 知识库筛选默认值 */
export const ALL_COLLECTIONS = ''

/* 当前使用演示向量模型，语义匹配效果有限。
   接入 BGE 等生产 Embedding 模型后可获得更好的召回质量。 */
export const MOCK_BANNER_TEXT =
  '当前使用演示向量模型，语义匹配效果有限。接入 BGE 等生产模型后可获得更好的召回质量。'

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
