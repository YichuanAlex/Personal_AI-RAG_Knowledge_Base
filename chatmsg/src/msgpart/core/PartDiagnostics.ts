/** 与工具元数据中的 diagnostics 结构一致 */
export interface PartDiagnostic {
  range: {
    start: { line: number; character: number }
    end: { line: number; character: number }
  }
  message: string
  severity?: number
}

/**
 * 编辑/写入工具用的诊断信息处理
 */
export class PartDiagnostics {
  static collect(
    diagnosticsByFile: Record<string, PartDiagnostic[]> | undefined,
    filePath: string | undefined,
  ): PartDiagnostic[] {
    if (!diagnosticsByFile || !filePath) return []
    const diagnostics = diagnosticsByFile[filePath] ?? []
    return diagnostics.filter((d) => d.severity === 1).slice(0, 3)
  }
}
