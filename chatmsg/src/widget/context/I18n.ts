import { useLanguage, languageToI18n } from "../../runtime/i18n/LanguageContext"
import type { I18nLike } from "../../shared/types/i18n"

/** Widget 层 UI 文案 i18n（自动从 LanguageContext 或 SessionDataContext 获取翻译） */
export function useI18n(): I18nLike {
  return languageToI18n(useLanguage())
}