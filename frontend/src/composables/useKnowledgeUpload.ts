import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  uploadKnowledgeAsync,
  uploadKnowledgeFileAsync,
  pollIngestStatus,
  type KnowledgeIngestJob,
} from '@/api/knowledgeApi'
import { useWorkspaceStore } from '@/stores/workspace'

export function useKnowledgeUpload(onSuccess: () => void) {
  const workspaceStore = useWorkspaceStore()
  const uploading = ref(false)
  const title = ref('')
  const collection = ref('default')
  const content = ref('')
  const selectedFile = ref<File | null>(null)
  const result = ref<{ docId: string; chunks: number; embedded: number; format?: string; parsedChars?: number; status?: string; failures?: string[] } | null>(null)

  // 进度状态(异步摄入)
  const progressPercent = ref(0)
  const progressStage = ref('')
  const progressCurrentPage = ref(0)
  const progressTotalPages = ref(0)

  function resolveDirectory(): string | null {
    return workspaceStore.activeWorkspace || null
  }

  function applyProgress(job: KnowledgeIngestJob) {
    progressPercent.value = job.percent
    progressStage.value = job.stage
    progressCurrentPage.value = job.currentPage
    progressTotalPages.value = job.totalPages
  }

  function finalize(job: KnowledgeIngestJob) {
    result.value = job.result || null
    if (job.status === 'failed') {
      ElMessage.error('解析失败: ' + (job.error || job.failures?.join('; ') || '未知错误'))
    } else if (job.status === 'partial') {
      const r = job.result
      ElMessage.warning(`部分成功: 生成 ${r?.chunks ?? 0} chunks, embedding ${r?.embedded ?? 0}/${r?.chunks ?? 0}`)
    } else {
      const r = job.result
      ElMessage.success(`摄入成功: ${r?.chunks ?? 0} chunks, ${r?.embedded ?? 0} embedded, ${r?.parsedChars ?? 0} chars`)
    }
  }

  /** 文件上传通路(multipart, 异步摄入 + 轮询进度)。 */
  async function submitFile() {
    const dir = resolveDirectory()
    if (!dir) {
      ElMessage.error('请先选择工作空间')
      return
    }
    if (!selectedFile.value) {
      ElMessage.error('请选择文件')
      return
    }
    uploading.value = true
    result.value = null
    progressPercent.value = 0
    progressStage.value = '上传中'
    try {
      const jobId = await uploadKnowledgeFileAsync(dir, selectedFile.value, title.value || undefined, collection.value || 'default')
      const job = await pollIngestStatus(jobId, applyProgress)
      finalize(job)
      reset()
      onSuccess()
    } catch (e: any) {
      ElMessage.error('上传失败: ' + (e.message || '未知错误'))
    } finally {
      uploading.value = false
    }
  }

  /** 文本内容上传通路(异步摄入 + 轮询进度)。 */
  async function submit() {
    const dir = resolveDirectory()
    if (!dir) {
      ElMessage.error('请先选择工作空间')
      return
    }
    if (!content.value.trim()) {
      ElMessage.error('请输入文档内容')
      return
    }
    uploading.value = true
    result.value = null
    progressPercent.value = 0
    progressStage.value = '提交中'
    try {
      const jobId = await uploadKnowledgeAsync({
        directory: dir,
        title: title.value || undefined,
        content: content.value,
        collection: collection.value || 'default',
      })
      const job = await pollIngestStatus(jobId, applyProgress)
      finalize(job)
      reset()
      onSuccess()
    } catch (e: any) {
      ElMessage.error('摄入失败: ' + (e.message || '未知错误'))
    } finally {
      uploading.value = false
    }
  }

  function reset() {
    title.value = ''
    collection.value = 'default'
    content.value = ''
    selectedFile.value = null
    result.value = null
    progressPercent.value = 0
    progressStage.value = ''
    progressCurrentPage.value = 0
    progressTotalPages.value = 0
  }

  return {
    uploading, title, collection, content, selectedFile, result,
    progressPercent, progressStage, progressCurrentPage, progressTotalPages,
    submit, submitFile, reset,
  }
}
