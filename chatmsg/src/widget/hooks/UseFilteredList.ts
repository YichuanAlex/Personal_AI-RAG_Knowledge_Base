import { computed, type Ref } from "vue"

/** 过滤列表占位 */
export function UseFilteredList<T>(input: { list: () => T[]; filter: (item: T, q: string) => boolean; query: Ref<string> }) {
  const filtered = computed(() => {
    const q = input.query.value.trim().toLowerCase()
    if (!q) return input.list()
    return input.list().filter((item) => input.filter(item, q))
  })
  return { filtered }
}
