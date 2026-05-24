import { inject, provide, ref, type InjectionKey, type Ref } from "vue"

type ThemeMode = "light" | "dark"
type ThemeVariant = "gray" | "blue"

const themeKey: InjectionKey<Ref<ThemeMode>> = Symbol("theme")
const variantKey: InjectionKey<Ref<ThemeVariant>> = Symbol("themeVariant")

const defaultTheme: Ref<ThemeMode> = ref("light")
const defaultVariant: Ref<ThemeVariant> = ref("blue")

export function useTheme(): { theme: Ref<ThemeMode>; variant: Ref<ThemeVariant> } {
  return {
    theme: inject(themeKey, defaultTheme),
    variant: inject(variantKey, defaultVariant),
  }
}

export function provideTheme(theme: Ref<ThemeMode>, variant?: Ref<ThemeVariant>): void {
  provide(themeKey, theme)
  provide(variantKey, variant ?? defaultVariant)
}
