import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { uploadKnowledge, uploadKnowledgeFile } from '@/api/knowledgeApi'
import { useWorkspaceStore } from '@/stores/workspace'

export function useKnowledgeUpload(onSuccess: () => void) {
  const workspaceStore = useWorkspaceStore()
  const uploading = ref(false)
  const title = ref('')
  const collection = ref('default')
  const content = ref('')
  const selectedFile = ref<File | null>(null)
  const result = ref<{ docId: string; chunks: number; embedded: number; format?: string; parsedChars?: number; status?: string; failures?: string[] } | null>(null)

  function resolveDirectory(): string | null {
    return workspaceStore.activeWorkspace || null
  }

  /** 文件上传通路（multipart）。 */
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
    try {
      const r = await uploadKnowledgeFile(dir, selectedFile.value, title.value || undefined, collection.value || 'default')
      result.value = r
      if (r.status === 'failed') {
        ElMessage.error('解析失败: ' + (r.failures?.join('; ') || '未知错误'))
      } else if (r.status === 'partial') {
        ElMessage.warning(`部分成功: 生成 ${r.chunks} chunks, embedding ${r.embedded}/${r.chunks} (${r.parsedChars} chars)`)
      } else {
        ElMessage.success(`摄入成功: ${r.chunks} chunks, ${r.embedded} embedded, ${r.parsedChars} chars`)
      }
      reset()
      onSuccess()
    } catch (e: any) {
      ElMessage.error('上传失败: ' + (e.message || '未知错误'))
    } finally {
      uploading.value = false
    }
  }

  /** 文本内容上传通路。 */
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
    try {
      const r = await uploadKnowledge({
        directory: dir,
        title: title.value || undefined,
        content: content.value,
        collection: collection.value || 'default',
      })
      result.value = r
      if (r.status === 'failed') {
        ElMessage.error('摄入失败: ' + (r.failures?.join('; ') || '未知错误'))
      } else {
        ElMessage.success(`摄入成功: ${r.chunks} chunks, ${r.embedded} embedded`)
      }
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
  }

  return { uploading, title, collection, content, selectedFile, result, submit, submitFile, reset }
}
