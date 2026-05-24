import { inject, provide, ref, type InjectionKey, type Ref } from "vue"

export interface LocalShape {
  agent: { current: () => { name?: string } | undefined; set: (v: unknown) => void; move: (n: number) => void }
  model: {
    current: () => { id?: string; provider?: { id: string } } | undefined
    set: (v: unknown) => void
    variant: () => unknown
  }
}

const key: InjectionKey<LocalShape> = Symbol("LocalProvider")

export function useLocal(): LocalShape {
  return inject(key, {
    agent: {
      current: () => ({ name: "" }),
      set: () => {},
      move: () => {},
    },
    model: {
      current: () => ({ id: "", provider: { id: "" } }),
      set: () => {},
      variant: () => undefined,
    },
  })
}

export function provideLocal(v: LocalShape): void {
  provide(key, v)
}
