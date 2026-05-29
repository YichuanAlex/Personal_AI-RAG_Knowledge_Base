import { reactive, toRaw, watch } from "vue"
import { produce, type Draft } from "immer"
import { Encode } from "../agutils/Encode"
import { usePlatform } from "../../runtime/platform/PlatformContext"

type PersistTarget = { key: string; legacy?: string[] }

function readLocal(key: string): string | null {
  try {
    return localStorage.getItem(key)
  } catch {
    return null
  }
}

function writeLocal(key: string, value: string): void {
  try {
    localStorage.setItem(key, value)
  } catch {
    /* ignore */
  }
}

/**
 * 简化版持久化（浏览器 localStorage；桌面端未完整移植 legacy 路径）
 */
export class Persist {
  static scoped(dir: string, session: string | undefined, key: string, legacy?: string[]): PersistTarget {
    const enc = Encode.base64Encode(dir) ?? dir
    const sid = session ?? "__workspace__"
    return { key: `agentrt.chatmsg.${enc}.${sid}.${key}`, legacy }
  }

  static global(key: string, legacy?: string[]): PersistTarget {
    return { key: `agentrt.chatmsg.global.${key}`, legacy }
  }

  static attach<T extends object>(
    target: PersistTarget,
    initial: T,
  ): [T, (fn: (draft: Draft<T>) => void) => void, void, () => boolean] {
    void usePlatform
    const defaults = structuredClone(initial) as T
    let merged = defaults

    const tryParse = (raw: string | null) => {
      if (!raw) return
      try {
        const parsed = JSON.parse(raw) as Partial<T>
        merged = { ...defaults, ...parsed }
      } catch {
        /* ignore */
      }
    }

    tryParse(readLocal(target.key))
    if (!readLocal(target.key) && target.legacy?.length) {
      for (const legacyKey of target.legacy) {
        const legacyRaw = readLocal(legacyKey)
        if (legacyRaw) {
          tryParse(legacyRaw)
          writeLocal(target.key, JSON.stringify(merged))
          try {
            localStorage.removeItem(legacyKey)
          } catch {
            /* ignore */
          }
          break
        }
      }
    }

    const state = reactive(merged) as T

    const setState = (fn: (draft: Draft<T>) => void) => {
      const next = produce(toRaw(state) as T, fn)
      Object.assign(state, next)
      writeLocal(target.key, JSON.stringify(toRaw(state)))
    }

    watch(
      () => JSON.stringify(toRaw(state)),
      (v) => writeLocal(target.key, v),
    )

    return [state, setState, undefined, () => true]
  }
}
