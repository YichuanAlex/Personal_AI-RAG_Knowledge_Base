import { defineComponent, h, inject, provide, type InjectionKey, type VNodeChild } from "vue"
import Icon from "../icon/Icon.vue"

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
      description: { type: String, default: "" },
      fit: { type: Boolean, default: false },
      noScroll: { type: Boolean, default: false },
      showClose: { type: Boolean, default: true },
      containerStyle: { type: Object, default: () => ({}) },
    },
    setup(props, { slots }) {
      const dialogApi = useDialog()
      return () => {
        const children: VNodeChild[] = []

        const hasHeader = props.title || props.description || props.showClose
        if (hasHeader) {
          children.push(
            h("div", { class: "compat-dialog__header" }, [
              h("div", { class: "compat-dialog__header-text" }, [
                props.title ? h("h2", { class: "compat-dialog__title" }, props.title) : null,
                props.description ? h("p", { class: "compat-dialog__description" }, props.description) : null,
              ]),
              props.showClose
                ? h(
                    "button",
                    {
                      type: "button",
                      class: "compat-dialog__close",
                      "aria-label": "关闭",
                      onClick: () => dialogApi.close(),
                    },
                    [h(Icon, { name: "close-small", size: "small" })],
                  )
                : null,
            ]),
          )
        }

        if (slots.default) {
          children.push(
            h(
              "div",
              {
                class: [
                  "compat-dialog__body",
                  props.noScroll ? "compat-dialog__body--no-scroll" : undefined,
                ],
              },
              slots.default(),
            ),
          )
        }

        if (slots.footer) {
          children.push(h("div", { class: "compat-dialog__footer" }, slots.footer()))
        }

        return h(
          "div",
          {
            "data-component": "compat-dialog",
            class: [
              props.fit ? "compat-dialog--fit" : undefined,
              props.noScroll ? "compat-dialog--no-scroll" : undefined,
            ],
            style: props.containerStyle as Record<string, string>,
            role: "dialog",
            "aria-modal": "true",
            "aria-labelledby": props.title ? "compat-dialog-title" : undefined,
          },
          children,
        )
      }
    },
  }),
}
