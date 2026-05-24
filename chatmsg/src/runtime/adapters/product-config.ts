/** 产品层配置占位（bot 名、默认主题等） */
export const ProductConfig = {
  use(): () => { botName: string; defaultThemeId?: string } {
    return () => ({ botName: "Assistant" })
  },
}
