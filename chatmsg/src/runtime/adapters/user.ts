import { inject, provide, ref, type InjectionKey, type Ref } from "vue"

export interface UserShape {
  user: () => { id?: string } | undefined
}

const key: InjectionKey<UserShape> = Symbol("hostedUser")

export const User = {
  use(): UserShape {
    return inject(key, { user: () => ({ id: "anonymous" }) })
  },
  provide(v: UserShape): void {
    provide(key, v)
  },
}
