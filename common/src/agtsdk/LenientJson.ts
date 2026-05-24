/**
 * HTTP JSON 正文容错解析与 fetch 包装
 *
 * 处理 OpenAPI 客户端先读 text 再 JSON.parse 时，正文被污染（如 `200 {"a":1}`）导致的解析失败。
 */
export class LenientJson {
  /**
   * 解析可能被污染的 HTTP JSON 正文
   *
   * 常见情况：正文为 `200 {"a":1}`（状态码误入 body），会触发
   * `Unexpected non-whitespace character after JSON at position 4`。
   *
   * @param text - 响应体文本
   * @returns 解析后的 JSON 值
   */
  static parseResponseText(text: string): unknown {
    let s = text.replace(/^\uFEFF/, "").trim()
    if (!s) return {}
    try {
      return JSON.parse(s)
    } catch (first) {
      const stripped = s.replace(/^\d{3}[\s\r\n]+/, "").trim()
      if (stripped !== s) {
        try {
          return JSON.parse(stripped)
        } catch {
          /* fall through */
        }
      }
      const brace = s.search(/[{[]/)
      if (brace > 0) {
        try {
          return JSON.parse(s.slice(brace).trim())
        } catch {
          /* fall through */
        }
      }
      throw first
    }
  }

  /** 判断 Content-Type 是否应按 JSON 做容错解析 */
  private static isLikelyJsonContentType(contentType: string): boolean {
    const base = contentType.split(";")[0]?.trim() ?? ""
    return base === "application/json" || base.endsWith("+json")
  }

  /**
   * 包装 fetch：对 `application/json` 响应在 SDK 解析前规范化正文，避免污染导致全局同步失败。
   *
   * @param orig - 底层 fetch 实现
   * @returns 包装后的 fetch（类型与 Bun/浏览器 fetch 对齐）
   */
  static wrapFetch(orig: typeof fetch): typeof fetch {
    const inner = async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
      const res = await orig(input, init)
      const ct = res.headers.get("content-type") ?? ""
      if (!LenientJson.isLikelyJsonContentType(ct)) return res

      const text = await res.text()
      const headers = new Headers(res.headers)
      const initR = { status: res.status, statusText: res.statusText, headers }

      const trimmed = text.replace(/^\uFEFF/, "").trim()
      if (!trimmed) return new Response(text, initR)

      try {
        JSON.parse(trimmed)
        return new Response(text, initR)
      } catch {
        try {
          const data = LenientJson.parseResponseText(text)
          return new Response(JSON.stringify(data), initR)
        } catch {
          return new Response(text, initR)
        }
      }
    }
    // Bun 的 fetch 类型含静态成员（如 preconnect），与纯 async 函数结构不同，需透传以满足 typeof fetch
    return Object.assign(inner, {
      preconnect: "preconnect" in orig ? (orig as typeof fetch & { preconnect?: unknown }).preconnect : undefined,
    }) as typeof fetch
  }
}

/** 与 {@link LenientJson.parseResponseText} 等价，保留供外部与历史注释对齐 */
export function parseJsonResponseText(text: string): unknown {
  return LenientJson.parseResponseText(text)
}

/** 与 {@link LenientJson.wrapFetch} 等价，保留供外部与历史注释对齐 */
export function wrapFetchLenientJson(orig: typeof fetch): typeof fetch {
  return LenientJson.wrapFetch(orig)
}
