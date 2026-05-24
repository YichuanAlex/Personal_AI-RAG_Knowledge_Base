/** 单文件最大字节（与 spec §6 一致） */
export const CHAT_UPLOAD_MAX_FILE_BYTES = 2 * 1024 * 1024
/** 单条请求体估算上限（附件 + 正文总字符串） */
export const CHAT_UPLOAD_MAX_TOTAL_BYTES = 10 * 1024 * 1024
/** 单条消息最多附件数 */
export const CHAT_UPLOAD_MAX_FILES = 5

export const CHAT_UPLOAD_ALLOWED_EXTENSIONS = [".txt", ".md", ".docx"] as const

/** HTML `accept`：由允许扩展名逗号拼接，单一数据源见 `CHAT_UPLOAD_ALLOWED_EXTENSIONS` */
export const CHAT_UPLOAD_ACCEPT = CHAT_UPLOAD_ALLOWED_EXTENSIONS.join(",")

/** 用户可见：允许类型列表（顿号分隔），与 `CHAT_UPLOAD_ALLOWED_EXTENSIONS` 同源 */
export function chatUploadAllowedTypesHint(): string {
  return CHAT_UPLOAD_ALLOWED_EXTENSIONS.join("、")
}
