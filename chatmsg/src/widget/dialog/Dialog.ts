import { defineComponent, h, inject, provide, ref, type InjectionKey } from "vue"

export type DialogApi = {
  active: boolean
  show: (render: () => unknown) => void
  close: () => void
}

const dialogKey: InjectionKey<DialogApi> = Symbol("dialog")

export function useDialog(): DialogApi {
  return inject(dialogKey, {
    active: false,
    show: () => {},
    close: () => {},
  })
}

export function provideDialog(api: DialogApi) {
  provide(dialogKey, api)
}

export const Dialog = {
  use: useDialog,
  View: defineComponent({
    name: "CompatDialog",
    props: {
      title: { type: String, default: "" },
      fit: { type: Boolean, default: false },
      containerStyle: { type: Object, default: () => ({}) },
    },
    setup(props, { slots }) {
      return () =>
        h(
          "div",
          {
            class: "compat-dialog p-4 border rounded-lg bg-white dark:bg-neutral-900 shadow",
            style: props.containerStyle as Record<string, string>,
          },
          [h("h2", { class: "text-sm font-medium mb-2" }, props.title), slots.default?.()],
        )
    },
  }),
}
