import { inject, provide, ref, type InjectionKey, type Ref } from "vue"

export interface SdkClient {
  session: {
    messages: (p: { sessionID: string; limit: number }) => Promise<{ data?: unknown }>
    get: (p: { sessionID: string }) => Promise<{ data?: unknown }>
    diff: (p: { sessionID: string }) => Promise<{ data?: unknown }>
    todo: (p: { sessionID: string }) => Promise<{ data?: unknown }>
    list: () => Promise<{ data?: unknown }>
    update: (p: unknown) => Promise<unknown>
    delete: (p: unknown) => Promise<unknown>
    create: () => Promise<{
      data?: { id: string; projectID: string; directory: string; title?: string }
    }>
  }
  permission: {
    respond: (p: unknown) => Promise<unknown>
  }
}

export interface SdkShape {
  directory: Ref<string>
  client: SdkClient
}

const sdkKey: InjectionKey<SdkShape> = Symbol("SdkContext")

const noopClient: SdkClient = {
  session: {
    messages: async () => ({ data: [] }),
    get: async () => ({ data: undefined }),
    diff: async () => ({ data: [] }),
    todo: async () => ({ data: [] }),
    list: async () => ({ data: [] }),
    update: async () => ({}),
    delete: async () => ({ data: {} }),
    create: async () => ({
      data: { id: "", projectID: "", directory: "", title: "" },
    }),
  },
  permission: { respond: async () => ({}) },
}

function createFallbackSdk(): SdkShape {
  return {
    directory: ref(""),
    client: noopClient,
  }
}

export function useSDK(): SdkShape {
  return inject(sdkKey, createFallbackSdk())
}

export function provideSDK(sdk: SdkShape): void {
  provide(sdkKey, sdk)
}
