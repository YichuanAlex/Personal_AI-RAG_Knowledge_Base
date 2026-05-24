/**
 * AgentRT HTTP 会话 API 需要 `directory` 查询参数；部分调用链（如 TitleEditor → SessionApi）只传 base/sessionId。
 * 宿主在装配页时注册 provider，与当前 sync.params 或固定工作区目录对齐。
 */
let directoryProvider: () => string | undefined = () => undefined

export function provideAgentrtSessionDirectory(getDirectory: () => string | undefined): void {
  directoryProvider = getDirectory
}

export function getAgentrtSessionDirectory(): string | undefined {
  return directoryProvider()
}
