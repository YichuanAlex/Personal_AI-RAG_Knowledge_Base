/** 错误消息格式化 */
export class ErrorMessage {
  static formatErrorMessage(err: unknown, t: (key: string) => string): string {
    if (err && typeof err === "object" && "data" in err) {
      const data = (err as { data?: { message?: string } }).data
      if (data?.message) return data.message
    }
    if (err instanceof Error) {
      if (err.name === "AbortError" || err.message === "The operation was aborted.") {
        return t("common.operationAborted")
      }
      return err.message
    }
    return t("common.requestFailed")
  }
}
