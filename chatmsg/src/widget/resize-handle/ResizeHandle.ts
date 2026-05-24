import { defineComponent, h } from "vue"

export const ResizeHandle = {
  View: defineComponent({
    name: "CompatResizeHandle",
    props: {
      direction: { type: String, default: "horizontal" },
      size: { type: Number, default: 0 },
      min: { type: Number, default: 0 },
      max: { type: Number, default: 0 },
      onResize: { type: Function, default: undefined },
    },
    setup(props) {
      return () => h("div", { class: "w-1 cursor-col-resize bg-border-base shrink-0", "data-direction": props.direction })
    },
  }),
}
