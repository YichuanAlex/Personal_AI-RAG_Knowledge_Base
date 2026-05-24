import PromptInputVue from "./PromptInput.vue"

export type PromptInputProps = InstanceType<typeof PromptInputVue> extends { $props: infer P } ? P : never

export class PromptInput {
  static View = PromptInputVue
}

export type {
  InlineTriggerSpec,
  InlineTriggerContext,
  InlinePaletteContext,
  PromptInputApi,
  InlinePopupSlotProps,
  InlineTriggerResult,
  InlineTriggerSubmitResult,
  InlineTriggerSubmitShortcutEcho,
} from "./inline-trigger.types"