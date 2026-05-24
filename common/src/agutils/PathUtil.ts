/**
 * 路径字符串工具
 *
 * 在浏览器与 Node 均可用的轻量路径解析（按 `/`、`\` 分隔），不依赖 path 模块。
 *
 * 核心功能：
 * - 取文件名、目录、扩展名
 * - 文件名与通用文本的中间截断展示
 */
export class PathUtil {
  /**
   * 从路径中取最后一段作为文件名
   *
   * @param path - 完整路径，空则返回空串
   * @returns 文件名（不含末尾分隔符）
   */
  static getFilename(path: string | undefined): string {
    if (!path) return ""
    const trimmed = path.replace(/[\/\\]+$/, "")
    const parts = trimmed.split(/[\/\\]/)
    return parts[parts.length - 1] ?? ""
  }

  /**
   * 取路径的目录前缀（末尾带 `/`）
   *
   * @param path - 完整路径
   * @returns 目录部分；无目录时可能为 `"./"` 形态
   */
  static getDirectory(path: string | undefined): string {
    if (!path) return ""
    const trimmed = path.replace(/[\/\\]+$/, "")
    const parts = trimmed.split(/[\/\\]/)
    return parts.slice(0, parts.length - 1).join("/") + "/"
  }

  /**
   * 取最后一个 `.` 后的扩展名（无点则返回最后一段）
   *
   * @param path - 文件路径或文件名
   * @returns 扩展名子串
   */
  static getFileExtension(path: string | undefined): string {
    if (!path) return ""
    const parts = path.split(".")
    return parts[parts.length - 1]
  }

  /**
   * 截断文件名中间部分以适配固定展示宽度
   *
   * @param path - 路径
   * @param maxLength - 最大字符数
   * @returns 截断后的文件名
   */
  static getFilenameTruncated(path: string | undefined, maxLength: number = 20): string {
    const filename = PathUtil.getFilename(path)
    if (filename.length <= maxLength) return filename
    const lastDot = filename.lastIndexOf(".")
    const ext = lastDot <= 0 ? "" : filename.slice(lastDot)
    const available = maxLength - ext.length - 1 // -1 for ellipsis
    if (available <= 0) return filename.slice(0, maxLength - 1) + "…"
    return filename.slice(0, available) + "…" + ext
  }

  /**
   * 在中间插入省略号以限制任意文本长度
   *
   * @param text - 原文
   * @param maxLength - 最大长度
   * @returns 截断后的文本
   */
  static truncateMiddle(text: string, maxLength: number = 20): string {
    if (text.length <= maxLength) return text
    const available = maxLength - 1 // -1 for ellipsis
    const start = Math.ceil(available / 2)
    const end = Math.floor(available / 2)
    return text.slice(0, start) + "…" + text.slice(-end)
  }
}
