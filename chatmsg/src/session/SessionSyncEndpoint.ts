import { inject, provide, toValue, type InjectionKey, type MaybeRefOrGetter } from "vue"

export const sessionSyncEndpointKey: InjectionKey<() => string> = Symbol("SessionSyncEndpoint")

export class SessionSyncEndpoint {
  static provideGetter(getSessionHeaderBase: MaybeRefOrGetter<string>): void {
    provide(sessionSyncEndpointKey, () => toValue(getSessionHeaderBase))
  }

  static use(): () => string {
    return inject(sessionSyncEndpointKey, () => "")
  }
}
