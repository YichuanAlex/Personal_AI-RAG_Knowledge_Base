import { inject, provide, type InjectionKey } from "vue"
import type { I18nLike, UiI18nParams } from "../../shared/types/i18n"
import { ZhDictionary } from "./ZhDictionary"
import { SessionDataContext } from "../../session/SessionDataContext"

export interface LanguageShape {
  t: (key: string, params?: Record<string, string | number>) => string
  locale: () => string
}

const key: InjectionKey<LanguageShape> = Symbol("LanguageContext")

/**
 * 用 ZhDictionary 实现的内置翻译
 *
 * 优先级低于宿主注入的 LanguageContext / SessionDataContext.t，
 * 但在没有宿主注入时也能提供中文翻译（而非返回原始 key）
 */
const zhFallback: LanguageShape = {
  locale: () => "zh-CN",
  t: (key: string, params?: Record<string, string | number>) => {
    let value = ZhDictionary.dict[key]
    if (!value) return key
    if (params) {
      for (const [k, v] of Object.entries(params)) {
        if (v !== undefined) value = value.replace(`{{${k}}}`, String(v))
      }
    }
    return value
  },
}

/**
 * 尝试从 SessionDataContext 获取宿主注入的翻译函数
 * 宿主应用（ihsmdt 等）通过 Object.assign(ctxValue, { locale, t }) 注入
 */
function tryGetSessionI18n(): LanguageShape | undefined {
  try {
    const data = SessionDataContext.use() as any
    if (data && typeof data.t === "function") {
      return {
        locale: () => (typeof data.locale === "function" ? data.locale() : (data.locale as string) ?? "zh-CN"),
        t: (k: string, params?: Record<string, string | number>) => data.t(k, params),
      }
    }
  } catch {
    // SessionDataContext 未注入
  }
  return undefined
}

/**
 * 获取翻译 API
 *
 * 优先级：
 * 1. LanguageContext provide（宿主应用显式注入）
 * 2. SessionDataContext 中的 t 方法（宿主通过 Object.assign 注入）
 * 3. ZhDictionary 内置中文翻译
 */
export function useLanguage(): LanguageShape {
  const injected = inject(key, undefined)
  if (injected) return injected
  const sessionI18n = tryGetSessionI18n()
  if (sessionI18n) return sessionI18n
  return zhFallback
}

export function provideLanguage(v: LanguageShape): void {
  provide(key, v)
}

/** 将 LanguageShape 适配为 I18nLike（locale 函数→值，params 类型适配） */
export function languageToI18n(lang: LanguageShape): I18nLike {
  return {
    locale: lang.locale(),
    t: (key: string, params?: UiI18nParams) => {
      const p = params ? Object.fromEntries(Object.entries(params).filter(([, v]) => v !== undefined)) as Record<string, string | number> : undefined
      return lang.t(key, p)
    },
  }
}