import { onUnmounted, ref, watch, type Ref } from "vue"

const DEFAULT_MS = 100

/**
 * 对频繁更新的字符串做节流，减少 Markdown 等重渲染（与 PartText.TEXT_RENDER_THROTTLE_MS 语义一致）
 */
export function useThrottledString(getValue: () => string, intervalMs: number = DEFAULT_MS): Ref<string> {
  const throttled = ref(getValue())
  let timeout: ReturnType<typeof setTimeout> | undefined
  let last = 0

  const stop = watch(
    () => getValue(),
    (next) => {
      const now = Date.now()
      const remaining = intervalMs - (now - last)
      if (remaining <= 0) {
        if (timeout) {
          clearTimeout(timeout)
          timeout = undefined
        }
        last = now
        throttled.value = next
        return
      }
      if (timeout) clearTimeout(timeout)
      timeout = setTimeout(() => {
        last = Date.now()
        throttled.value = next
        timeout = undefined
      }, remaining)
    },
    { flush: "sync" },
  )

  onUnmounted(() => {
    if (timeout) clearTimeout(timeout)
    stop()
  })

  return throttled
}
