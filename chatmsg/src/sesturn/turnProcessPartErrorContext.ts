import type { ComputedRef, InjectionKey, Ref } from "vue"

export type ProcessPartErrorMap = Record<string, string>

export type TurnProcessPartErrorContext = {
  partErrors: ComputedRef<ProcessPartErrorMap>
  registerPartError: (partId: string, message: string) => void
  unregisterPartError: (partId: string) => void
}

export const turnProcessPartErrorKey: InjectionKey<TurnProcessPartErrorContext> = Symbol(
  "turnProcessPartError",
)
