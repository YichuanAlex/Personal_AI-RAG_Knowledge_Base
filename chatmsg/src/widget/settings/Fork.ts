import { defineComponent, h } from "vue"

export const DialogFork = defineComponent({
  name: "DialogFork",
  setup() {
    return () => h("div", { class: "p-2 text-xs" }, "Fork (stub)")
  },
})
