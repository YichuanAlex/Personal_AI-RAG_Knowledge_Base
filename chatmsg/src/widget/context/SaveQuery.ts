import { inject, provide, type InjectionKey } from "vue"
import type { Component } from "vue"
import SaveQueryProviderVue from "./SaveQueryProvider.vue"

export type SaveQueryContextValue = { onSaveAsQuery: (messageID: string) => void }

export const saveQueryKey: InjectionKey<SaveQueryContextValue> = Symbol("SaveQuery")

export const SaveQueryProvider: Component = SaveQueryProviderVue

export function useSaveQuery(): SaveQueryContextValue {
  return inject(saveQueryKey, { onSaveAsQuery: () => {} })
}
