import { defineComponent, h } from "vue"

export const DialogSelectModel = defineComponent({
  name: "DialogSelectModel",
  setup() {
    return () => h("div", { class: "p-2 text-xs" }, "Select model (stub)")
  },
})

export const ModelSelectorPopover = DialogSelectModel
