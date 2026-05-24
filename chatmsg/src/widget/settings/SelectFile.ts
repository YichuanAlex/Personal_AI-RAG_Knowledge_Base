import { defineComponent, h } from "vue"

export const DialogSelectFile = defineComponent({
  name: "DialogSelectFile",
  props: {
    onOpenFile: { type: Function, default: undefined },
  },
  setup(props) {
    return () => h("div", { class: "p-2 text-xs text-text-weak" }, "Select file (stub)")
  },
})
