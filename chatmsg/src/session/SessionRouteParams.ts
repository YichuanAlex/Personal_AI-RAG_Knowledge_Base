import { inject, type InjectionKey } from "vue"

export interface SessionRouteParams {
  dir?: string
  id?: string
}

export const SessionRouteParamsKey: InjectionKey<SessionRouteParams> = Symbol("SessionRouteParams")

export function useSessionRouteParams(): SessionRouteParams {
  return inject(SessionRouteParamsKey, {})
}
