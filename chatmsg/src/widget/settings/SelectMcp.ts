import { defineComponent, h } from "vue"

export const DialogSelectMcp = defineComponent({
  name: "DialogSelectMcp",
  setup() {
    return () => h("div", { class: "p-2 text-xs" }, "Select MCP (stub)")
  },
})
