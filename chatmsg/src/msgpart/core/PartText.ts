import { PathUtil } from "../../shared/agutils/PathUtil"

/**
 * 文本 Part 的路径处理（与 UI 框架无关）
 */
export class PartText {
  /** 文本 Part Markdown 渲染节流间隔（毫秒），与 `useThrottledString` 默认一致 */
  static readonly TEXT_RENDER_THROTTLE_MS = 100

  /**
   * 将绝对工程路径从字符串中剥掉，便于展示相对路径
   */
  static relativizeProjectPaths(text: string, directory?: string) {
    if (!text) return ""
    if (!directory) return text
    return text.split(directory).join("")
  }

  /**
   * 当前会话工程下的目录片段（用于工具 trigger 副标题）
   *
   * @param path - 文件或目录路径
   * @param directory - 当前会话工作区根（来自 SessionDataContext）
   */
  static getDirectory(path: string | undefined, directory: string) {
    return PartText.relativizeProjectPaths(PathUtil.getDirectory(path), directory)
  }
}
