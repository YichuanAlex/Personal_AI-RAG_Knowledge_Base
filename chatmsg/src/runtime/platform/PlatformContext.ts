import { inject, provide, type InjectionKey } from "vue"

export interface PlatformShape {
  platform: "web" | "desktop"
  storage?: (name?: string) => {
    getItem: (k: string) => Promise<string | null> | string | null
    setItem: (k: string, v: string) => Promise<void> | void
    removeItem: (k: string) => Promise<void> | void
  }
}

const platformKey: InjectionKey<PlatformShape> = Symbol("PlatformContext")

const fallback: PlatformShape = { platform: "web" }

export function usePlatform(): PlatformShape {
  return inject(platformKey, fallback)
}

export function providePlatform(p: PlatformShape): void {
  provide(platformKey, p)
}
