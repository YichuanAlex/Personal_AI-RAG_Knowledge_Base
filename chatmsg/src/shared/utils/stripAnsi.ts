/** 剥离常见 ANSI 转义序列（终端着色等），不依赖 strip-ansi 包 */
export function stripAnsi(s: string): string {
  // eslint-disable-next-line no-control-regex
  return s.replace(/\u001b\[[0-?]*[ -/]*[@-~]/g, "")
}
