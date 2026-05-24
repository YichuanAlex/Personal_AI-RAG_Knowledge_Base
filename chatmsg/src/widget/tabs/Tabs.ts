import { defineComponent, h, type PropType } from "vue"

const Root = defineComponent({
  name: "TabsRoot",
  setup(_, { slots }) {
    return () => h("div", { class: "flex flex-col" }, slots.default?.())
  },
})

const List = defineComponent({
  name: "TabsList",
  setup(_, { slots }) {
    return () => h("div", { class: "flex border-b border-border-base" }, slots.default?.())
  },
})

const Trigger = defineComponent({
  name: "TabsTrigger",
  props: {
    value: { type: String, required: true },
    class: String,
    classes: { type: Object as PropType<{ button?: string } | undefined>, default: undefined },
  },
  setup(props, { slots, attrs }) {
    return () =>
      h(
        "button",
        {
          type: "button",
          class: [props.class, props.classes?.button].filter(Boolean).join(" "),
          ...attrs,
        },
        slots.default?.(),
      )
  },
})

export const Tabs = { Root, List, Trigger }
