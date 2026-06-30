import { computed, onUnmounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { triggerAutomation } from '@/api/automationApi'

export const AUTOMATION_TRIGGER_COOLDOWN_MS = 30_000

export function useAutomationTrigger() {
  const triggering = ref(false)
  const cooldownUntil = ref(0)
  const tick = ref(0)
  let timer: ReturnType<typeof setInterval> | null = null

  const cooldownRemaining = computed(() => {
    void tick.value
    return Math.max(0, cooldownUntil.value - Date.now())
  })

  const disabled = computed(() => triggering.value || cooldownRemaining.value > 0)

  const buttonLabel = computed(() => {
    const remainSec = Math.ceil(cooldownRemaining.value / 1000)
    if (remainSec > 0) return `执行 (${remainSec}s)`
    return '执行'
  })

  function startCooldown() {
    cooldownUntil.value = Date.now() + AUTOMATION_TRIGGER_COOLDOWN_MS
    if (timer) clearInterval(timer)
    timer = setInterval(() => {
      tick.value++
      if (cooldownRemaining.value <= 0 && timer) {
        clearInterval(timer)
        timer = null
      }
    }, 1000)
  }

  onUnmounted(() => {
    if (timer) clearInterval(timer)
  })

  async function trigger(jobKey: string, directory: string, onSuccess?: () => void) {
    if (disabled.value || !jobKey || !directory) return
    triggering.value = true
    try {
      const todoId = await triggerAutomation(jobKey, directory)
      startCooldown()
      ElMessage.success(
        `已提交测试运行（任务 ${todoId}），后台将立即执行一次，${AUTOMATION_TRIGGER_COOLDOWN_MS / 1000} 秒内不可重复触发`,
      )
      onSuccess?.()
    } catch (e) {
      ElMessage.error(e instanceof Error ? e.message : '触发失败')
    } finally {
      triggering.value = false
    }
  }

  return { disabled, buttonLabel, trigger }
}
