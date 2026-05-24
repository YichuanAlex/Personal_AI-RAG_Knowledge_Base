import { defineComponent, h, inject, provide, type InjectionKey } from "vue"

const key: InjectionKey<ReturnType<typeof defineStub>> = Symbol("DiffComponent")

function defineStub() {
  return defineComponent({
    name: "StubDiff",
    props: {
      preloadedDiff: Object,
      diffStyle: String,
      onRendered: Function,
      enableLineSelection: Boolean,
      onLineSelected: Function,
      onLineSelectionEnd: Function,
      selectedLines: Object,
      commentedLines: Array,
      before: Object,
      after: Object,
    },
    setup(props) {
      return () => h("div", { class: "text-sm text-text-weak p-2", "data-diff-stub": String(props.diffStyle) }, "diff")
    },
  })
}

export const DiffComponent = {
  provide(value: ReturnType<typeof defineStub>) {
    provide(key, value)
  },
  use() {
    return inject(key, defineStub())
  },
}
