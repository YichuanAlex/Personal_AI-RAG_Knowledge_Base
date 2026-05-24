// @ts-nocheck
import { saveAs } from "file-saver"
import {
  Document,
  Packer,
  Paragraph,
  TextRun,
  HeadingLevel,
  AlignmentType,
  type IParagraphOptions,
} from "docx"

/**
 * 会话导出工具
 *
 * 提供 Markdown 文本到 Docx / PDF / 本地文件的导出能力，
 * 供 SessionPageView 的操作回调使用。
 *
 * 核心功能：
 * - exportToDocx：Markdown → Word 文档下载
 * - exportToPdfFromText：Markdown → PDF 文件下载
 * - saveAsMarkdown：Markdown → .md 文件下载
 */

/** 将 Markdown 文本简单解析为 docx 段落列表 */
function markdownToParagraphs(markdown: string): IParagraphOptions[] {
  const lines = markdown.split("\n")
  const paragraphs: IParagraphOptions[] = []

  for (const line of lines) {
    const trimmed = line.trimEnd()

    if (trimmed.startsWith("### ")) {
      paragraphs.push({
        heading: HeadingLevel.HEADING_3,
        children: [new TextRun({ text: trimmed.slice(4), bold: true })],
      })
    } else if (trimmed.startsWith("## ")) {
      paragraphs.push({
        heading: HeadingLevel.HEADING_2,
        children: [new TextRun({ text: trimmed.slice(3), bold: true })],
      })
    } else if (trimmed.startsWith("# ")) {
      paragraphs.push({
        heading: HeadingLevel.HEADING_1,
        children: [new TextRun({ text: trimmed.slice(2), bold: true })],
      })
    } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
      paragraphs.push({
        bullet: { level: 0 },
        children: [new TextRun(trimmed.slice(2))],
      })
    } else if (/^\d+\.\s/.test(trimmed)) {
      const text = trimmed.replace(/^\d+\.\s/, "")
      paragraphs.push({
        numbering: { reference: "default-numbering", level: 0 },
        children: [new TextRun(text)],
      })
    } else if (trimmed.startsWith("```")) {
      // 跳过代码块的起止标记
      continue
    } else if (trimmed.startsWith("> ")) {
      paragraphs.push({
        indent: { left: 720 },
        children: [new TextRun({ text: trimmed.slice(2), italics: true })],
      })
    } else if (trimmed === "") {
      paragraphs.push({ children: [] })
    } else {
      const runs = parseInlineFormatting(trimmed)
      paragraphs.push({ children: runs })
    }
  }

  return paragraphs
}

/** 解析行内 **bold** 和 *italic* 格式 */
function parseInlineFormatting(text: string): TextRun[] {
  const runs: TextRun[] = []
  const regex = /(\*\*(.+?)\*\*|\*(.+?)\*|`(.+?)`)/g
  let lastIndex = 0
  let match: RegExpExecArray | null

  while ((match = regex.exec(text)) !== null) {
    if (match.index > lastIndex) {
      runs.push(new TextRun(text.slice(lastIndex, match.index)))
    }
    if (match[2]) {
      runs.push(new TextRun({ text: match[2], bold: true }))
    } else if (match[3]) {
      runs.push(new TextRun({ text: match[3], italics: true }))
    } else if (match[4]) {
      runs.push(new TextRun({ text: match[4], font: "Courier New", size: 20 }))
    }
    lastIndex = match.index + match[0].length
  }

  if (lastIndex < text.length) {
    runs.push(new TextRun(text.slice(lastIndex)))
  }

  if (runs.length === 0) {
    runs.push(new TextRun(text))
  }

  return runs
}

/**
 * 将 Markdown 文本导出为 Word (.docx) 文件
 *
 * @param text - Markdown 格式的回复内容
 * @param title - 文件标题（也作为文档内部标题）
 */
async function exportToDocxImpl(text: string, title?: string) {
  const filename = `${title || "对话回复"}.docx`
  const paragraphOptions = markdownToParagraphs(text)

  const children: Paragraph[] = []

  if (title) {
    children.push(
      new Paragraph({
        heading: HeadingLevel.TITLE,
        alignment: AlignmentType.CENTER,
        children: [new TextRun({ text: title, bold: true, size: 32 })],
      }),
    )
    children.push(new Paragraph({ children: [] }))
  }

  for (const opts of paragraphOptions) {
    children.push(new Paragraph(opts))
  }

  const doc = new Document({
    sections: [{ children }],
    numbering: {
      config: [
        {
          reference: "default-numbering",
          levels: [
            {
              level: 0,
              format: "decimal" as const,
              text: "%1.",
              alignment: AlignmentType.START,
            },
          ],
        },
      ],
    },
  })

  const blob = await Packer.toBlob(doc)
  saveAs(blob, filename)
}

/**
 * 将 Markdown 文本导出为 PDF 文件
 *
 * 使用 jsPDF 动态导入，支持中文字体（复用项目中已有的中文字体注册逻辑）。
 *
 * @param text - Markdown 格式的回复内容
 * @param title - 文件标题
 */
async function exportToPdfFromTextImpl(text: string, title?: string) {
  const filename = `${title || "对话回复"}.pdf`
  const jsPDF = (await import("jspdf")).default

  let registerChineseFont: (doc: InstanceType<typeof jsPDF>) => Promise<boolean>
  let CHINESE_FONT_NAME: string
  try {
    const fontModule = await import("../widget/pdf-chinese-font/pdf-chinese-font")
    registerChineseFont = fontModule.registerChineseFont
    CHINESE_FONT_NAME = fontModule.CHINESE_FONT_NAME
  } catch {
    registerChineseFont = async () => false
    CHINESE_FONT_NAME = "helvetica"
  }

  const doc = new jsPDF()
  const hasChinese = /[\u4e00-\u9fa5]/.test(text)
  let fontName = "helvetica"

  if (hasChinese) {
    const ok = await registerChineseFont(doc)
    if (ok) fontName = CHINESE_FONT_NAME
  }

  doc.setFont(fontName)
  doc.setFontSize(11)

  const pageWidth = doc.internal.pageSize.getWidth()
  const margin = 15
  const maxWidth = pageWidth - margin * 2
  let y = margin

  if (title) {
    doc.setFontSize(16)
    doc.text(title, margin, y)
    y += 10
    doc.setFontSize(11)
  }

  const lines = doc.splitTextToSize(text, maxWidth) as string[]
  const lineHeight = 6
  const pageHeight = doc.internal.pageSize.getHeight()

  for (const line of lines) {
    if (y + lineHeight > pageHeight - margin) {
      doc.addPage()
      y = margin
    }
    doc.text(line, margin, y)
    y += lineHeight
  }

  doc.save(filename)
}

/**
 * 将回复内容保存为本地 Markdown 文件
 *
 * @param text - Markdown 内容
 * @param title - 文件名（不含扩展名）
 */
function saveAsMarkdownImpl(text: string, title?: string) {
  const filename = `${title || "对话回复"}.md`
  const blob = new Blob([text], { type: "text/markdown;charset=utf-8" })
  saveAs(blob, filename)
}

/**
 * 会话导出门面类
 *
 * 负责统一暴露会话导出能力，保持调用方按“类 Java”方式访问导出方法。
 *
 * 核心功能：
 * - 导出 Word 文档
 * - 导出 PDF 文档
 * - 导出 Markdown 文件
 */
export class ExportUtils {
  /**
   * 导出为 Word 文档
   *
   * @param text - Markdown 格式的回复内容
   * @param title - 可选标题
   * @returns 导出任务 Promise
   */
  static exportToDocx(text: string, title?: string) {
    // 统一由实现函数处理 markdown 到 docx 的段落与样式转换
    return exportToDocxImpl(text, title)
  }

  /**
   * 导出为 PDF 文档
   *
   * @param text - Markdown 格式的回复内容
   * @param title - 可选标题
   * @returns 导出任务 Promise
   */
  static exportToPdfFromText(text: string, title?: string) {
    // 统一走动态导入与中文字体注册逻辑，避免调用方重复处理字体兼容
    return exportToPdfFromTextImpl(text, title)
  }

  /**
   * 导出为 Markdown 文件
   *
   * @param text - Markdown 内容
   * @param title - 可选标题
   */
  static saveAsMarkdown(text: string, title?: string) {
    saveAsMarkdownImpl(text, title)
  }
}

