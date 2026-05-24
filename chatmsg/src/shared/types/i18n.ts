export type UiI18nKey = string
export type UiI18nParams = Record<string, string | number | boolean | undefined>

/** i18n 接口抽象（Vue 版） */
export interface I18nLike {
  locale: string
  t: (key: UiI18nKey, params?: UiI18nParams) => string
}