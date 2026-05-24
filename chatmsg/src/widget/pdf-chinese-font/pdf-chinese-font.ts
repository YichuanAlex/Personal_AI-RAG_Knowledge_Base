/** 中文字体注册占位（导出 PDF 时由宿主替换） */
export const CHINESE_FONT_NAME = "Helvetica"

export async function registerPdfChineseFont(_doc: unknown): Promise<boolean> {
  return false
}

export const registerChineseFont = registerPdfChineseFont
