import { inject, provide, type InjectionKey } from "vue"

const key: InjectionKey<{ component: unknown }> = Symbol("CodeComponent")

export const CodeComponent = {
  provide(v: { component: unknown }) {
    provide(key, v)
  },
  use() {
    return inject(key, { component: "pre" })
  },
}
