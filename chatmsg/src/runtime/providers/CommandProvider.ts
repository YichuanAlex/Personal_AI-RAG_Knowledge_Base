import { inject, provide, type InjectionKey } from "vue"

export type CommandOption = { id: string; title?: string; run?: () => void }

export interface CommandShape {
  register: (opts: CommandOption) => void
}

const key: InjectionKey<CommandShape> = Symbol("CommandProvider")

export function useCommand(): CommandShape {
  return inject(key, { register: () => {} })
}

export function provideCommand(v: CommandShape): void {
  provide(key, v)
}
